package com.momyaz.course.controller;

import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.PageResponse;
import com.momyaz.course.dto.CourseDtos.*;
import com.momyaz.course.service.CourseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/courses")
@Tag(name = "Courses", description = "Course management, modules, lessons, and student enrollments")
public class CourseController {

    private final CourseService courseService;

    public CourseController(CourseService courseService) {
        this.courseService = courseService;
    }

    @GetMapping
    @Operation(summary = "List courses visible to the current user",
            description = "Students see enrolled courses, instructors see assigned courses, admins see all courses.")
    public ResponseEntity<PageResponse<CourseResponse>> listCourses(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(courseService.listAccessibleCourses(
                principal, PageRequest.of(page, Math.min(size, 100), Sort.by(Sort.Direction.ASC, "code"))));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Create a new course")
    public ResponseEntity<CourseResponse> createCourse(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateCourseRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(courseService.createCourse(request, principal));
    }

    @GetMapping("/{courseId}")
    @Operation(summary = "Get course details")
    public ResponseEntity<CourseResponse> getCourse(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(courseService.getCourse(courseId, principal));
    }

    @PatchMapping("/{courseId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Update a course")
    public ResponseEntity<CourseResponse> updateCourse(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody UpdateCourseRequest request) {
        return ResponseEntity.ok(courseService.updateCourse(courseId, request, principal));
    }

    @GetMapping("/{courseId}/modules")
    @Operation(summary = "List course modules and nested lessons")
    public ResponseEntity<List<ModuleResponse>> listModules(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(courseService.listModules(courseId, principal));
    }

    @PostMapping("/{courseId}/modules")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Create a module inside a course")
    public ResponseEntity<ModuleResponse> createModule(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateModuleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(courseService.createModule(courseId, request, principal));
    }

    @PostMapping("/{courseId}/modules/{moduleId}/lessons")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Create a lesson inside a module")
    public ResponseEntity<LessonResponse> createLesson(
            @PathVariable UUID courseId,
            @PathVariable UUID moduleId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateLessonRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(courseService.createLesson(courseId, moduleId, request, principal));
    }

    @GetMapping("/{courseId}/enrollments")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "List enrolled students for a course")
    public ResponseEntity<PageResponse<EnrollmentResponse>> listEnrollments(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(courseService.listEnrollments(
                courseId, principal, PageRequest.of(page, Math.min(size, 100), Sort.by(Sort.Direction.DESC, "enrolledAt"))));
    }

    @PostMapping("/{courseId}/enrollments")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Enroll a student in a course")
    public ResponseEntity<EnrollmentResponse> enrollStudent(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody EnrollStudentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(courseService.enrollStudent(courseId, request, principal));
    }

    @DeleteMapping("/{courseId}/enrollments/{studentId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Remove a student enrollment from a course")
    public ResponseEntity<Void> unenrollStudent(
            @PathVariable UUID courseId,
            @PathVariable UUID studentId,
            @AuthenticationPrincipal UserPrincipal principal) {
        courseService.unenrollStudent(courseId, studentId, principal);
        return ResponseEntity.noContent().build();
    }
}
