package com.momyaz.auth.controller;

import com.momyaz.auth.dto.AuthDtos.*;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.auth.service.MfaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me/mfa")
@Tag(name = "MFA", description = "TOTP Multi-Factor Authentication enrollment and single-use recovery codes")
public class MfaController {

    private final MfaService mfaService;

    public MfaController(MfaService mfaService) {
        this.mfaService = mfaService;
    }

    @PostMapping("/enroll")
    @Operation(summary = "Start TOTP MFA enrollment", description = "Generates a Base32 TOTP secret and otpauth:// URI for authenticator apps.")
    public ResponseEntity<MfaSetupResponse> enroll(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(mfaService.enroll(principal.getId()));
    }

    @PostMapping("/confirm")
    @Operation(summary = "Confirm TOTP MFA enrollment", description = "Verifies the first 6-digit TOTP code and returns 8 single-use recovery codes.")
    public ResponseEntity<MfaEnabledResponse> confirm(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody MfaConfirmRequest request) {
        return ResponseEntity.ok(mfaService.confirm(principal.getId(), request));
    }

    @PostMapping("/disable")
    @Operation(summary = "Disable TOTP MFA")
    public ResponseEntity<Void> disable(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody MfaDisableRequest request) {
        mfaService.disable(principal.getId(), request);
        return ResponseEntity.noContent().build();
    }
}
