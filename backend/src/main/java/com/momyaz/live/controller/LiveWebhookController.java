package com.momyaz.live.controller;

import com.momyaz.live.service.AttendanceService;
import com.momyaz.live.service.AttendanceService.WebhookProcessResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/webhooks")
@SecurityRequirements
@Tag(name = "Webhooks", description = "Signature-verified provider webhooks (LiveKit attendance & egress, payments, subscriptions)")
public class LiveWebhookController {

    private final AttendanceService attendanceService;

    public LiveWebhookController(AttendanceService attendanceService) {
        this.attendanceService = attendanceService;
    }

    @PostMapping("/livekit")
    @Operation(summary = "Receive and verify LiveKit room events",
            description = "Verifies LiveKit JWT signature and SHA-256 body digest before updating attendance idempotently.")
    public ResponseEntity<WebhookProcessResult> handleLiveKitWebhook(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestBody String rawBody) {
        return ResponseEntity.ok(attendanceService.processLiveKitWebhook(authorization, rawBody));
    }
}
