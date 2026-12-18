package com.fintech.notification_service.config;

import com.fintech.notification_service.exception.InvalidServiceTokenException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class ServiceTokenInterceptor implements HandlerInterceptor {

    private final byte[] expected;

    public ServiceTokenInterceptor(@Value("${internal.service-token}") String token) {
        this.expected = token.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                             Object handler) {
        String provided = request.getHeader("X-Service-Token");
        // comparaison à temps constant
        if (provided == null || !MessageDigest.isEqual(
                expected, provided.getBytes(StandardCharsets.UTF_8))) {
            throw new InvalidServiceTokenException();
        }
        return true;
    }
}