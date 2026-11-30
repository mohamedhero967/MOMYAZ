package com.momyaz.course.dto;

import com.momyaz.course.domain.Course;
import com.momyaz.course.domain.CourseMaterial;
import com.momyaz.course.domain.CourseModule;
import com.momyaz.course.domain.Enrollment;
import com.momyaz.course.domain.IndexingStatus;
import com.momyaz.course.domain.Lesson;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class CourseDtos {

    private CourseDtos() {}

    public record CreateCourseRequest(
            @Schema(example = "CS401") @NotBlank @Size(max = 32) String code,
            @Schema(example = "Distributed Systems") @NotBlank @Size(max = 255) String title,
            @Schema(example = "Consensus, replication, fault tolerance, and microservices.") String description,
            @Schema(description = "Required for ADMIN; ignored for INSTRUCTOR (defaults to self)") UUID instructorId,
            Boolean published
    ) {}

    public record UpdateCourseRequest(
            @Size(max = 255) String title,
            String description,
            Boolean published
    ) {}

    public record CourseResponse(
            UUID id,
            @Schema(example = "CS401") String code,
            @Schema(example = "Distributed Systems") String title,
            String description,
            UUID instructorId,
            @Schema(example = "Dr. Ahmed Hassan") String instructorName,
            boolean published,
            Instant createdAt
    ) {
        public static CourseResponse from(Course c) {
            return new CourseResponse(
                    c.getId(),
                    c.getCode(),
                    c.getTitle(),
                    c.getDescription(),
                    c.getInstructor().getId(),
                    c.getInstructor().getFullName(),
                    c.isPublished(),
                    c.getCreatedAt()
            );
        }
    }

    public record CreateModuleRequest(
            @Schema(example = "Week 1: Foundations") @NotBlank @Size(max = 255) String title,
            String description,
            Integer sortOrder
    ) {}

    public record ModuleResponse(
            UUID id,
            UUID courseId,
            String title,
            String description,
            int sortOrder,
            List<LessonResponse> lessons
    ) {
        public static ModuleResponse from(CourseModule m, List<LessonResponse> lessons) {
            return new ModuleResponse(m.getId(), m.getCourse().getId(), m.getTitle(), m.getDescription(), m.getSortOrder(), lessons);
        }
    }

    public record CreateLessonRequest(
            @Schema(example = "Lecture 1: CAP Theorem") @NotBlank @Size(max = 255) String title,
            String content,
            Integer sortOrder
    ) {}

    public record LessonResponse(
            UUID id,
            UUID moduleId,
            String title,
            String content,
            int sortOrder
    ) {
        public static LessonResponse from(Lesson l) {
            return new LessonResponse(l.getId(), l.getModule().getId(), l.getTitle(), l.getContent(), l.getSortOrder());
        }
    }

    public record EnrollStudentRequest(
            @NotNull UUID studentId
    ) {}

    public record EnrollmentResponse(
            UUID id,
            UUID courseId,
            UUID studentId,
            String studentName,
            String studentEmail,
            Instant enrolledAt
    ) {
        public static EnrollmentResponse from(Enrollment e) {
            return new EnrollmentResponse(
                    e.getId(),
                    e.getCourse().getId(),
                    e.getStudent().getId(),
                    e.getStudent().getFullName(),
                    e.getStudent().getEmail(),
                    e.getEnrolledAt()
            );
        }
    }

    public record MaterialResponse(
            UUID id,
            UUID courseId,
            UUID moduleId,
            UUID lessonId,
            String title,
            String originalFilename,
            String contentType,
            long fileSizeBytes,
            IndexingStatus indexingStatus,
            String indexingError,
            Instant indexedAt,
            int chunkCount,
            Instant createdAt
    ) {
        public static MaterialResponse from(CourseMaterial m) {
            return new MaterialResponse(
                    m.getId(),
                    m.getCourse().getId(),
                    m.getModule() != null ? m.getModule().getId() : null,
                    m.getLesson() != null ? m.getLesson().getId() : null,
                    m.getTitle(),
                    m.getOriginalFilename(),
                    m.getContentType(),
                    m.getFileSizeBytes(),
                    m.getIndexingStatus(),
                    m.getIndexingError(),
                    m.getIndexedAt(),
                    m.getChunkCount(),
                    m.getCreatedAt()
            );
        }
    }
}
