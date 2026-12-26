package com.fintech.authentificationservice.security;

import com.fintech.authentificationservice.domain.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

@Service
public class JwtService {

    private final SecretKey key;
    private final long expirationSeconds;

    public JwtService(@Value("${app.jwt.secret}") String secret,
                      @Value("${app.jwt.expiration-seconds}") long expirationSeconds) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("JWT_SECRET doit contenir au moins 32 caractères");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.expirationSeconds = expirationSeconds;
    }

    /** Claims du contrat : sub, role, email, iat, exp. Signature HS256. */
    public String generateAccessToken(User user) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(user.getId().toString())
                .claim("role", user.getRole().name())
                .claim("email", user.getEmail())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(expirationSeconds)))
                .signWith(key)
                .compact();
    }

    /** Vérifie la signature et l'expiration. Lève ExpiredJwtException ou JwtException. */
    public Claims parse(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(requireCompactJws(token))
                .getPayload();
    }

    public long getExpirationSeconds() {
        return expirationSeconds;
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