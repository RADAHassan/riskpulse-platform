package com.fintech.transactionservice.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fintech.transactionservice.enums.TransactionMethod;
import com.fintech.transactionservice.enums.TransactionStatus;
import com.fintech.transactionservice.enums.TransactionType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TransactionResponse(
        UUID id,
        String reference,
        TransactionType type,
        TransactionStatus status,
        BigDecimal amount,
        String currency,
        TransactionMethod method,
        String description,
        UUID accountId,                       // retrait/dépôt
        UUID sourceAccountId,                 // virement
        String destinationAccountNumber,      // virement
        Instant createdAt,
        Instant updatedAt,
        RiskResponse risk                     // ANALYST seulement
) {
    public TransactionResponse withoutRisk() {
        return new TransactionResponse(id, reference, type, status, amount, currency, method,
                description, accountId, sourceAccountId, destinationAccountNumber,
                createdAt, updatedAt, null);
    }
}