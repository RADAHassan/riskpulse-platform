package com.fintech.risk.dto;

import com.fintech.risk.domain.HumanReview;
import com.fintech.risk.domain.RiskAssessment;
import com.fintech.risk.domain.RiskDecision;
import com.fintech.risk.domain.ReviewStatus;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReviewResponse(UUID id, UUID transactionId, ReviewStatus status, Instant createdAt,
                             AssessmentView assessment,
                             RiskDecision verdict, String comment, UUID analystId, Instant reviewedAt) {

    public record AssessmentView(RiskDecision decision, String reason, BigDecimal probability,
                                 BigDecimal uncertainty, String modelVersion) { }

    public static ReviewResponse from(HumanReview r) {
        RiskAssessment a = r.getAssessment();
        return new ReviewResponse(r.getId(), r.getTransactionId(), r.getStatus(), r.getCreatedAt(),
                new AssessmentView(a.getDecision(), a.getReason().name(), a.getFraudProbability(),
                        a.getUncertainty(), a.getModelVersion()),
                r.getFinalDecision(), r.getComment(), r.getAnalystId(), r.getReviewedAt());
    }
}