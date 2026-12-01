package com.momyaz.auth.service;

import com.momyaz.audit.service.AuditLogService;
import com.momyaz.auth.domain.RefreshToken;
import com.momyaz.auth.domain.Role;
import com.momyaz.auth.domain.User;
import com.momyaz.auth.dto.AuthDtos.*;
import com.momyaz.auth.repository.RefreshTokenRepository;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.api.PageResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    public UserService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            AuditLogService auditLogService) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public UserResponse getProfile(UUID userId) {
        return UserResponse.from(getUserEntity(userId));
    }

    @Transactional
    public UserResponse updateProfile(UUID userId, UpdateProfileRequest request) {
        User user = getUserEntity(userId);
        if (request.fullName() != null && !request.fullName().isBlank()) {
            user.setFullName(request.fullName().trim());
        }
        if (request.avatarUrl() != null) {
            user.setAvatarUrl(request.avatarUrl().isBlank() ? null : request.avatarUrl().trim());
        }
        if (request.bio() != null) {
            user.setBio(request.bio().isBlank() ? null : request.bio().trim());
        }
        if (request.pushDeviceToken() != null) {
            user.setPushDeviceToken(request.pushDeviceToken().isBlank() ? null : request.pushDeviceToken().trim());
        }
        return UserResponse.from(userRepository.save(user));
    }

    /**
     * Password change immediately revokes all existing sessions (refresh tokens + active JWTs via tokenVersion).
     */
    @Transactional
    public void changePassword(UUID userId, ChangePasswordRequest request) {
        User user = getUserEntity(userId);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("Current password is incorrect");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.incrementTokenVersion();
        userRepository.save(user);
        revokeAllRefreshTokens(userId);
    }

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> listUsers(Role role, Boolean active, String search, Pageable pageable) {
        String normalizedSearch = (search != null && !search.isBlank()) ? search.trim() : null;
        Page<User> page = userRepository.searchUsers(role, active, normalizedSearch, pageable);
        return PageResponse.from(page.map(UserResponse::from));
    }

    @Transactional(readOnly = true)
    public UserResponse getAdminUserDetails(UUID userId) {
        return UserResponse.from(getUserEntity(userId));
    }

    @Transactional
    public UserResponse adminCreateUser(AdminCreateUserRequest request, UserPrincipal actor) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw ApiException.conflict("Email is already registered");
        }
        User user = new User();
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFullName(request.fullName().trim());
        user.setRole(request.role());
        user.setActive(true);
        user.setEmailVerified(true);
        user = userRepository.save(user);

        auditLogService.record(actor, "ADMIN_CREATE_USER", "USER", user.getId(),
                Map.of("email", user.getEmail(), "role", user.getRole().name()));
        return UserResponse.from(user);
    }

    /**
     * Account deactivation or role change immediately revokes all active refresh tokens and increments
     * tokenVersion so existing access JWTs are rejected. Reactivating later does NOT restore old sessions.
     */
    @Transactional
    public UserResponse adminUpdateUser(UUID userId, AdminUpdateUserRequest request, UserPrincipal actor) {
        User user = getUserEntity(userId);
        boolean shouldRevokeSessions = false;
        Map<String, Object> changes = new LinkedHashMap<>();

        if (request.role() != null && request.role() != user.getRole()) {
            changes.put("previousRole", user.getRole().name());
            changes.put("newRole", request.role().name());
            user.setRole(request.role());
            shouldRevokeSessions = true;
        }
        if (request.active() != null && request.active() != user.isActive()) {
            changes.put("previousActive", user.isActive());
            changes.put("newActive", request.active());
            user.setActive(request.active());
            if (!request.active()) {
                shouldRevokeSessions = true;
            }
        }
        if (request.fullName() != null && !request.fullName().isBlank()) {
            user.setFullName(request.fullName().trim());
            changes.put("fullName", user.getFullName());
        }

        if (shouldRevokeSessions) {
            user.incrementTokenVersion();
            revokeAllRefreshTokens(userId);
            changes.put("sessionsRevoked", true);
        }

        user = userRepository.save(user);
        if (!changes.isEmpty()) {
            auditLogService.record(actor, "ADMIN_UPDATE_USER", "USER", user.getId(), changes);
        }
        return UserResponse.from(user);
    }

    @Transactional
    public int revokeAllSessions(UUID userId, UserPrincipal actor) {
        User user = getUserEntity(userId);
        user.incrementTokenVersion();
        userRepository.save(user);
        int count = revokeAllRefreshTokens(userId);
        if (actor != null) {
            auditLogService.record(actor, "REVOKE_USER_SESSIONS", "USER", userId,
                    Map.of("revokedRefreshTokens", count));
        }
        return count;
    }

    public int revokeAllRefreshTokens(UUID userId) {
        List<RefreshToken> active = refreshTokenRepository.findByUserIdAndRevokedFalse(userId);
        active.forEach(t -> t.setRevoked(true));
        refreshTokenRepository.saveAll(active);
        return active.size();
    }

    @Transactional(readOnly = true)
    public User getUserEntity(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User not found"));
    }
}
