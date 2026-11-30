package com.momyaz.course.service;

import com.momyaz.auth.domain.Role;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.ApiException;
import com.momyaz.course.domain.Course;
import com.momyaz.course.repository.CourseRepository;
import com.momyaz.course.repository.EnrollmentRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Centralized course-level RBAC enforcement used across courses, materials,
 * assignments, AI RAG, quizzes, and live classes.
 */
@Service
public class CourseAccessService {

    private final CourseRepository courseRepository;
    private final EnrollmentRepository enrollmentRepository;

    public CourseAccessService(CourseRepository courseRepository, EnrollmentRepository enrollmentRepository) {
        this.courseRepository = courseRepository;
        this.enrollmentRepository = enrollmentRepository;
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
        return enrollmentRepository.existsByCourseIdAndStudentId(course.getId(), principal.getId());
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
}
