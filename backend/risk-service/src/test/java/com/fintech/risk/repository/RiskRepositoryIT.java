package com.fintech.risk.repository;

import com.fintech.risk.domain.DecisionReason;
import com.fintech.risk.domain.HumanReview;
import com.fintech.risk.domain.ReviewStatus;
import com.fintech.risk.domain.RiskAssessment;
import com.fintech.risk.domain.RiskDecision;
import com.fintech.risk.domain.RiskPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:postgresql://localhost:5433/risk_db",
        "spring.datasource.username=fintech",
        "spring.datasource.password=farahsll",
        "spring.flyway.enabled=true",
        "security.internal-token=test-internal-token"
})
class RiskRepositoryIT {

    @Autowired RiskPolicyRepository policyRepository;
    @Autowired RiskAssessmentRepository assessmentRepository;
    @Autowired HumanReviewRepository reviewRepository;
    @Autowired PlatformTransactionManager txManager;
    @Autowired JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanupTestData() {
        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.executeWithoutResult(status -> {
            jdbcTemplate.update("DELETE FROM human_reviews");
            jdbcTemplate.update("DELETE FROM risk_assessments");
            jdbcTemplate.update("""
                    DELETE FROM risk_policies
                    WHERE NOT (
                        active = true
                        AND approve_threshold = 0.2000
                        AND block_threshold = 0.8500
                        AND uncertainty_threshold = 0.3000
                    )
                    """);
            jdbcTemplate.update("""
                    UPDATE risk_policies
                    SET active = true
                    WHERE approve_threshold = 0.2000
                      AND block_threshold = 0.8500
                      AND uncertainty_threshold = 0.3000
                    """);
        });
    }

    private RiskPolicy activePolicy() {
        return policyRepository.findByActiveTrue().orElseThrow();
    }

    @Test
    void flyway_insereLaPolitiqueParDefautActive() {
        Optional<RiskPolicy> active = policyRepository.findByActiveTrue();
        assertThat(active).isPresent();
        assertThat(active.get().getApproveThreshold()).isEqualByComparingTo("0.2000");
        assertThat(active.get().getBlockThreshold()).isEqualByComparingTo("0.8500");
        assertThat(active.get().getUncertaintyThreshold()).isEqualByComparingTo("0.3000");
    }

    @Test
    void deuxPolitiquesActives_refuseeParIndexUniquePartiel() {
        RiskPolicy seconde = RiskPolicy.create(
                new BigDecimal("0.1500"),
                new BigDecimal("0.8000"),
                new BigDecimal("0.2500"));
        seconde.activate();

        assertThatThrownBy(() -> policyRepository.saveAndFlush(seconde))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @Transactional
    void deactivateAll_permetDActiverUneNouvellePolitique() {
        int deactivated = policyRepository.deactivateAll();
        assertThat(deactivated).isEqualTo(1);

        RiskPolicy nouvelle = RiskPolicy.create(
                new BigDecimal("0.1000"),
                new BigDecimal("0.9000"),
                new BigDecimal("0.2500"));
        nouvelle.activate();
        policyRepository.saveAndFlush(nouvelle);

        RiskPolicy active = policyRepository.findByActiveTrue().orElseThrow();
        assertThat(active.getApproveThreshold()).isEqualByComparingTo("0.1000");
    }

    @Test
    void evaluation_idempotenceParTransactionId() {
        UUID txId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        RiskPolicy policy = activePolicy();

        assessmentRepository.saveAndFlush(RiskAssessment.fromModel(
                txId, customerId, policy,
                new BigDecimal("0.05000"), new BigDecimal("0.05000"), "v1", 12, "corr-1"));

        RiskAssessment doublon = RiskAssessment.fromModel(
                txId, customerId, policy,
                new BigDecimal("0.95000"), new BigDecimal("0.05000"), "v1", 15, "corr-2");

        assertThatThrownBy(() -> assessmentRepository.saveAndFlush(doublon))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void countGroupedByDecisionAndReason_retourneLesComptes() {
        UUID customerId = UUID.randomUUID();
        RiskPolicy policy = activePolicy();

        assessmentRepository.saveAndFlush(RiskAssessment.fromModel(
                UUID.randomUUID(), customerId, policy,
                new BigDecimal("0.05000"), new BigDecimal("0.05000"), "v1", 10, "c1"));
        assessmentRepository.saveAndFlush(RiskAssessment.fallback(
                UUID.randomUUID(), customerId, policy, "c2"));

        List<Object[]> grouped = assessmentRepository.countGroupedByDecisionAndReason();
        assertThat(grouped).hasSize(2);
    }

    @Test
    void findByStatus_chargeEvaluationEtTrieParCreatedAtAsc() throws InterruptedException {
        RiskPolicy policy = activePolicy();

        RiskAssessment a1 = assessmentRepository.saveAndFlush(RiskAssessment.fallback(
                UUID.randomUUID(), UUID.randomUUID(), policy, "c1"));
        HumanReview r1 = reviewRepository.saveAndFlush(HumanReview.open(a1));

        Thread.sleep(10);

        RiskAssessment a2 = assessmentRepository.saveAndFlush(RiskAssessment.fallback(
                UUID.randomUUID(), UUID.randomUUID(), policy, "c2"));
        HumanReview r2 = reviewRepository.saveAndFlush(HumanReview.open(a2));

        Page<HumanReview> page = reviewRepository.findByStatus(
                ReviewStatus.PENDING,
                PageRequest.of(0, 20, Sort.by("createdAt").ascending()));

        assertThat(page.getContent()).extracting(HumanReview::getId)
                .containsExactly(r1.getId(), r2.getId());
        assertThat(page.getContent().get(0).getAssessment().getReason())
                .isEqualTo(DecisionReason.ML_UNAVAILABLE);
        assertThat(reviewRepository.countByStatus(ReviewStatus.PENDING)).isEqualTo(2);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void findByIdForUpdate_empecheDeuxAnalystesDeTrancherEnMemeTemps() throws Exception {
        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        UUID reviewId = tx.execute(status -> {
            RiskPolicy policy = activePolicy();
            RiskAssessment a = assessmentRepository.saveAndFlush(RiskAssessment.fromModel(
                    UUID.randomUUID(), UUID.randomUUID(), policy,
                    new BigDecimal("0.50000"), new BigDecimal("0.10000"), "v1", 20, "corr-lock"));
            return reviewRepository.saveAndFlush(HumanReview.open(a)).getId();
        });

        CountDownLatch firstLocked = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger();
        AtomicInteger alreadyDoneCount = new AtomicInteger();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> t1 = pool.submit(() -> tx.executeWithoutResult(status -> {
                HumanReview r = reviewRepository.findByIdForUpdate(reviewId).orElseThrow();
                firstLocked.countDown();
                try {
                    assertThat(releaseFirst.await(5, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                r.complete(UUID.randomUUID(), RiskDecision.APPROVE, "Validé par analyste 1");
                reviewRepository.saveAndFlush(r);
                successCount.incrementAndGet();
            }));

            assertThat(firstLocked.await(5, TimeUnit.SECONDS)).isTrue();

            Future<?> t2 = pool.submit(() -> tx.executeWithoutResult(status -> {
                HumanReview r = reviewRepository.findByIdForUpdate(reviewId).orElseThrow();
                if (r.isCompleted()) {
                    alreadyDoneCount.incrementAndGet();
                    return;
                }
                r.complete(UUID.randomUUID(), RiskDecision.BLOCK, "Bloqué par analyste 2");
                reviewRepository.saveAndFlush(r);
                successCount.incrementAndGet();
            }));

            Thread.sleep(200);
            releaseFirst.countDown();

            t1.get(10, TimeUnit.SECONDS);
            t2.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(successCount.get()).isEqualTo(1);
        assertThat(alreadyDoneCount.get()).isEqualTo(1);

        HumanReview finalReview = tx.execute(status ->
                reviewRepository.findWithAssessmentById(reviewId).orElseThrow());
        assertThat(finalReview.getStatus()).isEqualTo(ReviewStatus.DONE);
        assertThat(finalReview.getFinalDecision()).isEqualTo(RiskDecision.APPROVE);
    }
}