package com.fintech.authentificationservice.repository;

import com.fintech.authentificationservice.domain.JwtToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface JwtTokenRepository extends JpaRepository<JwtToken, UUID> {

    Optional<JwtToken> findByToken(String tokenHash);

    /** Déconnexion totale : révoque tous les jetons d'un utilisateur. */
    @Modifying
    @Query("update JwtToken t set t.revoked = true where t.user.id = :userId and t.revoked = false")
    int revokeAllByUserId(@Param("userId") UUID userId);

    /** Nettoyage périodique des jetons expirés. */
    @Modifying
    @Query("delete from JwtToken t where t.expiresAt < :now")
    int deleteExpired(@Param("now") Instant now);
}