package com.fintech.risk.domain;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RiskAssessmentTest {

    private final UUID transactionId = UUID.randomUUID();
    private final UUID customerId = UUID.randomUUID();
    private RiskPolicy policy;

    @BeforeEach
    void setUp() {
        policy = RiskPolicy.create(new BigDecimal("0.20"), new BigDecimal("0.85"),
                new BigDecimal("0.30"));
    }

    @Test
    void fromModel_forteProbabiliteEtFaibleIncertitude_bloque() {
        RiskAssessment a = RiskAssessment.fromModel(transactionId, customerId, policy,
                new BigDecimal("0.95"), new BigDecimal("0.05"), "v3", 42, "corr-1");

        assertThat(a.getDecision()).isEqualTo(RiskDecision.BLOCK);
        assertThat(a.getReason()).isEqualTo(DecisionReason.HIGH_RISK);
        assertThat(a.isHighRisk()).isTrue();
        assertThat(a.requiresHumanReview()).isFalse();
        assertThat(a.getModelVersion()).isEqualTo("v3");
        assertThat(a.getInferenceTimeMs()).isEqualTo(42);
        assertThat(a.getCorrelationId()).isEqualTo("corr-1");
        assertThat(a.getAssessedAt()).isNotNull();
    }

    @Test
    void fromModel_faibleProbabilite_approuve() {
        RiskAssessment a = RiskAssessment.fromModel(transactionId, customerId, policy,
                new BigDecimal("0.05"), new BigDecimal("0.05"), "v3", 10, null);

        assertThat(a.getDecision()).isEqualTo(RiskDecision.APPROVE);
        assertThat(a.getReason()).isEqualTo(DecisionReason.LOW_RISK);
    }

    @Test
    void fromModel_incertitudeElevee_demandeUneRevue() {
        RiskAssessment a = RiskAssessment.fromModel(transactionId, customerId, policy,
                new BigDecimal("0.95"), new BigDecimal("0.40"), "v3", 10, null);

        assertThat(a.getDecision()).isEqualTo(RiskDecision.REVIEW);
        assertThat(a.getReason()).isEqualTo(DecisionReason.HIGH_UNCERTAINTY);
        assertThat(a.requiresHumanReview()).isTrue();
    }

    @Test
    void fromModel_refuseUneVersionDeModeleVide() {
        assertThatThrownBy(() -> RiskAssessment.fromModel(transactionId, customerId, policy,
                new BigDecimal("0.5"), new BigDecimal("0.1"), " ", 10, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void fromModel_refuseUneProbabiliteHorsBornes() {
        assertThatThrownBy(() -> RiskAssessment.fromModel(transactionId, customerId, policy,
                new BigDecimal("1.20"), new BigDecimal("0.1"), "v3", 10, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void fallback_estToujoursUneRevue_jamaisUnBlocage() {
        RiskAssessment a = RiskAssessment.fallback(transactionId, customerId, policy, "corr-2");

        assertThat(a.getDecision()).isEqualTo(RiskDecision.REVIEW);
        assertThat(a.getReason()).isEqualTo(DecisionReason.ML_UNAVAILABLE);
        assertThat(a.requiresHumanReview()).isTrue();
        assertThat(a.isHighRisk()).isFalse();
        assertThat(a.getFraudProbability()).isNull();
        assertThat(a.getUncertainty()).isNull();
        assertThat(a.getModelVersion()).isNull();
    }
}