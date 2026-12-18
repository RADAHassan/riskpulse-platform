package com.fintech.audit.config;

import com.fintech.audit.security.JwtAuthenticationFilter;
import com.fintech.audit.security.SecurityErrorWriter;
import com.fintech.audit.security.ServiceTokenFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            @Value("${app.security.jwt-secret}") String jwtSecret,
            @Value("${app.security.internal-token}") String internalToken) throws Exception {

        // Instanciés ici (sans @Component) pour ne pas être enregistrés deux fois
        ServiceTokenFilter serviceTokenFilter = new ServiceTokenFilter(internalToken);
        JwtAuthenticationFilter jwtFilter = new JwtAuthenticationFilter(jwtSecret);

        http
                .csrf(AbstractHttpConfigurer::disable)          // API sans état, sans cookie
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**", "/actuator/info",
                                "/actuator/prometheus").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**",
                                "/swagger-ui.html").permitAll()
                        .requestMatchers("/internal/**").hasRole("INTERNAL")
                        .requestMatchers("/api/v1/audit/**").hasRole("ADMIN")
                        .anyRequest().denyAll())
                .addFilterBefore(serviceTokenFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((request, response, ex) -> {
                            Object reason = request.getAttribute(JwtAuthenticationFilter.ERROR_ATTRIBUTE);
                            boolean expired = "TOKEN_EXPIRED".equals(reason);
                            SecurityErrorWriter.write(request, response, HttpStatus.UNAUTHORIZED,
                                    expired ? "TOKEN_EXPIRED" : "UNAUTHENTICATED",
                                    expired ? "Jeton expiré" : "Authentification requise");
                        })
                        .accessDeniedHandler((request, response, ex) ->
                                SecurityErrorWriter.write(request, response, HttpStatus.FORBIDDEN,
                                        "FORBIDDEN", "Rôle insuffisant")));

        return http.build();
    }

    // Empêche Spring Boot de créer un utilisateur par défaut avec mot de passe généré
    @Bean
    AuthenticationManager authenticationManager() {
        return authentication -> {
            throw new AuthenticationServiceException("Authentification par formulaire non supportée");
        };
    }
}