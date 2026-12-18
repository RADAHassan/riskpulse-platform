package com.fintech.transactionservice.client;

import com.fintech.transactionservice.dto.AssessmentRequest;
import com.fintech.transactionservice.dto.AssessmentResponse;
import com.fintech.transactionservice.enums.RiskDecision;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Simule risk-service (profil "mock-risk").
 *  montant == 666   : panne simulée (repli)
 *  montant >= 10000 : BLOCK (HIGH_RISK)
 *  montant >  5000  : REVIEW (GRAY_ZONE)
 *  sinon            : APPROVE (LOW_RISK)
 */
@Component
@Profile("mock-risk")
public class MockRiskClient implements RiskClient {

    @Override
    public AssessmentResponse assess(AssessmentRequest r) {
        BigDecimal amount = r.amount();
        if (amount.compareTo(new BigDecimal("666")) == 0) {
            throw new RiskUnavailableException("Panne simulée", null);
        }
        if (amount.compareTo(new BigDecimal("10000")) >= 0) {
            return new AssessmentResponse(UUID.randomUUID(), RiskDecision.BLOCK, "HIGH_RISK",
                    new BigDecimal("0.9200"), new BigDecimal("0.0500"), "mock-1.0", null);
        }
        if (amount.compareTo(new BigDecimal("5000")) > 0) {
            return new AssessmentResponse(UUID.randomUUID(), RiskDecision.REVIEW, "GRAY_ZONE",
                    new BigDecimal("0.5000"), new BigDecimal("0.1500"), "mock-1.0", UUID.randomUUID());
        }
        return new AssessmentResponse(UUID.randomUUID(), RiskDecision.APPROVE, "LOW_RISK",
                new BigDecimal("0.0500"), new BigDecimal("0.0300"), "mock-1.0", null);
    }
}