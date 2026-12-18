package com.fintech.transactionservice.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** Réponse de I-01. */
public record InternalAccount(
        UUID accountId,
        String accountNumber,
        UUID ownerUserId,
        String type,              // CHECKING ou SAVINGS
        String currency,
        String status,            // OPEN, FROZEN, CLOSED
        String customerStatus,    // ACTIVE, SUSPENDED, CLOSED
        BigDecimal balance,
        BigDecimal availableBalance,
        Integer accountAgeDays,
        Integer customerAgeYears
) {}