package com.fintech.risk.domain;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HumanReviewTest {

    private RiskPolicy policy;
    private RiskAssessment reviewable;   // décision REVIEW
    private final UUID analystId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        policy = RiskPolicy.create(new BigDecimal("0.20"), new BigDecimal("0.85"),
                new BigDecimal("0.30"));
        reviewable = RiskAssessment.fallback(UUID.randomUUID(), UUID.randomUUID(), policy, "c");
    }

    @Test
    void open_creeUneRevueEnAttente() {
        HumanReview r = HumanReview.open(reviewable);

        assertThat(r.getStatus()).isEqualTo(ReviewStatus.PENDING);
        assertThat(r.getTransactionId()).isEqualTo(reviewable.getTransactionId());
        assertThat(r.getAssessment()).isSameAs(reviewable);
        assertThat(r.getCreatedAt()).isNotNull();
        assertThat(r.getFinalDecision()).isNull();
        assertThat(r.getAnalystId()).isNull();
        assertThat(r.isCompleted()).isFalse();
    }

    @Test
    void open_refuseUneEvaluationQuiNeDemandePasDeRevue() {
        RiskAssessment approved = RiskAssessment.fromModel(UUID.randomUUID(), UUID.randomUUID(),
                policy, new BigDecimal("0.05"), new BigDecimal("0.05"), "v1", 5, null);

        assertThatThrownBy(() -> HumanReview.open(approved))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void complete_enregistreLeVerdict() {
        HumanReview r = HumanReview.open(reviewable);

        r.complete(analystId, RiskDecision.BLOCK, "  Montant incohérent avec l'historique  ");

        assertThat(r.getStatus()).isEqualTo(ReviewStatus.DONE);
        assertThat(r.isCompleted()).isTrue();
        assertThat(r.getFinalDecision()).isEqualTo(RiskDecision.BLOCK);
        assertThat(r.getAnalystId()).isEqualTo(analystId);
        assertThat(r.getComment()).isEqualTo("Montant incohérent avec l'historique"); // trim
        assertThat(r.getReviewedAt()).isNotNull();
    }

    @Test
    void complete_secondVerdictRefuse() {
        HumanReview r = HumanReview.open(reviewable);
        r.complete(analystId, RiskDecision.APPROVE, "Client connu, montant normal");

        assertThatThrownBy(() -> r.complete(analystId, RiskDecision.BLOCK, "Autre avis ici"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(r.getFinalDecision()).isEqualTo(RiskDecision.APPROVE); // inchangé
    }

    @Test
    void complete_refuseLeVerdictREVIEW() {
        HumanReview r = HumanReview.open(reviewable);

        assertThatThrownBy(() -> r.complete(analystId, RiskDecision.REVIEW, "Commentaire valide"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(r.isCompleted()).isFalse();
    }

    @Test
    void complete_refuseUnCommentaireTropCourtOuNul() {
        HumanReview r = HumanReview.open(reviewable);

        assertThatThrownBy(() -> r.complete(analystId, RiskDecision.APPROVE, "ok"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> r.complete(analystId, RiskDecision.APPROVE, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void complete_refuseUnCommentaireDeplusDe500Caracteres() {
        HumanReview r = HumanReview.open(reviewable);

        assertThatThrownBy(() -> r.complete(analystId, RiskDecision.APPROVE, "x".repeat(501)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void complete_refuseUnAnalysteNul() {
        HumanReview r = HumanReview.open(reviewable);

        assertThatThrownBy(() -> r.complete(null, RiskDecision.APPROVE, "Commentaire valide"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}