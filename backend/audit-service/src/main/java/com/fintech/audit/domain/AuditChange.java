package com.fintech.audit.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Entity
@Table(name = "audit_change")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuditChange {

    @Id
    @Column(updatable = false, nullable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "audit_log_id", nullable = false, updatable = false)
    private AuditLog auditLog;

    @Column(name = "field_name", nullable = false, updatable = false, length = 100)
    private String fieldName;

    @Column(name = "old_value", updatable = false, columnDefinition = "text")
    private String oldValue;

    @Column(name = "new_value", updatable = false, columnDefinition = "text")
    private String newValue;

    AuditChange(AuditLog auditLog, String fieldName, String oldValue, String newValue) {
        this.id = UUID.randomUUID();
        this.auditLog = auditLog;
        this.fieldName = fieldName;
        this.oldValue = oldValue;
        this.newValue = newValue;
    }
}