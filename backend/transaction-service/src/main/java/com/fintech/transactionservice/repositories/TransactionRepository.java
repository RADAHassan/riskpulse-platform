package com.fintech.transactionservice.repositories;

import com.fintech.transactionservice.entities.Transaction;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface TransactionRepository
        extends JpaRepository<Transaction, UUID>, JpaSpecificationExecutor<Transaction> {

    /** Idempotence : retrouver une transaction déjà créée avec cette clé (7.1 du contrat). */
    Optional<Transaction> findByCustomerIdAndIdempotencyKey(UUID customerId, UUID idempotencyKey);

    /** T-04 pour un CLIENT : une transaction qui n'est pas la sienne donne 404. */
    Optional<Transaction> findByIdAndCustomerId(UUID id, UUID customerId);

    /** I-04 : verrou pessimiste pour appliquer un verdict sans course avec un autre traitement. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Transaction t where t.id = :id")
    Optional<Transaction> findByIdForUpdate(@Param("id") UUID id);
}