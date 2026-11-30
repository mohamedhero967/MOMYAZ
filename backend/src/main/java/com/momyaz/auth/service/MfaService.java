package com.momyaz.auth.service;

import com.momyaz.auth.domain.MfaRecoveryCode;
import com.momyaz.auth.domain.User;
import com.momyaz.auth.dto.AuthDtos.*;
import com.momyaz.auth.repository.MfaRecoveryCodeRepository;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.TotpService;
import com.momyaz.common.api.ApiException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MfaService {

    private static final int RECOVERY_CODE_COUNT = 8;

    private final UserRepository userRepository;
    private final MfaRecoveryCodeRepository recoveryCodeRepository;
    private final TotpService totpService;
    private final PasswordEncoder passwordEncoder;
    private final AuthService authService;

    public MfaService(
            UserRepository userRepository,
            MfaRecoveryCodeRepository recoveryCodeRepository,
            TotpService totpService,
            PasswordEncoder passwordEncoder,
            AuthService authService) {
        this.userRepository = userRepository;
        this.recoveryCodeRepository = recoveryCodeRepository;
        this.totpService = totpService;
        this.passwordEncoder = passwordEncoder;
        this.authService = authService;
    }

    @Transactional
    public MfaSetupResponse enroll(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User not found"));
        if (user.isMfaEnabled()) {
            throw ApiException.conflict("MFA is already enabled");
        }
        String secret = totpService.generateSecret();
        user.setMfaSecret(secret);
        userRepository.save(user);
        return new MfaSetupResponse(secret, totpService.buildOtpAuthUri(user.getEmail(), secret));
    }

    @Transactional
    public MfaEnabledResponse confirm(UUID userId, MfaConfirmRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User not found"));
        if (user.getMfaSecret() == null || user.getMfaSecret().isBlank()) {
            throw ApiException.badRequest("MFA enrollment has not been initiated");
        }
        if (!totpService.verifyCode(user.getMfaSecret(), request.totpCode())) {
            throw ApiException.badRequest("Invalid TOTP verification code");
        }
        user.setMfaEnabled(true);
        userRepository.save(user);

        recoveryCodeRepository.deleteByUserId(userId);
        List<String> plaintextCodes = new ArrayList<>();
        for (int i = 0; i < RECOVERY_CODE_COUNT; i++) {
            String code = totpService.generateRecoveryCode();
            plaintextCodes.add(code);
            MfaRecoveryCode entity = new MfaRecoveryCode();
            entity.setUser(user);
            entity.setCodeHash(passwordEncoder.encode(code));
            entity.setUsed(false);
            recoveryCodeRepository.save(entity);
        }
        return new MfaEnabledResponse(true, plaintextCodes);
    }

    @Transactional
    public void disable(UUID userId, MfaDisableRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User not found"));
        if (!user.isMfaEnabled()) {
            throw ApiException.badRequest("MFA is not enabled");
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw ApiException.unauthorized("Password is incorrect");
        }
        if (!authService.verifySecondFactor(user, request.totpCode(), request.recoveryCode())) {
            throw ApiException.unauthorized("Invalid TOTP or recovery code");
        }
        user.setMfaEnabled(false);
        user.setMfaSecret(null);
        userRepository.save(user);
        recoveryCodeRepository.deleteByUserId(userId);
    }
}
