package com.fintech.apigateway.security;

import io.jsonwebtoken.MalformedJwtException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** CVE-2026-142242 mitigation: a JWE (5 segments) or an oversized token never reaches the jjwt parser. */
class CompactJwsGuardTest {

    @Test
    void acceptsACompactJws() {
        assertThat(JwtAuthenticationFilter.isCompactJws("aGVhZGVy.cGF5bG9hZA.c2ln")).isTrue();
    }

    @Test
    void rejectsJweAndOversizedTokens() {
        assertThat(JwtAuthenticationFilter.isCompactJws("a.b.c.d.e")).isFalse();
        assertThat(JwtAuthenticationFilter.isCompactJws("a".repeat(5000) + ".b.c")).isFalse();
        assertThat(JwtAuthenticationFilter.isCompactJws(null)).isFalse();
        assertThatThrownBy(() -> JwtAuthenticationFilter.requireCompactJws("a.b.c.d.e"))
                .isInstanceOf(MalformedJwtException.class);
    }
}
