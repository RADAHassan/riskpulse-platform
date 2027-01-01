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
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RiskServiceTest {

    @Mock RiskPolicyRepository policies;
    @Mock RiskAssessmentRepository assessments;
    @Mock HumanReviewRepository reviews;
    @Mock MlClient mlClient;
    @Mock AuditClient audit;
    @Mock PlatformTransactionManager txManager;

    private SimpleMeterRegistry metrics;
    private RiskService service;
    private RiskPolicy policy;

    private final UUID transactionId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        metrics = new SimpleMeterRegistry();
        policy = RiskPolicy.create(new BigDecimal("0.20"), new BigDecimal("0.85"),
                new BigDecimal("0.30"));

        lenient().when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        lenient().when(policies.findByActiveTrue()).thenReturn(Optional.of(policy));
        lenient().when(assessments.findByTransactionId(transactionId)).thenReturn(Optional.empty());

        // saveAndFlush renvoie l'objet reçu, avec un identifiant (normalement posé par Hibernate)
        lenient().when(assessments.saveAndFlush(any(RiskAssessment.class))).thenAnswer(inv -> {
            RiskAssessment a = inv.getArgument(0);
            ReflectionTestUtils.setField(a, "id", UUID.randomUUID());
            return a;
        });
        lenient().when(reviews.saveAndFlush(any(HumanReview.class))).thenAnswer(inv -> {
            HumanReview r = inv.getArgument(0);
            ReflectionTestUtils.setField(r, "id", UUID.randomUUID());
            return r;
        });

        service = new RiskService(policies, assessments, reviews, mlClient, audit, metrics, txManager);
    }

    private AssessmentRequest request() {
        return new AssessmentRequest(transactionId, userId, "TRANSFER", "ONLINE",
                new BigDecimal("1500.00"), "MAD", Instant.parse("2026-12-18T14:30:00Z"),
                "CHECKING", 400, new BigDecimal("8000.00"), 35, "ACC-123");
    }

    private MlPrediction prediction(String proba, String uncertainty) {
        return new MlPrediction(Double.parseDouble(proba) >= 0.5 ? "FRAUD" : "LEGIT",
                new BigDecimal(proba), new BigDecimal(uncertainty), "v3", 12);
    }

    private double decisions(String decision, String reason) {
        var c = metrics.find("fintech.risk.decisions")
                .tag("decision", decision).tag("reason", reason).counter();
        return c == null ? 0 : c.count();
    }

    // ------------------------------------------------------------- décisions ML

    @Test
    void assess_faibleRisque_approuve_sansRevue() {
        when(mlClient.predict(any(), any())).thenReturn(prediction("0.05", "0.05"));

        AssessmentResponse r = service.assess(request(), "corr-1");

        assertThat(r.decision()).isEqualTo(RiskDecision.APPROVE);
        assertThat(r.reason()).isEqualTo(DecisionReason.LOW_RISK);
        assertThat(r.probability()).isEqualByComparingTo("0.05");
        assertThat(r.modelVersion()).isEqualTo("v3");
        assertThat(r.assessmentId()).isNotNull();
        assertThat(r.reviewId()).isNull();
        verify(reviews, never()).saveAndFlush(any());
        assertThat(decisions("APPROVE", "LOW_RISK")).isEqualTo(1);
    }

    @Test
    void assess_risqueEleve_bloque_sansRevue() {
        when(mlClient.predict(any(), any())).thenReturn(prediction("0.95", "0.05"));

        AssessmentResponse r = service.assess(request(), "corr-1");

        assertThat(r.decision()).isEqualTo(RiskDecision.BLOCK);
        assertThat(r.reason()).isEqualTo(DecisionReason.HIGH_RISK);
        assertThat(r.reviewId()).isNull();
        verify(reviews, never()).saveAndFlush(any());
    }

    @Test
    void assess_incertitudeElevee_ouvreUneRevue() {
        when(mlClient.predict(any(), any())).thenReturn(prediction("0.95", "0.40"));

        AssessmentResponse r = service.assess(request(), "corr-1");

        assertThat(r.decision()).isEqualTo(RiskDecision.REVIEW);
        assertThat(r.reason()).isEqualTo(DecisionReason.HIGH_UNCERTAINTY);
        assertThat(r.reviewId()).isNotNull();
        verify(reviews).saveAndFlush(any(HumanReview.class));
        assertThat(decisions("REVIEW", "HIGH_UNCERTAINTY")).isEqualTo(1);
    }

    @Test
    void assess_zoneGrise_ouvreUneRevue() {
        when(mlClient.predict(any(), any())).thenReturn(prediction("0.50", "0.10"));

        AssessmentResponse r = service.assess(request(), "corr-1");

        assertThat(r.reason()).isEqualTo(DecisionReason.GRAY_ZONE);
        assertThat(r.reviewId()).isNotNull();
    }

    // ------------------------------------------------------------------- repli

    @Test
    void assess_mlEnPanne_repliVersRevue_jamaisBlocage() {
        when(mlClient.predict(any(), any())).thenThrow(new MlUnavailableException("timeout", null));

        AssessmentResponse r = service.assess(request(), "corr-1");

        assertThat(r.decision()).isEqualTo(RiskDecision.REVIEW);
        assertThat(r.reason()).isEqualTo(DecisionReason.ML_UNAVAILABLE);
        assertThat(r.probability()).isNull();
        assertThat(r.uncertainty()).isNull();
        assertThat(r.modelVersion()).isNull();
        assertThat(r.reviewId()).isNotNull();
        verify(reviews).saveAndFlush(any(HumanReview.class));
        assertThat(decisions("REVIEW", "ML_UNAVAILABLE")).isEqualTo(1);
        // le repli est tracé dans le journal d'audit comme toute décision
        verify(audit).riskDecision(any(), any(), org.mockito.ArgumentMatchers.eq("REVIEW"),
                org.mockito.ArgumentMatchers.eq("ML_UNAVAILABLE"), any(), any(), any(), any(), any(),
                org.mockito.ArgumentMatchers.eq("corr-1"));
    }

    @Test
    void assess_reponseMlHorsBornes_repliVersRevue() {
        // contourne la validation du client : le domaine doit refuser la valeur lui aussi
        when(mlClient.predict(any(), any())).thenReturn(prediction("1.50", "0.10"));

        AssessmentResponse r = service.assess(request(), "corr-1");

        assertThat(r.decision()).isEqualTo(RiskDecision.REVIEW);
        assertThat(r.reason()).isEqualTo(DecisionReason.ML_UNAVAILABLE);
    }

    // -------------------------------------------------------------- idempotence

    @Test
    void assess_transactionDejaEvaluee_renvoieLExistante_sansRappelerLeMl() {
        RiskAssessment existing = RiskAssessment.fromModel(transactionId, userId, policy,
                new BigDecimal("0.05"), new BigDecimal("0.05"), "v3", 10, "c");
        ReflectionTestUtils.setField(existing, "id", UUID.randomUUID());
        when(assessments.findByTransactionId(transactionId)).thenReturn(Optional.of(existing));

        AssessmentResponse r = service.assess(request(), "corr-2");

        assertThat(r.assessmentId()).isEqualTo(existing.getId());
        assertThat(r.decision()).isEqualTo(RiskDecision.APPROVE);
        verify(mlClient, never()).predict(any(), any());
        verify(assessments, never()).saveAndFlush(any());
        assertThat(decisions("APPROVE", "LOW_RISK")).isZero();   // un rejeu ne compte pas
    }

    @Test
    void assess_rejeuDUneRevue_renvoieLIdentifiantDeLaRevueExistante() {
        RiskAssessment existing = RiskAssessment.fallback(transactionId, userId, policy, "c");
        ReflectionTestUtils.setField(existing, "id", UUID.randomUUID());
        HumanReview review = HumanReview.open(existing);
        UUID reviewId = UUID.randomUUID();
        ReflectionTestUtils.setField(review, "id", reviewId);
        when(assessments.findByTransactionId(transactionId)).thenReturn(Optional.of(existing));
        when(reviews.findByTransactionId(transactionId)).thenReturn(Optional.of(review));

        AssessmentResponse r = service.assess(request(), "corr-2");

        assertThat(r.reviewId()).isEqualTo(reviewId);
        verify(mlClient, never()).predict(any(), any());
    }

    @Test
    void assess_deuxAppelsSimultanes_relitLEvaluationDuGagnant() {
        when(mlClient.predict(any(), any())).thenReturn(prediction("0.05", "0.05"));
        RiskAssessment winner = RiskAssessment.fromModel(transactionId, userId, policy,
                new BigDecimal("0.05"), new BigDecimal("0.05"), "v3", 10, "c");
        UUID winnerId = UUID.randomUUID();
        ReflectionTestUtils.setField(winner, "id", winnerId);

        // 1re lecture : rien ; l'enregistrement échoue (index unique) ; 2e lecture : l'autre a gagné
        when(assessments.findByTransactionId(transactionId))
                .thenReturn(Optional.empty(), Optional.of(winner));
        when(assessments.saveAndFlush(any(RiskAssessment.class)))
                .thenThrow(new DataIntegrityViolationException("ux_risk_assessments_transaction"));

        AssessmentResponse r = service.assess(request(), "corr-3");

        assertThat(r.assessmentId()).isEqualTo(winnerId);
        assertThat(decisions("APPROVE", "LOW_RISK")).isZero();
    }

    // ---------------------------------------------------------- autres garanties

    @Test
    void assess_sansPolitiqueActive_leveUneErreur_sansAppelerLeMl() {
        when(policies.findByActiveTrue()).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.assess(request(), "c"))
                .isInstanceOf(IllegalStateException.class);
        verify(mlClient, never()).predict(any(), any());
    }

    @Test
    void assess_transmetAuMlLHeureUtcEtLesChampsDuContrat() {
        when(mlClient.predict(any(), any())).thenReturn(prediction("0.05", "0.05"));

        service.assess(request(), "corr-9");

        ArgumentCaptor<MlPredictionRequest> captor = ArgumentCaptor.forClass(MlPredictionRequest.class);
        verify(mlClient).predict(captor.capture(), eq("corr-9"));
        MlPredictionRequest sent = captor.getValue();
        assertThat(sent.hourOfDay()).isEqualTo(14);
        assertThat(sent.transactionId()).isEqualTo(transactionId);
        assertThat(sent.type()).isEqualTo("TRANSFER");
        assertThat(sent.accountAgeDays()).isEqualTo(400);
        assertThat(sent.customerAgeYears()).isEqualTo(35);
        assertThat(sent.balanceBefore()).isEqualByComparingTo("8000.00");
    }
}