package com.fintech.apigateway.security;

import com.fintech.apigateway.config.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

public final class ErrorResponseWriter {

    private ErrorResponseWriter() {
    }

    public static void write(HttpServletRequest request, HttpServletResponse response,
                             HttpStatus status, String code, String message) throws IOException {
        String json = """
                {"timestamp":"%s","status":%d,"error":"%s","code":"%s","message":"%s","path":"%s","correlationId":"%s"}"""
                .formatted(Instant.now(), status.value(), status.getReasonPhrase(), code,
                        escape(message), escape(request.getRequestURI()),
                        escape(MDC.get(CorrelationIdFilter.MDC_KEY)));
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(json);
    }

    private static String escape(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}