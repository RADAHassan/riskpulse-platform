package com.fintech.audit.service;

import com.fintech.audit.domain.AuditAction;
import com.fintech.audit.domain.AuditOutcome;
import org.springframework.stereotype.Component;

@Component
public class AuditActionResolver {

    public AuditAction resolveAction(String eventType) {
        if (eventType.startsWith("LOGIN_")) {
            return AuditAction.LOGIN;
        }
        if (eventType.equals("RISK_DECISION") || eventType.equals("REVIEW_VERDICT")) {
            return AuditAction.RISK_DECISION;
        }
        if (eventType.endsWith("_STATUS_CHANGED")
                || eventType.equals("TRANSACTION_APPROVED")
                || eventType.equals("TRANSACTION_BLOCKED")) {
            return AuditAction.STATUS_CHANGE;
        }
        // USER_REGISTERED, TRANSACTION_CREATED, ACCOUNT_OPENED, REVIEW_CREATED...
        return AuditAction.CREATE;
    }

    public AuditOutcome resolveOutcome(String eventType) {
        return eventType.endsWith("_FAILED") ? AuditOutcome.FAILURE : AuditOutcome.SUCCESS;
    }
}