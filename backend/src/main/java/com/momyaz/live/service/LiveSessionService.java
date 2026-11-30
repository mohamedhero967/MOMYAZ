package com.momyaz.live.service;

import com.momyaz.auth.domain.User;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.api.PageResponse;
import com.momyaz.course.domain.Course;
import com.momyaz.course.service.CourseAccessService;
import com.momyaz.live.domain.*;
import com.momyaz.live.dto.LiveDtos.*;
import com.momyaz.live.provider.LiveKitProvider;
import com.momyaz.live.repository.*;
import com.momyaz.notification.domain.NotificationType;
import com.momyaz.notification.service.NotificationService;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LiveSessionService {

    private final LiveSessionRepository sessionRepo;
    private final LiveChatMessageRepository chatRepo;
    private final WhiteboardEventRepository whiteboardRepo;
    private final UserRepository userRepo;
    private final CourseAccessService accessService;
    private final LiveKitProvider liveKitProvider;
    private final NotificationService notificationService;

    public LiveSessionService(
            LiveSessionRepository sessionRepo,
            LiveChatMessageRepository chatRepo,
            WhiteboardEventRepository whiteboardRepo,
            UserRepository userRepo,
            CourseAccessService accessService,
            LiveKitProvider liveKitProvider,
            NotificationService notificationService) {
        this.sessionRepo = sessionRepo;
        this.chatRepo = chatRepo;
        this.whiteboardRepo = whiteboardRepo;
        this.userRepo = userRepo;
        this.accessService = accessService;
        this.liveKitProvider = liveKitProvider;
        this.notificationService = notificationService;
    }

    @Transactional
    public LiveSessionResponse scheduleSession(UUID courseId, ScheduleSessionRequest req, UserPrincipal actor) {
        Course course = accessService.requireCanManageCourse(courseId, actor);
        if (!req.scheduledEndAt().isAfter(req.scheduledStartAt())) {
            throw ApiException.badRequest("scheduledEndAt must be after scheduledStartAt");
        }
        User host = userRepo.findById(actor.getId())
                .orElseThrow(() -> ApiException.notFound("Host user not found"));

        LiveSession session = new LiveSession();
        session.setCourse(course);
        session.setHost(host);
        session.setTitle(req.title().trim());
        session.setDescription(req.description());
        session.setRoomName("momyaz-" + course.getCode().toLowerCase(Locale.ROOT) + "-" + UUID.randomUUID().toString().substring(0, 8));
        session.setScheduledStartAt(req.scheduledStartAt());
        session.setScheduledEndAt(req.scheduledEndAt());
        session.setStatus(LiveSessionStatus.SCHEDULED);
        session.setAllowStudentScreenShare(Boolean.TRUE.equals(req.allowStudentScreenShare()));
        session = sessionRepo.save(session);

        notificationService.notifyCourseStudents(
                courseId,
                NotificationType.LIVE_SESSION_SCHEDULED,
                "Live class scheduled: " + session.getTitle(),
                "Starts at " + session.getScheduledStartAt(),
                "LIVE_SESSION",
                session.getId()
        );
        return LiveSessionResponse.from(session);
    }

    @Transactional(readOnly = true)
    public PageResponse<LiveSessionResponse> listCourseSessions(UUID courseId, UserPrincipal actor, Pageable pageable) {
        accessService.requireCanViewCourse(courseId, actor);
        return PageResponse.from(sessionRepo.findByCourseId(courseId, pageable).map(LiveSessionResponse::from));
    }

    @Transactional(readOnly = true)
    public LiveSessionResponse getSession(UUID sessionId, UserPrincipal actor) {
        LiveSession session = getSessionOrThrow(sessionId);
        accessService.requireCanViewCourse(session.getCourse().getId(), actor);
        return LiveSessionResponse.from(session);
    }

    @Transactional
    public LiveSessionResponse startSession(UUID sessionId, UserPrincipal actor) {
        LiveSession session = getSessionOrThrow(sessionId);
        accessService.requireCanManageCourse(session.getCourse().getId(), actor);
        if (session.getStatus() == LiveSessionStatus.ENDED || session.getStatus() == LiveSessionStatus.CANCELLED) {
            throw ApiException.conflict("Session cannot be started in status " + session.getStatus());
        }
        session.setStatus(LiveSessionStatus.LIVE);
        if (session.getStartedAt() == null) {
            session.setStartedAt(Instant.now());
        }
        session = sessionRepo.save(session);

        notificationService.notifyCourseStudents(
                session.getCourse().getId(),
                NotificationType.LIVE_SESSION_STARTED,
                "Live class is now LIVE: " + session.getTitle(),
                "Join the classroom in " + session.getCourse().getCode(),
                "LIVE_SESSION",
                session.getId()
        );
        return LiveSessionResponse.from(session);
    }

    @Transactional
    public LiveSessionResponse endSession(UUID sessionId, UserPrincipal actor) {
        LiveSession session = getSessionOrThrow(sessionId);
        accessService.requireCanManageCourse(session.getCourse().getId(), actor);
        session.setStatus(LiveSessionStatus.ENDED);
        session.setEndedAt(Instant.now());
        return LiveSessionResponse.from(sessionRepo.save(session));
    }

    @Transactional(readOnly = true)
    public JoinTokenResponse createJoinToken(UUID sessionId, UserPrincipal actor) {
        LiveSession session = getSessionOrThrow(sessionId);
        Course course = accessService.requireCanViewCourse(session.getCourse().getId(), actor);
        if (session.getStatus() == LiveSessionStatus.CANCELLED || session.getStatus() == LiveSessionStatus.ENDED) {
            throw ApiException.conflict("Live session is no longer active");
        }
        User user = userRepo.findById(actor.getId())
                .orElseThrow(() -> ApiException.notFound("User not found"));
        boolean isHost = accessService.canManageCourse(course, actor);
        boolean canScreenShare = isHost || session.isAllowStudentScreenShare();

        LiveKitProvider.RoomToken rt = liveKitProvider.createRoomToken(
                session.getRoomName(),
                user.getId().toString(),
                user.getFullName(),
                isHost,
                canScreenShare);

        return new JoinTokenResponse(
                session.getId(), rt.roomName(), rt.wsUrl(), rt.token(),
                rt.host(), rt.canScreenShare(), rt.providerMode());
    }

    @Transactional
    public void moderateParticipant(UUID sessionId, ModerationActionRequest req, UserPrincipal actor) {
        LiveSession session = getSessionOrThrow(sessionId);
        accessService.requireCanManageCourse(session.getCourse().getId(), actor);
        String action = req.action().trim().toUpperCase(Locale.ROOT);
        switch (action) {
            case "MUTE" -> liveKitProvider.muteParticipant(session.getRoomName(), req.targetUserId().toString());
            case "REMOVE" -> liveKitProvider.removeParticipant(session.getRoomName(), req.targetUserId().toString());
            default -> throw ApiException.badRequest("Unsupported moderation action. Use MUTE or REMOVE");
        }
    }

    @Transactional
    public LiveSessionResponse updateScreenSharePolicy(UUID sessionId, ScreenSharePolicyRequest req, UserPrincipal actor) {
        LiveSession session = getSessionOrThrow(sessionId);
        accessService.requireCanManageCourse(session.getCourse().getId(), actor);
        session.setAllowStudentScreenShare(req.allowStudentScreenShare());
        return LiveSessionResponse.from(sessionRepo.save(session));
    }

    @Transactional
    public ChatMessageResponse postChatMessage(UUID sessionId, ChatMessageRequest req, UserPrincipal actor) {
        LiveSession session = getSessionOrThrow(sessionId);
        accessService.requireCanViewCourse(session.getCourse().getId(), actor);
        User sender = userRepo.findById(actor.getId())
                .orElseThrow(() -> ApiException.notFound("User not found"));
        LiveChatMessage msg = new LiveChatMessage();
        msg.setSession(session);
        msg.setSender(sender);
        msg.setMessage(req.message().trim());
        return ChatMessageResponse.from(chatRepo.save(msg));
    }

    @Transactional(readOnly = true)
    public PageResponse<ChatMessageResponse> listChatMessages(UUID sessionId, UserPrincipal actor, Pageable pageable) {
        LiveSession session = getSessionOrThrow(sessionId);
        accessService.requireCanViewCourse(session.getCourse().getId(), actor);
        return PageResponse.from(chatRepo.findBySessionIdOrderByCreatedAtAsc(sessionId, pageable)
                .map(ChatMessageResponse::from));
    }

    @Transactional
    public WhiteboardEventResponse postWhiteboardEvent(UUID sessionId, WhiteboardEventRequest req, UserPrincipal actor) {
        LiveSession session = getSessionOrThrow(sessionId);
        accessService.requireCanViewCourse(session.getCourse().getId(), actor);
        User author = userRepo.findById(actor.getId())
                .orElseThrow(() -> ApiException.notFound("User not found"));
        long nextSeq = whiteboardRepo.findMaxSequenceNumber(sessionId) + 1;
        WhiteboardEvent ev = new WhiteboardEvent();
        ev.setSession(session);
        ev.setAuthor(author);
        ev.setEventType(req.eventType().trim());
        ev.setPayloadJson(req.payloadJson());
        ev.setSequenceNumber(nextSeq);
        return WhiteboardEventResponse.from(whiteboardRepo.save(ev));
    }

    @Transactional(readOnly = true)
    public List<WhiteboardEventResponse> listWhiteboardEvents(UUID sessionId, long afterSequence, UserPrincipal actor) {
        LiveSession session = getSessionOrThrow(sessionId);
        accessService.requireCanViewCourse(session.getCourse().getId(), actor);
        return whiteboardRepo
                .findBySessionIdAndSequenceNumberGreaterThanOrderBySequenceNumberAsc(sessionId, afterSequence)
                .stream()
                .map(WhiteboardEventResponse::from)
                .toList();
    }

    public LiveSession getSessionOrThrow(UUID sessionId) {
        return sessionRepo.findById(sessionId)
                .orElseThrow(() -> ApiException.notFound("Live session not found"));
    }
}
