package com.fintech.transactionservice.client;

import com.fintech.transactionservice.dto.AssessmentRequest;
import com.fintech.transactionservice.dto.AssessmentResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Slf4j
@Component
@Profile("!mock-risk")
public class HttpRiskClient implements RiskClient {

    private final RestClient client;

    public HttpRiskClient(@Qualifier("risk") RestClient client) {
        this.client = client;
    }

    @Override
    public AssessmentResponse assess(AssessmentRequest request) {
        try {
            AssessmentResponse response = client.post()
                    .uri("/internal/risk/assessments")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                        throw new IllegalStateException("risk-service a répondu " + res.getStatusCode());
                    })
                    .body(AssessmentResponse.class);

            if (response == null || response.decision() == null) {
                throw new IllegalStateException("Réponse de risk-service invalide");
            }
            return response;
        } catch (Exception e) {
            log.warn("Évaluation du risque impossible : {}", e.getMessage());
            throw new RiskUnavailableException("risk-service indisponible", e);
        }
    }
}