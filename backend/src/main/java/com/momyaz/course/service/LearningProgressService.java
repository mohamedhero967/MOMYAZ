package com.momyaz.course.service;

import com.momyaz.auth.domain.User;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.api.PageResponse;
import com.momyaz.course.domain.*;
import com.momyaz.course.dto.CourseDtos.EnrollmentResponse;
import com.momyaz.course.repository.*;
import java.time.Instant;
import java.util.*;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LearningProgressService {

    private final CourseAccessService accessService;
    private final LessonRepository lessonRepo;
    private final LessonProgressRepository progressRepo;
    private final EnrollmentRepository enrollmentRepo;
    private final UserRepository userRepo;

    public LearningProgressService(
            CourseAccessService accessService,
            LessonRepository lessonRepo,
            LessonProgressRepository progressRepo,
            EnrollmentRepository enrollmentRepo,
            UserRepository userRepo) {
        this.accessService = accessService;
        this.lessonRepo = lessonRepo;
        this.progressRepo = progressRepo;
        this.enrollmentRepo = enrollmentRepo;
        this.userRepo = userRepo;
    }

    @Transactional
    public LessonProgressItem markLessonComplete(UUID courseId, UUID lessonId, UserPrincipal principal) {
        return upsertProgress(courseId, lessonId, true, null, principal);
    }

    @Transactional
    public LessonProgressItem updateLessonProgress(UUID courseId, UUID lessonId, Boolean completed, Integer videoPositionSeconds, UserPrincipal principal) {
        return upsertProgress(courseId, lessonId, completed, videoPositionSeconds, principal);
    }

    private LessonProgressItem upsertProgress(UUID courseId, UUID lessonId, Boolean completed, Integer videoPos, UserPrincipal principal) {
        Course course = accessService.requireCanViewCourse(courseId, principal);
        Lesson lesson = lessonRepo.findById(lessonId)
                .orElseThrow(() -> ApiException.notFound("Lesson not found"));
        if (!lesson.getModule().getCourse().getId().equals(courseId)) {
            throw ApiException.badRequest("Lesson does not belong to the specified course");
        }
        if (videoPos != null && videoPos < 0) {
            throw ApiException.badRequest("videoPositionSeconds must be >= 0");
        }

        User student = userRepo.findById(principal.getId())
                .orElseThrow(() -> ApiException.notFound("User not found"));
        Instant now = Instant.now();

        LessonProgress row = progressRepo.findByStudentIdAndLessonId(principal.getId(), lessonId)
                .orElseGet(() -> {
                    LessonProgress fresh = new LessonProgress();
                    fresh.setStudent(student);
                    fresh.setCourse(course);
                    fresh.setLesson(lesson);
                    return fresh;
                });

        row.setLastAccessedAt(now);
        if (videoPos != null) {
            row.setVideoPositionSeconds(videoPos);
        }
        if (Boolean.TRUE.equals(completed)) {
            row.setCompleted(true);
            if (row.getCompletedAt() == null) {
                row.setCompletedAt(now);
            }
        } else if (Boolean.FALSE.equals(completed)) {
            row.setCompleted(false);
            row.setCompletedAt(null);
        }
        row = progressRepo.save(row);
        return LessonProgressItem.from(row);
    }

    @Transactional(readOnly = true)
    public CourseProgressSummary getCourseProgress(UUID courseId, UserPrincipal principal) {
        Course course = accessService.requireCanViewCourse(courseId, principal);
        return buildCourseProgress(course, principal.getId());
    }

    @Transactional(readOnly = true)
    public List<CourseProgressSummary> getAllMyProgress(UserPrincipal principal) {
        List<Enrollment> enrollments = enrollmentRepo.findByStudentIdOrderByEnrolledAtDesc(principal.getId());
        return enrollments.stream()
                .filter(e -> e.getCourse().isVisibleToStudents())
                .map(e -> buildCourseProgress(e.getCourse(), principal.getId()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MyLearningCourseItem> getMyLearningCourses(UserPrincipal principal) {
        List<Enrollment> enrollments = enrollmentRepo.findByStudentIdOrderByEnrolledAtDesc(principal.getId());
        List<MyLearningCourseItem> result = new ArrayList<>();
        for (Enrollment e : enrollments) {
            Course c = e.getCourse();
            if (!c.isVisibleToStudents()) {
                continue;
            }
            CourseProgressSummary prog = buildCourseProgress(c, principal.getId());
            String status = prog.completionPercentage() >= 100 ? "COMPLETED"
                    : (prog.completedLessons() > 0 || prog.lastActivityAt() != null ? "IN_PROGRESS" : "NOT_STARTED");
            result.add(new MyLearningCourseItem(
                    c.getId(), c.getCode(), c.getTitle(), c.getThumbnailUrl(),
                    c.getInstructor().getFullName(), e.getSource(), e.getEnrolledAt(),
                    status, prog.totalLessons(), prog.completedLessons(),
                    prog.completionPercentage(), prog.lastAccessedLessonId(), prog.lastActivityAt()
            ));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public PageResponse<EnrollmentResponse> getMyEnrollments(UserPrincipal principal, Pageable pageable) {
        return PageResponse.from(enrollmentRepo.findByStudentId(principal.getId(), pageable).map(EnrollmentResponse::from));
    }

    @Transactional(readOnly = true)
    public List<InstructorStudentProgressItem> getCourseStudentsProgress(UUID courseId, UserPrincipal instructor) {
        Course course = accessService.requireCanManageCourse(courseId, instructor);
        List<Enrollment> enrollments = enrollmentRepo.findByCourseId(courseId);
        List<InstructorStudentProgressItem> items = new ArrayList<>();
        for (Enrollment e : enrollments) {
            CourseProgressSummary summary = buildCourseProgress(course, e.getStudent().getId());
            items.add(new InstructorStudentProgressItem(
                    e.getStudent().getId(),
                    e.getStudent().getFullName(),
                    e.getStudent().getEmail(),
                    e.getEnrolledAt(),
                    summary.totalLessons(),
                    summary.completedLessons(),
                    summary.completionPercentage(),
                    summary.lastAccessedLessonId(),
                    summary.lastActivityAt()
            ));
        }
        return items;
    }

    public CourseProgressSummary buildCourseProgress(Course course, UUID studentId) {
        long totalLessons = lessonRepo.countByCourseId(course.getId());
        List<LessonProgress> records = progressRepo.findByStudentIdAndCourseId(studentId, course.getId());
        long completed = records.stream().filter(LessonProgress::isCompleted).count();
        int percentage = totalLessons == 0 ? 0 : (int) Math.min(100, Math.round((completed * 100.0) / totalLessons));

        LessonProgress latest = records.stream()
                .max(Comparator.comparing(LessonProgress::getLastAccessedAt))
                .orElse(null);

        List<LessonProgressItem> lessonItems = records.stream().map(LessonProgressItem::from).toList();
        return new CourseProgressSummary(
                course.getId(), course.getCode(), course.getTitle(),
                totalLessons, completed, percentage,
                latest != null ? latest.getLesson().getId() : null,
                latest != null ? latest.getLastAccessedAt() : null,
                lessonItems
        );
    }

    public record UpdateLessonProgressRequest(Boolean completed, Integer videoPositionSeconds) {}

    public record LessonProgressItem(
            UUID lessonId,
            String lessonTitle,
            boolean completed,
            Instant completedAt,
            Instant lastAccessedAt,
            int videoPositionSeconds
    ) {
        public static LessonProgressItem from(LessonProgress p) {
            return new LessonProgressItem(
                    p.getLesson().getId(), p.getLesson().getTitle(),
                    p.isCompleted(), p.getCompletedAt(), p.getLastAccessedAt(), p.getVideoPositionSeconds());
        }
    }

    public record CourseProgressSummary(
            UUID courseId,
            String courseCode,
            String courseTitle,
            long totalLessons,
            long completedLessons,
            int completionPercentage,
            UUID lastAccessedLessonId,
            Instant lastActivityAt,
            List<LessonProgressItem> lessons
    ) {}

    public record MyLearningCourseItem(
            UUID courseId,
            String courseCode,
            String courseTitle,
            String thumbnailUrl,
            String instructorName,
            String enrollmentSource,
            Instant enrolledAt,
            String learningStatus,
            long totalLessons,
            long completedLessons,
            int completionPercentage,
            UUID lastAccessedLessonId,
            Instant lastActivityAt
    ) {}

    public record InstructorStudentProgressItem(
            UUID studentId,
            String studentName,
            String studentEmail,
            Instant enrolledAt,
            long totalLessons,
            long completedLessons,
            int completionPercentage,
            UUID lastAccessedLessonId,
            Instant lastActivityAt
    ) {}
}
