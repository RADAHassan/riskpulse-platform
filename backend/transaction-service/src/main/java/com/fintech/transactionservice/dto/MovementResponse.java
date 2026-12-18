package com.fintech.transactionservice.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record MovementResponse(
        UUID transactionId,
        String status,            // APPLIED ou ALREADY_APPLIED
        Instant appliedAt,
        BigDecimal balanceAfter
) {}