package com.fintech.audit.service;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class PayloadSanitizer {

    private static final List<String> SENSITIVE_KEYS =
            List.of("password", "token", "secret", "authorization", "apikey");
    private static final String MASK = "***";

    public Map<String, Object> sanitize(Map<String, Object> payload) {
        if (payload == null) {
            return null;
        }
        Map<String, Object> clean = new LinkedHashMap<>();
        payload.forEach((key, value) -> clean.put(key, sanitizeEntry(key, value)));
        return clean;
    }

    @SuppressWarnings("unchecked")
    private Object sanitizeEntry(String key, Object value) {
        if (isSensitive(key)) {
            return MASK;
        }
        if (value instanceof Map<?, ?> nested) {
            return sanitize((Map<String, Object>) nested);
        }
        return value;
    }

    private boolean isSensitive(String key) {
        String lower = key.toLowerCase();
        return SENSITIVE_KEYS.stream().anyMatch(lower::contains);
    }
}