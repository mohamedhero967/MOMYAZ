package com.momyaz.live.controller;

import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.PageRequestFactory;
import com.momyaz.common.api.PageResponse;
import com.momyaz.live.dto.LiveDtos.*;
import com.momyaz.live.service.AttendanceService;
import com.momyaz.live.service.LiveSessionService;
import com.momyaz.live.service.RecordingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Live Classes", description = "LiveKit virtual classrooms, moderation, room chat, whiteboard, attendance, and recordings")
public class LiveSessionController {

    private final LiveSessionService sessionService;
    private final AttendanceService attendanceService;
    private final RecordingService recordingService;

    public LiveSessionController(
            LiveSessionService sessionService,
            AttendanceService attendanceService,
            RecordingService recordingService) {
        this.sessionService = sessionService;
        this.attendanceService = attendanceService;
        this.recordingService = recordingService;
    }

    @PostMapping("/courses/{courseId}/live-sessions")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Schedule a live classroom session")
    public ResponseEntity<LiveSessionResponse> schedule(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ScheduleSessionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(sessionService.scheduleSession(courseId, request, principal));
    }

    @GetMapping("/courses/{courseId}/live-sessions")
    @Operation(summary = "List live sessions for a course")
    public ResponseEntity<PageResponse<LiveSessionResponse>> list(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(sessionService.listCourseSessions(
                courseId, principal, PageRequestFactory.of(page, size, Sort.by(Sort.Direction.DESC, "scheduledStartAt"))));
    }

    @GetMapping("/live-sessions/{sessionId}")
    @Operation(summary = "Get live session details")
    public ResponseEntity<LiveSessionResponse> getSession(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(sessionService.getSession(sessionId, principal));
    }

    @PostMapping("/live-sessions/{sessionId}/start")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Start a scheduled live session")
    public ResponseEntity<LiveSessionResponse> start(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(sessionService.startSession(sessionId, principal));
    }

    @PostMapping("/live-sessions/{sessionId}/end")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "End a live session")
    public ResponseEntity<LiveSessionResponse> end(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(sessionService.endSession(sessionId, principal));
    }

    @PostMapping("/live-sessions/{sessionId}/token")
    @Operation(summary = "Issue an authorized LiveKit room join token",
            description = "Grants host moderation and screen-share permissions based on user role and session policy.")
    public ResponseEntity<JoinTokenResponse> joinToken(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(sessionService.createJoinToken(sessionId, principal));
    }

    @PostMapping("/live-sessions/{sessionId}/moderate")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Mute or remove a participant in a live room")
    public ResponseEntity<Void> moderate(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ModerationActionRequest request) {
        sessionService.moderateParticipant(sessionId, request, principal);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/live-sessions/{sessionId}/screen-share")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Update student screen-share permission for a live session")
    public ResponseEntity<LiveSessionResponse> screenSharePolicy(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody ScreenSharePolicyRequest request) {
        return ResponseEntity.ok(sessionService.updateScreenSharePolicy(sessionId, request, principal));
    }

    @PostMapping("/live-sessions/{sessionId}/chat")
    @Operation(summary = "Send a chat message in an authorized live room")
    public ResponseEntity<ChatMessageResponse> postChat(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ChatMessageRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(sessionService.postChatMessage(sessionId, request, principal));
    }

    @GetMapping("/live-sessions/{sessionId}/chat")
    @Operation(summary = "List chat messages in a live room")
    public ResponseEntity<PageResponse<ChatMessageResponse>> listChat(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ResponseEntity.ok(sessionService.listChatMessages(
                sessionId, principal, PageRequestFactory.of(page, size, Sort.by(Sort.Direction.ASC, "createdAt"))));
    }

    @PostMapping("/live-sessions/{sessionId}/whiteboard")
    @Operation(summary = "Publish a collaborative whiteboard event")
    public ResponseEntity<WhiteboardEventResponse> postWhiteboard(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody WhiteboardEventRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(sessionService.postWhiteboardEvent(sessionId, request, principal));
    }

    @GetMapping("/live-sessions/{sessionId}/whiteboard")
    @Operation(summary = "Fetch whiteboard events since a sequence number")
    public ResponseEntity<List<WhiteboardEventResponse>> listWhiteboard(
            @PathVariable UUID sessionId,
            @RequestParam(defaultValue = "0") long afterSequence,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(sessionService.listWhiteboardEvents(sessionId, afterSequence, principal));
    }

    @GetMapping("/live-sessions/{sessionId}/attendance")
    @Operation(summary = "Get session attendance summaries",
            description = "Instructors see all participants; students see only their own attendance record.")
    public ResponseEntity<List<AttendanceSummaryResponse>> listAttendance(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(attendanceService.listAttendance(sessionId, principal));
    }

    @PostMapping("/live-sessions/{sessionId}/recordings/start")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Start instructor-controlled recording for a live session")
    public ResponseEntity<RecordingResponse> startRecording(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(recordingService.startRecording(sessionId, principal));
    }

    @PostMapping(value = "/recordings/{recordingId}/stop", consumes = {MediaType.MULTIPART_FORM_DATA_VALUE, MediaType.APPLICATION_JSON_VALUE, MediaType.ALL_VALUE})
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Stop recording and run transcription + timestamped summarization")
    public ResponseEntity<RecordingResponse> stopRecording(
            @PathVariable UUID recordingId,
            @RequestPart(value = "audio", required = false) MultipartFile audio,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(recordingService.stopRecording(recordingId, audio, principal));
    }

    @GetMapping("/live-sessions/{sessionId}/recordings")
    @Operation(summary = "List recordings, transcripts, and timestamped summaries for a session")
    public ResponseEntity<List<RecordingResponse>> listRecordings(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(recordingService.listSessionRecordings(sessionId, principal));
    }

    @GetMapping("/recordings/{recordingId}")
    @Operation(summary = "Get a recording transcript and timestamped summary")
    public ResponseEntity<RecordingResponse> getRecording(
            @PathVariable UUID recordingId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(recordingService.getRecording(recordingId, principal));
    }
}
