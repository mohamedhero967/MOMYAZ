package com.momyaz.live.provider;

import java.nio.charset.StandardCharsets;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "momyaz.transcription.provider", havingValue = "fake", matchIfMissing = true)
public class FakeTranscriptionProvider implements TranscriptionProvider {

    @Override
    public String transcribeAudio(String sessionTitle, byte[] audioBytes, String contentType) {
        if (audioBytes != null && audioBytes.length > 0 && contentType != null && contentType.startsWith("text/")) {
            return new String(audioBytes, StandardCharsets.UTF_8);
        }
        return "[00:00] Welcome to " + sessionTitle + ". Today we cover the core concepts from the course slides. "
                + "[05:00] Remember how state replication and consensus maintain fault tolerance across nodes. "
                + "[12:00] Please review the published assignment and submit your first revision before the deadline.";
    }
}
