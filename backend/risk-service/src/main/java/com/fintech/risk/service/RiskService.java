package com.fintech.risk.service;

import com.fintech.risk.client.MlClient;
import com.fintech.risk.client.MlPrediction;
import com.fintech.risk.client.MlPredictionRequest;
import com.fintech.risk.client.MlUnavailableException;
import com.fintech.risk.domain.*;
import com.fintech.risk.dto.AssessmentRequest;
import com.fintech.risk.dto.AssessmentResponse;
import com.fintech.risk.repository.HumanReviewRepository;
import com.fintech.risk.repository.RiskAssessmentRepository;
import com.fintech.risk.repository.RiskPolicyRepository;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.ZoneOffset;

@Slf4j
@Service
public class RiskService {

    private final RiskPolicyRepository policies;
    private final RiskAssessmentRepository assessments;
    private final HumanReviewRepository reviews;
    private final MlClient mlClient;
    private final AuditClient audit;
    private final MeterRegistry metrics;
    private final TransactionTemplate tx;

    public RiskService(RiskPolicyRepository policies, RiskAssessmentRepository assessments,
                       HumanReviewRepository reviews, MlClient mlClient, AuditClient audit,
                       MeterRegistry metrics, PlatformTransactionManager txManager) {
        this.policies = policies;
        this.assessments = assessments;
        this.reviews = reviews;
        this.mlClient = mlClient;
        this.audit = audit;
        this.metrics = metrics;
        this.tx = new TransactionTemplate(txManager);
    }

    /** I-03. Volontairement SANS @Transactional : pas de connexion bloquée pendant l'appel ML. */
    public AssessmentResponse assess(AssessmentRequest req, String correlationId) {
        // 1. Idempotence : rejeu d'une évaluation déjà faite
        var existing = assessments.findByTransactionId(req.transactionId());
        if (existing.isPresent()) return toResponse(existing.get());

        RiskPolicy policy = policies.findByActiveTrue()
                .orElseThrow(() -> new IllegalStateException("Aucune politique de risque active"));

        // 2. Appel ML protégé, repli vers REVIEW si indisponible ou invalide
        RiskAssessment assessment;
        try {
            MlPrediction p = mlClient.predict(toMlRequest(req), correlationId);
            assessment = RiskAssessment.fromModel(req.transactionId(), req.userId(), policy,
                    p.probability(), p.uncertainty(), p.modelVersion(),
                    p.inferenceTimeMs(), correlationId);
        } catch (MlUnavailableException | IllegalArgumentException e) {
            assessment = RiskAssessment.fallback(req.transactionId(), req.userId(), policy, correlationId);
        }

        // 3. Enregistrement court : évaluation + revue éventuelle, dans la même transaction
        final RiskAssessment toSave = assessment;
        try {
            AssessmentResponse response = tx.execute(status -> {
                RiskAssessment saved = assessments.saveAndFlush(toSave);
                HumanReview review = saved.requiresHumanReview()
                        ? reviews.saveAndFlush(HumanReview.open(saved)) : null;
                return toResponse(saved, review);
            });
            metrics.counter("fintech.risk.decisions",
                    "decision", assessment.getDecision().name(),
                    "reason", assessment.getReason().name()).increment();
            // I-06 : chaque décision (modèle ou repli) est tracée avec la version du modèle
            audit.riskDecision(req.transactionId(), req.userId(), response.decision().name(), response.reason().name(),
                    response.probability(), response.uncertainty(), response.modelVersion(),
                    response.assessmentId(), response.reviewId(), correlationId);
            return response;
        } catch (DataIntegrityViolationException e) {
            // Deux appels simultanés pour la même transaction : l'autre a gagné, on relit
            log.info("Évaluation déjà créée en parallèle pour {}", req.transactionId());
            return toResponse(assessments.findByTransactionId(req.transactionId()).orElseThrow(() -> e));
        }
    }

    private MlPredictionRequest toMlRequest(AssessmentRequest r) {
        return new MlPredictionRequest(r.transactionId(), r.type(), r.method(), r.amount(),
                r.currency(), r.createdAt().atZone(ZoneOffset.UTC).getHour(),
                r.accountType(), r.accountAgeDays(), r.balanceBefore(), r.customerAgeYears());
    }

    private AssessmentResponse toResponse(RiskAssessment a) {
        HumanReview review = a.requiresHumanReview()
                ? reviews.findByTransactionId(a.getTransactionId()).orElse(null) : null;
        return toResponse(a, review);
    }

    private AssessmentResponse toResponse(RiskAssessment a, HumanReview review) {
        return new AssessmentResponse(a.getId(), a.getDecision(), a.getReason(),
                a.getFraudProbability(), a.getUncertainty(), a.getModelVersion(),
                review == null ? null : review.getId());
    }
}