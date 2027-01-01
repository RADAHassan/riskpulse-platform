package com.fintech.risk.config;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.micrometer.tagged.TaggedCircuitBreakerMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration
public class MlConfig {

    @Bean
    RestClient mlRestClient(MlProperties props, @Value("${security.internal-token}") String serviceToken) {
        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(props.service().connectTimeoutMs()))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofMillis(props.service().timeoutMs()));
        return RestClient.builder()
                .baseUrl(props.service().url())
                // le service ML authentifie l'appelant (contrat §7.3)
                .defaultHeader("X-Service-Token", serviceToken)
                .requestFactory(factory)
                .build();
    }

    @Bean
    CircuitBreakerRegistry circuitBreakerRegistry(MeterRegistry meterRegistry) {
        CircuitBreakerRegistry registry = CircuitBreakerRegistry.ofDefaults();
        TaggedCircuitBreakerMetrics.ofCircuitBreakerRegistry(registry).bindTo(meterRegistry);
        return registry;
    }

    /** Contrat 7.5 : ouvre à 50 % d'échecs sur 10 appels, reste ouvert 30 s. */
    @Bean
    CircuitBreaker mlCircuitBreaker(CircuitBreakerRegistry registry, MlProperties props) {
        MlProperties.Breaker b = props.circuitBreaker();
        CircuitBreakerConfig cfg = CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(b.slidingWindowSize())
                .minimumNumberOfCalls(b.slidingWindowSize())
                .failureRateThreshold(b.failureRateThreshold())
                .waitDurationInOpenState(Duration.ofSeconds(b.openDurationSeconds()))
                .permittedNumberOfCallsInHalfOpenState(3)
                .build();
        return registry.circuitBreaker("ml", cfg);
    }
}