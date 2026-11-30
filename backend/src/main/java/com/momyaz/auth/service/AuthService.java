package com.momyaz.auth.service;

import com.momyaz.auth.domain.MfaRecoveryCode;
import com.momyaz.auth.domain.RefreshToken;
import com.momyaz.auth.domain.Role;
import com.momyaz.auth.domain.User;
import com.momyaz.auth.dto.AuthDtos.*;
import com.momyaz.auth.repository.MfaRecoveryCodeRepository;
import com.momyaz.auth.repository.RefreshTokenRepository;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.JwtService;
import com.momyaz.auth.security.TotpService;
import com.momyaz.common.api.ApiException;
import io.jsonwebtoken.Claims;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final MfaRecoveryCodeRepository recoveryCodeRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TotpService totpService;

    public AuthService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            MfaRecoveryCodeRepository recoveryCodeRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            TotpService totpService) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.recoveryCodeRepository = recoveryCodeRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.totpService = totpService;
    }

    @Transactional
    public AuthResponse registerStudent(RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw ApiException.conflict("An account with this email already exists");
        }
        User user = new User();
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFullName(request.fullName().trim());
        // Public registration always creates a Student account.
        user.setRole(Role.STUDENT);
        user.setActive(true);
        user = userRepository.save(user);
        return issueTokenPair(user);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        User user = userRepository.findByEmailIgnoreCase(request.email().trim())
                .orElseThrow(() -> ApiException.unauthorized("Invalid email or password"));
        if (!user.isActive()) {
            throw ApiException.forbidden("Account is deactivated");
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw ApiException.unauthorized("Invalid email or password");
        }

        if (user.isMfaEnabled()) {
            boolean hasTotp = request.totpCode() != null && !request.totpCode().isBlank();
            boolean hasRecovery = request.recoveryCode() != null && !request.recoveryCode().isBlank();
            if (!hasTotp && !hasRecovery) {
                return AuthResponse.mfaChallenge(jwtService.generateMfaChallengeToken(user));
            }
            verifySecondFactorOrThrow(user, request.totpCode(), request.recoveryCode());
        }

        return issueTokenPair(user);
    }

    @Transactional
    public AuthResponse verifyMfaLogin(MfaVerifyLoginRequest request) {
        Claims claims;
        try {
            claims = jwtService.parseToken(request.mfaChallengeToken());
        } catch (Exception ex) {
            throw ApiException.unauthorized("Invalid or expired MFA challenge token");
        }
        if (!"mfa_challenge".equals(claims.get("type", String.class))) {
            throw ApiException.unauthorized("Invalid MFA challenge token type");
        }
        UUID userId = jwtService.extractUserId(claims);
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("User not found"));
        if (!user.isActive() || !user.isMfaEnabled()) {
            throw ApiException.unauthorized("MFA challenge is no longer valid");
        }
        verifySecondFactorOrThrow(user, request.totpCode(), request.recoveryCode());
        return issueTokenPair(user);
    }

    @Transactional
    public AuthResponse refresh(RefreshRequest request) {
        String tokenHash = jwtService.hashToken(request.refreshToken());
        RefreshToken existing = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> ApiException.unauthorized("Invalid refresh token"));

        if (existing.isRevoked()) {
            // Token reuse detected: revoke all active sessions for this user.
            revokeAllUserTokens(existing.getUser().getId());
            throw ApiException.unauthorized("Refresh token has already been used or revoked");
        }
        if (existing.getExpiresAt().isBefore(Instant.now())) {
            existing.setRevoked(true);
            refreshTokenRepository.save(existing);
            throw ApiException.unauthorized("Refresh token expired");
        }

        User user = existing.getUser();
        if (!user.isActive()) {
            throw ApiException.forbidden("Account is deactivated");
        }

        String rawNewRefresh = jwtService.generateOpaqueRefreshToken();
        RefreshToken replacement = new RefreshToken();
        replacement.setUser(user);
        replacement.setTokenHash(jwtService.hashToken(rawNewRefresh));
        replacement.setExpiresAt(Instant.now().plusSeconds(jwtService.getRefreshExpirationSeconds()));
        replacement = refreshTokenRepository.save(replacement);

        existing.setRevoked(true);
        existing.setReplacedByTokenId(replacement.getId());
        refreshTokenRepository.save(existing);

        String accessToken = jwtService.generateAccessToken(user);
        return AuthResponse.tokens(accessToken, rawNewRefresh, jwtService.getAccessExpirationSeconds(), UserResponse.from(user));
    }

    @Transactional
    public void logout(LogoutRequest request) {
        String tokenHash = jwtService.hashToken(request.refreshToken());
        refreshTokenRepository.findByTokenHash(tokenHash).ifPresent(token -> {
            token.setRevoked(true);
            refreshTokenRepository.save(token);
        });
    }

    public boolean verifySecondFactor(User user, String totpCode, String recoveryCode) {
        if (totpCode != null && !totpCode.isBlank()) {
            if (totpService.verifyCode(user.getMfaSecret(), totpCode)) {
                return true;
            }
        }
        if (recoveryCode != null && !recoveryCode.isBlank()) {
            String normalized = recoveryCode.trim().toUpperCase(Locale.ROOT);
            List<MfaRecoveryCode> unused = recoveryCodeRepository.findByUserIdAndUsedFalse(user.getId());
            for (MfaRecoveryCode candidate : unused) {
                if (passwordEncoder.matches(normalized, candidate.getCodeHash())) {
                    candidate.setUsed(true);
                    candidate.setUsedAt(Instant.now());
                    recoveryCodeRepository.save(candidate);
                    return true;
                }
            }
        }
        return false;
    }

    private void verifySecondFactorOrThrow(User user, String totpCode, String recoveryCode) {
        if (!verifySecondFactor(user, totpCode, recoveryCode)) {
            throw ApiException.unauthorized("Invalid TOTP or recovery code");
        }
    }

    private AuthResponse issueTokenPair(User user) {
        String accessToken = jwtService.generateAccessToken(user);
        String rawRefresh = jwtService.generateOpaqueRefreshToken();

        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setUser(user);
        refreshToken.setTokenHash(jwtService.hashToken(rawRefresh));
        refreshToken.setExpiresAt(Instant.now().plusSeconds(jwtService.getRefreshExpirationSeconds()));
        refreshTokenRepository.save(refreshToken);

        return AuthResponse.tokens(accessToken, rawRefresh, jwtService.getAccessExpirationSeconds(), UserResponse.from(user));
    }

    private void revokeAllUserTokens(UUID userId) {
        List<RefreshToken> active = refreshTokenRepository.findByUserIdAndRevokedFalse(userId);
        active.forEach(t -> t.setRevoked(true));
        refreshTokenRepository.saveAll(active);
    }
}
