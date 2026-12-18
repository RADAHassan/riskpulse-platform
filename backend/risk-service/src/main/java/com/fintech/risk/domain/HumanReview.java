package com.fintech.risk.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "human_reviews")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class HumanReview {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assessment_id", nullable = false, updatable = false)
    private RiskAssessment assessment;

    @Column(name = "transaction_id", nullable = false, updatable = false)
    private UUID transactionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ReviewStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "final_decision", length = 10)
    private RiskDecision finalDecision;

    @Column(length = 500)
    private String comment;

    @Column(name = "analyst_id")
    private UUID analystId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    /** Ouvre une revue pour une évaluation qui a abouti à REVIEW. */
    public static HumanReview open(RiskAssessment assessment) {
        if (!assessment.requiresHumanReview()) {
            throw new IllegalStateException("Seule une évaluation REVIEW ouvre une revue humaine");
        }
        HumanReview r = new HumanReview();
        r.assessment = assessment;
        r.transactionId = assessment.getTransactionId();
        r.status = ReviewStatus.PENDING;
        r.createdAt = Instant.now();
        return r;
    }

    /** Verdict de l'analyste (R-03). Un second verdict est refusé (409 REVIEW_ALREADY_DONE). */
    public void complete(UUID analystId, RiskDecision verdict, String comment) {
        if (isCompleted()) {
            throw new IllegalStateException("Revue déjà traitée");
        }
        if (verdict != RiskDecision.APPROVE && verdict != RiskDecision.BLOCK) {
            throw new IllegalArgumentException("Le verdict doit être APPROVE ou BLOCK");
        }
        if (analystId == null) {
            throw new IllegalArgumentException("analystId est obligatoire");
        }
        if (comment == null || comment.trim().length() < 5 || comment.trim().length() > 500) {
            throw new IllegalArgumentException("Le commentaire doit faire entre 5 et 500 caractères");
        }
        this.finalDecision = verdict;
        this.analystId = analystId;
        this.comment = comment.trim();
        this.reviewedAt = Instant.now();
        this.status = ReviewStatus.DONE;
    }

    public boolean isCompleted() {
        return status == ReviewStatus.DONE;
    }
}