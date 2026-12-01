package com.momyaz.auth.controller;

import com.momyaz.auth.dto.AuthDtos.*;
import com.momyaz.auth.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@SecurityRequirements
@Tag(name = "Authentication", description = "Public authentication endpoints: student registration, login, MFA challenge, refresh token rotation, logout, password reset, and email verification")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @Operation(summary = "Register a new student account", description = "Public registration always assigns the STUDENT role.")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.registerStudent(request));
    }

    @PostMapping("/login")
    @Operation(summary = "Login with email and password", description = "Returns JWT access/refresh tokens or an MFA challenge if MFA is enabled.")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @PostMapping("/mfa/verify-login")
    @Operation(summary = "Complete MFA login challenge", description = "Verify a TOTP code or single-use recovery code using the mfaChallengeToken.")
    public ResponseEntity<AuthResponse> verifyMfaLogin(@Valid @RequestBody MfaVerifyLoginRequest request) {
        return ResponseEntity.ok(authService.verifyMfaLogin(request));
    }

    @PostMapping("/refresh")
    @Operation(summary = "Rotate refresh token", description = "Issues a new access token and rotates the refresh token, revoking the previous one.")
    public ResponseEntity<AuthResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        return ResponseEntity.ok(authService.refresh(request));
    }

    @PostMapping("/logout")
    @Operation(summary = "Logout and revoke refresh token")
    public ResponseEntity<Void> logout(@Valid @RequestBody LogoutRequest request) {
        authService.logout(request);
        return ResponseEntity.noContent().build();
    }
}
