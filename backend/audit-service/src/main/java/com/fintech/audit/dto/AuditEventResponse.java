package com.fintech.audit.dto;

import com.fintech.audit.domain.ActorRole;
import com.fintech.audit.domain.AuditAction;
import com.fintech.audit.domain.AuditOutcome;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record AuditEventResponse(
        UUID id,
        String eventType,
        String sourceService,
        String entityType,
        String entityId,
        UUID actorId,
        ActorRole actorRole,
        AuditAction action,
        AuditOutcome outcome,
        String correlationId,
        Map<String, Object> payload,
        Instant occurredAt,
        Instant recordedAt
) {
}