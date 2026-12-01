package com.momyaz.live.dto;

import com.momyaz.ai.provider.LlmProvider.TranscriptSummary;
import com.momyaz.live.domain.*;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class LiveDtos {

    private LiveDtos() {}

    public record ScheduleSessionRequest(
            @Schema(example = "Week 2 Live Lecture: Replication & Raft")
            @NotBlank @Size(max = 255) String title,
            String description,
            @NotNull Instant scheduledStartAt,
            @NotNull Instant scheduledEndAt,
            Boolean allowStudentScreenShare
    ) {}

    public record LiveSessionResponse(
            UUID id,
            UUID courseId,
            UUID hostId,
            String hostName,
            String title,
            String description,
            String roomName,
            Instant scheduledStartAt,
            Instant scheduledEndAt,
            Instant startedAt,
            Instant endedAt,
            LiveSessionStatus status,
            boolean allowStudentScreenShare,
            boolean recordingEnabled
    ) {
        public static LiveSessionResponse from(LiveSession s) {
            return new LiveSessionResponse(
                    s.getId(), s.getCourse().getId(), s.getHost().getId(), s.getHost().getFullName(),
                    s.getTitle(), s.getDescription(), s.getRoomName(),
                    s.getScheduledStartAt(), s.getScheduledEndAt(), s.getStartedAt(), s.getEndedAt(),
                    s.getStatus(), s.isAllowStudentScreenShare(), s.isRecordingEnabled()
            );
        }
    }

    public record JoinTokenResponse(
            UUID sessionId,
            String roomName,
            String wsUrl,
            String token,
            boolean host,
            boolean canScreenShare,
            String providerMode
    ) {}

    public record ModerationActionRequest(
            @Schema(example = "MUTE", description = "MUTE or REMOVE")
            @NotBlank String action,
            @NotNull UUID targetUserId
    ) {}

    public record ScreenSharePolicyRequest(
            boolean allowStudentScreenShare
    ) {}

    public record ChatMessageRequest(
            @Schema(example = "Could you clarify step 3 of the leader election diagram?")
            @NotBlank @Size(max = 2000) String message
    ) {}

    public record ChatMessageResponse(
            UUID id,
            UUID sessionId,
            UUID senderId,
            String senderName,
            String message,
            Instant createdAt
    ) {
        public static ChatMessageResponse from(LiveChatMessage m) {
            return new ChatMessageResponse(
                    m.getId(), m.getSession().getId(), m.getSender().getId(),
                    m.getSender().getFullName(), m.getMessage(), m.getCreatedAt()
            );
        }
    }

    public record WhiteboardEventRequest(
            @Schema(example = "STROKE") @NotBlank @Size(max = 64) String eventType,
            @Schema(example = "{\"x\":120,\"y\":80,\"color\":\"#1d4ed8\"}") @NotBlank String payloadJson
    ) {}

    public record WhiteboardEventResponse(
            UUID id,
            UUID sessionId,
            UUID authorId,
            String authorName,
            String eventType,
            String payloadJson,
            long sequenceNumber,
            Instant createdAt
    ) {
        public static WhiteboardEventResponse from(WhiteboardEvent e) {
            return new WhiteboardEventResponse(
                    e.getId(), e.getSession().getId(), e.getAuthor().getId(),
                    e.getAuthor().getFullName(), e.getEventType(), e.getPayloadJson(),
                    e.getSequenceNumber(), e.getCreatedAt()
            );
        }
    }

    public record AttendanceSummaryResponse(
            UUID userId,
            String userName,
            String userEmail,
            Instant firstJoinedAt,
            Instant lastLeftAt,
            long totalDurationSeconds,
            int joinCount,
            boolean present
    ) {
        public static AttendanceSummaryResponse from(AttendanceSummary s) {
            return new AttendanceSummaryResponse(
                    s.getUser().getId(), s.getUser().getFullName(), s.getUser().getEmail(),
                    s.getFirstJoinedAt(), s.getLastLeftAt(),
                    s.getTotalDurationSeconds(), s.getJoinCount(), s.isPresent()
            );
        }
    }

    public record RecordingResponse(
            UUID id,
            UUID sessionId,
            String providerEgressId,
            RecordingStatus status,
            String outputUrl,
            boolean videoIncluded,
            String transcriptText,
            TranscriptSummary summary,
            String errorMessage,
            Instant startedAt,
            Instant endedAt
    ) {}
}
