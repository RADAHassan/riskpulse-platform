package com.fintech.risk.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** I-03 : AssessmentRequest (contrat section 4.4). */
public record AssessmentRequest(
        @NotNull UUID transactionId,
        @NotNull UUID userId,
        @NotBlank @Pattern(regexp = "TRANSFER|WITHDRAWAL|DEPOSIT") String type,
        @NotBlank @Pattern(regexp = "CASH|CHEQUE|BANK_TRANSFER|ATM|BRANCH|ONLINE|MOBILE") String method,
        @NotNull @DecimalMin(value = "0.00", inclusive = false) @Digits(integer = 15, fraction = 2) BigDecimal amount,
        @NotBlank @Size(min = 3, max = 3) String currency,
        @NotNull Instant createdAt,
        @NotBlank @Pattern(regexp = "CHECKING|SAVINGS") String accountType,
        @NotNull @PositiveOrZero Integer accountAgeDays,
        @NotNull BigDecimal balanceBefore,
        @NotNull @PositiveOrZero Integer customerAgeYears,
        String destinationAccountNumber) { }