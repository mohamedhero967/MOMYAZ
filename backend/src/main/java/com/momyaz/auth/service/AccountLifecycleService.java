package com.momyaz.auth.service;

import com.momyaz.auth.domain.EmailVerificationToken;
import com.momyaz.auth.domain.PasswordResetToken;
import com.momyaz.auth.domain.RefreshToken;
import com.momyaz.auth.domain.User;
import com.momyaz.auth.repository.EmailVerificationTokenRepository;
import com.momyaz.auth.repository.PasswordResetTokenRepository;
import com.momyaz.auth.repository.RefreshTokenRepository;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.JwtService;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.config.MomyazProperties;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountLifecycleService {

    private final UserRepository userRepo;
    private final RefreshTokenRepository refreshTokenRepo;
    private final PasswordResetTokenRepository resetTokenRepo;
    private final EmailVerificationTokenRepository verifyTokenRepo;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final UserService userService;
    private final DevEmailProvider emailProvider;
    private final MomyazProperties properties;

    public AccountLifecycleService(
            UserRepository userRepo,
            RefreshTokenRepository refreshTokenRepo,
            PasswordResetTokenRepository resetTokenRepo,
            EmailVerificationTokenRepository verifyTokenRepo,
            JwtService jwtService,
            PasswordEncoder passwordEncoder,
            UserService userService,
            DevEmailProvider emailProvider,
            MomyazProperties properties) {
        this.userRepo = userRepo;
        this.refreshTokenRepo = refreshTokenRepo;
        this.resetTokenRepo = resetTokenRepo;
        this.verifyTokenRepo = verifyTokenRepo;
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.userService = userService;
        this.emailProvider = emailProvider;
        this.properties = properties;
    }

    @Transactional
    public void requestPasswordReset(String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        // Always return cleanly to prevent account enumeration.
        userRepo.findByEmailIgnoreCase(email.trim()).ifPresent(user -> {
            if (!user.isActive()) {
                return;
            }
            String rawToken = jwtService.generateOpaqueRefreshToken();
            PasswordResetToken token = new PasswordResetToken();
            token.setUser(user);
            token.setTokenHash(jwtService.hashToken(rawToken));
            token.setExpiresAt(Instant.now().plus(30, ChronoUnit.MINUTES));
            token.setUsed(false);
            resetTokenRepo.save(token);

            String link = properties.getEmail().getFrontendBaseUrl() + "/reset-password?token=" + rawToken;
            emailProvider.sendPasswordResetEmail(user.getEmail(), rawToken, link);
        });
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        PasswordResetToken token = resetTokenRepo.findByTokenHash(jwtService.hashToken(rawToken))
                .orElseThrow(() -> ApiException.badRequest("Invalid password reset token"));
        if (token.isUsed() || token.getExpiresAt().isBefore(Instant.now())) {
            throw ApiException.badRequest("Password reset token has expired or already been used");
        }
        User user = token.getUser();
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.incrementTokenVersion();
        userRepo.save(user);

        token.setUsed(true);
        token.setUsedAt(Instant.now());
        resetTokenRepo.save(token);

        userService.revokeAllRefreshTokens(user.getId());
    }

    @Transactional
    public void resendEmailVerification(String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        userRepo.findByEmailIgnoreCase(email.trim()).ifPresent(user -> {
            if (user.isEmailVerified()) {
                return;
            }
            String rawToken = jwtService.generateOpaqueRefreshToken();
            EmailVerificationToken token = new EmailVerificationToken();
            token.setUser(user);
            token.setTokenHash(jwtService.hashToken(rawToken));
            token.setExpiresAt(Instant.now().plus(24, ChronoUnit.HOURS));
            token.setUsed(false);
            verifyTokenRepo.save(token);

            String link = properties.getEmail().getFrontendBaseUrl() + "/verify-email?token=" + rawToken;
            emailProvider.sendVerificationEmail(user.getEmail(), rawToken, link);
        });
    }

    @Transactional
    public void verifyEmail(String rawToken) {
        EmailVerificationToken token = verifyTokenRepo.findByTokenHash(jwtService.hashToken(rawToken))
                .orElseThrow(() -> ApiException.badRequest("Invalid email verification token"));
        if (token.isUsed() || token.getExpiresAt().isBefore(Instant.now())) {
            throw ApiException.badRequest("Verification token has expired or already been used");
        }
        User user = token.getUser();
        user.setEmailVerified(true);
        user.setEmailVerifiedAt(Instant.now());
        userRepo.save(user);

        token.setUsed(true);
        token.setUsedAt(Instant.now());
        verifyTokenRepo.save(token);
    }

    @Transactional(readOnly = true)
    public List<SessionInfo> listActiveSessions(UUID userId) {
        Instant now = Instant.now();
        return refreshTokenRepo.findByUserIdAndRevokedFalse(userId).stream()
                .filter(t -> t.getExpiresAt().isAfter(now))
                .map(SessionInfo::from)
                .toList();
    }

    @Transactional
    public void revokeSession(UUID userId, UUID sessionId) {
        RefreshToken token = refreshTokenRepo.findById(sessionId)
                .orElseThrow(() -> ApiException.notFound("Session not found"));
        if (!token.getUser().getId().equals(userId)) {
            throw ApiException.forbidden("Cannot revoke another user's session");
        }
        token.setRevoked(true);
        refreshTokenRepo.save(token);
    }

    @Transactional
    public int revokeAllMySessions(UUID userId) {
        return userService.revokeAllSessions(userId, null);
    }

    public record SessionInfo(
            UUID id,
            String userAgent,
            String ipAddress,
            Instant createdAt,
            Instant lastUsedAt,
            Instant expiresAt
    ) {
        public static SessionInfo from(RefreshToken t) {
            return new SessionInfo(
                    t.getId(), t.getUserAgent(), t.getIpAddress(),
                    t.getCreatedAt(), t.getLastUsedAt(), t.getExpiresAt()
            );
        }
    }
}
