package com.momyaz.notification.controller;

import com.momyaz.auth.domain.User;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.ApiException;
import com.momyaz.notification.domain.NotificationPreference;
import com.momyaz.notification.domain.UserDevice;
import com.momyaz.notification.repository.NotificationPreferenceRepository;
import com.momyaz.notification.repository.UserDeviceRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "Notifications & Devices", description = "Per-user notification preferences and multi-device push token registration")
public class NotificationPreferencesController {

    private final NotificationPreferenceRepository prefRepo;
    private final UserDeviceRepository deviceRepo;
    private final UserRepository userRepo;

    public NotificationPreferencesController(
            NotificationPreferenceRepository prefRepo,
            UserDeviceRepository deviceRepo,
            UserRepository userRepo) {
        this.prefRepo = prefRepo;
        this.deviceRepo = deviceRepo;
        this.userRepo = userRepo;
    }

    @GetMapping("/notification-preferences")
    @Operation(summary = "Get authenticated user's notification preferences")
    @Transactional
    public ResponseEntity<PreferenceResponse> getPreferences(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(PreferenceResponse.from(getOrCreatePrefs(principal.getId())));
    }

    @PatchMapping("/notification-preferences")
    @Operation(summary = "Update notification preferences")
    @Transactional
    public ResponseEntity<PreferenceResponse> updatePreferences(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody UpdatePreferenceRequest req) {
        NotificationPreference p = getOrCreatePrefs(principal.getId());
        if (req.inAppEnabled() != null) p.setInAppEnabled(req.inAppEnabled());
        if (req.pushEnabled() != null) p.setPushEnabled(req.pushEnabled());
        if (req.emailEnabled() != null) p.setEmailEnabled(req.emailEnabled());
        if (req.assignmentAlerts() != null) p.setAssignmentAlerts(req.assignmentAlerts());
        if (req.quizAlerts() != null) p.setQuizAlerts(req.quizAlerts());
        if (req.liveSessionAlerts() != null) p.setLiveSessionAlerts(req.liveSessionAlerts());
        if (req.marketingAlerts() != null) p.setMarketingAlerts(req.marketingAlerts());
        return ResponseEntity.ok(PreferenceResponse.from(prefRepo.save(p)));
    }

    @GetMapping("/devices")
    @Operation(summary = "List registered push notification devices for the authenticated user")
    @Transactional(readOnly = true)
    public ResponseEntity<List<DeviceResponse>> listDevices(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(deviceRepo.findByUserIdOrderByLastActiveAtDesc(principal.getId())
                .stream().map(DeviceResponse::from).toList());
    }

    @PostMapping("/devices")
    @Operation(summary = "Register or refresh a mobile/web push device token")
    @Transactional
    public ResponseEntity<DeviceResponse> registerDevice(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody RegisterDeviceRequest req) {
        User user = userRepo.findById(principal.getId())
                .orElseThrow(() -> ApiException.notFound("User not found"));
        UserDevice device = deviceRepo.findByDeviceToken(req.deviceToken().trim()).orElseGet(UserDevice::new);
        device.setUser(user);
        device.setDeviceToken(req.deviceToken().trim());
        device.setPlatform(req.platform().trim().toUpperCase());
        device.setDeviceName(req.deviceName());
        device.setLastActiveAt(Instant.now());
        return ResponseEntity.status(HttpStatus.CREATED).body(DeviceResponse.from(deviceRepo.save(device)));
    }

    @DeleteMapping("/devices/{deviceId}")
    @Operation(summary = "Remove a registered push device")
    @Transactional
    public ResponseEntity<Void> deleteDevice(
            @PathVariable UUID deviceId,
            @AuthenticationPrincipal UserPrincipal principal) {
        UserDevice device = deviceRepo.findById(deviceId)
                .orElseThrow(() -> ApiException.notFound("Device not found"));
        if (!device.getUser().getId().equals(principal.getId())) {
            throw ApiException.forbidden("Cannot delete another user's device");
        }
        deviceRepo.delete(device);
        return ResponseEntity.noContent().build();
    }

    private NotificationPreference getOrCreatePrefs(UUID userId) {
        return prefRepo.findByUserId(userId).orElseGet(() -> {
            User user = userRepo.findById(userId).orElseThrow(() -> ApiException.notFound("User not found"));
            NotificationPreference fresh = new NotificationPreference();
            fresh.setUser(user);
            return prefRepo.save(fresh);
        });
    }

    public record UpdatePreferenceRequest(
            Boolean inAppEnabled, Boolean pushEnabled, Boolean emailEnabled,
            Boolean assignmentAlerts, Boolean quizAlerts, Boolean liveSessionAlerts, Boolean marketingAlerts) {}

    public record PreferenceResponse(
            boolean inAppEnabled, boolean pushEnabled, boolean emailEnabled,
            boolean assignmentAlerts, boolean quizAlerts, boolean liveSessionAlerts, boolean marketingAlerts) {
        public static PreferenceResponse from(NotificationPreference p) {
            return new PreferenceResponse(p.isInAppEnabled(), p.isPushEnabled(), p.isEmailEnabled(),
                    p.isAssignmentAlerts(), p.isQuizAlerts(), p.isLiveSessionAlerts(), p.isMarketingAlerts());
        }
    }

    public record RegisterDeviceRequest(
            @NotBlank @Size(max = 500) String deviceToken,
            @NotBlank @Size(max = 32) String platform,
            @Size(max = 128) String deviceName) {}

    public record DeviceResponse(UUID id, String platform, String deviceName, Instant lastActiveAt) {
        public static DeviceResponse from(UserDevice d) {
            return new DeviceResponse(d.getId(), d.getPlatform(), d.getDeviceName(), d.getLastActiveAt());
        }
    }
}
