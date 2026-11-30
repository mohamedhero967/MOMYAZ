package com.momyaz.ai.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.config.MomyazProperties;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Real Google Gemini Embedding adapter (text-embedding-004, 768 dimensions).
 * Enable by setting AI_PROVIDER=gemini and GEMINI_API_KEY.
 */
@Component
@ConditionalOnProperty(name = "momyaz.ai.provider", havingValue = "gemini")
public class GeminiEmbeddingProvider implements EmbeddingProvider {

    private static final Logger log = LoggerFactory.getLogger(GeminiEmbeddingProvider.class);

    private final MomyazProperties properties;
    private final RestClient restClient;

    public GeminiEmbeddingProvider(MomyazProperties properties) {
        this.properties = properties;
        this.restClient = RestClient.builder().build();
    }

    @Override
    public float[] embed(String text) {
        MomyazProperties.Gemini cfg = properties.getAi().getGemini();
        if (cfg.getApiKey() == null || cfg.getApiKey().isBlank()) {
            throw ApiException.serviceUnavailable("AI_PROVIDER_UNAVAILABLE", "Gemini API key is not configured");
        }
        try {
            String url = cfg.getBaseUrl() + "/v1beta/models/" + cfg.getEmbeddingModel()
                    + ":embedContent?key=" + cfg.getApiKey();
            Map<String, Object> body = Map.of(
                    "model", "models/" + cfg.getEmbeddingModel(),
                    "content", Map.of("parts", List.of(Map.of("text", text)))
            );
            JsonNode response = restClient.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
            JsonNode values = response != null ? response.path("embedding").path("values") : null;
            if (values == null || !values.isArray() || values.isEmpty()) {
                throw new IllegalStateException("Empty embedding response from Gemini");
            }
            float[] result = new float[values.size()];
            for (int i = 0; i < values.size(); i++) {
                result[i] = (float) values.get(i).asDouble();
            }
            return result;
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Gemini embedding request failed: {}", ex.getMessage());
            throw ApiException.serviceUnavailable("AI_PROVIDER_UNAVAILABLE", "Gemini embedding service is currently unavailable");
        }
    }
}
