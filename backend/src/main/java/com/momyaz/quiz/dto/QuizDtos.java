package com.momyaz.quiz.dto;

import com.momyaz.quiz.domain.AttemptStatus;
import com.momyaz.quiz.domain.QuestionType;
import com.momyaz.quiz.domain.QuizStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class QuizDtos {

    private QuizDtos() {}

    public record GenerateQuizRequest(
            @Schema(example = "Week 1 Consensus Checkpoint Quiz")
            @NotBlank String title,
            String description,
            @NotEmpty List<UUID> materialIds,
            @Min(0) @Max(20) int mcqCount,
            @Min(0) @Max(10) int shortAnswerCount,
            @Min(1) @Max(180) Integer timeLimitMinutes
    ) {}

    public record EditableQuestionRequest(
            @NotNull QuestionType questionType,
            @NotBlank String prompt,
            List<String> options,
            Integer correctOptionIndex,
            String modelAnswer,
            @DecimalMin("0.50") BigDecimal points,
            UUID sourceMaterialId,
            Integer sourcePageOrSlide
    ) {}

    public record UpdateQuizRequest(
            @NotBlank String title,
            String description,
            Integer timeLimitMinutes,
            @NotEmpty @Valid List<EditableQuestionRequest> questions
    ) {}

    public record QuizSummaryResponse(
            UUID id,
            UUID courseId,
            String title,
            String description,
            QuizStatus status,
            Integer timeLimitMinutes,
            Instant publishedAt,
            Instant createdAt
    ) {}

    public record QuizQuestionResponse(
            UUID id,
            int sortOrder,
            QuestionType questionType,
            String prompt,
            List<String> options,
            @Schema(description = "Null for students during attempts; visible only to instructors/admins")
            Integer correctOptionIndex,
            @Schema(description = "Null for students during attempts; visible only to instructors/admins")
            String modelAnswer,
            BigDecimal points,
            UUID sourceMaterialId,
            Integer sourcePageOrSlide
    ) {}

    public record QuizDetailResponse(
            UUID id,
            UUID courseId,
            String title,
            String description,
            QuizStatus status,
            Integer timeLimitMinutes,
            Instant publishedAt,
            List<QuizQuestionResponse> questions
    ) {}

    public record SubmitAnswerItem(
            @NotNull UUID questionId,
            Integer selectedOptionIndex,
            String shortAnswerText
    ) {}

    public record SubmitAttemptRequest(
            @NotEmpty @Valid List<SubmitAnswerItem> answers
    ) {}

    public record ReviewShortAnswerItem(
            @NotNull UUID questionId,
            @NotNull @DecimalMin("0.00") BigDecimal pointsAwarded,
            String instructorFeedback
    ) {}

    public record ReviewAttemptRequest(
            @NotEmpty @Valid List<ReviewShortAnswerItem> reviews
    ) {}

    public record AttemptAnswerResponse(
            UUID questionId,
            QuestionType questionType,
            Integer selectedOptionIndex,
            String shortAnswerText,
            BigDecimal pointsAwarded,
            String instructorFeedback,
            boolean needsReview
    ) {}

    public record AttemptResponse(
            UUID id,
            UUID quizId,
            UUID studentId,
            String studentName,
            AttemptStatus status,
            Instant startedAt,
            Instant expiresAt,
            Instant submittedAt,
            BigDecimal autoScore,
            BigDecimal manualScore,
            BigDecimal totalScore,
            BigDecimal maxScore,
            List<QuizQuestionResponse> questions,
            List<AttemptAnswerResponse> answers
    ) {}
}
