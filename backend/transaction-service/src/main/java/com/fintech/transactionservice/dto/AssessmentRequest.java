package com.fintech.transactionservice.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Corps de I-03 : pas de données personnelles brutes, seulement des caractéristiques. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AssessmentRequest(
        UUID transactionId,
        UUID userId,
        String type,
        String method,
        BigDecimal amount,
        String currency,
        Instant createdAt,
        String accountType,
        Integer accountAgeDays,
        BigDecimal balanceBefore,
        Integer customerAgeYears,
        String destinationAccountNumber     // virement seulement
) {}