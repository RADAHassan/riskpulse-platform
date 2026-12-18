package com.fintech.transactionservice.dto;

import com.fintech.transactionservice.enums.RiskDecision;

import java.math.BigDecimal;

public record RiskResponse(
        RiskDecision decision,
        String reason,
        BigDecimal probability,
        BigDecimal uncertainty,
        String modelVersion
) {}