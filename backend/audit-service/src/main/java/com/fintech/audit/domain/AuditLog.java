package com.fintech.audit.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "audit_log")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuditLog {

    @Id
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(name = "event_type", nullable = false, updatable = false, length = 100)
    private String eventType;

    @Column(name = "source_service", nullable = false, updatable = false, length = 50)
    private String sourceService;

    @Column(name = "entity_type", nullable = false, updatable = false, length = 50)
    private String entityType;

    @Column(name = "entity_id", nullable = false, updatable = false, length = 64)
    private String entityId;

    @Column(name = "actor_id", updatable = false)
    private UUID actorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "actor_role", nullable = false, updatable = false, length = 20)
    private ActorRole actorRole;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 30)
    private AuditAction action;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 10)
    private AuditOutcome outcome;

    @Column(name = "ip_address", updatable = false, length = 45)
    private String ipAddress;

    @Column(name = "correlation_id", nullable = false, updatable = false, length = 64)
    private String correlationId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", updatable = false)
    private Map<String, Object> payload;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    // Posé par la base (DEFAULT now()), jamais écrit par Hibernate
    @Generated(event = EventType.INSERT)
    @Column(name = "recorded_at", insertable = false, updatable = false)
    private Instant recordedAt;

    @OneToMany(mappedBy = "auditLog", cascade = CascadeType.PERSIST, fetch = FetchType.LAZY)
    private List<AuditChange> changes = new ArrayList<>();

    public AuditLog(String eventType, String sourceService, String entityType, String entityId,
                    UUID actorId, ActorRole actorRole, AuditAction action, AuditOutcome outcome,
                    String ipAddress, String correlationId, Map<String, Object> payload,
                    Instant occurredAt) {
        this.id = UUID.randomUUID();
        this.eventType = eventType;
        this.sourceService = sourceService;
        this.entityType = entityType;
        this.entityId = entityId;
        this.actorId = actorId;
        this.actorRole = actorRole;
        this.action = action;
        this.outcome = outcome;
        this.ipAddress = ipAddress;
        this.correlationId = correlationId;
        this.payload = payload;
        this.occurredAt = occurredAt;
    }

    public boolean isFailure() {
        return outcome == AuditOutcome.FAILURE;
    }

    public void addChange(String field, String oldValue, String newValue) {
        changes.add(new AuditChange(this, field, oldValue, newValue));
    }

    public List<AuditChange> getChanges() {
        return Collections.unmodifiableList(changes);
    }
}