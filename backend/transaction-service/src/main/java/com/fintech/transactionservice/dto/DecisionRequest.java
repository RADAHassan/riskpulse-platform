package com.fintech.transactionservice.dto;

import com.fintech.transactionservice.enums.RiskDecision;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record DecisionRequest(
        @NotNull RiskDecision decision,      // APPROVE ou BLOCK uniquement
        @NotNull UUID reviewId,
        @NotNull UUID analystId
) {}