package com.fintech.risk.repository;

import com.fintech.risk.domain.DecisionReason;
import com.fintech.risk.domain.RiskAssessment;
import com.fintech.risk.domain.RiskDecision;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RiskAssessmentRepository extends JpaRepository<RiskAssessment, UUID> {

    /** Idempotence : une seule évaluation par transaction (index unique ux_risk_assessments_transaction). */
    Optional<RiskAssessment> findByTransactionId(UUID transactionId);

    boolean existsByTransactionId(UUID transactionId);

    /** Pour les métriques fintech_risk_decisions_total (initialisation au démarrage). */
    long countByDecisionAndReason(RiskDecision decision, DecisionReason reason);

    @Query("select a.decision, a.reason, count(a) from RiskAssessment a group by a.decision, a.reason")
    List<Object[]> countGroupedByDecisionAndReason();
}