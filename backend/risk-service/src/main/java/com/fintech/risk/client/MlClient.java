package com.fintech.risk.client;

import com.fintech.risk.config.MlProperties;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
public class MlClient {

    private final RestClient restClient;
    private final CircuitBreaker circuitBreaker;
    private final MeterRegistry metrics;
    private final int maxRetries;

    public MlClient(RestClient mlRestClient, CircuitBreaker mlCircuitBreaker,
                    MeterRegistry metrics, MlProperties props) {
        this.restClient = mlRestClient;
        this.circuitBreaker = mlCircuitBreaker;
        this.metrics = metrics;
        this.maxRetries = props.service().maxRetries();
    }

    /** Renvoie une prédiction valide ou lève MlUnavailableException (jamais autre chose). */
    public MlPrediction predict(MlPredictionRequest request, String correlationId) {
        long start = System.nanoTime();
        String outcome = "success";
        try {
            return circuitBreaker.executeSupplier(() -> {
                MlPrediction p = callWithRetry(request, correlationId);
                validate(p);               // réponse invalide = échec compté par le circuit
                return p;
            });
        } catch (CallNotPermittedException e) {
            outcome = "error";
            throw fallback("circuit_open", e);
        } catch (InvalidMlResponse e) {
            outcome = "error";
            throw fallback("invalid_response", e);
        } catch (RuntimeException e) {
            boolean timeout = isTimeout(e);
            outcome = timeout ? "timeout" : "error";
            throw fallback(timeout ? "timeout" : "error", e);
        } finally {
            Timer.builder("fintech.risk.ml.call")
                    .tag("outcome", outcome)
                    .publishPercentileHistogram()
                    .register(metrics)
                    .record(System.nanoTime() - start, TimeUnit.NANOSECONDS);
        }
    }

    private MlPrediction callWithRetry(MlPredictionRequest request, String correlationId) {
        int attempt = 0;
        while (true) {
            try {
                return restClient.post()
                        .uri("/predict")
                        .header("X-Correlation-Id", correlationId == null ? "" : correlationId)
                        .body(request)
                        .retrieve()
                        .body(MlPrediction.class);
            } catch (RuntimeException e) {
                // On ne réessaie que les erreurs réseau/timeout et les 5xx, jamais un 422
                boolean retryable = e instanceof ResourceAccessException
                        || e instanceof HttpServerErrorException;
                if (!retryable || attempt++ >= maxRetries) throw e;
                log.warn("Appel ML en échec (tentative {}), nouvel essai", attempt);
            }
        }
    }

    private void validate(MlPrediction p) {
        if (p == null || p.modelVersion() == null || p.modelVersion().isBlank()
                || !inUnitRange(p.probability()) || !inUnitRange(p.uncertainty())) {
            throw new InvalidMlResponse();
        }
    }

    private boolean inUnitRange(BigDecimal v) {
        return v != null && v.signum() >= 0 && v.compareTo(BigDecimal.ONE) <= 0;
    }

    private boolean isTimeout(Throwable t) {
        for (; t != null; t = t.getCause()) {
            if (t instanceof SocketTimeoutException || t instanceof HttpTimeoutException) return true;
        }
        return false;
    }

    private MlUnavailableException fallback(String reason, Throwable cause) {
        metrics.counter("fintech.risk.ml.fallback", "reason", reason).increment();
        log.warn("Repli vers REVIEW : {}", reason);
        return new MlUnavailableException(reason, cause);
    }

    private static class InvalidMlResponse extends RuntimeException { }
}