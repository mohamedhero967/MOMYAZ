package com.momyaz.live.repository;

import com.momyaz.live.domain.RecordingStatus;
import com.momyaz.live.domain.SessionRecording;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SessionRecordingRepository extends JpaRepository<SessionRecording, UUID> {
    List<SessionRecording> findBySessionIdOrderByStartedAtDesc(UUID sessionId);
    Optional<SessionRecording> findByProviderEgressId(String providerEgressId);
    Optional<SessionRecording> findFirstBySessionIdAndStatus(UUID sessionId, RecordingStatus status);
    boolean existsByWebhookEventId(String webhookEventId);
}
