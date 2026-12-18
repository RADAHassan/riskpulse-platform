package com.fintech.transactionservice.config;

import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration
public class RestClientsConfig {

    private final String serviceToken;

    public RestClientsConfig(@Value("${app.internal.service-token}") String serviceToken) {
        this.serviceToken = serviceToken;
    }

    /** I-01 : lecture d'un compte (délai 1 s). */
    @Bean("customerRead")
    RestClient customerReadClient(@Value("${app.clients.customer-url}") String url,
                                  @Value("${app.clients.customer-timeout-ms}") int timeoutMs) {
        return build(url, timeoutMs);
    }

    /** I-02 : mouvement d'argent (délai 3 s). */
    @Bean("customerMovement")
    RestClient customerMovementClient(@Value("${app.clients.customer-url}") String url,
                                      @Value("${app.clients.movement-timeout-ms}") int timeoutMs) {
        return build(url, timeoutMs);
    }

    /** I-03 : évaluation du risque (délai 2 s). */
    @Bean("risk")
    RestClient riskRestClient(@Value("${app.clients.risk-url}") String url,
                              @Value("${app.clients.risk-timeout-ms}") int timeoutMs) {
        return build(url, timeoutMs);
    }

    private RestClient build(String baseUrl, int timeoutMs) {
        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.min(timeoutMs, 1000)))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofMillis(timeoutMs));

        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .defaultHeader("Accept", "application/json")
                .requestInterceptor((request, body, execution) -> {
                    request.getHeaders().set("X-Service-Token", serviceToken);
                    String cid = MDC.get(CorrelationIdFilter.MDC_KEY);
                    if (cid != null) {
                        request.getHeaders().set(CorrelationIdFilter.HEADER, cid);
                    }
                    return execution.execute(request, body);
                })
                .build();
    }
}