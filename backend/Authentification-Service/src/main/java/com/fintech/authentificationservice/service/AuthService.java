package com.fintech.authentificationservice.service;

import com.fintech.authentificationservice.domain.Role;
import com.fintech.authentificationservice.domain.User;
import com.fintech.authentificationservice.dto.*;
import com.fintech.authentificationservice.exception.ApiException;
import com.fintech.authentificationservice.mapper.UserMapper;
import com.fintech.authentificationservice.repository.UserRepository;
import com.fintech.authentificationservice.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final UserMapper userMapper;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       JwtService jwtService, UserMapper userMapper) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.userMapper = userMapper;
    }

    /** A-01 : le rôle est forcé à CLIENT. */
    @Transactional
    public UserResponse register(RegisterRequest request) {
        if (userRepository.existsByEmailIgnoreCase(request.email())) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_USED", "Email déjà enregistré");
        }
        User user = new User(request.email(), passwordEncoder.encode(request.password()), Role.CLIENT);
        return userMapper.toResponse(userRepository.save(user));
    }

    /** A-02 : même erreur si l'email est inconnu, le mot de passe faux ou le compte désactivé. */
    @Transactional
    public LoginResponse login(LoginRequest request) {
        User user = userRepository.findByEmailIgnoreCase(request.email())
                .orElseThrow(this::invalidCredentials);

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash()) || !user.isActive()) {
            throw invalidCredentials();
        }

        user.recordLogin();
        String token = jwtService.generateAccessToken(user);
        return LoginResponse.bearer(token, jwtService.getExpirationSeconds(), userMapper.toResponse(user));
    }

    /** A-03 */
    @Transactional(readOnly = true)
    public UserResponse me(UUID userId) {
        return userMapper.toResponse(findUser(userId));
    }

    /** A-04 */
    @Transactional
    public void changePassword(UUID userId, ChangePasswordRequest request) {
        User user = findUser(userId);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw invalidCredentials();
        }
        user.changePassword(passwordEncoder.encode(request.newPassword()));
    }

    private User findUser(UUID id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Utilisateur introuvable"));
    }

    private ApiException invalidCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Email ou mot de passe incorrect");
    }
}