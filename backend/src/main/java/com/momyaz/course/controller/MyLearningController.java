package com.momyaz.course.controller;

import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.PageRequestFactory;
import com.momyaz.common.api.PageResponse;
import com.momyaz.course.dto.CourseDtos.EnrollmentResponse;
import com.momyaz.course.service.CourseService;
import com.momyaz.course.service.LearningProgressService;
import com.momyaz.course.service.LearningProgressService.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "My Learning & Progress", description = "Student self-enrollment, My Learning courses, and lesson completion/progress tracking")
public class MyLearningController {

    private final CourseService courseService;
    private final LearningProgressService progressService;

    public MyLearningController(CourseService courseService, LearningProgressService progressService) {
        this.courseService = courseService;
        this.progressService = progressService;
    }

    @PostMapping("/courses/{courseId}/enrollment")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Self-enroll in an eligible free published course",
            description = "Derives student identity from JWT. Rejects paid courses without verified payment, unpublished courses, and duplicate enrollments.")
    public ResponseEntity<EnrollmentResponse> selfEnroll(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(courseService.selfEnrollStudent(courseId, principal));
    }

    @GetMapping("/courses")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Get My Learning courses with enrollment date, completion %, and last accessed lesson")
    public ResponseEntity<List<MyLearningCourseItem>> myCourses(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(progressService.getMyLearningCourses(principal));
    }

    @GetMapping("/enrollments")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "List authenticated student's enrollments (paginated)")
    public ResponseEntity<PageResponse<EnrollmentResponse>> myEnrollments(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(progressService.getMyEnrollments(
                principal, PageRequestFactory.of(page, size, Sort.by(Sort.Direction.DESC, "enrolledAt"))));
    }

    @PostMapping("/courses/{courseId}/lessons/{lessonId}/complete")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Mark a lesson complete (idempotent)")
    public ResponseEntity<LessonProgressItem> completeLesson(
            @PathVariable UUID courseId,
            @PathVariable UUID lessonId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(progressService.markLessonComplete(courseId, lessonId, principal));
    }

    @PatchMapping("/courses/{courseId}/lessons/{lessonId}/progress")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Update lesson completion state and/or video resume position")
    public ResponseEntity<LessonProgressItem> updateLessonProgress(
            @PathVariable UUID courseId,
            @PathVariable UUID lessonId,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody UpdateLessonProgressRequest request) {
        return ResponseEntity.ok(progressService.updateLessonProgress(
                courseId, lessonId, request.completed(), request.videoPositionSeconds(), principal));
    }

    @GetMapping("/courses/{courseId}/progress")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Get course completion percentage and per-lesson progress")
    public ResponseEntity<CourseProgressSummary> courseProgress(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(progressService.getCourseProgress(courseId, principal));
    }

    @GetMapping("/progress")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Get progress summaries across all enrolled courses")
    public ResponseEntity<List<CourseProgressSummary>> allProgress(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(progressService.getAllMyProgress(principal));
    }
}
