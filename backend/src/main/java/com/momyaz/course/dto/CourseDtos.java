package com.momyaz.course.dto;

import com.momyaz.course.domain.Course;
import com.momyaz.course.domain.CourseCategory;
import com.momyaz.course.domain.CourseMaterial;
import com.momyaz.course.domain.CourseModule;
import com.momyaz.course.domain.Enrollment;
import com.momyaz.course.domain.IndexingStatus;
import com.momyaz.course.domain.Lesson;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class CourseDtos {

    private CourseDtos() {}

    public record CategoryRequest(
            @Schema(example = "computer-science") @NotBlank @Size(max = 64) String slug,
            @Schema(example = "Computer Science") @NotBlank @Size(max = 128) String name,
            String description
    ) {}

    public record CategoryResponse(
            UUID id,
            String slug,
            String name,
            String description
    ) {
        public static CategoryResponse from(CourseCategory c) {
            return new CategoryResponse(c.getId(), c.getSlug(), c.getName(), c.getDescription());
        }
    }

    public record CreateCourseRequest(
            @Schema(example = "CS401") @NotBlank @Size(max = 32) String code,
            @Schema(example = "Distributed Systems") @NotBlank @Size(max = 255) String title,
            @Schema(example = "Consensus, replication, fault tolerance, and microservices.") String description,
            @Schema(description = "Required for ADMIN; ignored for INSTRUCTOR (defaults to self)") UUID instructorId,
            Boolean published,
            UUID categoryId,
            String thumbnailUrl,
            @DecimalMin("0.00") BigDecimal priceAmount,
            @Size(max = 8) String currency,
            @Size(max = 32) String difficulty,
            Integer estimatedDurationMinutes,
            String learningObjectives,
            String prerequisites,
            @Size(max = 32) String language,
            Boolean allowSubscriptionAccess
    ) {}

    public record UpdateCourseRequest(
            @Size(max = 255) String title,
            String description,
            Boolean published,
            UUID categoryId,
            String thumbnailUrl,
            @DecimalMin("0.00") BigDecimal priceAmount,
            @Size(max = 8) String currency,
            @Size(max = 32) String difficulty,
            Integer estimatedDurationMinutes,
            String learningObjectives,
            String prerequisites,
            @Size(max = 32) String language,
            Boolean allowSubscriptionAccess
    ) {}

    public record CourseResponse(
            UUID id,
            @Schema(example = "CS401") String code,
            @Schema(example = "Distributed Systems") String title,
            String description,
            UUID instructorId,
            @Schema(example = "Dr. Ahmed Hassan") String instructorName,
            boolean published,
            boolean archived,
            UUID categoryId,
            String categoryName,
            String thumbnailUrl,
            BigDecimal priceAmount,
            String currency,
            boolean paid,
            String difficulty,
            Integer estimatedDurationMinutes,
            String learningObjectives,
            String prerequisites,
            String language,
            boolean allowSubscriptionAccess,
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
                    c.isArchived(),
                    c.getCategory() != null ? c.getCategory().getId() : null,
                    c.getCategory() != null ? c.getCategory().getName() : null,
                    c.getThumbnailUrl(),
                    c.getPriceAmount(),
                    c.getCurrency(),
                    c.isPaid(),
                    c.getDifficulty(),
                    c.getEstimatedDurationMinutes(),
                    c.getLearningObjectives(),
                    c.getPrerequisites(),
                    c.getLanguage(),
                    c.isAllowSubscriptionAccess(),
                    c.getCreatedAt()
            );
        }
    }

    public record CatalogCourseResponse(
            UUID id,
            String code,
            String title,
            String description,
            UUID instructorId,
            String instructorName,
            UUID categoryId,
            String categoryName,
            String thumbnailUrl,
            BigDecimal priceAmount,
            String currency,
            boolean paid,
            String difficulty,
            Integer estimatedDurationMinutes,
            String learningObjectives,
            String prerequisites,
            String language,
            boolean allowSubscriptionAccess,
            long moduleCount,
            long lessonCount,
            long enrolledCount,
            Double averageRating,
            long reviewCount
    ) {}

    public record CreateModuleRequest(
            @Schema(example = "Week 1: Foundations") @NotBlank @Size(max = 255) String title,
            String description,
            Integer sortOrder
    ) {}

    public record UpdateModuleRequest(
            @Size(max = 255) String title,
            String description,
            Integer sortOrder
    ) {}

    public record ReorderIdsRequest(
            @Schema(description = "Ordered list of IDs representing the new display order")
            @NotEmpty List<UUID> orderedIds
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

    public record UpdateLessonRequest(
            @Size(max = 255) String title,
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
            String courseCode,
            String courseTitle,
            UUID studentId,
            String studentName,
            String studentEmail,
            String source,
            Instant enrolledAt
    ) {
        public static EnrollmentResponse from(Enrollment e) {
            return new EnrollmentResponse(
                    e.getId(),
                    e.getCourse().getId(),
                    e.getCourse().getCode(),
                    e.getCourse().getTitle(),
                    e.getStudent().getId(),
                    e.getStudent().getFullName(),
                    e.getStudent().getEmail(),
                    e.getSource(),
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

    public record ReassignInstructorRequest(@NotNull UUID instructorId) {}
    public record CourseStatusRequest(@NotNull Boolean published) {}
}
