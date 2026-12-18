package com.fintech.audit.exception;

import com.fintech.audit.config.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Instant;
import java.util.List;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex,
                                              HttpServletRequest req) {
        // Toutes les erreurs ensemble, pas une seule à la fois (contrat §6.4)
        List<ApiError.FieldDetail> details = ex.getBindingResult().getFieldErrors().stream()
                .map(f -> new ApiError.FieldDetail(f.getField(), f.getDefaultMessage()))
                .toList();
        List<ApiError.FieldDetail> global = ex.getBindingResult().getGlobalErrors().stream()
                .map(g -> new ApiError.FieldDetail(g.getObjectName(), g.getDefaultMessage()))
                .toList();
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Requête invalide", req,
                java.util.stream.Stream.concat(details.stream(), global.stream()).toList());
    }

    @ExceptionHandler({InvalidAuditRequestException.class,
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiError> handleBadRequest(Exception ex, HttpServletRequest req) {
        String message = ex instanceof InvalidAuditRequestException
                ? ex.getMessage() : "Corps ou paramètre de requête mal formé";
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message, req, null);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ApiError> handleNotFound(HttpServletRequest req) {
        return build(HttpStatus.NOT_FOUND, "NOT_FOUND", "Ressource introuvable", req, null);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiError> handleMethod(HttpServletRequest req) {
        return build(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED",
                "Méthode HTTP non supportée", req, null);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> handleUnexpected(Exception ex, HttpServletRequest req) {
        // Trace complète dans les journaux, jamais dans la réponse (contrat §6.4)
        log.error("Erreur inattendue sur {}", req.getRequestURI(), ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "Erreur interne inattendue", req, null);
    }

    private ResponseEntity<ApiError> build(HttpStatus status, String code, String message,
                                           HttpServletRequest req,
                                           List<ApiError.FieldDetail> details) {
        ApiError body = new ApiError(Instant.now(), status.value(), status.getReasonPhrase(),
                code, message, req.getRequestURI(),
                MDC.get(CorrelationIdFilter.MDC_KEY), details);
        return ResponseEntity.status(status).body(body);
    }
}