package com.fintech.risk.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "risk_assessments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RiskAssessment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "transaction_id", nullable = false, updatable = false)
    private UUID transactionId;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "policy_id")
    private RiskPolicy policy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private RiskDecision decision;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private DecisionReason reason;

    @Column(name = "fraud_probability", precision = 6, scale = 5)
    private BigDecimal fraudProbability;

    @Column(precision = 6, scale = 5)
    private BigDecimal uncertainty;

    @Column(name = "model_version", length = 100)
    private String modelVersion;

    @Column(name = "inference_time_ms")
    private Integer inferenceTimeMs;

    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    @Column(name = "assessed_at", nullable = false, updatable = false)
    private Instant assessedAt;

    /** Le modèle ML a répondu avec une réponse valide. */
    public static RiskAssessment fromModel(UUID transactionId, UUID customerId, RiskPolicy policy,
                                           BigDecimal probability, BigDecimal uncertainty,
                                           String modelVersion, Integer inferenceTimeMs,
                                           String correlationId) {
        if (modelVersion == null || modelVersion.isBlank()) {
            throw new IllegalArgumentException("modelVersion est obligatoire quand le modèle répond");
        }
        PolicyOutcome outcome = policy.decide(probability, uncertainty); // valide les bornes 0..1

        RiskAssessment a = base(transactionId, customerId, policy, correlationId);
        a.decision = outcome.decision();
        a.reason = outcome.reason();
        a.fraudProbability = probability;
        a.uncertainty = uncertainty;
        a.modelVersion = modelVersion;
        a.inferenceTimeMs = inferenceTimeMs;
        return a;
    }

    /** Service ML en panne, trop lent, circuit ouvert ou réponse invalide : toujours REVIEW. */
    public static RiskAssessment fallback(UUID transactionId, UUID customerId, RiskPolicy policy,
                                          String correlationId) {
        RiskAssessment a = base(transactionId, customerId, policy, correlationId);
        a.decision = RiskDecision.REVIEW;
        a.reason = DecisionReason.ML_UNAVAILABLE;
        return a;
    }

    public boolean requiresHumanReview() {
        return decision == RiskDecision.REVIEW;
    }

    public boolean isHighRisk() {
        return decision == RiskDecision.BLOCK;
    }

    private static RiskAssessment base(UUID transactionId, UUID customerId, RiskPolicy policy,
                                       String correlationId) {
        RiskAssessment a = new RiskAssessment();
        a.transactionId = transactionId;
        a.customerId = customerId;
        a.policy = policy;
        a.correlationId = correlationId;
        a.assessedAt = Instant.now();
        return a;
    }
}