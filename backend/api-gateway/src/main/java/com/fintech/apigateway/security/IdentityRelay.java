package com.fintech.apigateway.security;

import io.jsonwebtoken.Claims;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.function.ServerRequest;

import java.util.function.Function;

/**
 * Relais d'identité vers les services (contrat §5.1 et §7.3).
 *
 * <p>Après validation du jeton, le Gateway pose X-User-Id, X-User-Role et X-User-Email (lus dans les
 * claims) et X-Service-Token. Les valeurs envoyées par le client pour ces en-têtes sont toujours
 * supprimées : un client ne peut pas se faire passer pour un autre utilisateur ou pour un service.
 */
public final class IdentityRelay {

    public static final String USER_ID = "X-User-Id";
    public static final String USER_ROLE = "X-User-Role";
    public static final String USER_EMAIL = "X-User-Email";
    public static final String SERVICE_TOKEN = "X-Service-Token";

    private IdentityRelay() { }

    public static Function<ServerRequest, ServerRequest> relay(String serviceToken) {
        return request -> {
            Object attr = request.servletRequest().getAttribute(JwtAuthenticationFilter.CLAIMS_ATTRIBUTE);
            return ServerRequest.from(request).headers(h -> apply(h, attr instanceof Claims c ? c : null, serviceToken))
                    .build();
        };
    }

    static void apply(HttpHeaders h, Claims claims, String serviceToken) {
        h.remove(USER_ID);
        h.remove(USER_ROLE);
        h.remove(USER_EMAIL);
        h.remove(SERVICE_TOKEN);
        if (serviceToken != null && !serviceToken.isBlank()) {
            h.set(SERVICE_TOKEN, serviceToken);
        }
        if (claims != null) {
            h.set(USER_ID, claims.getSubject());
            h.set(USER_ROLE, claims.get("role", String.class));
            String email = claims.get("email", String.class);
            if (email != null) {
                h.set(USER_EMAIL, email);
            }
        }
    }
}
