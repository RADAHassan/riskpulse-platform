package com.fintech.risk.client;

/** Le service ML est en panne, lent, coupé par le circuit, ou a renvoyé une réponse invalide. */
public class MlUnavailableException extends RuntimeException {
    private final String reason; // timeout | error | circuit_open | invalid_response

    public MlUnavailableException(String reason, Throwable cause) {
        super("Service ML indisponible : " + reason, cause);
        this.reason = reason;
    }
    public String getReason() { return reason; }
}