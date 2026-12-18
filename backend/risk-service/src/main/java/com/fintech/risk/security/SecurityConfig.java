package com.fintech.risk.security;

import tools.jackson.databind.ObjectMapper;
import com.fintech.risk.exception.ErrorResponse;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.time.Instant;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, ServiceTokenFilter serviceToken,
                                    GatewayHeadersFilter gatewayHeaders, ObjectMapper mapper) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health/**", "/actuator/prometheus", "/actuator/info").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers("/internal/**").hasRole("SERVICE")
                        .requestMatchers("/api/v1/risk/**").hasRole("ANALYST")
                        .anyRequest().denyAll())
                .addFilterBefore(serviceToken, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(gatewayHeaders, ServiceTokenFilter.class)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) ->
                                write(res, mapper, req.getRequestURI(), 401, "Unauthorized", "UNAUTHENTICATED",
                                        "Authentification requise"))
                        .accessDeniedHandler((req, res, ex) ->
                                write(res, mapper, req.getRequestURI(), 403, "Forbidden", "FORBIDDEN",
                                        "Rôle insuffisant")));
        return http.build();
    }

    private void write(jakarta.servlet.http.HttpServletResponse res, ObjectMapper mapper, String path,
                       int status, String error, String code, String message) throws java.io.IOException {
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding("UTF-8");
        mapper.writeValue(res.getOutputStream(), new ErrorResponse(Instant.now(), status, error, code,
                message, path, MDC.get("correlationId"), null));
    }

    @Bean
    org.springframework.boot.web.servlet.FilterRegistrationBean<ServiceTokenFilter> disableServiceTokenAuto(ServiceTokenFilter f) {
        var r = new org.springframework.boot.web.servlet.FilterRegistrationBean<>(f);
        r.setEnabled(false);
        return r;
    }

    @Bean
    org.springframework.boot.web.servlet.FilterRegistrationBean<GatewayHeadersFilter> disableGatewayAuto(GatewayHeadersFilter f) {
        var r = new org.springframework.boot.web.servlet.FilterRegistrationBean<>(f);
        r.setEnabled(false);
        return r;
    }
}