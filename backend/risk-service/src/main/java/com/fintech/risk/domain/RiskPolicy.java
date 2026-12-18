package com.fintech.risk.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "risk_policies")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RiskPolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "approve_threshold", nullable = false, precision = 5, scale = 4)
    private BigDecimal approveThreshold;

    @Column(name = "block_threshold", nullable = false, precision = 5, scale = 4)
    private BigDecimal blockThreshold;

    @Column(name = "uncertainty_threshold", nullable = false, precision = 5, scale = 4)
    private BigDecimal uncertaintyThreshold;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static RiskPolicy create(BigDecimal approve, BigDecimal block, BigDecimal uncertainty) {
        requireProbability(approve, "approveThreshold");
        requireProbability(block, "blockThreshold");
        requireProbability(uncertainty, "uncertaintyThreshold");
        if (approve.compareTo(block) >= 0) {
            throw new IllegalArgumentException("approveThreshold doit être inférieur à blockThreshold");
        }
        RiskPolicy p = new RiskPolicy();
        p.approveThreshold = approve;
        p.blockThreshold = block;
        p.uncertaintyThreshold = uncertainty;
        p.active = false;
        p.createdAt = Instant.now();
        return p;
    }

    /**
     * Règle du contrat (section 4.4), dans cet ordre :
     * incertitude >= seuil -> REVIEW ; proba >= seuil de blocage -> BLOCK ;
     * proba <= seuil d'approbation -> APPROVE ; sinon REVIEW.
     * Le cas « ML indisponible » est traité avant, par RiskAssessment.fallback().
     */
    public PolicyOutcome decide(BigDecimal probability, BigDecimal uncertainty) {
        requireProbability(probability, "probability");
        requireProbability(uncertainty, "uncertainty");

        if (uncertainty.compareTo(uncertaintyThreshold) >= 0) {
            return new PolicyOutcome(RiskDecision.REVIEW, DecisionReason.HIGH_UNCERTAINTY);
        }
        if (probability.compareTo(blockThreshold) >= 0) {
            return new PolicyOutcome(RiskDecision.BLOCK, DecisionReason.HIGH_RISK);
        }
        if (probability.compareTo(approveThreshold) <= 0) {
            return new PolicyOutcome(RiskDecision.APPROVE, DecisionReason.LOW_RISK);
        }
        return new PolicyOutcome(RiskDecision.REVIEW, DecisionReason.GRAY_ZONE);
    }

    public void activate()   { this.active = true; }
    public void deactivate() { this.active = false; }

    private static void requireProbability(BigDecimal v, String name) {
        if (v == null || v.signum() < 0 || v.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException(name + " doit être compris entre 0 et 1");
        }
    }
}