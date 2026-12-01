package com.momyaz.auth.controller;

import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.auth.service.AccountLifecycleService;
import com.momyaz.auth.service.AccountLifecycleService.SessionInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Account Lifecycle & Sessions", description = "Password reset, email verification, and active session management")
public class AccountLifecycleController {

    private final AccountLifecycleService lifecycleService;

    public AccountLifecycleController(AccountLifecycleService lifecycleService) {
        this.lifecycleService = lifecycleService;
    }

    @PostMapping("/auth/forgot-password")
    @SecurityRequirements
    @Operation(summary = "Request a password reset email", description = "Always returns 200 OK to prevent email enumeration.")
    public ResponseEntity<Map<String, String>> forgotPassword(@Valid @RequestBody EmailRequest request) {
        lifecycleService.requestPasswordReset(request.email());
        return ResponseEntity.ok(Map.of("message", "If an account matches that email, a password reset link has been sent."));
    }

    @PostMapping("/auth/reset-password")
    @SecurityRequirements
    @Operation(summary = "Reset password using a valid reset token", description = "Revokes all existing active sessions after password reset.")
    public ResponseEntity<Map<String, String>> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        lifecycleService.resetPassword(request.token(), request.newPassword());
        return ResponseEntity.ok(Map.of("message", "Password has been reset successfully."));
    }

    @PostMapping("/auth/verify-email")
    @SecurityRequirements
    @Operation(summary = "Verify user email address using verification token")
    public ResponseEntity<Map<String, String>> verifyEmail(@Valid @RequestBody TokenRequest request) {
        lifecycleService.verifyEmail(request.token());
        return ResponseEntity.ok(Map.of("message", "Email verified successfully."));
    }

    @PostMapping("/auth/resend-verification")
    @SecurityRequirements
    @Operation(summary = "Resend email verification link")
    public ResponseEntity<Map<String, String>> resendVerification(@Valid @RequestBody EmailRequest request) {
        lifecycleService.resendEmailVerification(request.email());
        return ResponseEntity.ok(Map.of("message", "If the account exists and is unverified, a verification email has been sent."));
    }

    @GetMapping("/me/sessions")
    @Operation(summary = "List active refresh sessions for the authenticated user")
    public ResponseEntity<List<SessionInfo>> listMySessions(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(lifecycleService.listActiveSessions(principal.getId()));
    }

    @DeleteMapping("/me/sessions/{sessionId}")
    @Operation(summary = "Revoke a specific refresh session")
    public ResponseEntity<Void> revokeSession(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal UserPrincipal principal) {
        lifecycleService.revokeSession(principal.getId(), sessionId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/me/revoke-sessions")
    @Operation(summary = "Revoke all active JWT and refresh sessions for the authenticated user")
    public ResponseEntity<Map<String, Integer>> revokeAllSessions(@AuthenticationPrincipal UserPrincipal principal) {
        int count = lifecycleService.revokeAllMySessions(principal.getId());
        return ResponseEntity.ok(Map.of("revokedRefreshTokens", count));
    }

    public record EmailRequest(@NotBlank @Email String email) {}
    public record TokenRequest(@NotBlank String token) {}
    public record ResetPasswordRequest(@NotBlank String token, @NotBlank @Size(min = 8, max = 128) String newPassword) {}
}
