package com.fintech.apigateway.config;

import com.fintech.apigateway.security.ErrorResponseWriter;
import com.fintech.apigateway.security.JwtAuthenticationFilter;
import com.fintech.apigateway.security.RateLimitFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            @Value("${app.security.jwt-secret}") String jwtSecret,
            @Value("${app.rate-limit.login-per-minute}") int loginLimit,
            @Value("${app.rate-limit.default-per-minute}") int defaultLimit) throws Exception {

        JwtAuthenticationFilter jwtFilter = new JwtAuthenticationFilter(jwtSecret);
        RateLimitFilter rateLimitFilter = new RateLimitFilter(loginLimit, defaultLimit);

        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // Technique et documentation
                        .requestMatchers("/actuator/health/**", "/actuator/info", "/actuator/prometheus").permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**", "/docs/**").permitAll()

                        // auth-service
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login",
                                "/api/v1/auth/refresh").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/me").authenticated()
                        .requestMatchers(HttpMethod.PUT, "/api/v1/auth/me/password").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/logout").authenticated()
                        .requestMatchers("/api/v1/auth/users/**").hasRole("ADMIN")

                        // customer-service (les chemins /me/** avant /{userId})
                        .requestMatchers("/api/v1/customers/me/**").hasRole("CLIENT")
                        .requestMatchers(HttpMethod.POST, "/api/v1/customers").hasRole("CLIENT")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/customers/*/status").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/customers", "/api/v1/customers/*")
                        .hasAnyRole("ADMIN", "ANALYST")
                        .requestMatchers(HttpMethod.GET, "/api/v1/accounts/*").hasAnyRole("CLIENT", "ANALYST")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/accounts/*/status")
                        .hasAnyRole("ANALYST", "ADMIN")

                        // transaction-service
                        .requestMatchers(HttpMethod.POST, "/api/v1/transactions/**").hasRole("CLIENT")
                        .requestMatchers(HttpMethod.GET, "/api/v1/transactions", "/api/v1/transactions/*")
                        .hasAnyRole("CLIENT", "ANALYST")

                        // risk-service et audit-service
                        .requestMatchers("/api/v1/risk/**").hasRole("ANALYST")
                        .requestMatchers("/api/v1/audit/**").hasRole("ADMIN")
                        // lecture du modèle ML (rapport, projections) : personnel seulement, jamais /predict
                        .requestMatchers(HttpMethod.GET, "/api/v1/ml/model/**", "/api/v1/ml/projections")
                        .hasAnyRole("ANALYST", "ADMIN")

                        // Tout le reste (dont /internal/**) est fermé
                        .anyRequest().denyAll())
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(rateLimitFilter, JwtAuthenticationFilter.class)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((request, response, ex) -> {
                            boolean expired = "TOKEN_EXPIRED"
                                    .equals(request.getAttribute(JwtAuthenticationFilter.ERROR_ATTRIBUTE));
                            ErrorResponseWriter.write(request, response, HttpStatus.UNAUTHORIZED,
                                    expired ? "TOKEN_EXPIRED" : "UNAUTHENTICATED",
                                    expired ? "Jeton expiré" : "Authentification requise");
                        })
                        .accessDeniedHandler((request, response, ex) ->
                                ErrorResponseWriter.write(request, response, HttpStatus.FORBIDDEN,
                                        "FORBIDDEN", "Rôle insuffisant")));

        return http.build();
    }

    // CORS : seule l'origine du frontend est autorisée (contrat §5.5)
    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins}") List<String> origins) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(origins);
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept",
                "Idempotency-Key", "X-Correlation-Id"));
        cors.setExposedHeaders(List.of("Location", "Retry-After", "X-Correlation-Id",
                "Idempotent-Replay"));
        cors.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cors);
        return source;
    }

    // Empêche la création d'un utilisateur par défaut avec mot de passe généré
    @Bean
    AuthenticationManager authenticationManager() {
        return authentication -> {
            throw new AuthenticationServiceException("Authentification par formulaire non supportée");
        };
    }
}