package com.momyaz.ai.provider;

import com.momyaz.ai.repository.VectorSearchService.ScoredChunk;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "momyaz.ai.provider", havingValue = "fake", matchIfMissing = true)
public class FakeLlmProvider implements LlmProvider {

    @Override
    public String generateGroundedAnswer(String question, List<ScoredChunk> contextChunks) {
        if (contextChunks == null || contextChunks.isEmpty()) {
            return "There is insufficient evidence in the selected course materials to answer this question.";
        }
        ScoredChunk top = contextChunks.get(0);
        String snippet = top.content().length() > 280 ? top.content().substring(0, 280) + "..." : top.content();
        return "Based on the course material (" + top.filename() + ", " + top.locationLabel() + "): " + snippet;
    }

    @Override
    public HintOutput generateAssignmentHint(
            String assignmentTitle,
            String assignmentDescription,
            String studentQuestion,
            List<ScoredChunk> contextChunks) {
        String sourceHint = (contextChunks != null && !contextChunks.isEmpty())
                ? "Review " + contextChunks.get(0).filename() + " (" + contextChunks.get(0).locationLabel() + ") for the core concept."
                : "Re-read the assignment requirements and break the problem into smaller milestones.";
        String guidance = "Hint for \"" + assignmentTitle + "\" (no direct solution provided): "
                + "Focus on the underlying concepts related to your question (\"" + studentQuestion + "\"). "
                + sourceHint;
        List<String> steps = List.of(
                "Identify the inputs, constraints, and expected outputs defined in the assignment prompt.",
                "Connect each requirement to the definitions covered in the cited course material.",
                "Test your approach on a small example before writing your final submission."
        );
        return new HintOutput(guidance, steps);
    }

    @Override
    public List<GeneratedQuestion> generateQuizQuestions(
            String courseTitle,
            List<ScoredChunk> sourceChunks,
            int mcqCount,
            int shortAnswerCount) {
        List<GeneratedQuestion> questions = new ArrayList<>();
        if (sourceChunks == null || sourceChunks.isEmpty()) {
            return questions;
        }
        for (int i = 0; i < mcqCount; i++) {
            ScoredChunk chunk = sourceChunks.get(i % sourceChunks.size());
            String excerpt = firstSentence(chunk.content());
            questions.add(new GeneratedQuestion(
                    "MCQ",
                    "According to " + chunk.filename() + " (" + chunk.locationLabel() + "), which statement accurately reflects the course material? [Q" + (i + 1) + "]",
                    List.of(
                            excerpt,
                            "This topic is unrelated to " + courseTitle,
                            "No constraints apply under any circumstances",
                            "The opposite principle is always true"
                    ),
                    0,
                    null,
                    chunk.pageOrSlideNumber(),
                    chunk.materialId().toString()
            ));
        }
        for (int i = 0; i < shortAnswerCount; i++) {
            ScoredChunk chunk = sourceChunks.get((mcqCount + i) % sourceChunks.size());
            String excerpt = firstSentence(chunk.content());
            questions.add(new GeneratedQuestion(
                    "SHORT_ANSWER",
                    "Briefly explain the key concept presented in " + chunk.filename() + " (" + chunk.locationLabel() + "). [SA" + (i + 1) + "]",
                    null,
                    null,
                    "Expected answer should reference: " + excerpt,
                    chunk.pageOrSlideNumber(),
                    chunk.materialId().toString()
            ));
        }
        return questions;
    }

    @Override
    public TranscriptSummary summarizeTranscript(String sessionTitle, String transcriptText) {
        String preview = transcriptText != null && transcriptText.length() > 160
                ? transcriptText.substring(0, 160) + "..."
                : (transcriptText != null ? transcriptText : "Session recording processed.");
        return new TranscriptSummary(
                "Summary of live session \"" + sessionTitle + "\": " + preview,
                List.of(
                        "Reviewed core lecture objectives and definitions.",
                        "Discussed practical examples and answered student questions.",
                        "Highlighted upcoming assignment milestones."
                ),
                List.of(
                        new TimestampHighlight("00:00", "Introduction", "Session goals and agenda overview."),
                        new TimestampHighlight("05:00", "Core Concepts", "Main walkthrough based on course slides."),
                        new TimestampHighlight("12:00", "Q&A & Wrap-up", "Clarifications and next steps for students.")
                )
        );
    }

    private String firstSentence(String text) {
        String cleaned = text.replaceAll("\\s+", " ").trim();
        int idx = cleaned.indexOf('.');
        if (idx > 20 && idx < 180) {
            return cleaned.substring(0, idx + 1);
        }
        return cleaned.length() > 140 ? cleaned.substring(0, 140) + "..." : cleaned;
    }
}
