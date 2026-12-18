package com.fintech.authentificationservice.dto;

import com.fintech.authentificationservice.domain.Role;

import java.time.Instant;
import java.util.UUID;

public record UserResponse(
        UUID id,
        String email,
        Role role,
        boolean enabled,
        Instant createdAt
) {
}