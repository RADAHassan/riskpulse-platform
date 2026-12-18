package com.fintech.transactionservice.dto;

import com.fintech.transactionservice.enums.TransactionMethod;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.UUID;

public record DepositRequest(
        @NotNull UUID accountId,
        @NotNull @DecimalMin(value = "0.01") @Digits(integer = 17, fraction = 2) BigDecimal amount,
        @NotBlank @Pattern(regexp = "MAD|EUR|USD") String currency,
        @NotNull TransactionMethod method,          // CASH, CHEQUE ou BANK_TRANSFER
        @Size(max = 140) String description
) {}