package com.fintech.transactionservice.dto;

import com.fintech.transactionservice.enums.RiskDecision;

import java.math.BigDecimal;
import java.util.UUID;

public record AssessmentResponse(
        UUID assessmentId,
        RiskDecision decision,
        String reason,
        BigDecimal probability,
        BigDecimal uncertainty,
        String modelVersion,
        UUID reviewId                 // présent si decision = REVIEW
) {}