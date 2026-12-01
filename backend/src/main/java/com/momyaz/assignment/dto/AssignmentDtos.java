package com.momyaz.assignment.dto;

import com.momyaz.assignment.domain.Assignment;
import com.momyaz.assignment.domain.Submission;
import com.momyaz.assignment.domain.SubmissionRevision;
import com.momyaz.assignment.domain.SubmissionStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AssignmentDtos {

    private AssignmentDtos() {}

    public record CreateAssignmentRequest(
            @Schema(example = "Homework 1: Consensus Protocols")
            @NotBlank @Size(max = 255) String title,
            @Schema(example = "Submit a short design note and source archive.")
            String description,
            @Schema(example = "2026-12-20T23:59:00Z")
            @NotNull Instant dueAt,
            @Schema(example = "100.00")
            @DecimalMin("1.00") BigDecimal maxScore,
            Boolean published,
            Boolean allowLateSubmissions,
            @Min(0) @Max(100) Integer latePenaltyPercent,
            Boolean allowRevisions,
            @Min(1) @Max(20) Integer maxRevisions
    ) {}

    public record AssignmentResponse(
            UUID id,
            UUID courseId,
            String title,
            String description,
            Instant dueAt,
            BigDecimal maxScore,
            boolean published,
            boolean allowLateSubmissions,
            int latePenaltyPercent,
            boolean allowRevisions,
            int maxRevisions,
            Instant createdAt
    ) {
        public static AssignmentResponse from(Assignment item) {
            return new AssignmentResponse(
                    item.getId(),
                    item.getCourse().getId(),
                    item.getTitle(),
                    item.getDescription(),
                    item.getDueAt(),
                    item.getMaxScore(),
                    item.isPublished(),
                    item.isAllowLateSubmissions(),
                    item.getLatePenaltyPercent(),
                    item.isAllowRevisions(),
                    item.getMaxRevisions(),
                    item.getCreatedAt()
            );
        }
    }

    public record SubmissionRevisionResponse(
            UUID id,
            int revisionNumber,
            String originalFilename,
            String contentType,
            long fileSizeBytes,
            String notes,
            boolean late,
            Instant submittedAt
    ) {
        public static SubmissionRevisionResponse from(SubmissionRevision rev) {
            return new SubmissionRevisionResponse(
                    rev.getId(),
                    rev.getRevisionNumber(),
                    rev.getOriginalFilename(),
                    rev.getContentType(),
                    rev.getFileSizeBytes(),
                    rev.getNotes(),
                    rev.isLate(),
                    rev.getSubmittedAt()
            );
        }
    }

    public record SubmissionResponse(
            UUID id,
            UUID assignmentId,
            UUID studentId,
            String studentName,
            String studentEmail,
            SubmissionStatus status,
            int currentRevisionNumber,
            Instant submittedAt,
            boolean late,
            BigDecimal score,
            BigDecimal rawScore,
            int latePenaltyAppliedPercent,
            String feedback,
            UUID gradedById,
            Instant gradedAt,
            List<SubmissionRevisionResponse> revisions
    ) {
        public static SubmissionResponse from(Submission sub, List<SubmissionRevisionResponse> revisions) {
            return new SubmissionResponse(
                    sub.getId(),
                    sub.getAssignment().getId(),
                    sub.getStudent().getId(),
                    sub.getStudent().getFullName(),
                    sub.getStudent().getEmail(),
                    sub.getStatus(),
                    sub.getCurrentRevisionNumber(),
                    sub.getSubmittedAt(),
                    sub.isLate(),
                    sub.getScore(),
                    sub.getRawScore(),
                    sub.getLatePenaltyAppliedPercent(),
                    sub.getFeedback(),
                    sub.getGradedBy() != null ? sub.getGradedBy().getId() : null,
                    sub.getGradedAt(),
                    revisions
            );
        }
    }

    public record GradeSubmissionRequest(
            @Schema(example = "94.00")
            @NotNull @DecimalMin("0.00") BigDecimal score,
            @Schema(example = "Clear structure and solid test cases.")
            @NotBlank @Size(max = 4000) String feedback
    ) {}
}
