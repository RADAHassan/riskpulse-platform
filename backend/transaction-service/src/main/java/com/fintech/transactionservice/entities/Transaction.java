package com.fintech.transactionservice.entities;

import com.fintech.transactionservice.enums.TransactionMethod;
import com.fintech.transactionservice.enums.TransactionStatus;
import com.fintech.transactionservice.enums.TransactionType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "transactions",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_tx_customer_idempotency",
                        columnNames = {"customer_id", "idempotency_key"})
        },
        indexes = {
                @Index(name = "idx_tx_customer_created", columnList = "customer_id, created_at"),
                @Index(name = "idx_tx_account", columnList = "account_id"),
                @Index(name = "idx_tx_status", columnList = "status")
        })
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@DiscriminatorColumn(name = "type", discriminatorType = DiscriminatorType.STRING, length = 20)
@Getter
@Setter
@NoArgsConstructor
public abstract class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 40, updatable = false)
    private String reference;

    /** Identifiant de l'utilisateur, toujours issu du jeton JWT. */
    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    /** Compte débité/crédité. Pour un virement : le compte source. */
    @Column(name = "account_id", nullable = false, updatable = false)
    private UUID accountId;

    @Column(nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal amount;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private TransactionMethod method;

    @Column(length = 140)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionStatus status = TransactionStatus.PENDING;

    @Column(name = "idempotency_key", nullable = false, updatable = false)
    private UUID idempotencyKey;

    /** Empreinte (SHA-256) du contenu de la requête, pour détecter IDEMPOTENCY_KEY_REUSED. */
    @Column(name = "request_hash", nullable = false, length = 64, updatable = false)
    private String requestHash;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @Embedded
    private RiskInfo risk;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    // ---------- Cycle de vie ----------

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
        if (this.reference == null) {
            this.reference = "TX-" + UUID.randomUUID().toString()
                    .replace("-", "").substring(0, 16).toUpperCase();
        }
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    // ---------- Logique métier ----------

    public abstract TransactionType getType();

    /** Règles propres au type (méthode autorisée, bénéficiaire...). */
    public abstract void validate();

    public boolean canTransitionTo(TransactionStatus target) {
        return status.canTransitionTo(target);
    }

    public void approve() {
        changeStatus(TransactionStatus.APPROVED);
    }

    public void block() {
        changeStatus(TransactionStatus.BLOCKED);
    }

    public void sendToReview() {
        changeStatus(TransactionStatus.UNDER_REVIEW);
    }

    public void fail(String reason) {
        changeStatus(TransactionStatus.FAILED);
        this.failureReason = reason;
    }

    private void changeStatus(TransactionStatus target) {
        if (!canTransitionTo(target)) {
            throw new IllegalStateException(
                    "Transition interdite : " + status + " -> " + target);
        }
        this.status = target;
    }
}