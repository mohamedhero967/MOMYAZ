package com.momyaz.ai.provider;

import com.momyaz.ai.repository.VectorSearchService.ScoredChunk;
import java.util.List;

public interface LlmProvider {

    String generateGroundedAnswer(String question, List<ScoredChunk> contextChunks);

    HintOutput generateAssignmentHint(String assignmentTitle, String assignmentDescription, String studentQuestion, List<ScoredChunk> contextChunks);

    List<GeneratedQuestion> generateQuizQuestions(String courseTitle, List<ScoredChunk> sourceChunks, int mcqCount, int shortAnswerCount);

    TranscriptSummary summarizeTranscript(String sessionTitle, String transcriptText);

    record HintOutput(String guidance, List<String> nextSteps) {}

    record GeneratedQuestion(
            String type,
            String prompt,
            List<String> options,
            Integer correctOptionIndex,
            String modelAnswer,
            int sourcePageOrSlide,
            String sourceMaterialId
    ) {}

    record TranscriptSummary(
            String overview,
            List<String> keyTakeaways,
            List<TimestampHighlight> timestamps
    ) {}

    record TimestampHighlight(String timestamp, String topic, String summary) {}
}
