package com.fintech.authentificationservice.service;

import com.fintech.authentificationservice.domain.Role;
import com.fintech.authentificationservice.domain.User;
import com.fintech.authentificationservice.dto.*;
import com.fintech.authentificationservice.exception.ApiException;
import com.fintech.authentificationservice.mapper.UserMapper;
import com.fintech.authentificationservice.repository.UserRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class UserAdminService {
    private static final java.util.Set<String> SORTABLE =
            java.util.Set.of("createdAt", "email", "role", "enabled", "lastLoginAt");
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper userMapper;

    public UserAdminService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                            UserMapper userMapper) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.userMapper = userMapper;
    }

    /** A-05 : seulement ANALYST ou ADMIN, avec mot de passe temporaire. */
    @Transactional
    public UserResponse create(CreateUserRequest request) {
        if (!request.role().isStaff()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ROLE_CHANGE_FORBIDDEN",
                    "Seuls les rôles ANALYST et ADMIN peuvent être créés ici");
        }
        if (userRepository.existsByEmailIgnoreCase(request.email())) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_USED", "Email déjà enregistré");
        }
        User user = new User(request.email(), passwordEncoder.encode(request.temporaryPassword()), request.role());
        user.markPasswordAsTemporary();
        return userMapper.toResponse(userRepository.save(user));
    }

    /** A-06 */
    /** A-06 */
    @Transactional(readOnly = true)
    public PageResponse<UserResponse> list(Role role, Boolean enabled, String email, Pageable pageable) {
        pageable.getSort().forEach(order -> {
            if (!SORTABLE.contains(order.getProperty())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                        "Champ de tri non autorisé : " + order.getProperty());
            }
        });

        String emailPattern = (email == null || email.isBlank())
                ? "%"
                : "%" + email.trim().toLowerCase() + "%";

        return PageResponse.from(userRepository.search(role, enabled, emailPattern, pageable),
                userMapper::toResponse);
    }

    /** A-07 */
    @Transactional(readOnly = true)
    public UserResponse get(UUID id) {
        return userMapper.toResponse(find(id));
    }

    /** A-08 : rôle et/ou activation. actorId vient du jeton de l'admin. */
    @Transactional
    public UserResponse patch(UUID actorId, UUID id, PatchUserRequest request) {
        if (request.role() == null && request.enabled() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Au moins un champ (role ou enabled) est requis");
        }
        if (actorId.equals(id)) {
            throw new ApiException(HttpStatus.CONFLICT, "SELF_MODIFICATION_FORBIDDEN",
                    "Un administrateur ne peut pas modifier son propre rôle ou statut");
        }

        User user = find(id);

        if (request.role() != null && request.role() != user.getRole()) {
            if (user.getRole().isStaff() != request.role().isStaff()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ROLE_CHANGE_FORBIDDEN",
                        "Passage interdit entre CLIENT et personnel");
            }
            user.changeRole(request.role());
        }
        if (request.enabled() != null) {
            if (request.enabled()) user.activate(); else user.deactivate();
        }
        return userMapper.toResponse(user);
    }

    private User find(UUID id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Utilisateur introuvable"));
    }
}