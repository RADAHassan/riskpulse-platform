package com.fintech.transactionservice.enums;

import java.util.EnumSet;
import java.util.Set;

public enum TransactionStatus {
    PENDING, APPROVED, BLOCKED, UNDER_REVIEW, FAILED;

    public Set<TransactionStatus> allowedTargets() {
        return switch (this) {
            case PENDING      -> EnumSet.of(APPROVED, BLOCKED, UNDER_REVIEW, FAILED);
            case UNDER_REVIEW -> EnumSet.of(APPROVED, BLOCKED, FAILED);
            case APPROVED, BLOCKED, FAILED -> EnumSet.noneOf(TransactionStatus.class);
        };
    }

    public boolean canTransitionTo(TransactionStatus target) {
        return allowedTargets().contains(target);
    }
}