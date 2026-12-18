package com.fintech.risk.security;

import tools.jackson.databind.ObjectMapper;
import com.fintech.risk.exception.ErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;

/**
 * Exige X-Service-Token sur /internal/** et /api/v1/**.
 * Comparaison en temps constant. Sans jeton valide : 401 au format d'erreur du contrat.
 */
@Component
public class ServiceTokenFilter extends OncePerRequestFilter {

    private final byte[] expected;
    private final ObjectMapper mapper;

    public ServiceTokenFilter(@Value("${security.internal-token}") String token, ObjectMapper mapper) {
        this.expected = token.getBytes(StandardCharsets.UTF_8);
        this.mapper = mapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        String p = req.getRequestURI();
        return !(p.startsWith("/internal/") || p.startsWith("/api/v1/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String given = req.getHeader("X-Service-Token");
        boolean ok = given != null
                && MessageDigest.isEqual(given.getBytes(StandardCharsets.UTF_8), expected);
        if (!ok) {
            res.setStatus(401);
            res.setContentType(MediaType.APPLICATION_JSON_VALUE);
            res.setCharacterEncoding("UTF-8");
            mapper.writeValue(res.getOutputStream(), new ErrorResponse(Instant.now(), 401, "Unauthorized",
                    "UNAUTHENTICATED", "Jeton de service absent ou invalide",
                    req.getRequestURI(), MDC.get("correlationId"), null));
            return;
        }
        chain.doFilter(req, res);
    }
}