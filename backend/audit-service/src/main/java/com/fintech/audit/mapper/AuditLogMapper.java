package com.fintech.audit.mapper;

import com.fintech.audit.domain.AuditLog;
import com.fintech.audit.dto.AuditEventResponse;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface AuditLogMapper {
    AuditEventResponse toResponse(AuditLog log);
}