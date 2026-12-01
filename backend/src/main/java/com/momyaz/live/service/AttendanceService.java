package com.momyaz.live.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.momyaz.auth.domain.User;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.ApiException;
import com.momyaz.course.service.CourseAccessService;
import com.momyaz.live.domain.*;
import com.momyaz.live.dto.LiveDtos.AttendanceSummaryResponse;
import com.momyaz.live.provider.LiveKitProvider;
import com.momyaz.live.repository.*;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AttendanceService {

    private final LiveKitProvider liveKitProvider;
    private final LiveSessionRepository sessionRepo;
    private final UserRepository userRepo;
    private final AttendanceEventRepository eventRepo;
    private final AttendanceSummaryRepository summaryRepo;
    private final CourseAccessService accessService;
    private final RecordingService recordingService;
    private final ObjectMapper objectMapper;

    public AttendanceService(
            LiveKitProvider liveKitProvider,
            LiveSessionRepository sessionRepo,
            UserRepository userRepo,
            AttendanceEventRepository eventRepo,
            AttendanceSummaryRepository summaryRepo,
            CourseAccessService accessService,
            RecordingService recordingService,
            ObjectMapper objectMapper) {
        this.liveKitProvider = liveKitProvider;
        this.sessionRepo = sessionRepo;
        this.userRepo = userRepo;
        this.eventRepo = eventRepo;
        this.summaryRepo = summaryRepo;
        this.accessService = accessService;
        this.recordingService = recordingService;
        this.objectMapper = objectMapper;
    }

    /**
     * Verifies LiveKit webhook signature, deduplicates by event id, persists join/leave events,
     * and recalculates attendance duration across reconnections.
     */
    @Transactional
    public WebhookProcessResult processLiveKitWebhook(String authorizationHeader, String rawBody) {
        if (!liveKitProvider.verifyWebhook(authorizationHeader, rawBody)) {
            throw ApiException.unauthorized("Invalid LiveKit webhook signature");
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(rawBody);
        } catch (Exception ex) {
            throw ApiException.badRequest("Invalid webhook JSON payload");
        }

        String eventId = root.path("id").asText(null);
        String eventName = root.path("event").asText("");
        if (eventId == null || eventId.isBlank()) {
            throw ApiException.badRequest("Webhook payload missing event id");
        }

        if ("egress_ended".equals(eventName) || "egress_updated".equals(eventName)) {
            JsonNode egress = root.path("egressInfo");
            String egressId = egress.path("egressId").asText(egress.path("egress_id").asText(null));
            String status = egress.path("status").asText("EGRESS_COMPLETE");
            String error = egress.path("error").asText(null);
            String outputUrl = null;
            if (egress.has("fileResults") && egress.get("fileResults").isArray() && !egress.get("fileResults").isEmpty()) {
                outputUrl = egress.get("fileResults").get(0).path("location").asText(null);
            } else if (egress.has("file")) {
                outputUrl = egress.path("file").path("location").asText(null);
            }
            boolean updated = recordingService.handleEgressWebhook(eventId, egressId, status, outputUrl, error);
            return new WebhookProcessResult(true, !updated, updated ? "Processed " + eventName : "Duplicate or unknown egress");
        }

        // Idempotency: ignore duplicate deliveries.
        if (eventRepo.existsByEventId(eventId)) {
            return new WebhookProcessResult(true, true, "Duplicate event ignored");
        }

        AttendanceEventType eventType = switch (eventName) {
            case "participant_joined" -> AttendanceEventType.JOINED;
            case "participant_left" -> AttendanceEventType.LEFT;
            default -> null;
        };
        if (eventType == null) {
            return new WebhookProcessResult(true, false, "Ignored non-attendance event: " + eventName);
        }

        String roomName = root.path("room").path("name").asText(null);
        String identity = root.path("participant").path("identity").asText(null);
        long createdAtEpoch = root.path("createdAt").asLong(Instant.now().getEpochSecond());
        Instant occurredAt = Instant.ofEpochSecond(createdAtEpoch);

        LiveSession session = sessionRepo.findByRoomName(roomName).orElse(null);
        if (session == null || identity == null || identity.isBlank()) {
            return new WebhookProcessResult(false, false, "Unknown room or participant identity");
        }

        UUID userId;
        try {
            userId = UUID.fromString(identity);
        } catch (IllegalArgumentException ex) {
            return new WebhookProcessResult(false, false, "Participant identity is not a MOMYAZ user UUID");
        }

        User user = userRepo.findById(userId).orElse(null);
        if (user == null) {
            return new WebhookProcessResult(false, false, "Unknown user");
        }

        AttendanceEvent ev = new AttendanceEvent();
        ev.setSession(session);
        ev.setUser(user);
        ev.setEventId(eventId);
        ev.setEventType(eventType);
        ev.setOccurredAt(occurredAt);
        ev.setParticipantIdentity(identity);
        eventRepo.saveAndFlush(ev);

        recalculateSummary(session, user);
        return new WebhookProcessResult(true, false, "Processed " + eventName);
    }

    @Transactional(readOnly = true)
    public List<AttendanceSummaryResponse> listAttendance(UUID sessionId, UserPrincipal actor) {
        LiveSession session = sessionRepo.findById(sessionId)
                .orElseThrow(() -> ApiException.notFound("Live session not found"));
        boolean staff = accessService.canManageCourse(session.getCourse(), actor);
        accessService.requireCanViewCourse(session.getCourse().getId(), actor);

        if (staff) {
            return summaryRepo.findBySessionIdOrderByFirstJoinedAtAsc(sessionId).stream()
                    .map(AttendanceSummaryResponse::from)
                    .toList();
        }
        return summaryRepo.findBySessionIdAndUserId(sessionId, actor.getId())
                .map(s -> List.of(AttendanceSummaryResponse.from(s)))
                .orElse(List.of());
    }

    private void recalculateSummary(LiveSession session, User user) {
        List<AttendanceEvent> events = eventRepo.findBySessionIdAndUserIdOrderByOccurredAtAsc(session.getId(), user.getId());
        Instant firstJoined = null;
        Instant lastLeft = null;
        Instant openJoin = null;
        long totalSeconds = 0;
        int joinCount = 0;

        for (AttendanceEvent ev : events) {
            if (ev.getEventType() == AttendanceEventType.JOINED) {
                joinCount++;
                if (firstJoined == null) {
                    firstJoined = ev.getOccurredAt();
                }
                if (openJoin == null) {
                    openJoin = ev.getOccurredAt();
                }
            } else if (ev.getEventType() == AttendanceEventType.LEFT) {
                lastLeft = ev.getOccurredAt();
                if (openJoin != null && !ev.getOccurredAt().isBefore(openJoin)) {
                    totalSeconds += Duration.between(openJoin, ev.getOccurredAt()).getSeconds();
                    openJoin = null;
                }
            }
        }

        AttendanceSummary summary = summaryRepo.findBySessionIdAndUserId(session.getId(), user.getId())
                .orElseGet(() -> {
                    AttendanceSummary created = new AttendanceSummary();
                    created.setSession(session);
                    created.setUser(user);
                    return created;
                });
        summary.setFirstJoinedAt(firstJoined);
        summary.setLastLeftAt(lastLeft);
        summary.setTotalDurationSeconds(totalSeconds);
        summary.setJoinCount(joinCount);
        summary.setPresent(joinCount > 0);
        summaryRepo.save(summary);
    }

    public record WebhookProcessResult(boolean accepted, boolean duplicate, String detail) {}
}
