package com.fintech.transactionservice.entities;

import com.fintech.transactionservice.enums.RiskDecision;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
public class RiskInfo {

    @Column(name = "risk_assessment_id")
    private UUID assessmentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_decision", length = 10)
    private RiskDecision decision;

    /** LOW_RISK, HIGH_RISK, HIGH_UNCERTAINTY, GRAY_ZONE, ML_UNAVAILABLE */
    @Column(name = "risk_reason", length = 30)
    private String reason;

    @Column(name = "risk_probability", precision = 5, scale = 4)
    private BigDecimal probability;

    @Column(name = "risk_uncertainty", precision = 5, scale = 4)
    private BigDecimal uncertainty;

    @Column(name = "risk_model_version", length = 50)
    private String modelVersion;

    @Column(name = "risk_review_id")
    private UUID reviewId;
}