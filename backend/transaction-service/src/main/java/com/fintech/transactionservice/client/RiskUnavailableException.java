package com.fintech.transactionservice.client;

public class RiskUnavailableException extends RuntimeException {
    public RiskUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}