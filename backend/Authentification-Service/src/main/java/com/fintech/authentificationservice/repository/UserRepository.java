package com.fintech.authentificationservice.repository;

import com.fintech.authentificationservice.domain.Role;
import com.fintech.authentificationservice.domain.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    /** Connexion (A-02). L'email est stocké en minuscules, on compare sans tenir compte de la casse. */

    Optional<User> findByEmailIgnoreCase(String email);

    /** Inscription (A-01) et création par l'admin (A-05) : EMAIL_ALREADY_USED. */

    boolean existsByEmailIgnoreCase(String email);

    /** Liste filtrée (A-06) : filtres role, enabled, email, tous facultatifs. */
    @Query("""
        select u from User u
        where (:role is null or u.role = :role)
          and (:enabled is null or u.enabled = :enabled)
          and lower(u.email) like :emailPattern
        """)
    Page<User> search(@Param("role") Role role,
                      @Param("enabled") Boolean enabled,
                      @Param("emailPattern") String emailPattern,
                      Pageable pageable);
}