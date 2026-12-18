package com.fintech.transactionservice.dto;

import com.fintech.transactionservice.enums.TransactionMethod;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.UUID;

public record TransferRequest(
        @NotNull UUID sourceAccountId,
        @NotBlank @Size(max = 34) String destinationAccountNumber,
        @NotNull @DecimalMin(value = "0.01") @Digits(integer = 17, fraction = 2) BigDecimal amount,
        @NotBlank @Pattern(regexp = "MAD|EUR|USD") String currency,
        @NotNull TransactionMethod method,          // ONLINE ou MOBILE
        @Size(max = 140) String description
) {}