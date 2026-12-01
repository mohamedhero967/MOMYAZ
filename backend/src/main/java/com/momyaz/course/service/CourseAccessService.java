package com.momyaz.course.service;

import com.momyaz.auth.domain.Role;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.ApiException;
import com.momyaz.course.domain.Course;
import com.momyaz.course.repository.CourseRepository;
import com.momyaz.course.repository.EnrollmentRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Centralized course-level RBAC, publication/archive visibility, and entitlement enforcement
 * used across courses, materials, videos, assignments, AI RAG, quizzes, and live classes.
 *
 * Visibility policy:
 * - ADMIN can access and manage all courses (published, unpublished, archived).
 * - Assigned INSTRUCTOR can access and manage their assigned courses (published, unpublished, archived).
 * - STUDENT can ONLY access published, non-archived courses where they have an enrollment
 *   OR an active platform subscription (for courses with allowSubscriptionAccess=true).
 */
@Service
public class CourseAccessService {

    private final CourseRepository courseRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final ObjectProvider<SubscriptionEntitlementPort> subscriptionPort;

    public CourseAccessService(
            CourseRepository courseRepository,
            EnrollmentRepository enrollmentRepository,
            ObjectProvider<SubscriptionEntitlementPort> subscriptionPort) {
        this.courseRepository = courseRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.subscriptionPort = subscriptionPort;
    }

    @Transactional(readOnly = true)
    public Course getCourseOrThrow(UUID courseId) {
        return courseRepository.findById(courseId)
                .orElseThrow(() -> ApiException.notFound("Course not found"));
    }

    @Transactional(readOnly = true)
    public Course requireCanViewCourse(UUID courseId, UserPrincipal principal) {
        Course course = getCourseOrThrow(courseId);
        if (!canViewCourse(course, principal)) {
            throw ApiException.forbidden("You do not have access to this course");
        }
        return course;
    }

    @Transactional(readOnly = true)
    public Course requireCanManageCourse(UUID courseId, UserPrincipal principal) {
        Course course = getCourseOrThrow(courseId);
        if (!canManageCourse(course, principal)) {
            throw ApiException.forbidden("Only the assigned instructor or an admin can manage this course");
        }
        return course;
    }

    @Transactional(readOnly = true)
    public boolean canViewCourse(Course course, UserPrincipal principal) {
        if (principal.getRole() == Role.ADMIN) {
            return true;
        }
        if (principal.getRole() == Role.INSTRUCTOR) {
            return course.getInstructor().getId().equals(principal.getId());
        }
        // Student visibility policy: unpublished or archived courses are not accessible to students.
        if (!course.isVisibleToStudents()) {
            return false;
        }
        if (enrollmentRepository.existsByCourseIdAndStudentId(course.getId(), principal.getId())) {
            return true;
        }
        if (course.isAllowSubscriptionAccess()) {
            SubscriptionEntitlementPort port = subscriptionPort.getIfAvailable();
            return port != null && port.hasActiveSubscription(principal.getId());
        }
        return false;
    }

    @Transactional(readOnly = true)
    public boolean canManageCourse(Course course, UserPrincipal principal) {
        if (principal.getRole() == Role.ADMIN) {
            return true;
        }
        return principal.getRole() == Role.INSTRUCTOR
                && course.getInstructor().getId().equals(principal.getId());
    }

    @Transactional(readOnly = true)
    public boolean isEnrolledStudent(UUID courseId, UUID studentId) {
        return enrollmentRepository.existsByCourseIdAndStudentId(courseId, studentId);
    }

    @Transactional(readOnly = true)
    public Optional<Course> findPublishedCourse(UUID courseId) {
        return courseRepository.findById(courseId).filter(Course::isVisibleToStudents);
    }
}
