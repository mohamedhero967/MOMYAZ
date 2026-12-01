package com.momyaz.course.service;

import com.momyaz.audit.service.AuditLogService;
import com.momyaz.auth.domain.Role;
import com.momyaz.auth.domain.User;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.api.PageResponse;
import com.momyaz.course.domain.*;
import com.momyaz.course.dto.CourseDtos.*;
import com.momyaz.course.repository.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CourseService {

    private final CourseRepository courseRepository;
    private final CourseCategoryRepository categoryRepository;
    private final CourseModuleRepository moduleRepository;
    private final LessonRepository lessonRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final UserRepository userRepository;
    private final CourseAccessService accessService;
    private final AuditLogService auditLogService;

    public CourseService(
            CourseRepository courseRepository,
            CourseCategoryRepository categoryRepository,
            CourseModuleRepository moduleRepository,
            LessonRepository lessonRepository,
            EnrollmentRepository enrollmentRepository,
            UserRepository userRepository,
            CourseAccessService accessService,
            AuditLogService auditLogService) {
        this.courseRepository = courseRepository;
        this.categoryRepository = categoryRepository;
        this.moduleRepository = moduleRepository;
        this.lessonRepository = lessonRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.userRepository = userRepository;
        this.accessService = accessService;
        this.auditLogService = auditLogService;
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
        if (request.categoryId() != null) {
            course.setCategory(categoryRepository.findById(request.categoryId())
                    .orElseThrow(() -> ApiException.notFound("Course category not found")));
        }
        course.setThumbnailUrl(request.thumbnailUrl());
        course.setPriceAmount(request.priceAmount() != null ? request.priceAmount() : BigDecimal.ZERO);
        course.setCurrency(request.currency() != null && !request.currency().isBlank()
                ? request.currency().trim().toUpperCase() : "USD");
        course.setDifficulty(request.difficulty() != null && !request.difficulty().isBlank()
                ? request.difficulty().trim().toUpperCase() : "BEGINNER");
        course.setEstimatedDurationMinutes(request.estimatedDurationMinutes());
        course.setLearningObjectives(request.learningObjectives());
        course.setPrerequisites(request.prerequisites());
        course.setLanguage(request.language() != null && !request.language().isBlank() ? request.language().trim() : "en");
        course.setAllowSubscriptionAccess(request.allowSubscriptionAccess() == null || request.allowSubscriptionAccess());
        course = courseRepository.save(course);

        auditLogService.record(principal, "CREATE_COURSE", "COURSE", course.getId(), Map.of("code", course.getCode()));
        return CourseResponse.from(course);
    }

    @Transactional
    public CourseResponse updateCourse(UUID courseId, UpdateCourseRequest request, UserPrincipal principal) {
        Course course = accessService.requireCanManageCourse(courseId, principal);
        if (request.title() != null && !request.title().isBlank()) course.setTitle(request.title().trim());
        if (request.description() != null) course.setDescription(request.description());
        if (request.published() != null) course.setPublished(request.published());
        if (request.categoryId() != null) {
            course.setCategory(categoryRepository.findById(request.categoryId())
                    .orElseThrow(() -> ApiException.notFound("Course category not found")));
        }
        if (request.thumbnailUrl() != null) course.setThumbnailUrl(request.thumbnailUrl());
        if (request.priceAmount() != null) course.setPriceAmount(request.priceAmount());
        if (request.currency() != null && !request.currency().isBlank()) course.setCurrency(request.currency().trim().toUpperCase());
        if (request.difficulty() != null && !request.difficulty().isBlank()) course.setDifficulty(request.difficulty().trim().toUpperCase());
        if (request.estimatedDurationMinutes() != null) course.setEstimatedDurationMinutes(request.estimatedDurationMinutes());
        if (request.learningObjectives() != null) course.setLearningObjectives(request.learningObjectives());
        if (request.prerequisites() != null) course.setPrerequisites(request.prerequisites());
        if (request.language() != null && !request.language().isBlank()) course.setLanguage(request.language().trim());
        if (request.allowSubscriptionAccess() != null) course.setAllowSubscriptionAccess(request.allowSubscriptionAccess());

        course = courseRepository.save(course);
        auditLogService.record(principal, "UPDATE_COURSE", "COURSE", course.getId(), Map.of("published", course.isPublished()));
        return CourseResponse.from(course);
    }

    @Transactional
    public CourseResponse adminReassignInstructor(UUID courseId, UUID newInstructorId, UserPrincipal actor) {
        Course course = accessService.getCourseOrThrow(courseId);
        User newInstructor = userRepository.findById(newInstructorId)
                .orElseThrow(() -> ApiException.notFound("Instructor not found"));
        if (newInstructor.getRole() == Role.STUDENT) {
            throw ApiException.badRequest("Target user must have INSTRUCTOR or ADMIN role");
        }
        UUID previousId = course.getInstructor().getId();
        course.setInstructor(newInstructor);
        course = courseRepository.save(course);
        auditLogService.record(actor, "REASSIGN_COURSE_INSTRUCTOR", "COURSE", courseId,
                Map.of("previousInstructorId", previousId.toString(), "newInstructorId", newInstructorId.toString()));
        return CourseResponse.from(course);
    }

    @Transactional
    public CourseResponse adminUpdateCourseStatus(UUID courseId, boolean published, UserPrincipal actor) {
        Course course = accessService.getCourseOrThrow(courseId);
        course.setPublished(published);
        course = courseRepository.save(course);
        auditLogService.record(actor, "UPDATE_COURSE_STATUS", "COURSE", courseId, Map.of("published", published));
        return CourseResponse.from(course);
    }

    @Transactional
    public CourseResponse adminArchiveCourse(UUID courseId, UserPrincipal actor) {
        Course course = accessService.getCourseOrThrow(courseId);
        course.setArchived(true);
        course.setPublished(false);
        course.setArchivedAt(Instant.now());
        course = courseRepository.save(course);
        auditLogService.record(actor, "ARCHIVE_COURSE", "COURSE", courseId, Map.of("archived", true));
        return CourseResponse.from(course);
    }

    // ---- Modules & Lessons CRUD + Reorder ----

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
    public ModuleResponse updateModule(UUID courseId, UUID moduleId, UpdateModuleRequest request, UserPrincipal principal) {
        accessService.requireCanManageCourse(courseId, principal);
        CourseModule module = requireModuleInCourse(courseId, moduleId);
        if (request.title() != null && !request.title().isBlank()) module.setTitle(request.title().trim());
        if (request.description() != null) module.setDescription(request.description());
        if (request.sortOrder() != null) module.setSortOrder(request.sortOrder());
        module = moduleRepository.save(module);
        List<LessonResponse> lessons = lessonRepository.findByModuleIdOrderBySortOrderAscCreatedAtAsc(moduleId)
                .stream().map(LessonResponse::from).toList();
        return ModuleResponse.from(module, lessons);
    }

    @Transactional
    public void deleteModule(UUID courseId, UUID moduleId, UserPrincipal principal) {
        accessService.requireCanManageCourse(courseId, principal);
        CourseModule module = requireModuleInCourse(courseId, moduleId);
        // Dependent lessons & lesson_progress cascade via DB FK; materials & videos preserve files via ON DELETE SET NULL.
        moduleRepository.delete(module);
        auditLogService.record(principal, "DELETE_MODULE", "MODULE", moduleId, Map.of("courseId", courseId.toString()));
    }

    @Transactional
    public List<ModuleResponse> reorderModules(UUID courseId, ReorderIdsRequest request, UserPrincipal principal) {
        accessService.requireCanManageCourse(courseId, principal);
        List<CourseModule> existing = moduleRepository.findByCourseIdOrderBySortOrderAscCreatedAtAsc(courseId);
        Map<UUID, CourseModule> byId = new HashMap<>();
        existing.forEach(m -> byId.put(m.getId(), m));

        Set<UUID> seen = new HashSet<>();
        int order = 0;
        for (UUID id : request.orderedIds()) {
            if (!seen.add(id)) {
                throw ApiException.badRequest("Duplicate moduleId in reorder request: " + id);
            }
            CourseModule m = byId.get(id);
            if (m == null) {
                throw ApiException.badRequest("Module does not belong to course: " + id);
            }
            m.setSortOrder(order++);
            moduleRepository.save(m);
        }
        return listModules(courseId, principal);
    }

    @Transactional
    public LessonResponse createLesson(UUID courseId, UUID moduleId, CreateLessonRequest request, UserPrincipal principal) {
        accessService.requireCanManageCourse(courseId, principal);
        CourseModule module = requireModuleInCourse(courseId, moduleId);
        Lesson lesson = new Lesson();
        lesson.setModule(module);
        lesson.setTitle(request.title().trim());
        lesson.setContent(request.content());
        lesson.setSortOrder(request.sortOrder() != null ? request.sortOrder() : 0);
        return LessonResponse.from(lessonRepository.save(lesson));
    }

    @Transactional
    public LessonResponse updateLesson(UUID courseId, UUID moduleId, UUID lessonId, UpdateLessonRequest request, UserPrincipal principal) {
        accessService.requireCanManageCourse(courseId, principal);
        requireModuleInCourse(courseId, moduleId);
        Lesson lesson = requireLessonInModule(moduleId, lessonId);
        if (request.title() != null && !request.title().isBlank()) lesson.setTitle(request.title().trim());
        if (request.content() != null) lesson.setContent(request.content());
        if (request.sortOrder() != null) lesson.setSortOrder(request.sortOrder());
        return LessonResponse.from(lessonRepository.save(lesson));
    }

    @Transactional
    public void deleteLesson(UUID courseId, UUID moduleId, UUID lessonId, UserPrincipal principal) {
        accessService.requireCanManageCourse(courseId, principal);
        requireModuleInCourse(courseId, moduleId);
        Lesson lesson = requireLessonInModule(moduleId, lessonId);
        // Dependent lesson_progress cascades via DB FK; materials & videos preserve files via ON DELETE SET NULL.
        lessonRepository.delete(lesson);
        auditLogService.record(principal, "DELETE_LESSON", "LESSON", lessonId, Map.of("courseId", courseId.toString()));
    }

    @Transactional
    public List<LessonResponse> reorderLessons(UUID courseId, UUID moduleId, ReorderIdsRequest request, UserPrincipal principal) {
        accessService.requireCanManageCourse(courseId, principal);
        requireModuleInCourse(courseId, moduleId);
        List<Lesson> existing = lessonRepository.findByModuleIdOrderBySortOrderAscCreatedAtAsc(moduleId);
        Map<UUID, Lesson> byId = new HashMap<>();
        existing.forEach(l -> byId.put(l.getId(), l));

        Set<UUID> seen = new HashSet<>();
        int order = 0;
        for (UUID id : request.orderedIds()) {
            if (!seen.add(id)) {
                throw ApiException.badRequest("Duplicate lessonId in reorder request: " + id);
            }
            Lesson l = byId.get(id);
            if (l == null) {
                throw ApiException.badRequest("Lesson does not belong to module: " + id);
            }
            l.setSortOrder(order++);
            lessonRepository.save(l);
        }
        return lessonRepository.findByModuleIdOrderBySortOrderAscCreatedAtAsc(moduleId).stream()
                .map(LessonResponse::from).toList();
    }

    // ---- Enrollments (Manual + Self-Enrollment) ----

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
        enrollment.setSource("MANUAL");
        enrollment.setEnrolledAt(Instant.now());
        enrollment = enrollmentRepository.save(enrollment);

        auditLogService.record(principal, "MANUAL_ENROLL_STUDENT", "ENROLLMENT", enrollment.getId(),
                Map.of("courseId", courseId.toString(), "studentId", student.getId().toString()));
        return EnrollmentResponse.from(enrollment);
    }

    @Transactional
    public EnrollmentResponse selfEnrollStudent(UUID courseId, UserPrincipal principal) {
        if (principal.getRole() != Role.STUDENT) {
            throw ApiException.forbidden("Only students can self-enroll in courses");
        }
        Course course = accessService.getCourseOrThrow(courseId);
        if (!course.isVisibleToStudents()) {
            throw ApiException.forbidden("Course is not published or has been archived");
        }
        if (course.isPaid()) {
            throw ApiException.forbidden("This is a paid course. Complete verified payment checkout or activate a subscription first.");
        }
        if (enrollmentRepository.existsByCourseIdAndStudentId(courseId, principal.getId())) {
            throw ApiException.conflict("You are already enrolled in this course");
        }
        User student = userRepository.findById(principal.getId())
                .orElseThrow(() -> ApiException.notFound("Student not found"));

        Enrollment enrollment = new Enrollment();
        enrollment.setCourse(course);
        enrollment.setStudent(student);
        enrollment.setSource("SELF_FREE");
        enrollment.setEnrolledAt(Instant.now());
        return EnrollmentResponse.from(enrollmentRepository.save(enrollment));
    }

    @Transactional
    public Enrollment createOrGetVerifiedPaidEnrollment(Course course, User student, UUID paymentId) {
        return enrollmentRepository.findByCourseIdAndStudentId(course.getId(), student.getId())
                .orElseGet(() -> {
                    Enrollment e = new Enrollment();
                    e.setCourse(course);
                    e.setStudent(student);
                    e.setSource("PAYMENT");
                    e.setPaymentId(paymentId);
                    e.setEnrolledAt(Instant.now());
                    return enrollmentRepository.save(e);
                });
    }

    @Transactional
    public void unenrollStudent(UUID courseId, UUID studentId, UserPrincipal principal) {
        accessService.requireCanManageCourse(courseId, principal);
        Enrollment enrollment = enrollmentRepository.findByCourseIdAndStudentId(courseId, studentId)
                .orElseThrow(() -> ApiException.notFound("Enrollment not found"));
        enrollmentRepository.delete(enrollment);
        auditLogService.record(principal, "REMOVE_ENROLLMENT", "ENROLLMENT", enrollment.getId(),
                Map.of("courseId", courseId.toString(), "studentId", studentId.toString()));
    }

    @Transactional(readOnly = true)
    public PageResponse<EnrollmentResponse> listEnrollments(UUID courseId, UserPrincipal principal, Pageable pageable) {
        accessService.requireCanManageCourse(courseId, principal);
        return PageResponse.from(enrollmentRepository.findByCourseId(courseId, pageable).map(EnrollmentResponse::from));
    }

    private CourseModule requireModuleInCourse(UUID courseId, UUID moduleId) {
        CourseModule module = moduleRepository.findById(moduleId)
                .orElseThrow(() -> ApiException.notFound("Module not found"));
        if (!module.getCourse().getId().equals(courseId)) {
            throw ApiException.badRequest("Module does not belong to the specified course");
        }
        return module;
    }

    private Lesson requireLessonInModule(UUID moduleId, UUID lessonId) {
        Lesson lesson = lessonRepository.findById(lessonId)
                .orElseThrow(() -> ApiException.notFound("Lesson not found"));
        if (!lesson.getModule().getId().equals(moduleId)) {
            throw ApiException.badRequest("Lesson does not belong to the specified module");
        }
        return lesson;
    }
}
