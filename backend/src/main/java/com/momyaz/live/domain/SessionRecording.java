package com.momyaz.live.domain;

import com.momyaz.auth.domain.User;
import com.momyaz.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "session_recordings")
public class SessionRecording extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false)
    private LiveSession session;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "started_by_id", nullable = false)
    private User startedBy;

    @Column(name = "provider_egress_id", length = 128)
    private String providerEgressId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private RecordingStatus status = RecordingStatus.RECORDING;

    @Column(name = "audio_storage_key", length = 500)
    private String audioStorageKey;

    @Column(name = "transcript_text", columnDefinition = "TEXT")
    private String transcriptText;

    @Column(name = "summary_json", columnDefinition = "TEXT")
    private String summaryJson;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "output_url", length = 1000)
    private String outputUrl;

    @Column(name = "video_included", nullable = false)
    private boolean videoIncluded = true;

    @Column(name = "webhook_event_id", length = 128)
    private String webhookEventId;

    public LiveSession getSession() { return session; }
    public void setSession(LiveSession session) { this.session = session; }
    public User getStartedBy() { return startedBy; }
    public void setStartedBy(User startedBy) { this.startedBy = startedBy; }
    public String getProviderEgressId() { return providerEgressId; }
    public void setProviderEgressId(String providerEgressId) { this.providerEgressId = providerEgressId; }
    public RecordingStatus getStatus() { return status; }
    public void setStatus(RecordingStatus status) { this.status = status; }
    public String getAudioStorageKey() { return audioStorageKey; }
    public void setAudioStorageKey(String audioStorageKey) { this.audioStorageKey = audioStorageKey; }
    public String getTranscriptText() { return transcriptText; }
    public void setTranscriptText(String transcriptText) { this.transcriptText = transcriptText; }
    public String getSummaryJson() { return summaryJson; }
    public void setSummaryJson(String summaryJson) { this.summaryJson = summaryJson; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public Instant getStartedAt() { return startedAt; }
    public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }
    public Instant getEndedAt() { return endedAt; }
    public void setEndedAt(Instant endedAt) { this.endedAt = endedAt; }
    public String getOutputUrl() { return outputUrl; }
    public void setOutputUrl(String outputUrl) { this.outputUrl = outputUrl; }
    public boolean isVideoIncluded() { return videoIncluded; }
    public void setVideoIncluded(boolean videoIncluded) { this.videoIncluded = videoIncluded; }
    public String getWebhookEventId() { return webhookEventId; }
    public void setWebhookEventId(String webhookEventId) { this.webhookEventId = webhookEventId; }
}
