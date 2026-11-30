package com.momyaz.course.service;

import com.momyaz.auth.domain.Role;
import com.momyaz.auth.domain.User;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.api.PageResponse;
import com.momyaz.course.domain.Course;
import com.momyaz.course.domain.CourseModule;
import com.momyaz.course.domain.Enrollment;
import com.momyaz.course.domain.Lesson;
import com.momyaz.course.dto.CourseDtos.*;
import com.momyaz.course.repository.CourseModuleRepository;
import com.momyaz.course.repository.CourseRepository;
import com.momyaz.course.repository.EnrollmentRepository;
import com.momyaz.course.repository.LessonRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CourseService {

    private final CourseRepository courseRepository;
    private final CourseModuleRepository moduleRepository;
    private final LessonRepository lessonRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final UserRepository userRepository;
    private final CourseAccessService accessService;

    public CourseService(
            CourseRepository courseRepository,
            CourseModuleRepository moduleRepository,
            LessonRepository lessonRepository,
            EnrollmentRepository enrollmentRepository,
            UserRepository userRepository,
            CourseAccessService accessService) {
        this.courseRepository = courseRepository;
        this.moduleRepository = moduleRepository;
        this.lessonRepository = lessonRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.userRepository = userRepository;
        this.accessService = accessService;
    }

    @Transactional(readOnly = true)
    public PageResponse<CourseResponse> listAccessibleCourses(UserPrincipal principal, Pageable pageable) {
        Page<Course> page;
        if (principal.getRole() == Role.ADMIN) {
            page = courseRepository.findAll(pageable);
        } else if (principal.getRole() == Role.INSTRUCTOR) {
            page = courseRepository.findByInstructorId(principal.getId(), pageable);
        } else {
            page = courseRepository.findEnrolledByStudentId(principal.getId(), pageable);
        }
        return PageResponse.from(page.map(CourseResponse::from));
    }

    @Transactional(readOnly = true)
    public CourseResponse getCourse(UUID courseId, UserPrincipal principal) {
        Course course = accessService.requireCanViewCourse(courseId, principal);
        return CourseResponse.from(course);
    }

    @Transactional
    public CourseResponse createCourse(CreateCourseRequest request, UserPrincipal principal) {
        if (principal.getRole() == Role.STUDENT) {
            throw ApiException.forbidden("Students cannot create courses");
        }
        String code = request.code().trim().toUpperCase();
        if (courseRepository.existsByCodeIgnoreCase(code)) {
            throw ApiException.conflict("Course code already exists: " + code);
        }

        UUID instructorId = principal.getRole() == Role.ADMIN && request.instructorId() != null
                ? request.instructorId()
                : principal.getId();
        User instructor = userRepository.findById(instructorId)
                .orElseThrow(() -> ApiException.notFound("Instructor not found"));
        if (instructor.getRole() == Role.STUDENT) {
            throw ApiException.badRequest("Assigned instructor must have INSTRUCTOR or ADMIN role");
        }

        Course course = new Course();
        course.setCode(code);
        course.setTitle(request.title().trim());
        course.setDescription(request.description());
        course.setInstructor(instructor);
        course.setPublished(request.published() == null || request.published());
        return CourseResponse.from(courseRepository.save(course));
    }

    @Transactional
    public CourseResponse updateCourse(UUID courseId, UpdateCourseRequest request, UserPrincipal principal) {
        Course course = accessService.requireCanManageCourse(courseId, principal);
        if (request.title() != null && !request.title().isBlank()) {
            course.setTitle(request.title().trim());
        }
        if (request.description() != null) {
            course.setDescription(request.description());
        }
        if (request.published() != null) {
            course.setPublished(request.published());
        }
        return CourseResponse.from(courseRepository.save(course));
    }

    @Transactional(readOnly = true)
    public List<ModuleResponse> listModules(UUID courseId, UserPrincipal principal) {
        accessService.requireCanViewCourse(courseId, principal);
        return moduleRepository.findByCourseIdOrderBySortOrderAscCreatedAtAsc(courseId).stream()
                .map(m -> {
                    List<LessonResponse> lessons = lessonRepository
                            .findByModuleIdOrderBySortOrderAscCreatedAtAsc(m.getId()).stream()
                            .map(LessonResponse::from)
                            .toList();
                    return ModuleResponse.from(m, lessons);
                })
                .toList();
    }

    @Transactional
    public ModuleResponse createModule(UUID courseId, CreateModuleRequest request, UserPrincipal principal) {
        Course course = accessService.requireCanManageCourse(courseId, principal);
        CourseModule module = new CourseModule();
        module.setCourse(course);
        module.setTitle(request.title().trim());
        module.setDescription(request.description());
        module.setSortOrder(request.sortOrder() != null ? request.sortOrder() : 0);
        module = moduleRepository.save(module);
        return ModuleResponse.from(module, List.of());
    }

    @Transactional
    public LessonResponse createLesson(UUID courseId, UUID moduleId, CreateLessonRequest request, UserPrincipal principal) {
        accessService.requireCanManageCourse(courseId, principal);
        CourseModule module = moduleRepository.findById(moduleId)
                .orElseThrow(() -> ApiException.notFound("Module not found"));
        if (!module.getCourse().getId().equals(courseId)) {
            throw ApiException.badRequest("Module does not belong to the specified course");
        }
        Lesson lesson = new Lesson();
        lesson.setModule(module);
        lesson.setTitle(request.title().trim());
        lesson.setContent(request.content());
        lesson.setSortOrder(request.sortOrder() != null ? request.sortOrder() : 0);
        return LessonResponse.from(lessonRepository.save(lesson));
    }

    @Transactional
    public EnrollmentResponse enrollStudent(UUID courseId, EnrollStudentRequest request, UserPrincipal principal) {
        Course course = accessService.requireCanManageCourse(courseId, principal);
        User student = userRepository.findById(request.studentId())
                .orElseThrow(() -> ApiException.notFound("Student not found"));
        if (student.getRole() != Role.STUDENT) {
            throw ApiException.badRequest("Only users with STUDENT role can be enrolled");
        }
        if (enrollmentRepository.existsByCourseIdAndStudentId(courseId, student.getId())) {
            throw ApiException.conflict("Student is already enrolled in this course");
        }
        Enrollment enrollment = new Enrollment();
        enrollment.setCourse(course);
        enrollment.setStudent(student);
        enrollment.setEnrolledAt(Instant.now());
        return EnrollmentResponse.from(enrollmentRepository.save(enrollment));
    }

    @Transactional
    public void unenrollStudent(UUID courseId, UUID studentId, UserPrincipal principal) {
        accessService.requireCanManageCourse(courseId, principal);
        Enrollment enrollment = enrollmentRepository.findByCourseIdAndStudentId(courseId, studentId)
                .orElseThrow(() -> ApiException.notFound("Enrollment not found"));
        enrollmentRepository.delete(enrollment);
    }

    @Transactional(readOnly = true)
    public PageResponse<EnrollmentResponse> listEnrollments(UUID courseId, UserPrincipal principal, Pageable pageable) {
        accessService.requireCanManageCourse(courseId, principal);
        return PageResponse.from(enrollmentRepository.findByCourseId(courseId, pageable).map(EnrollmentResponse::from));
    }
}
