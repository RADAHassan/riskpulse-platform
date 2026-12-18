package com.fintech.risk.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;

@JsonIgnoreProperties(ignoreUnknown = true)
public record MlPrediction(String prediction, BigDecimal probability, BigDecimal uncertainty,
                           String modelVersion, Integer inferenceTimeMs) { }