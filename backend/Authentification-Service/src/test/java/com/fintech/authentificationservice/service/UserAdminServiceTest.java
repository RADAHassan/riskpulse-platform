package com.fintech.authentificationservice.service;

import com.fintech.authentificationservice.domain.Role;
import com.fintech.authentificationservice.domain.User;
import com.fintech.authentificationservice.dto.*;
import com.fintech.authentificationservice.exception.ApiException;
import com.fintech.authentificationservice.mapper.UserMapper;
import com.fintech.authentificationservice.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserAdminServiceTest {

    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock UserMapper userMapper;

    @InjectMocks UserAdminService service;

    private void assertError(Runnable action, HttpStatus status, String code) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(status);
                    assertThat(e.getCode()).isEqualTo(code);
                });
    }

    // ---------- create (A-05) ----------

    @Test
    void create_analyste_marqueLeMotDePasseTemporaire() {
        when(userRepository.existsByEmailIgnoreCase("an@test.com")).thenReturn(false);
        when(passwordEncoder.encode("Temp12345")).thenReturn("HASH");
        when(userRepository.save(any(User.class))).thenAnswer(i -> i.getArgument(0));
        when(userMapper.toResponse(any(User.class))).thenAnswer(i -> {
            User u = i.getArgument(0);
            return new UserResponse(u.getId(), u.getEmail(), u.getRole(), u.isEnabled(), Instant.now());
        });

        UserResponse result = service.create(new CreateUserRequest("an@test.com", Role.ANALYST, "Temp12345"));

        assertThat(result.role()).isEqualTo(Role.ANALYST);
        verify(userRepository).save(argThat(User::isMustChangePassword));
    }

    @Test
    void create_roleClient_leve422() {
        assertError(() -> service.create(new CreateUserRequest("x@test.com", Role.CLIENT, "Temp12345")),
                HttpStatus.UNPROCESSABLE_ENTITY, "ROLE_CHANGE_FORBIDDEN");
        verify(userRepository, never()).save(any());
    }

    @Test
    void create_emailDejaUtilise_leve409() {
        when(userRepository.existsByEmailIgnoreCase("an@test.com")).thenReturn(true);

        assertError(() -> service.create(new CreateUserRequest("an@test.com", Role.ANALYST, "Temp12345")),
                HttpStatus.CONFLICT, "EMAIL_ALREADY_USED");
    }

    // ---------- patch (A-08) ----------

    @Test
    void patch_corpsVide_leve400() {
        assertError(() -> service.patch(UUID.randomUUID(), UUID.randomUUID(), new PatchUserRequest(null, null)),
                HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
    }

    @Test
    void patch_autoModification_leve409() {
        UUID adminId = UUID.randomUUID();

        assertError(() -> service.patch(adminId, adminId, new PatchUserRequest(null, false)),
                HttpStatus.CONFLICT, "SELF_MODIFICATION_FORBIDDEN");
    }

    @Test
    void patch_clientVersAnalyste_leve422() {
        User client = new User("c@test.com", "HASH", Role.CLIENT);
        when(userRepository.findById(client.getId())).thenReturn(Optional.of(client));

        assertError(() -> service.patch(UUID.randomUUID(), client.getId(), new PatchUserRequest(Role.ANALYST, null)),
                HttpStatus.UNPROCESSABLE_ENTITY, "ROLE_CHANGE_FORBIDDEN");
        assertThat(client.getRole()).isEqualTo(Role.CLIENT);
    }

    @Test
    void patch_analysteVersAdmin_autorise() {
        User analyst = new User("an@test.com", "HASH", Role.ANALYST);
        when(userRepository.findById(analyst.getId())).thenReturn(Optional.of(analyst));

        service.patch(UUID.randomUUID(), analyst.getId(), new PatchUserRequest(Role.ADMIN, null));

        assertThat(analyst.getRole()).isEqualTo(Role.ADMIN);
    }

    @Test
    void patch_desactivation_metEnabledAFaux() {
        User client = new User("c@test.com", "HASH", Role.CLIENT);
        when(userRepository.findById(client.getId())).thenReturn(Optional.of(client));

        service.patch(UUID.randomUUID(), client.getId(), new PatchUserRequest(null, false));

        assertThat(client.isEnabled()).isFalse();
    }

    @Test
    void patch_utilisateurInexistant_leve404() {
        UUID id = UUID.randomUUID();
        when(userRepository.findById(id)).thenReturn(Optional.empty());

        assertError(() -> service.patch(UUID.randomUUID(), id, new PatchUserRequest(null, true)),
                HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    // ---------- list (A-06) ----------

    @Test
    void list_champDeTriInterdit_leve400() {
        var pageable = PageRequest.of(0, 20, Sort.by("passwordHash"));

        assertError(() -> service.list(null, null, null, pageable),
                HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        verifyNoInteractions(userRepository);
    }

    @Test
    void list_sansFiltreEmail_utiliseLeMotifJoker() {
        var pageable = PageRequest.of(0, 20, Sort.by("createdAt"));
        when(userRepository.search(null, null, "%", pageable))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(java.util.List.of(), pageable, 0));

        PageResponse<UserResponse> result = service.list(null, null, "  ", pageable);

        assertThat(result.totalElements()).isZero();
        verify(userRepository).search(null, null, "%", pageable);
    }
}