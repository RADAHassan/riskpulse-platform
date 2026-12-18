package com.fintech.risk.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

/**
 * Construit l'authentification à partir de X-User-Id / X-User-Role posés par le Gateway.
 * Pour /internal/** : rôle technique SERVICE. Le jeton de service a déjà été validé.
 */
@Component
public class GatewayHeadersFilter extends OncePerRequestFilter {

    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        String p = req.getRequestURI();
        return !(p.startsWith("/internal/") || p.startsWith("/api/v1/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String path = req.getRequestURI();
        if (path.startsWith("/internal/")) {
            set("service", "ROLE_SERVICE");
        } else {
            String userId = req.getHeader("X-User-Id");
            String role = req.getHeader("X-User-Role");
            if (isUuid(userId) && role != null && role.matches("CLIENT|ANALYST|ADMIN")) {
                set(userId, "ROLE_" + role);
            }
        }
        chain.doFilter(req, res);
    }

    private void set(String principal, String authority) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null,
                        List.of(new SimpleGrantedAuthority(authority))));
    }

    private boolean isUuid(String s) {
        try { UUID.fromString(s); return true; } catch (Exception e) { return false; }
    }
}