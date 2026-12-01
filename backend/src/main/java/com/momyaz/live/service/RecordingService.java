package com.momyaz.live.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.momyaz.ai.provider.LlmProvider;
import com.momyaz.ai.provider.LlmProvider.TranscriptSummary;
import com.momyaz.auth.domain.User;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.storage.StorageService;
import com.momyaz.course.service.CourseAccessService;
import com.momyaz.live.domain.*;
import com.momyaz.live.dto.LiveDtos.RecordingResponse;
import com.momyaz.live.provider.LiveKitProvider;
import com.momyaz.live.provider.TranscriptionProvider;
import com.momyaz.live.repository.LiveSessionRepository;
import com.momyaz.live.repository.SessionRecordingRepository;
import com.momyaz.notification.domain.NotificationType;
import com.momyaz.notification.service.NotificationService;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class RecordingService {

    private static final Logger log = LoggerFactory.getLogger(RecordingService.class);

    private final LiveSessionRepository sessionRepo;
    private final SessionRecordingRepository recordingRepo;
    private final UserRepository userRepo;
    private final CourseAccessService accessService;
    private final LiveKitProvider liveKitProvider;
    private final StorageService storageService;
    private final TranscriptionProvider transcriptionProvider;
    private final LlmProvider llmProvider;
    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;

    public RecordingService(
            LiveSessionRepository sessionRepo,
            SessionRecordingRepository recordingRepo,
            UserRepository userRepo,
            CourseAccessService accessService,
            LiveKitProvider liveKitProvider,
            StorageService storageService,
            TranscriptionProvider transcriptionProvider,
            LlmProvider llmProvider,
            NotificationService notificationService,
            ObjectMapper objectMapper) {
        this.sessionRepo = sessionRepo;
        this.recordingRepo = recordingRepo;
        this.userRepo = userRepo;
        this.accessService = accessService;
        this.liveKitProvider = liveKitProvider;
        this.storageService = storageService;
        this.transcriptionProvider = transcriptionProvider;
        this.llmProvider = llmProvider;
        this.notificationService = notificationService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public RecordingResponse startRecording(UUID sessionId, UserPrincipal actor) {
        LiveSession session = sessionRepo.findById(sessionId)
                .orElseThrow(() -> ApiException.notFound("Live session not found"));
        accessService.requireCanManageCourse(session.getCourse().getId(), actor);
        User starter = userRepo.findById(actor.getId())
                .orElseThrow(() -> ApiException.notFound("User not found"));

        // Idempotent guard: if an active recording already exists for this session, return it.
        var existingActive = recordingRepo.findFirstBySessionIdAndStatus(sessionId, RecordingStatus.RECORDING);
        if (existingActive.isPresent()) {
            return mapRecording(existingActive.get());
        }

        String egressId = liveKitProvider.startRecording(session.getRoomName());
        session.setRecordingEnabled(true);
        sessionRepo.save(session);

        SessionRecording recording = new SessionRecording();
        recording.setSession(session);
        recording.setStartedBy(starter);
        recording.setProviderEgressId(egressId);
        recording.setVideoIncluded(true);
        recording.setStatus(RecordingStatus.RECORDING);
        recording.setStartedAt(Instant.now());
        return mapRecording(recordingRepo.save(recording));
    }

    @Transactional
    public RecordingResponse stopRecording(UUID recordingId, MultipartFile optionalAudio, UserPrincipal actor) {
        SessionRecording rec = recordingRepo.findById(recordingId)
                .orElseThrow(() -> ApiException.notFound("Recording not found"));
        accessService.requireCanManageCourse(rec.getSession().getCourse().getId(), actor);

        // Idempotent guard: already finalized recordings return cleanly without re-stopping provider.
        if (rec.getStatus() == RecordingStatus.COMPLETED) {
            return mapRecording(rec);
        }

        if (rec.getProviderEgressId() != null) {
            liveKitProvider.stopRecording(rec.getProviderEgressId());
        }
        rec.setEndedAt(Instant.now());
        rec.setStatus(RecordingStatus.PROCESSING);

        String contentType = "audio/mpeg";
        if (optionalAudio != null && !optionalAudio.isEmpty()) {
            try {
                byte[] bytes = optionalAudio.getBytes();
                contentType = optionalAudio.getContentType() != null ? optionalAudio.getContentType() : "audio/mpeg";
                String key = "courses/" + rec.getSession().getCourse().getId()
                        + "/recordings/" + rec.getId() + "-" + optionalAudio.getOriginalFilename();
                storageService.putObject(key, bytes, contentType);
                rec.setAudioStorageKey(key);
            } catch (IOException ex) {
                throw ApiException.badRequest("Could not read uploaded audio file");
            }
        }
        rec = recordingRepo.save(rec);
        return processTranscriptionSyncOrAsync(rec.getId(), contentType, false);
    }

    @Async("momyazTaskExecutor")
    public void processRecordingAsync(UUID recordingId, String contentType) {
        processTranscriptionSyncOrAsync(recordingId, contentType, true);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public RecordingResponse processTranscriptionSyncOrAsync(UUID recordingId, String contentType, boolean async) {
        SessionRecording rec = recordingRepo.findById(recordingId)
                .orElseThrow(() -> ApiException.notFound("Recording not found"));
        try {
            byte[] audioBytes = rec.getAudioStorageKey() != null
                    ? storageService.getObject(rec.getAudioStorageKey())
                    : new byte[0];
            String transcript = transcriptionProvider.transcribeAudio(
                    rec.getSession().getTitle(), audioBytes, contentType);
            TranscriptSummary summary = llmProvider.summarizeTranscript(
                    rec.getSession().getTitle(), transcript);

            rec.setTranscriptText(transcript);
            rec.setSummaryJson(objectMapper.writeValueAsString(summary));
            rec.setStatus(RecordingStatus.COMPLETED);
            rec.setErrorMessage(null);
            rec = recordingRepo.save(rec);

            notificationService.notifyCourseStudents(
                    rec.getSession().getCourse().getId(),
                    NotificationType.RECORDING_SUMMARY_READY,
                    "Session summary ready: " + rec.getSession().getTitle(),
                    summary.overview(),
                    "RECORDING",
                    rec.getId()
            );
            return mapRecording(rec);
        } catch (Exception ex) {
            log.error("Recording transcription/summarization failed for {}: {}", recordingId, ex.getMessage());
            rec.setStatus(RecordingStatus.FAILED);
            rec.setErrorMessage(ex.getMessage());
            return mapRecording(recordingRepo.save(rec));
        }
    }

    @Transactional(readOnly = true)
    public List<RecordingResponse> listSessionRecordings(UUID sessionId, UserPrincipal actor) {
        LiveSession session = sessionRepo.findById(sessionId)
                .orElseThrow(() -> ApiException.notFound("Live session not found"));
        accessService.requireCanViewCourse(session.getCourse().getId(), actor);
        return recordingRepo.findBySessionIdOrderByStartedAtDesc(sessionId).stream()
                .map(this::mapRecording)
                .toList();
    }

    @Transactional(readOnly = true)
    public RecordingResponse getRecording(UUID recordingId, UserPrincipal actor) {
        SessionRecording rec = recordingRepo.findById(recordingId)
                .orElseThrow(() -> ApiException.notFound("Recording not found"));
        accessService.requireCanViewCourse(rec.getSession().getCourse().getId(), actor);
        return mapRecording(rec);
    }

    @Transactional
    public boolean handleEgressWebhook(String eventId, String egressId, String providerStatus, String outputUrl, String error) {
        if (eventId != null && recordingRepo.existsByWebhookEventId(eventId)) {
            return false;
        }
        SessionRecording rec = recordingRepo.findByProviderEgressId(egressId).orElse(null);
        if (rec == null) {
            return false;
        }
        rec.setWebhookEventId(eventId);
        if (outputUrl != null && !outputUrl.isBlank()) {
            rec.setOutputUrl(outputUrl);
        }
        if ("EGRESS_FAILED".equalsIgnoreCase(providerStatus) || "FAILED".equalsIgnoreCase(providerStatus)) {
            rec.setStatus(RecordingStatus.FAILED);
            rec.setErrorMessage(error != null ? error : "Provider egress failed");
            rec.setEndedAt(Instant.now());
        } else if ("EGRESS_COMPLETE".equalsIgnoreCase(providerStatus) || "COMPLETED".equalsIgnoreCase(providerStatus)) {
            if (rec.getEndedAt() == null) {
                rec.setEndedAt(Instant.now());
            }
            if (rec.getStatus() != RecordingStatus.COMPLETED) {
                rec.setStatus(RecordingStatus.COMPLETED);
            }
            rec.setErrorMessage(null);
        }
        recordingRepo.save(rec);
        return true;
    }

    private RecordingResponse mapRecording(SessionRecording rec) {
        TranscriptSummary summary = null;
        if (rec.getSummaryJson() != null && !rec.getSummaryJson().isBlank()) {
            try {
                summary = objectMapper.readValue(rec.getSummaryJson(), TranscriptSummary.class);
            } catch (Exception ignored) {
            }
        }
        return new RecordingResponse(
                rec.getId(), rec.getSession().getId(), rec.getProviderEgressId(),
                rec.getStatus(), rec.getOutputUrl(), rec.isVideoIncluded(),
                rec.getTranscriptText(), summary, rec.getErrorMessage(),
                rec.getStartedAt(), rec.getEndedAt()
        );
    }
}
