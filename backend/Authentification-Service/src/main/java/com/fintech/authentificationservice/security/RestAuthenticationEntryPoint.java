package com.fintech.authentificationservice.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    static final String ERROR_ATTRIBUTE = "auth.error.code";

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException ex) throws IOException {
        Object code = request.getAttribute(ERROR_ATTRIBUTE);
        String errorCode = code != null ? code.toString() : "UNAUTHENTICATED";
        String message = "TOKEN_EXPIRED".equals(errorCode) ? "Jeton expiré" : "Jeton absent ou invalide";
        SecurityErrorWriter.write(request, response, HttpStatus.UNAUTHORIZED, errorCode, message);
    }
}