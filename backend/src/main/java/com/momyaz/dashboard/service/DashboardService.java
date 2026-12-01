package com.momyaz.dashboard.service;

import com.momyaz.audit.service.AuditLogService;
import com.momyaz.audit.service.AuditLogService.AuditLogResponse;
import com.momyaz.auth.domain.Role;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.PageResponse;
import com.momyaz.course.domain.Course;
import com.momyaz.course.repository.CourseRepository;
import com.momyaz.course.repository.EnrollmentRepository;
import com.momyaz.course.repository.LessonRepository;
import com.momyaz.course.service.CourseAccessService;
import com.momyaz.course.service.LearningProgressService;
import com.momyaz.course.service.LearningProgressService.InstructorStudentProgressItem;
import com.momyaz.course.service.LearningProgressService.MyLearningCourseItem;
import com.momyaz.notification.repository.NotificationRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DashboardService {

    private final JdbcTemplate jdbc;
    private final UserRepository userRepo;
    private final CourseRepository courseRepo;
    private final EnrollmentRepository enrollmentRepo;
    private final LessonRepository lessonRepo;
    private final NotificationRepository notificationRepo;
    private final CourseAccessService accessService;
    private final LearningProgressService progressService;
    private final AuditLogService auditLogService;

    public DashboardService(
            JdbcTemplate jdbc,
            UserRepository userRepo,
            CourseRepository courseRepo,
            EnrollmentRepository enrollmentRepo,
            LessonRepository lessonRepo,
            NotificationRepository notificationRepo,
            CourseAccessService accessService,
            LearningProgressService progressService,
            AuditLogService auditLogService) {
        this.jdbc = jdbc;
        this.userRepo = userRepo;
        this.courseRepo = courseRepo;
        this.enrollmentRepo = enrollmentRepo;
        this.lessonRepo = lessonRepo;
        this.notificationRepo = notificationRepo;
        this.accessService = accessService;
        this.progressService = progressService;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public StudentDashboardOverview getStudentOverview(UserPrincipal student) {
        List<MyLearningCourseItem> courses = progressService.getMyLearningCourses(student);
        long enrolledCount = courses.size();
        long completedCount = courses.stream().filter(c -> "COMPLETED".equals(c.learningStatus())).count();
        long inProgressCount = courses.stream().filter(c -> "IN_PROGRESS".equals(c.learningStatus())).count();
        int avgCompletion = courses.isEmpty() ? 0 : (int) Math.round(
                courses.stream().mapToInt(MyLearningCourseItem::completionPercentage).average().orElse(0));

        long upcomingAssignments = queryLong("""
                SELECT COUNT(*) FROM assignments a
                JOIN enrollments e ON e.course_id = a.course_id
                JOIN courses c ON c.id = a.course_id
                WHERE e.student_id = ? AND a.published = true AND c.published = true AND c.archived = false
                  AND a.due_at > ?
                """, student.getId(), Instant.now());

        long pendingAssignments = queryLong("""
                SELECT COUNT(*) FROM assignments a
                JOIN enrollments e ON e.course_id = a.course_id
                JOIN courses c ON c.id = a.course_id
                LEFT JOIN submissions s ON s.assignment_id = a.id AND s.student_id = e.student_id
                WHERE e.student_id = ? AND a.published = true AND c.published = true AND c.archived = false
                  AND s.id IS NULL
                """, student.getId());

        long upcomingLiveSessions = queryLong("""
                SELECT COUNT(*) FROM live_sessions ls
                JOIN enrollments e ON e.course_id = ls.course_id
                WHERE e.student_id = ? AND ls.status IN ('SCHEDULED', 'LIVE') AND ls.scheduled_end_at > ?
                """, student.getId(), Instant.now());

        long unreadNotifications = notificationRepo.countByUserIdAndReadFalse(student.getId());

        List<RecentGradeItem> recentGrades = jdbc.query("""
                SELECT s.id, a.id AS assignment_id, a.title AS assignment_title, c.code AS course_code,
                       s.score, a.max_score, s.graded_at
                FROM submissions s
                JOIN assignments a ON a.id = s.assignment_id
                JOIN courses c ON c.id = a.course_id
                WHERE s.student_id = ? AND s.status = 'GRADED'
                ORDER BY s.graded_at DESC
                LIMIT 5
                """, (rs, rowNum) -> new RecentGradeItem(
                UUID.fromString(rs.getString("id")),
                UUID.fromString(rs.getString("assignment_id")),
                rs.getString("assignment_title"),
                rs.getString("course_code"),
                rs.getBigDecimal("score"),
                rs.getBigDecimal("max_score"),
                rs.getTimestamp("graded_at") != null ? rs.getTimestamp("graded_at").toInstant() : null
        ), student.getId());

        return new StudentDashboardOverview(
                enrolledCount, inProgressCount, completedCount, avgCompletion,
                upcomingAssignments, pendingAssignments, upcomingLiveSessions, unreadNotifications,
                recentGrades, courses
        );
    }

    @Transactional(readOnly = true)
    public InstructorDashboardOverview getInstructorOverview(UserPrincipal instructor) {
        long totalCourses = courseRepo.countByInstructorId(instructor.getId());
        long totalEnrollments = queryLong("""
                SELECT COUNT(*) FROM enrollments e
                JOIN courses c ON c.id = e.course_id
                WHERE c.instructor_id = ?
                """, instructor.getId());
        long pendingGrading = queryLong("""
                SELECT COUNT(*) FROM submissions s
                JOIN assignments a ON a.id = s.assignment_id
                JOIN courses c ON c.id = a.course_id
                WHERE c.instructor_id = ? AND s.status IN ('SUBMITTED', 'LATE')
                """, instructor.getId());
        long pendingQuizReviews = queryLong("""
                SELECT COUNT(*) FROM quiz_attempts qa
                JOIN quizzes q ON q.id = qa.quiz_id
                JOIN courses c ON c.id = q.course_id
                WHERE c.instructor_id = ? AND qa.status = 'SUBMITTED'
                """, instructor.getId());
        long upcomingLiveSessions = queryLong("""
                SELECT COUNT(*) FROM live_sessions ls
                JOIN courses c ON c.id = ls.course_id
                WHERE c.instructor_id = ? AND ls.status IN ('SCHEDULED', 'LIVE') AND ls.scheduled_end_at > ?
                """, instructor.getId(), Instant.now());

        return new InstructorDashboardOverview(
                totalCourses, totalEnrollments, pendingGrading, pendingQuizReviews, upcomingLiveSessions
        );
    }

    @Transactional(readOnly = true)
    public CourseAnalyticsResponse getInstructorCourseAnalytics(UUID courseId, UserPrincipal instructor) {
        Course course = accessService.requireCanManageCourse(courseId, instructor);
        long enrollments = enrollmentRepo.countByCourseId(courseId);
        long totalLessons = lessonRepo.countByCourseId(courseId);

        List<InstructorStudentProgressItem> studentProgress = progressService.getCourseStudentsProgress(courseId, instructor);
        double avgCompletion = studentProgress.isEmpty() ? 0.0
                : Math.round(studentProgress.stream().mapToInt(InstructorStudentProgressItem::completionPercentage).average().orElse(0.0) * 100.0) / 100.0;

        long totalAssignments = queryLong("SELECT COUNT(*) FROM assignments WHERE course_id = ?", courseId);
        long totalSubmissions = queryLong("""
                SELECT COUNT(*) FROM submissions s
                JOIN assignments a ON a.id = s.assignment_id
                WHERE a.course_id = ?
                """, courseId);
        Double avgAssignmentScore = queryDouble("""
                SELECT AVG(CAST(s.score AS DOUBLE PRECISION)) FROM submissions s
                JOIN assignments a ON a.id = s.assignment_id
                WHERE a.course_id = ? AND s.status = 'GRADED'
                """, courseId);

        long totalQuizAttempts = queryLong("""
                SELECT COUNT(*) FROM quiz_attempts qa
                JOIN quizzes q ON q.id = qa.quiz_id
                WHERE q.course_id = ? AND qa.status IN ('SUBMITTED', 'GRADED')
                """, courseId);
        Double avgQuizScore = queryDouble("""
                SELECT AVG(CAST(qa.total_score AS DOUBLE PRECISION)) FROM quiz_attempts qa
                JOIN quizzes q ON q.id = qa.quiz_id
                WHERE q.course_id = ? AND qa.status = 'GRADED'
                """, courseId);

        long liveSessionsCount = queryLong("SELECT COUNT(*) FROM live_sessions WHERE course_id = ?", courseId);
        long attendancePresentCount = queryLong("""
                SELECT COUNT(*) FROM attendance_summaries att
                JOIN live_sessions ls ON ls.id = att.session_id
                WHERE ls.course_id = ? AND att.present = true
                """, courseId);

        return new CourseAnalyticsResponse(
                course.getId(), course.getCode(), course.getTitle(),
                enrollments, totalLessons, avgCompletion,
                totalAssignments, totalSubmissions, avgAssignmentScore,
                totalQuizAttempts, avgQuizScore,
                liveSessionsCount, attendancePresentCount
        );
    }

    @Transactional(readOnly = true)
    public AdminDashboardOverview getAdminOverview() {
        long totalUsers = userRepo.count();
        long activeUsers = userRepo.countByActiveTrue();
        long totalCourses = courseRepo.count();
        long publishedCourses = courseRepo.countByPublishedTrueAndArchivedFalse();
        long totalEnrollments = enrollmentRepo.count();
        BigDecimal totalRevenue = jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM payments WHERE status = 'SUCCEEDED'", BigDecimal.class);
        long activeSubscriptions = queryLong("SELECT COUNT(*) FROM subscriptions WHERE status = 'ACTIVE'");

        return new AdminDashboardOverview(
                totalUsers, activeUsers, totalCourses, publishedCourses,
                totalEnrollments, totalRevenue != null ? totalRevenue : BigDecimal.ZERO, activeSubscriptions
        );
    }

    @Transactional(readOnly = true)
    public AdminUserStatistics getAdminUserStatistics() {
        return new AdminUserStatistics(
                userRepo.count(),
                userRepo.countByActiveTrue(),
                userRepo.countByActiveFalse(),
                userRepo.countByEmailVerifiedTrue(),
                Map.of(
                        "ADMIN", userRepo.countByRole(Role.ADMIN),
                        "INSTRUCTOR", userRepo.countByRole(Role.INSTRUCTOR),
                        "STUDENT", userRepo.countByRole(Role.STUDENT)
                )
        );
    }

    @Transactional(readOnly = true)
    public AdminCourseStatistics getAdminCourseStatistics() {
        long paidCourses = queryLong("SELECT COUNT(*) FROM courses WHERE price_amount > 0");
        long freeCourses = queryLong("SELECT COUNT(*) FROM courses WHERE price_amount = 0");
        return new AdminCourseStatistics(
                courseRepo.count(),
                courseRepo.countByPublishedTrueAndArchivedFalse(),
                courseRepo.countByPublishedFalse(),
                courseRepo.countByArchivedTrue(),
                paidCourses,
                freeCourses,
                enrollmentRepo.count()
        );
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> getAdminActivity(int page, int size) {
        return auditLogService.list(null, null, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
    }

    private long queryLong(String sql, Object... args) {
        Long val = jdbc.queryForObject(sql, Long.class, args);
        return val != null ? val : 0L;
    }

    private Double queryDouble(String sql, Object... args) {
        Double val = jdbc.queryForObject(sql, Double.class, args);
        return val != null ? Math.round(val * 100.0) / 100.0 : null;
    }

    public record RecentGradeItem(
            UUID submissionId,
            UUID assignmentId,
            String assignmentTitle,
            String courseCode,
            BigDecimal score,
            BigDecimal maxScore,
            Instant gradedAt
    ) {}

    public record StudentDashboardOverview(
            long enrolledCourses,
            long inProgressCourses,
            long completedCourses,
            int averageCompletionPercentage,
            long upcomingAssignments,
            long pendingAssignments,
            long upcomingLiveSessions,
            long unreadNotifications,
            List<RecentGradeItem> recentGrades,
            List<MyLearningCourseItem> courses
    ) {}

    public record InstructorDashboardOverview(
            long totalCourses,
            long totalEnrollments,
            long pendingSubmissionsToGrade,
            long pendingQuizShortAnswerReviews,
            long upcomingLiveSessions
    ) {}

    public record CourseAnalyticsResponse(
            UUID courseId,
            String courseCode,
            String courseTitle,
            long totalEnrollments,
            long totalLessons,
            double averageCompletionPercentage,
            long totalAssignments,
            long totalSubmissions,
            Double averageAssignmentScore,
            long totalQuizAttempts,
            Double averageQuizScore,
            long totalLiveSessions,
            long totalPresentAttendances
    ) {}

    public record AdminDashboardOverview(
            long totalUsers,
            long activeUsers,
            long totalCourses,
            long publishedCourses,
            long totalEnrollments,
            BigDecimal totalSucceededRevenue,
            long activeSubscriptions
    ) {}

    public record AdminUserStatistics(
            long totalUsers,
            long activeUsers,
            long inactiveUsers,
            long emailVerifiedUsers,
            Map<String, Long> usersByRole
    ) {}

    public record AdminCourseStatistics(
            long totalCourses,
            long publishedCourses,
            long unpublishedCourses,
            long archivedCourses,
            long paidCourses,
            long freeCourses,
            long totalEnrollments
    ) {}
}
