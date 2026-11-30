package com.momyaz.live.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.config.MomyazProperties;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Audio transcription adapter using Google Gemini multimodal input.
 * Enable by setting TRANSCRIPTION_PROVIDER=gemini and GEMINI_API_KEY.
 */
@Component
@ConditionalOnProperty(name = "momyaz.transcription.provider", havingValue = "gemini")
public class GeminiTranscriptionProvider implements TranscriptionProvider {

    private static final Logger log = LoggerFactory.getLogger(GeminiTranscriptionProvider.class);

    private final MomyazProperties properties;
    private final RestClient restClient;

    public GeminiTranscriptionProvider(MomyazProperties properties) {
        this.properties = properties;
        this.restClient = RestClient.builder().build();
    }

    @Override
    public String transcribeAudio(String sessionTitle, byte[] audioBytes, String contentType) {
        MomyazProperties.Gemini cfg = properties.getAi().getGemini();
        if (cfg.getApiKey() == null || cfg.getApiKey().isBlank()) {
            throw ApiException.serviceUnavailable("TRANSCRIPTION_UNAVAILABLE", "Gemini API key is not configured for transcription");
        }
        try {
            String url = cfg.getBaseUrl() + "/v1beta/models/" + cfg.getGenerationModel()
                    + ":generateContent?key=" + cfg.getApiKey();
            String mime = (contentType != null && !contentType.isBlank()) ? contentType : "audio/mpeg";
            Map<String, Object> body = Map.of(
                    "contents", List.of(Map.of("parts", List.of(
                            Map.of("text", "Transcribe this lecture audio accurately with [MM:SS] timestamps."),
                            Map.of("inlineData", Map.of(
                                    "mimeType", mime,
                                    "data", Base64.getEncoder().encodeToString(audioBytes)
                            ))
                    )))
            );
            JsonNode res = restClient.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
            return res.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText();
        } catch (Exception ex) {
            log.error("Gemini transcription failed: {}", ex.getMessage());
            throw ApiException.serviceUnavailable("TRANSCRIPTION_UNAVAILABLE", "Audio transcription provider is currently unavailable");
        }
    }
}
