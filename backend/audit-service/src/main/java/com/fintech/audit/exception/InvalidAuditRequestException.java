package com.fintech.audit.exception;

public class InvalidAuditRequestException extends RuntimeException {
    public InvalidAuditRequestException(String message) {
        super(message);
    }
}