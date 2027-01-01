package com.fintech.apigateway.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import static org.assertj.core.api.Assertions.assertThat;

class IdentityRelayTest {

    private static Claims claims() {
        return Jwts.claims().subject("6f1c0e5e-1d2b-4b7a-9c1e-0a1b2c3d4e5f")
                .add("role", "ANALYST").add("email", "analyst@fintech.local").build();
    }

    @Test
    void relaysIdentityFromTheValidatedToken() {
        HttpHeaders h = new HttpHeaders();
        IdentityRelay.apply(h, claims(), "svc-token");
        assertThat(h.getFirst("X-User-Id")).isEqualTo("6f1c0e5e-1d2b-4b7a-9c1e-0a1b2c3d4e5f");
        assertThat(h.getFirst("X-User-Role")).isEqualTo("ANALYST");
        assertThat(h.getFirst("X-User-Email")).isEqualTo("analyst@fintech.local");
        assertThat(h.getFirst("X-Service-Token")).isEqualTo("svc-token");
    }

    @Test
    void clientSuppliedIdentityHeadersAreAlwaysReplaced() {
        HttpHeaders h = new HttpHeaders();
        h.set("X-User-Id", "attacker");
        h.set("X-User-Role", "ADMIN");
        h.set("X-Service-Token", "forged");
        IdentityRelay.apply(h, claims(), "svc-token");
        assertThat(h.get("X-User-Role")).containsExactly("ANALYST");
        assertThat(h.get("X-Service-Token")).containsExactly("svc-token");
        assertThat(h.get("X-User-Id")).containsExactly("6f1c0e5e-1d2b-4b7a-9c1e-0a1b2c3d4e5f");
    }

    @Test
    void anonymousRequestsCarryNoIdentity() {
        HttpHeaders h = new HttpHeaders();
        h.set("X-User-Id", "attacker");
        h.set("X-User-Role", "ADMIN");
        IdentityRelay.apply(h, null, "svc-token");
        assertThat(h.containsHeader("X-User-Id")).isFalse();
        assertThat(h.containsHeader("X-User-Role")).isFalse();
        assertThat(h.getFirst("X-Service-Token")).isEqualTo("svc-token");
    }
}
