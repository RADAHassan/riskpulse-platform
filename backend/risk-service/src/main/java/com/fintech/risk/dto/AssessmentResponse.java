package com.fintech.risk.dto;

import com.fintech.risk.domain.DecisionReason;
import com.fintech.risk.domain.RiskDecision;

import java.math.BigDecimal;
import java.util.UUID;

/** I-03 : AssessmentResponse. Les champs null sont omis (Jackson non_null). */
public record AssessmentResponse(
        UUID assessmentId, RiskDecision decision, DecisionReason reason,
        BigDecimal probability, BigDecimal uncertainty, String modelVersion,
        UUID reviewId) { }