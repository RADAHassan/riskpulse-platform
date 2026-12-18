package com.fintech.risk.dto;

import com.fintech.risk.domain.RiskDecision;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record VerdictRequest(
        @NotNull RiskDecision verdict,
        @NotNull @Size(min = 5, max = 500) String comment) { }