package com.fintech.authentificationservice.service;

import com.fintech.authentificationservice.domain.Role;
import com.fintech.authentificationservice.domain.User;
import com.fintech.authentificationservice.dto.*;
import com.fintech.authentificationservice.exception.ApiException;
import com.fintech.authentificationservice.mapper.UserMapper;
import com.fintech.authentificationservice.repository.UserRepository;
import com.fintech.authentificationservice.security.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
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
class AuthServiceTest {

    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock JwtService jwtService;
    @Mock UserMapper userMapper;

    @InjectMocks AuthService authService;

    private static UserResponse response(User u) {
        return new UserResponse(u.getId(), u.getEmail(), u.getRole(), u.isEnabled(), Instant.now());
    }

    // ---------- register ----------

    @Test
    void register_creeUnClientAvecMotDePasseHache() {
        when(userRepository.existsByEmailIgnoreCase("a@test.com")).thenReturn(false);
        when(passwordEncoder.encode("Password123")).thenReturn("HASH");
        when(userRepository.save(any(User.class))).thenAnswer(i -> i.getArgument(0));
        when(userMapper.toResponse(any(User.class))).thenAnswer(i -> response(i.getArgument(0)));

        UserResponse result = authService.register(new RegisterRequest("a@test.com", "Password123"));

        assertThat(result.role()).isEqualTo(Role.CLIENT);
        verify(userRepository).save(argThat(u -> u.getPasswordHash().equals("HASH")));
    }

    @Test
    void register_emailDejaUtilise_leve409() {
        when(userRepository.existsByEmailIgnoreCase("a@test.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(new RegisterRequest("a@test.com", "Password123")))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getCode()).isEqualTo("EMAIL_ALREADY_USED");
                });
        verify(userRepository, never()).save(any());
    }

    // ---------- login ----------

    @Test
    void login_correct_renvoieLeJeton() {
        User user = new User("a@test.com", "HASH", Role.CLIENT);
        when(userRepository.findByEmailIgnoreCase("a@test.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Password123", "HASH")).thenReturn(true);
        when(jwtService.generateAccessToken(user)).thenReturn("JWT");
        when(jwtService.getExpirationSeconds()).thenReturn(1800L);
        when(userMapper.toResponse(user)).thenReturn(response(user));

        LoginResponse result = authService.login(new LoginRequest("a@test.com", "Password123"));

        assertThat(result.accessToken()).isEqualTo("JWT");
        assertThat(result.tokenType()).isEqualTo("Bearer");
        assertThat(result.expiresIn()).isEqualTo(1800L);
        assertThat(user.getLastLoginAt()).isNotNull();
    }

    @Test
    void login_emailInconnu_leve401InvalidCredentials() {
        when(userRepository.findByEmailIgnoreCase("x@test.com")).thenReturn(Optional.empty());

        assertInvalidCredentials(() -> authService.login(new LoginRequest("x@test.com", "Password123")));
        verifyNoInteractions(jwtService);
    }

    @Test
    void login_mauvaisMotDePasse_leve401InvalidCredentials() {
        User user = new User("a@test.com", "HASH", Role.CLIENT);
        when(userRepository.findByEmailIgnoreCase("a@test.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("faux", "HASH")).thenReturn(false);

        assertInvalidCredentials(() -> authService.login(new LoginRequest("a@test.com", "faux")));
        verifyNoInteractions(jwtService);
    }

    @Test
    void login_compteDesactive_leve401InvalidCredentials() {
        User user = new User("a@test.com", "HASH", Role.CLIENT);
        user.deactivate();
        when(userRepository.findByEmailIgnoreCase("a@test.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Password123", "HASH")).thenReturn(true);

        assertInvalidCredentials(() -> authService.login(new LoginRequest("a@test.com", "Password123")));
        verifyNoInteractions(jwtService);
    }

    // ---------- changePassword ----------

    @Test
    void changePassword_correct_metAJourLeHashEtLeveLeIndicateurTemporaire() {
        User user = new User("a@test.com", "OLD", Role.ANALYST);
        user.markPasswordAsTemporary();
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Old12345", "OLD")).thenReturn(true);
        when(passwordEncoder.encode("New12345")).thenReturn("NEW");

        authService.changePassword(user.getId(), new ChangePasswordRequest("Old12345", "New12345"));

        assertThat(user.getPasswordHash()).isEqualTo("NEW");
        assertThat(user.isMustChangePassword()).isFalse();
    }

    @Test
    void changePassword_mauvaisMotDePasseActuel_leve401() {
        User user = new User("a@test.com", "OLD", Role.CLIENT);
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("faux", "OLD")).thenReturn(false);

        assertInvalidCredentials(() ->
                authService.changePassword(user.getId(), new ChangePasswordRequest("faux", "New12345")));
        assertThat(user.getPasswordHash()).isEqualTo("OLD");
    }

    // ---------- me ----------

    @Test
    void me_utilisateurInexistant_leve404() {
        UUID id = UUID.randomUUID();
        when(userRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.me(id))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    private void assertInvalidCredentials(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(e.getCode()).isEqualTo("INVALID_CREDENTIALS");
                });
    }
}