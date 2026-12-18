package com.fintech.authentificationservice.controller;

import com.fintech.authentificationservice.domain.Role;
import com.fintech.authentificationservice.dto.*;
import com.fintech.authentificationservice.security.AuthenticatedUser;
import com.fintech.authentificationservice.service.UserAdminService;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.UUID;

/** Réservé à ADMIN : la règle est dans SecurityConfig (/api/v1/auth/users/**). */
@RestController
@RequestMapping("/api/v1/auth/users")
public class UserAdminController {

    private final UserAdminService userAdminService;

    public UserAdminController(UserAdminService userAdminService) {
        this.userAdminService = userAdminService;
    }

    /** A-05 */
    @PostMapping
    public ResponseEntity<UserResponse> create(@Valid @RequestBody CreateUserRequest request) {
        UserResponse created = userAdminService.create(request);
        return ResponseEntity.created(URI.create("/api/v1/auth/users/" + created.id())).body(created);
    }

    /** A-06 : filtres role, enabled, email ; pagination page, size, sort. */
    @GetMapping
    public PageResponse<UserResponse> list(@RequestParam(required = false) Role role,
                                           @RequestParam(required = false) Boolean enabled,
                                           @RequestParam(required = false) String email,
                                           @ParameterObject @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        return userAdminService.list(role, enabled, email, pageable);
    }

    /** A-07 */
    @GetMapping("/{id}")
    public UserResponse get(@PathVariable UUID id) {
        return userAdminService.get(id);
    }

    /** A-08 */
    @PatchMapping("/{id}")
    public UserResponse patch(@AuthenticationPrincipal AuthenticatedUser admin,
                              @PathVariable UUID id,
                              @RequestBody PatchUserRequest request) {
        return userAdminService.patch(admin.id(), id, request);
    }
}