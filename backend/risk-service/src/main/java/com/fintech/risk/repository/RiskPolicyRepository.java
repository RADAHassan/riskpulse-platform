package com.fintech.risk.repository;

import com.fintech.risk.domain.RiskPolicy;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface RiskPolicyRepository extends JpaRepository<RiskPolicy, UUID> {

    Optional<RiskPolicy> findByActiveTrue();

    /**
     * Désactive toutes les politiques actives. À appeler AVANT d'activer la nouvelle,
     * dans la même transaction, à cause de l'index unique partiel (une seule active).
     * flushAutomatically : l'UPDATE part en base avant l'activation suivante.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RiskPolicy p set p.active = false where p.active = true")
    int deactivateAll();
}