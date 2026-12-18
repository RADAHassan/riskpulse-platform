package com.fintech.audit.repository;

import com.fintech.audit.domain.AuditLog;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.UUID;

public final class AuditLogSpecifications {

    private AuditLogSpecifications() {
    }

    public static Specification<AuditLog> eventTypeEquals(String eventType) {
        return (root, query, cb) ->
                eventType == null || eventType.isBlank()
                        ? null
                        : cb.equal(root.get("eventType"), eventType);
    }

    public static Specification<AuditLog> entityTypeEquals(String entityType) {
        return (root, query, cb) ->
                entityType == null || entityType.isBlank()
                        ? null
                        : cb.equal(root.get("entityType"), entityType);
    }

    public static Specification<AuditLog> entityIdEquals(String entityId) {
        return (root, query, cb) ->
                entityId == null || entityId.isBlank()
                        ? null
                        : cb.equal(root.get("entityId"), entityId);
    }

    public static Specification<AuditLog> actorIdEquals(UUID actorId) {
        return (root, query, cb) ->
                actorId == null ? null : cb.equal(root.get("actorId"), actorId);
    }

    // Bornes incluses (contrat §7.2)
    public static Specification<AuditLog> occurredFrom(Instant from) {
        return (root, query, cb) ->
                from == null ? null : cb.greaterThanOrEqualTo(root.get("occurredAt"), from);
    }

    public static Specification<AuditLog> occurredTo(Instant to) {
        return (root, query, cb) ->
                to == null ? null : cb.lessThanOrEqualTo(root.get("occurredAt"), to);
    }

    public static Specification<AuditLog> withFilters(String eventType, String entityType,
                                                      String entityId, UUID actorId,
                                                      Instant from, Instant to) {
        return Specification.allOf(
                eventTypeEquals(eventType),
                entityTypeEquals(entityType),
                entityIdEquals(entityId),
                actorIdEquals(actorId),
                occurredFrom(from),
                occurredTo(to));
    }
}