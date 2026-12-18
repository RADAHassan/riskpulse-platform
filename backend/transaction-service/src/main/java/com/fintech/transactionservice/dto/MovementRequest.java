package com.fintech.transactionservice.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.util.UUID;

/** Corps de I-02. transactionId sert de clé d'idempotence. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MovementRequest(
        UUID transactionId,
        String kind,                  // DEBIT, CREDIT ou TRANSFER
        UUID accountId,               // DEBIT ou CREDIT
        UUID sourceAccountId,         // TRANSFER
        UUID destinationAccountId,    // TRANSFER
        BigDecimal amount,
        String currency
) {
    public static MovementRequest debit(UUID txId, UUID accountId, BigDecimal amount, String currency) {
        return new MovementRequest(txId, "DEBIT", accountId, null, null, amount, currency);
    }

    public static MovementRequest credit(UUID txId, UUID accountId, BigDecimal amount, String currency) {
        return new MovementRequest(txId, "CREDIT", accountId, null, null, amount, currency);
    }

    public static MovementRequest transfer(UUID txId, UUID source, UUID destination,
                                           BigDecimal amount, String currency) {
        return new MovementRequest(txId, "TRANSFER", null, source, destination, amount, currency);
    }
}