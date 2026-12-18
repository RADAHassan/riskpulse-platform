package com.fintech.audit.controller;

import com.fintech.audit.dto.AuditAcceptedResponse;
import com.fintech.audit.dto.AuditEventRequest;
import com.fintech.audit.service.AuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/audit/events")
@RequiredArgsConstructor
@Tag(name = "Audit (interne)")
public class InternalAuditController {

    private final AuditService auditService;

    @Operation(summary = "I-06 : enregistrer un événement d'audit (appel interne, X-Service-Token)")
    @PostMapping
    public ResponseEntity<AuditAcceptedResponse> record(@Valid @RequestBody AuditEventRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(auditService.record(request));
    }
}