package com.fintech.risk.exception;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

/** Format unique d'erreur (contrat 6.1). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(Instant timestamp, int status, String error, String code,
                            String message, String path, String correlationId,
                            List<FieldError> details) {
    public record FieldError(String field, String message) { }
}