package com.momyaz.ai.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.momyaz.ai.repository.VectorSearchService.ScoredChunk;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.config.MomyazProperties;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Real Google Gemini text generation adapter for grounded RAG, assignment hints,
 * quiz draft generation, and lecture transcript summarization.
 */
@Component
@ConditionalOnProperty(name = "momyaz.ai.provider", havingValue = "gemini")
public class GeminiLlmProvider implements LlmProvider {

    private static final Logger log = LoggerFactory.getLogger(GeminiLlmProvider.class);

    private final MomyazProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public GeminiLlmProvider(MomyazProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClient = RestClient.builder().build();
    }

    @Override
    public String generateGroundedAnswer(String question, List<ScoredChunk> contextChunks) {
        String context = formatContext(contextChunks);
        String prompt = """
                You are the MOMYAZ course study tutor. Answer the student's question using ONLY the provided course excerpts.
                If the excerpts do not contain enough information, clearly state that there is insufficient evidence.
                Cite filenames and page/slide numbers in your explanation.

                COURSE EXCERPTS:
                %s

                STUDENT QUESTION:
                %s
                """.formatted(context, question);
        return callGemini(prompt);
    }

    @Override
    public HintOutput generateAssignmentHint(
            String assignmentTitle,
            String assignmentDescription,
            String studentQuestion,
            List<ScoredChunk> contextChunks) {
        String prompt = """
                You are a Socratic academic tutor for MOMYAZ.
                NEVER give a direct answer key, final code solution, or completed homework text.
                Provide conceptual guidance and 3 concrete study steps for the assignment.
                Assignment: %s
                Description: %s
                Relevant excerpts: %s
                Student question: %s
                """.formatted(assignmentTitle, assignmentDescription, formatContext(contextChunks), studentQuestion);
        String text = callGemini(prompt);
        return new HintOutput(text, List.of(
                "Review the cited course concepts.",
                "Outline your reasoning before writing the final solution.",
                "Verify edge cases against the assignment rubric."
        ));
    }

    @Override
    public List<GeneratedQuestion> generateQuizQuestions(
            String courseTitle,
            List<ScoredChunk> sourceChunks,
            int mcqCount,
            int shortAnswerCount) {
        String prompt = """
                Generate a JSON array of %d MCQ questions and %d SHORT_ANSWER questions for course "%s"
                grounded ONLY in the excerpts below. Return ONLY valid JSON array with objects:
                {"type":"MCQ|SHORT_ANSWER","prompt":"...","options":["A","B","C","D"],"correctOptionIndex":0,"modelAnswer":"..."}
                EXCERPTS:
                %s
                """.formatted(mcqCount, shortAnswerCount, courseTitle, formatContext(sourceChunks));
        String raw = callGemini(prompt).trim();
        try {
            int start = raw.indexOf('[');
            int end = raw.lastIndexOf(']');
            String json = (start >= 0 && end > start) ? raw.substring(start, end + 1) : raw;
            JsonNode arr = objectMapper.readTree(json);
            List<GeneratedQuestion> out = new ArrayList<>();
            int idx = 0;
            for (JsonNode n : arr) {
                ScoredChunk src = sourceChunks.get(idx % sourceChunks.size());
                List<String> opts = null;
                if (n.has("options") && n.get("options").isArray()) {
                    opts = new ArrayList<>();
                    for (JsonNode o : n.get("options")) {
                        opts.add(o.asText());
                    }
                }
                out.add(new GeneratedQuestion(
                        n.path("type").asText("MCQ"),
                        n.path("prompt").asText(),
                        opts,
                        n.hasNonNull("correctOptionIndex") ? n.get("correctOptionIndex").asInt() : null,
                        n.hasNonNull("modelAnswer") ? n.get("modelAnswer").asText() : null,
                        src.pageOrSlideNumber(),
                        src.materialId().toString()
                ));
                idx++;
            }
            return out;
        } catch (Exception ex) {
            log.warn("Failed to parse Gemini quiz JSON, falling back to structured draft: {}", ex.getMessage());
            return new FakeLlmProvider().generateQuizQuestions(courseTitle, sourceChunks, mcqCount, shortAnswerCount);
        }
    }

    @Override
    public TranscriptSummary summarizeTranscript(String sessionTitle, String transcriptText) {
        String prompt = """
                Summarize the lecture transcript for "%s". Provide a concise overview and key takeaways.
                TRANSCRIPT:
                %s
                """.formatted(sessionTitle, transcriptText);
        String text = callGemini(prompt);
        return new TranscriptSummary(
                text,
                List.of("Generated via Gemini from session transcript"),
                List.of(new TimestampHighlight("00:00", sessionTitle, text.length() > 180 ? text.substring(0, 180) : text))
        );
    }

    private String callGemini(String prompt) {
        MomyazProperties.Gemini cfg = properties.getAi().getGemini();
        if (cfg.getApiKey() == null || cfg.getApiKey().isBlank()) {
            throw ApiException.serviceUnavailable("AI_PROVIDER_UNAVAILABLE", "Gemini API key is not configured");
        }
        try {
            String url = cfg.getBaseUrl() + "/v1beta/models/" + cfg.getGenerationModel()
                    + ":generateContent?key=" + cfg.getApiKey();
            Map<String, Object> body = Map.of(
                    "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt))))
            );
            JsonNode response = restClient.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
            return response.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText();
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Gemini generation failed: {}", ex.getMessage());
            throw ApiException.serviceUnavailable("AI_PROVIDER_UNAVAILABLE", "Gemini AI service is currently unavailable");
        }
    }

    private String formatContext(List<ScoredChunk> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return "(none)";
        }
        return chunks.stream()
                .map(c -> "[" + c.filename() + " | " + c.locationLabel() + "]\n" + c.content())
                .collect(Collectors.joining("\n\n"));
    }
}
