package com.fintech.authentificationservice.dto;

import com.fintech.authentificationservice.domain.Role;

public record PatchUserRequest(
        Role role,
        Boolean enabled
) {
}