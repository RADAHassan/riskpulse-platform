package com.fintech.audit.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fintech.audit.domain.ActorRole;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record AuditEventRequest(
        @NotBlank @Size(max = 100)
        @Pattern(regexp = "^[A-Z][A-Z0-9_]*$", message = "doit être en MAJUSCULES_AVEC_UNDERSCORES")
        String eventType,

        @NotBlank @Size(max = 50) String entityType,
        @NotBlank @Size(max = 64) String entityId,

        UUID actorId,
        @NotNull ActorRole actorRole,

        Map<String, Object> payload,

        @NotNull Instant occurredAt,
        @NotBlank @Size(max = 64) String correlationId,

        // Ajout facultatif au contrat (changement compatible, §7.4)
        @Size(max = 50) String sourceService,
        @Size(max = 45) String ipAddress
) {
    // actorId obligatoire sauf pour SYSTEM
    @JsonIgnore
    @AssertTrue(message = "actorId est obligatoire quand actorRole n'est pas SYSTEM")
    public boolean isActorConsistent() {
        return actorRole == null || actorRole == ActorRole.SYSTEM || actorId != null;
    }
}