package com.fintech.authentificationservice.security;

import com.fintech.authentificationservice.domain.Role;

import java.util.UUID;

public record AuthenticatedUser(UUID id, String email, Role role) {
}