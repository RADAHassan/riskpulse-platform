package com.fintech.apigateway.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;

public class RateLimitFilter extends OncePerRequestFilter {

    private static final long WINDOW_MS = 60_000;
    private static final int PURGE_THRESHOLD = 10_000;

    private record Window(long start, int count) {
    }

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final int loginLimit;
    private final int defaultLimit;

    public RateLimitFilter(int loginLimit, int defaultLimit) {
        this.loginLimit = loginLimit;
        this.defaultLimit = defaultLimit;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/")
                || HttpMethod.OPTIONS.matches(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        // Anonymous entry points are limited per client IP: login (brute force) and registration
        // (mass account creation). Separate buckets, so new accounts never block existing users' logins.
        String anonymousBucket = anonymousBucket(request);

        String key;
        int limit;
        if (anonymousBucket != null) {
            key = anonymousBucket + ":" + request.getRemoteAddr();
            limit = loginLimit;
        } else {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            key = auth != null ? "user:" + auth.getName() : "ip:" + request.getRemoteAddr();
            limit = defaultLimit;
        }

        long now = System.currentTimeMillis();
        Window w = windows.compute(key, (k, old) ->
                old == null || now - old.start() >= WINDOW_MS
                        ? new Window(now, 1)
                        : new Window(old.start(), old.count() + 1));

        if (windows.size() > PURGE_THRESHOLD) {
            windows.entrySet().removeIf(e -> now - e.getValue().start() >= WINDOW_MS);
        }

        if (w.count() > limit) {
            long retryAfter = Math.max(1, (w.start() + WINDOW_MS - now + 999) / 1000);
            response.setHeader("Retry-After", String.valueOf(retryAfter));
            ErrorResponseWriter.write(request, response, HttpStatus.TOO_MANY_REQUESTS,
                    "RATE_LIMITED", "Trop de requêtes, réessayez plus tard");
            return;
        }
        chain.doFilter(request, response);
    }

    /** "login" or "register" for the anonymous POST endpoints of auth-service, null otherwise. */
    static String anonymousBucket(HttpServletRequest request) {
        if (!HttpMethod.POST.matches(request.getMethod())) {
            return null;
        }
        return switch (request.getRequestURI()) {
            case "/api/v1/auth/login" -> "login";
            case "/api/v1/auth/register" -> "register";
            default -> null;
        };
    }
}