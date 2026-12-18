package com.fintech.risk.service;

import com.fintech.risk.domain.RiskDecision;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

@Component
public class TransactionDecisionClient {

    private final RestClient client;

    public TransactionDecisionClient(@Value("${services.transaction.url}") String baseUrl,
                                     @Value("${security.internal-token}") String token) {
        JdkClientHttpRequestFactory f = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build());
        f.setReadTimeout(Duration.ofSeconds(3));
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(f)
                .defaultHeader("X-Service-Token", token).build();
    }

    /** I-04. userId n'est pas utilisé ici : l'analyste est transmis dans le corps. */
    public void applyDecision(UUID transactionId, RiskDecision decision, UUID reviewId,
                              UUID analystId, String correlationId) {
        client.put()
                .uri("/internal/transactions/{id}/decision", transactionId)
                .header("X-Correlation-Id", correlationId == null ? "" : correlationId)
                .body(Map.of("decision", decision.name(), "reviewId", reviewId, "analystId", analystId))
                .retrieve()
                .toBodilessEntity();
    }
}