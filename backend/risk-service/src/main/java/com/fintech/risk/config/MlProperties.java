package com.fintech.risk.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ml")
public record MlProperties(Service service, Breaker circuitBreaker) {
    public record Service(String url, int connectTimeoutMs, int timeoutMs, int maxRetries) { }
    public record Breaker(int slidingWindowSize, int failureRateThreshold, int openDurationSeconds) { }
}