package com.fintech.risk.service;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import jakarta.annotation.PreDestroy;

/**
 * I-06 : envoie les décisions de risque au journal d'audit (POST /internal/audit/events).
 *
 * <p>Asynchrone et sans effet sur la décision : un audit-service lent ou arrêté ne retarde ni ne fait échouer
 * l'évaluation. Chaque échec est compté (fintech.risk.audit.failed) et journalisé pour être rejoué.
 */
@Slf4j
@Component
public class AuditClient {

    private final RestClient client;
    private final MeterRegistry metrics;
    /** Petit pool dédié : l'audit ne prend jamais les threads qui servent les requêtes. */
    private final ExecutorService executor = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "audit-client");
        t.setDaemon(true);
        return t;
    });

    public AuditClient(@Value("${services.audit.url}") String baseUrl,
                       @Value("${security.internal-token}") String token,
                       @Value("${services.async.timeout-ms:1000}") long timeoutMs,
                       MeterRegistry metrics) {
        JdkClientHttpRequestFactory f = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofMillis(timeoutMs)).build());
        f.setReadTimeout(Duration.ofMillis(timeoutMs));
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(f)
                .defaultHeader("X-Service-Token", token).build();
        this.metrics = metrics;
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }

    /** Décision du modèle (ou repli ML_UNAVAILABLE) pour une transaction. */
    public void riskDecision(UUID transactionId, UUID userId, String decision, String reason,
                             Object probability, Object uncertainty, String modelVersion,
                             UUID assessmentId, UUID reviewId, String correlationId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("assessmentId", assessmentId);
        payload.put("decision", decision);
        payload.put("reason", reason);
        payload.put("probability", probability);
        payload.put("uncertainty", uncertainty);
        payload.put("modelVersion", modelVersion);
        payload.put("customerId", userId);
        if (reviewId != null) payload.put("reviewId", reviewId);
        send("RISK_DECISION", transactionId, null, "SYSTEM", payload, correlationId);
    }

    /** Verdict d'un analyste sur une revue humaine (R-03). */
    public void reviewVerdict(UUID transactionId, UUID reviewId, UUID analystId, String verdict,
                              String modelVersion, String correlationId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("reviewId", reviewId);
        payload.put("verdict", verdict);
        payload.put("modelVersion", modelVersion);
        send("REVIEW_VERDICT", transactionId, analystId, "ANALYST", payload, correlationId);
    }

    private void send(String eventType, UUID transactionId, UUID actorId, String actorRole,
                      Map<String, Object> payload, String correlationId) {
        String cid = correlationId == null || correlationId.isBlank() ? UUID.randomUUID().toString() : correlationId;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("eventType", eventType);
        body.put("entityType", "TRANSACTION");
        body.put("entityId", transactionId.toString());
        if (actorId != null) body.put("actorId", actorId);
        body.put("actorRole", actorRole);
        body.put("payload", payload);
        body.put("occurredAt", Instant.now());
        body.put("correlationId", cid);
        body.put("sourceService", "risk-service");
        executor.execute(() -> {
            try {
                client.post().uri("/internal/audit/events")
                        .header("X-Correlation-Id", cid)
                        .body(body).retrieve().toBodilessEntity();
            } catch (RuntimeException e) {
                metrics.counter("fintech.risk.audit.failed", "event", eventType).increment();
                log.warn("Audit {} non enregistré pour la transaction {} : {}", eventType, transactionId, e.getMessage());
            }
        });
    }
}
