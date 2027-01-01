package com.fintech.risk.service;

import com.fintech.risk.domain.*;
import com.fintech.risk.dto.ReviewResponse;
import com.fintech.risk.dto.VerdictRequest;
import com.fintech.risk.exception.ApiException;
import com.fintech.risk.repository.HumanReviewRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReviewServiceTest {

    @Mock HumanReviewRepository reviews;
    @Mock TransactionDecisionClient transactionClient;
    @Mock AuditClient audit;
    @Mock PlatformTransactionManager txManager;

    private SimpleMeterRegistry metrics;
    private ReviewService service;

    private final UUID reviewId = UUID.randomUUID();
    private final UUID analystId = UUID.randomUUID();
    private final UUID transactionId = UUID.randomUUID();
    private HumanReview review;

    @BeforeEach
    void setUp() {
        metrics = new SimpleMeterRegistry();
        lenient().when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        RiskPolicy policy = RiskPolicy.create(new BigDecimal("0.20"), new BigDecimal("0.85"),
                new BigDecimal("0.30"));
        RiskAssessment assessment = RiskAssessment.fallback(transactionId, UUID.randomUUID(), policy, "c");
        review = HumanReview.open(assessment);
        ReflectionTestUtils.setField(review, "id", reviewId);

        service = new ReviewService(reviews, transactionClient, audit, metrics, txManager);
    }

    private VerdictRequest verdict(RiskDecision d, String comment) {
        return new VerdictRequest(d, comment);
    }

    private void assertApiError(Runnable call, HttpStatus status, String code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.getStatus()).isEqualTo(status);
            assertThat(e.getCode()).isEqualTo(code);
        });
    }

    // ------------------------------------------------------------------ verdict

    @Test
    void verdict_normal_terminelaRevue_etNotifieTransactionService() {
        when(reviews.findByIdForUpdate(reviewId)).thenReturn(Optional.of(review));

        ReviewResponse r = service.verdict(reviewId, analystId,
                verdict(RiskDecision.BLOCK, "Montant incohérent avec l'historique"), "corr-1");

        assertThat(r.status()).isEqualTo(ReviewStatus.DONE);
        assertThat(r.verdict()).isEqualTo(RiskDecision.BLOCK);
        assertThat(r.analystId()).isEqualTo(analystId);
        assertThat(r.reviewedAt()).isNotNull();
        assertThat(review.isCompleted()).isTrue();
        verify(transactionClient).applyDecision(transactionId, RiskDecision.BLOCK,
                reviewId, analystId, "corr-1");
        verify(audit).reviewVerdict(org.mockito.ArgumentMatchers.eq(transactionId),
                org.mockito.ArgumentMatchers.eq(reviewId), org.mockito.ArgumentMatchers.eq(analystId),
                org.mockito.ArgumentMatchers.eq("BLOCK"), any(), org.mockito.ArgumentMatchers.eq("corr-1"));
    }

    @Test
    void verdict_revueDejaTraitee_409_etAucunAppelATransactionService() {
        review.complete(UUID.randomUUID(), RiskDecision.APPROVE, "Premier avis valide");
        when(reviews.findByIdForUpdate(reviewId)).thenReturn(Optional.of(review));

        assertApiError(() -> service.verdict(reviewId, analystId,
                        verdict(RiskDecision.BLOCK, "Second avis valide"), "c"),
                HttpStatus.CONFLICT, "REVIEW_ALREADY_DONE");

        assertThat(review.getFinalDecision()).isEqualTo(RiskDecision.APPROVE);   // inchangé
        verifyNoInteractions(transactionClient);
    }

    @Test
    void verdict_revueInconnue_404() {
        when(reviews.findByIdForUpdate(reviewId)).thenReturn(Optional.empty());

        assertApiError(() -> service.verdict(reviewId, analystId,
                        verdict(RiskDecision.APPROVE, "Commentaire valide"), "c"),
                HttpStatus.NOT_FOUND, "NOT_FOUND");

        verifyNoInteractions(transactionClient);
    }

    @Test
    void verdict_commentaireTropCourt_400_revueResteEnAttente() {
        when(reviews.findByIdForUpdate(reviewId)).thenReturn(Optional.of(review));

        assertApiError(() -> service.verdict(reviewId, analystId,
                        verdict(RiskDecision.APPROVE, "ok"), "c"),
                HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");

        assertThat(review.isCompleted()).isFalse();
        verifyNoInteractions(transactionClient);
    }

    @Test
    void verdict_REVIEW_refuse_400() {
        when(reviews.findByIdForUpdate(reviewId)).thenReturn(Optional.of(review));

        assertApiError(() -> service.verdict(reviewId, analystId,
                        verdict(RiskDecision.REVIEW, "Commentaire valide"), "c"),
                HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");

        assertThat(review.isCompleted()).isFalse();
    }

    @Test
    void verdict_i04EnEchec_leVerdictEstConserve_etLeCompteurMonte() {
        when(reviews.findByIdForUpdate(reviewId)).thenReturn(Optional.of(review));
        doThrow(new RuntimeException("transaction-service injoignable"))
                .when(transactionClient).applyDecision(any(), any(), any(), any(), any());

        ReviewResponse r = service.verdict(reviewId, analystId,
                verdict(RiskDecision.APPROVE, "Client connu, montant normal"), "c");

        assertThat(r.status()).isEqualTo(ReviewStatus.DONE);     // pas d'erreur côté analyste
        assertThat(review.isCompleted()).isTrue();
        assertThat(metrics.find("fintech.risk.verdict.apply.failed").counter().count())
                .isEqualTo(1);
    }

    // ------------------------------------------------------------------ lecture

    @Test
    void get_renvoieLaRevueAvecSonEvaluation() {
        when(reviews.findWithAssessmentById(reviewId)).thenReturn(Optional.of(review));

        ReviewResponse r = service.get(reviewId);

        assertThat(r.id()).isEqualTo(reviewId);
        assertThat(r.status()).isEqualTo(ReviewStatus.PENDING);
        assertThat(r.assessment().reason()).isEqualTo("ML_UNAVAILABLE");
        assertThat(r.verdict()).isNull();
    }

    @Test
    void get_revueInconnue_404() {
        when(reviews.findWithAssessmentById(reviewId)).thenReturn(Optional.empty());

        assertApiError(() -> service.get(reviewId), HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    @Test
    void list_renvoieLaPageDemandee() {
        PageRequest pageable = PageRequest.of(0, 20);
        when(reviews.findByStatus(ReviewStatus.PENDING, pageable))
                .thenReturn(new PageImpl<>(List.of(review), pageable, 1));

        Page<ReviewResponse> page = service.list(ReviewStatus.PENDING, pageable);

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent().get(0).transactionId()).isEqualTo(transactionId);
    }
}