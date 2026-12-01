package com.momyaz.dashboard.controller;

import com.momyaz.audit.service.AuditLogService.AuditLogResponse;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.PageRequestFactory;
import com.momyaz.common.api.PageResponse;
import com.momyaz.course.service.LearningProgressService;
import com.momyaz.course.service.LearningProgressService.InstructorStudentProgressItem;
import com.momyaz.dashboard.service.DashboardService;
import com.momyaz.dashboard.service.DashboardService.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Dashboards & Analytics", description = "Server-side aggregated dashboards and analytics for Students, Instructors, and Admins")
public class DashboardController {

    private final DashboardService dashboardService;
    private final LearningProgressService progressService;

    public DashboardController(DashboardService dashboardService, LearningProgressService progressService) {
        this.dashboardService = dashboardService;
        this.progressService = progressService;
    }

    @GetMapping("/student/dashboard/overview")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Student dashboard overview", description = "Aggregates enrolled/in-progress/completed courses, upcoming/pending assignments, live sessions, recent grades, and notifications.")
    public ResponseEntity<StudentDashboardOverview> studentOverview(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(dashboardService.getStudentOverview(principal));
    }

    @GetMapping("/instructor/dashboard/overview")
    @PreAuthorize("hasAnyRole('INSTRUCTOR', 'ADMIN')")
    @Operation(summary = "Instructor dashboard overview", description = "Aggregates course counts, enrollments, pending grading/quiz reviews, and upcoming live sessions.")
    public ResponseEntity<InstructorDashboardOverview> instructorOverview(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(dashboardService.getInstructorOverview(principal));
    }

    @GetMapping("/instructor/courses/{courseId}/analytics")
    @PreAuthorize("hasAnyRole('INSTRUCTOR', 'ADMIN')")
    @Operation(summary = "Course analytics for instructor/admin")
    public ResponseEntity<CourseAnalyticsResponse> courseAnalytics(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(dashboardService.getInstructorCourseAnalytics(courseId, principal));
    }

    @GetMapping("/instructor/courses/{courseId}/student-progress")
    @PreAuthorize("hasAnyRole('INSTRUCTOR', 'ADMIN')")
    @Operation(summary = "Per-student lesson progress visibility for a course")
    public ResponseEntity<List<InstructorStudentProgressItem>> courseStudentProgress(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(progressService.getCourseStudentsProgress(courseId, principal));
    }

    @GetMapping("/admin/dashboard/overview")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Admin platform overview dashboard")
    public ResponseEntity<AdminDashboardOverview> adminOverview() {
        return ResponseEntity.ok(dashboardService.getAdminOverview());
    }

    @GetMapping("/admin/dashboard/user-statistics")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Admin user statistics by role, active status, and email verification")
    public ResponseEntity<AdminUserStatistics> adminUserStats() {
        return ResponseEntity.ok(dashboardService.getAdminUserStatistics());
    }

    @GetMapping("/admin/dashboard/course-statistics")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Admin course statistics (published, unpublished, archived, paid/free, enrollments)")
    public ResponseEntity<AdminCourseStatistics> adminCourseStats() {
        return ResponseEntity.ok(dashboardService.getAdminCourseStatistics());
    }

    @GetMapping("/admin/dashboard/activity")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Admin platform activity feed (audit logs)")
    public ResponseEntity<PageResponse<AuditLogResponse>> adminActivity(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequestFactory.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        return ResponseEntity.ok(dashboardService.getAdminActivity(pageable.getPageNumber(), pageable.getPageSize()));
    }
}
