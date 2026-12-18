package com.fintech.risk.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.util.UUID;

public record MlPredictionRequest(
        UUID transactionId, String type, String method,
        BigDecimal amount, String currency, int hourOfDay,
        String accountType, int accountAgeDays,
        BigDecimal balanceBefore, int customerAgeYears) { }