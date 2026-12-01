package com.momyaz.auth.dto;

import com.momyaz.auth.domain.Role;
import com.momyaz.auth.domain.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AuthDtos {

    private AuthDtos() {}

    public record RegisterRequest(
            @Schema(example = "new.student@momyaz.edu")
            @NotBlank @Email String email,
            @Schema(example = "StrongPass123!")
            @NotBlank @Size(min = 8, max = 128) String password,
            @Schema(example = "Sara Mahmoud")
            @NotBlank @Size(min = 2, max = 120) String fullName
    ) {}

    public record LoginRequest(
            @Schema(example = "student1@momyaz.local")
            @NotBlank @Email String email,
            @Schema(example = "Student123!")
            @NotBlank String password,
            @Schema(description = "Optional 6-digit TOTP code when MFA is enabled", example = "123456")
            String totpCode,
            @Schema(description = "Optional single-use recovery code when MFA is enabled", example = "ABCD-2345")
            String recoveryCode
    ) {}

    public record MfaVerifyLoginRequest(
            @NotBlank String mfaChallengeToken,
            @Schema(example = "123456") String totpCode,
            @Schema(example = "ABCD-2345") String recoveryCode
    ) {}

    public record RefreshRequest(
            @Schema(example = "opaque-refresh-token-value")
            @NotBlank String refreshToken
    ) {}

    public record LogoutRequest(
            @Schema(example = "opaque-refresh-token-value")
            @NotBlank String refreshToken
    ) {}

    public record AuthResponse(
            @Schema(example = "false") boolean mfaRequired,
            @Schema(description = "Present only when mfaRequired=true") String mfaChallengeToken,
            @Schema(example = "eyJhbGciOiJIUzI1NiJ9...") String accessToken,
            @Schema(example = "opaque-refresh-token") String refreshToken,
            @Schema(example = "Bearer") String tokenType,
            @Schema(example = "900") long expiresInSeconds,
            UserResponse user
    ) {
        public static AuthResponse tokens(String accessToken, String refreshToken, long expiresInSeconds, UserResponse user) {
            return new AuthResponse(false, null, accessToken, refreshToken, "Bearer", expiresInSeconds, user);
        }

        public static AuthResponse mfaChallenge(String challengeToken) {
            return new AuthResponse(true, challengeToken, null, null, null, 0, null);
        }
    }

    public record UserResponse(
            UUID id,
            @Schema(example = "student1@momyaz.local") String email,
            @Schema(example = "Diaa Eldeen") String fullName,
            @Schema(example = "STUDENT") Role role,
            @Schema(example = "https://cdn.momyaz.local/avatars/student1.png") String avatarUrl,
            @Schema(example = "Computer Science Senior") String bio,
            boolean mfaEnabled,
            boolean active,
            boolean emailVerified,
            Instant createdAt
    ) {
        public static UserResponse from(User user) {
            return new UserResponse(
                    user.getId(),
                    user.getEmail(),
                    user.getFullName(),
                    user.getRole(),
                    user.getAvatarUrl(),
                    user.getBio(),
                    user.isMfaEnabled(),
                    user.isActive(),
                    user.isEmailVerified(),
                    user.getCreatedAt()
            );
        }
    }

    public record UpdateProfileRequest(
            @Schema(example = "Diaa Eldeen Abdelhaleem")
            @Size(min = 2, max = 120) String fullName,
            @Schema(example = "https://cdn.momyaz.local/avatars/diaa.png")
            @Size(max = 500) String avatarUrl,
            @Schema(example = "Flutter & AI enthusiast")
            @Size(max = 1000) String bio,
            @Schema(example = "fcm-device-token-xyz")
            @Size(max = 500) String pushDeviceToken
    ) {}

    public record ChangePasswordRequest(
            @NotBlank String currentPassword,
            @NotBlank @Size(min = 8, max = 128) String newPassword
    ) {}

    public record AdminCreateUserRequest(
            @Schema(example = "dr.karim@momyaz.edu")
            @NotBlank @Email String email,
            @Schema(example = "Instructor123!")
            @NotBlank @Size(min = 8, max = 128) String password,
            @Schema(example = "Dr. Karim Nabil")
            @NotBlank @Size(min = 2, max = 120) String fullName,
            @Schema(example = "INSTRUCTOR")
            @NotNull Role role
    ) {}

    public record AdminUpdateUserRequest(
            @Schema(example = "INSTRUCTOR") Role role,
            @Schema(example = "true") Boolean active,
            @Schema(example = "Dr. Karim Nabil") @Size(min = 2, max = 120) String fullName
    ) {}

    public record MfaSetupResponse(
            @Schema(example = "JBSWY3DPEHPK3PXP") String secret,
            @Schema(example = "otpauth://totp/MOMYAZ:student1@momyaz.local?secret=JBSWY3DPEHPK3PXP&issuer=MOMYAZ") String otpAuthUri
    ) {}

    public record MfaConfirmRequest(
            @Schema(example = "123456") @NotBlank String totpCode
    ) {}

    public record MfaEnabledResponse(
            boolean mfaEnabled,
            @Schema(description = "Single-use recovery codes. Store securely; shown only once.")
            List<String> recoveryCodes
    ) {}

    public record MfaDisableRequest(
            @NotBlank String password,
            @Schema(example = "123456") String totpCode,
            @Schema(example = "ABCD-2345") String recoveryCode
    ) {}
}
