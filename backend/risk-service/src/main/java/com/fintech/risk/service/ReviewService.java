package com.fintech.risk.service;

import com.fintech.risk.domain.HumanReview;
import com.fintech.risk.domain.ReviewStatus;
import com.fintech.risk.dto.ReviewResponse;
import com.fintech.risk.dto.VerdictRequest;
import com.fintech.risk.exception.ApiException;
import com.fintech.risk.repository.HumanReviewRepository;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

@Slf4j
@Service
public class ReviewService {

    private final HumanReviewRepository reviews;
    private final TransactionDecisionClient transactionClient;
    private final AuditClient audit;
    private final MeterRegistry metrics;
    private final TransactionTemplate tx;

    public ReviewService(HumanReviewRepository reviews,
                         TransactionDecisionClient transactionClient,
                         AuditClient audit,
                         MeterRegistry metrics,
                         PlatformTransactionManager txManager) {
        this.reviews = reviews;
        this.transactionClient = transactionClient;
        this.audit = audit;
        this.metrics = metrics;
        this.tx = new TransactionTemplate(txManager);
    }

    @Transactional(readOnly = true)
    public Page<ReviewResponse> list(ReviewStatus status, Pageable pageable) {
        return reviews.findByStatus(status, pageable).map(ReviewResponse::from);
    }

    @Transactional(readOnly = true)
    public ReviewResponse get(UUID id) {
        return reviews.findWithAssessmentById(id)
                .map(ReviewResponse::from)
                .orElseThrow(this::notFound);
    }

    /** R-03 : verdict sous verrou, puis notification de transaction-service après commit. */
    public ReviewResponse verdict(UUID id, UUID analystId, VerdictRequest req, String correlationId) {
        ReviewResponse result = recordVerdict(id, analystId, req);
        audit.reviewVerdict(result.transactionId(), id, analystId, result.verdict().name(),
                result.assessment().modelVersion(), correlationId);

        try {
            transactionClient.applyDecision(result.transactionId(), result.verdict(),
                    id, analystId, correlationId);
        } catch (RuntimeException e) {
            // La revue est DONE. transaction-service sera rattrapé (I-04 est idempotent).
            log.error("I-04 en échec pour la revue {} : à rejouer", id, e);
            metrics.counter("fintech.risk.verdict.apply.failed").increment();
        }
        return result;
    }

    /** Transaction courte, avec verrou pessimiste sur la revue. Pas de @Transactional ici. */
    private ReviewResponse recordVerdict(UUID id, UUID analystId, VerdictRequest req) {
        return tx.execute(status -> {
            HumanReview review = reviews.findByIdForUpdate(id).orElseThrow(this::notFound);
            if (review.isCompleted()) {
                throw new ApiException(HttpStatus.CONFLICT, "REVIEW_ALREADY_DONE", "Verdict déjà rendu");
            }
            try {
                review.complete(analystId, req.verdict(), req.comment());
            } catch (IllegalArgumentException e) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", e.getMessage());
            }
            return ReviewResponse.from(review);
        });
    }

    private ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Revue introuvable");
    }
}