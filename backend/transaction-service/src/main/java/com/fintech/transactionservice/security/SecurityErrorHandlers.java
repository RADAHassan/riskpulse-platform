package com.fintech.transactionservice.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

@Component
public class SecurityErrorHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

    @Override
    public void commence(HttpServletRequest req, HttpServletResponse res,
                         AuthenticationException ex) throws IOException {
        Object attr = req.getAttribute(JwtAuthenticationFilter.ERROR_ATTR);
        String code = attr != null ? attr.toString() : "UNAUTHENTICATED";
        String msg = "TOKEN_EXPIRED".equals(code) ? "Jeton expiré" : "Authentification requise";
        write(req, res, 401, "Unauthorized", code, msg);
    }

    @Override
    public void handle(HttpServletRequest req, HttpServletResponse res,
                       AccessDeniedException ex) throws IOException {
        write(req, res, 403, "Forbidden", "FORBIDDEN", "Rôle insuffisant");
    }

    private void write(HttpServletRequest req, HttpServletResponse res,
                       int status, String error, String code, String message) throws IOException {
        String cid = req.getHeader("X-Correlation-Id");
        if (cid == null || cid.isBlank()) {
            cid = UUID.randomUUID().toString();
        }
        String json = """
                {"timestamp":"%s","status":%d,"error":"%s","code":"%s","message":"%s","path":"%s","correlationId":"%s"}"""
                .formatted(Instant.now(), status, error, code, message,
                        escape(req.getRequestURI()), escape(cid));
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding(StandardCharsets.UTF_8.name());
        res.getWriter().write(json);
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}