package com.fintech.risk.domain;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RiskPolicyTest {

    private RiskPolicy policy;

    @BeforeEach
    void setUp() {
        // Seuils par défaut du contrat : approve 0.20, block 0.85, incertitude 0.30
        policy = RiskPolicy.create(new BigDecimal("0.20"), new BigDecimal("0.85"),
                new BigDecimal("0.30"));
    }

    @ParameterizedTest(name = "proba={0}, incertitude={1} -> {2} ({3})")
    @CsvSource({
            // règle 2 : l'incertitude passe avant tout le reste
            "0.90, 0.30, REVIEW,  HIGH_UNCERTAINTY",
            "0.90, 0.50, REVIEW,  HIGH_UNCERTAINTY",
            "0.10, 0.30, REVIEW,  HIGH_UNCERTAINTY",
            // règle 3 : blocage (seuil inclus)
            "0.85, 0.10, BLOCK,   HIGH_RISK",
            "0.99, 0.10, BLOCK,   HIGH_RISK",
            // juste en dessous du seuil de blocage
            "0.8499, 0.10, REVIEW, GRAY_ZONE",
            // règle 4 : approbation (seuil inclus)
            "0.20, 0.10, APPROVE, LOW_RISK",
            "0.00, 0.00, APPROVE, LOW_RISK",
            // juste au-dessus du seuil d'approbation
            "0.2001, 0.10, REVIEW, GRAY_ZONE",
            // règle 5 : zone grise
            "0.50, 0.10, REVIEW,  GRAY_ZONE",
            // juste sous le seuil d'incertitude : l'incertitude ne s'applique pas
            "0.50, 0.2999, REVIEW, GRAY_ZONE",
            "0.90, 0.2999, BLOCK,  HIGH_RISK"
    })
    void decide_appliqueLaReglesDuContrat(String probability, String uncertainty,
                                          RiskDecision decision, DecisionReason reason) {
        PolicyOutcome outcome = policy.decide(new BigDecimal(probability), new BigDecimal(uncertainty));

        assertThat(outcome.decision()).isEqualTo(decision);
        assertThat(outcome.reason()).isEqualTo(reason);
    }

    @ParameterizedTest
    @CsvSource({"-0.01, 0.10", "1.01, 0.10", "0.50, -0.01", "0.50, 1.01"})
    void decide_refuseLesValeursHorsBornes(String probability, String uncertainty) {
        assertThatThrownBy(() ->
                policy.decide(new BigDecimal(probability), new BigDecimal(uncertainty)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void decide_refuseUneValeurNulle() {
        assertThatThrownBy(() -> policy.decide(null, new BigDecimal("0.1")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void create_refuseApprouverAuDessusDuBlocage() {
        assertThatThrownBy(() -> RiskPolicy.create(new BigDecimal("0.90"),
                new BigDecimal("0.85"), new BigDecimal("0.30")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void create_refuseUnSeuilHorsBornes() {
        assertThatThrownBy(() -> RiskPolicy.create(new BigDecimal("0.20"),
                new BigDecimal("1.50"), new BigDecimal("0.30")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void activate_etDeactivate_changentLEtat() {
        assertThat(policy.isActive()).isFalse();
        policy.activate();
        assertThat(policy.isActive()).isTrue();
        policy.deactivate();
        assertThat(policy.isActive()).isFalse();
    }
}