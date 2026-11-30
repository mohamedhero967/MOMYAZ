package com.momyaz.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

public final class CourseAiDtos {

    private CourseAiDtos() {}

    public record AskCourseAiRequest(
            @Schema(example = "How does Raft elect a new leader?")
            @NotBlank @Size(max = 2000) String question,
            @Schema(description = "Optional subset of material IDs within this course to restrict retrieval")
            List<UUID> materialIds,
            @Schema(example = "4") Integer topK
    ) {}

    public record CitationDto(
            UUID materialId,
            @Schema(example = "lecture-01-consensus.pdf") String filename,
            @Schema(example = "2") int pageOrSlideNumber,
            @Schema(example = "Page 2") String locationLabel,
            String excerpt,
            double similarityScore
    ) {}

    public record AskCourseAiResponse(
            @Schema(example = "true") boolean sufficientEvidence,
            String answer,
            List<CitationDto> citations
    ) {}

    public record AssignmentHintRequest(
            @NotNull UUID assignmentId,
            @Schema(example = "I am stuck on how to handle split votes during leader election.")
            @NotBlank @Size(max = 2000) String question
    ) {}

    public record AssignmentHintResponse(
            UUID assignmentId,
            @Schema(example = "true") boolean answerKeyWithheld,
            String guidance,
            List<String> nextSteps,
            List<CitationDto> citations
    ) {}
}
