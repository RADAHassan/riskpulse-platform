package com.fintech.risk.repository;

import com.fintech.risk.domain.HumanReview;
import com.fintech.risk.domain.ReviewStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface HumanReviewRepository extends JpaRepository<HumanReview, UUID> {

    /**
     * File des cas à revoir (R-01). Le tri vient du Pageable (défaut createdAt,asc).
     * EntityGraph : charge l'évaluation avec la revue, pour éviter le problème N+1
     * quand on construit ReviewResponse (qui contient assessment).
     */
    @EntityGraph(attributePaths = "assessment")
    Page<HumanReview> findByStatus(ReviewStatus status, Pageable pageable);

    /** Détail d'une revue (R-02), avec son évaluation. */
    @EntityGraph(attributePaths = "assessment")
    Optional<HumanReview> findWithAssessmentById(UUID id);

    /**
     * Verdict (R-03) : verrou pessimiste pour empêcher deux analystes de trancher
     * en même temps. À appeler dans une méthode @Transactional.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from HumanReview r join fetch r.assessment where r.id = :id")
    Optional<HumanReview> findByIdForUpdate(@Param("id") UUID id);

    Optional<HumanReview> findByTransactionId(UUID transactionId);

    boolean existsByTransactionId(UUID transactionId);

    /** Jauge fintech_risk_reviews_pending (utilise l'index partiel ix_human_reviews_pending). */
    long countByStatus(ReviewStatus status);
}