package com.fintech.transactionservice.repositories;

import com.fintech.transactionservice.enums.TransactionStatus;
import com.fintech.transactionservice.enums.TransactionType;

import java.time.Instant;
import java.util.UUID;

/**
 * Critères de recherche de T-05.
 * customerId est imposé par le service : jeton pour un CLIENT,
 * paramètre facultatif pour un ANALYST.
 */
public record TransactionFilter(
        UUID customerId,
        UUID accountId,
        TransactionType type,
        TransactionStatus status,
        Instant from,
        Instant to
) {}