package com.fintech.audit.service;

import com.fintech.audit.domain.AuditLog;
import com.fintech.audit.dto.AuditAcceptedResponse;
import com.fintech.audit.dto.AuditEventRequest;
import com.fintech.audit.dto.AuditEventResponse;
import com.fintech.audit.dto.PageResponse;
import com.fintech.audit.exception.InvalidAuditRequestException;
import com.fintech.audit.mapper.AuditLogMapper;
import com.fintech.audit.repository.AuditLogRepository;
import com.fintech.audit.repository.AuditLogSpecifications;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> SORTABLE_FIELDS =
            Set.of("occurredAt", "recordedAt", "eventType", "entityType");

    private final AuditLogRepository repository;
    private final AuditLogMapper mapper;
    private final AuditActionResolver actionResolver;
    private final PayloadSanitizer payloadSanitizer;

    /** I-06 : enregistre un événement (ajout seul). */
    @Transactional
    public AuditAcceptedResponse record(AuditEventRequest request) {
        AuditLog log = new AuditLog(
                request.eventType(),
                request.sourceService() != null ? request.sourceService() : "unknown",
                request.entityType(),
                request.entityId(),
                request.actorId(),
                request.actorRole(),
                actionResolver.resolveAction(request.eventType()),
                actionResolver.resolveOutcome(request.eventType()),
                request.ipAddress(),
                request.correlationId(),
                payloadSanitizer.sanitize(request.payload()),
                request.occurredAt());

        repository.save(log);
        AuditService.log.debug("Audit enregistré : type={} correlationId={}",
                request.eventType(), request.correlationId());
        return new AuditAcceptedResponse(log.getId());
    }

    /** AU-01 : consultation filtrée et paginée. */
    @Transactional(readOnly = true)
    public PageResponse<AuditEventResponse> search(String eventType, String entityType,
                                                   String entityId, UUID actorId,
                                                   Instant from, Instant to,
                                                   int page, int size, String sort) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new InvalidAuditRequestException("'from' doit être antérieur ou égal à 'to'");
        }
        Pageable pageable = buildPageable(page, size, sort);
        Specification<AuditLog> spec = AuditLogSpecifications.withFilters(
                eventType, entityType, entityId, actorId, from, to);

        return PageResponse.from(repository.findAll(spec, pageable).map(mapper::toResponse));
    }

    private Pageable buildPageable(int page, int size, String sort) {
        if (page < 0) {
            throw new InvalidAuditRequestException("page doit être >= 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidAuditRequestException("size doit être entre 1 et " + MAX_PAGE_SIZE);
        }
        String[] parts = (sort == null || sort.isBlank() ? "occurredAt,desc" : sort).split(",");
        String field = parts[0].trim();
        if (!SORTABLE_FIELDS.contains(field)) {
            throw new InvalidAuditRequestException("Tri non supporté : " + field);
        }
        Sort.Direction direction = parts.length > 1 && parts[1].trim().equalsIgnoreCase("asc")
                ? Sort.Direction.ASC : Sort.Direction.DESC;

        // "id" en second critère : pagination stable si deux événements ont le même instant
        return PageRequest.of(page, size, Sort.by(direction, field).and(Sort.by(direction, "id")));
    }
}