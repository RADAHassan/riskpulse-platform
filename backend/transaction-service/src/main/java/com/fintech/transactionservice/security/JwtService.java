package com.fintech.transactionservice.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Service
public class JwtService {

    private final SecretKey key;

    public JwtService(@Value("${app.jwt.secret}") String secret) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    /** Lance ExpiredJwtException si expiré, JwtException si invalide. */
    public AuthenticatedUser parse(String token) {
        Claims claims = Jwts.parser().verifyWith(key).build()
                .parseSignedClaims(requireCompactJws(token)).getPayload();
        return new AuthenticatedUser(
                UUID.fromString(claims.getSubject()),
                claims.get("email", String.class),
                claims.get("role", String.class));
    }

    public static boolean isExpired(JwtException e) {
        return e instanceof ExpiredJwtException;
    }

    /** CVE-2026-142242 (jjwt, no fix yet): only compact JWS (3 segments, bounded size) ever reach the parser, never a JWE. */
    static boolean isCompactJws(String token) {
        if (token == null || token.length() > 4096) return false;
        int dots = 0;
        for (int i = 0; i < token.length(); i++) if (token.charAt(i) == '.') dots++;
        return dots == 2;
    }

    static String requireCompactJws(String token) {
        if (!isCompactJws(token)) throw new io.jsonwebtoken.MalformedJwtException("Only compact JWS tokens are accepted");
        return token;
    }
}