package com.momyaz.auth.controller;

import com.momyaz.audit.service.AuditLogService;
import com.momyaz.audit.service.AuditLogService.AuditLogResponse;
import com.momyaz.auth.domain.Role;
import com.momyaz.auth.dto.AuthDtos.*;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.auth.service.UserService;
import com.momyaz.common.api.PageRequestFactory;
import com.momyaz.common.api.PageResponse;
import com.momyaz.course.dto.CourseDtos.CourseResponse;
import com.momyaz.course.dto.CourseDtos.CourseStatusRequest;
import com.momyaz.course.dto.CourseDtos.ReassignInstructorRequest;
import com.momyaz.course.service.CourseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin - Management", description = "Administrator user search/details/session-revocation, course administration, and audit logs")
public class AdminUserController {

    private static final Set<String> USER_SORT_FIELDS = Set.of("createdAt", "email", "fullName", "role");

    private final UserService userService;
    private final CourseService courseService;
    private final AuditLogService auditLogService;

    public AdminUserController(
            UserService userService,
            CourseService courseService,
            AuditLogService auditLogService) {
        this.userService = userService;
        this.courseService = courseService;
        this.auditLogService = auditLogService;
    }

    @GetMapping("/users")
    @Operation(summary = "Search and list users (filterable by role, active status, and email/name search)")
    public ResponseEntity<PageResponse<UserResponse>> listUsers(
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "DESC") String sortDirection) {
        return ResponseEntity.ok(userService.listUsers(
                role, active, search,
                PageRequestFactory.of(page, size, sortBy, sortDirection, USER_SORT_FIELDS, "createdAt")));
    }

    @GetMapping("/users/{userId}")
    @Operation(summary = "Get user details by ID")
    public ResponseEntity<UserResponse> getUser(@PathVariable UUID userId) {
        return ResponseEntity.ok(userService.getAdminUserDetails(userId));
    }

    @GetMapping("/users/{userId}/activity")
    @Operation(summary = "Get audit activity records for a specific user")
    public ResponseEntity<PageResponse<AuditLogResponse>> getUserActivity(
            @PathVariable UUID userId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        userService.getAdminUserDetails(userId);
        return ResponseEntity.ok(auditLogService.list(
                null, userId, PageRequestFactory.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))));
    }

    @PostMapping("/users")
    @Operation(summary = "Create a user with any role (ADMIN, INSTRUCTOR, STUDENT)")
    public ResponseEntity<UserResponse> createUser(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody AdminCreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.adminCreateUser(request, principal));
    }

    @PatchMapping("/users/{userId}")
    @Operation(summary = "Update a user's role, active status, or full name",
            description = "Deactivating a user or changing their role immediately revokes all active sessions.")
    public ResponseEntity<UserResponse> updateUser(
            @PathVariable UUID userId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody AdminUpdateUserRequest request) {
        return ResponseEntity.ok(userService.adminUpdateUser(userId, request, principal));
    }

    @PostMapping("/users/{userId}/revoke-sessions")
    @Operation(summary = "Revoke all active JWT and refresh sessions for a user")
    public ResponseEntity<Map<String, Object>> revokeSessions(
            @PathVariable UUID userId,
            @AuthenticationPrincipal UserPrincipal principal) {
        int revoked = userService.revokeAllSessions(userId, principal);
        return ResponseEntity.ok(Map.of("userId", userId, "revokedRefreshTokens", revoked));
    }

    @PatchMapping("/courses/{courseId}/instructor")
    @Operation(summary = "Reassign a course to another instructor")
    public ResponseEntity<CourseResponse> reassignInstructor(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ReassignInstructorRequest request) {
        return ResponseEntity.ok(courseService.adminReassignInstructor(courseId, request.instructorId(), principal));
    }

    @PatchMapping("/courses/{courseId}/status")
    @Operation(summary = "Update course publication status (publish / unpublish)")
    public ResponseEntity<CourseResponse> updateCourseStatus(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CourseStatusRequest request) {
        return ResponseEntity.ok(courseService.adminUpdateCourseStatus(courseId, request.published(), principal));
    }

    @PostMapping("/courses/{courseId}/archive")
    @Operation(summary = "Archive a course (hides from catalog and blocks student access)")
    public ResponseEntity<CourseResponse> archiveCourse(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(courseService.adminArchiveCourse(courseId, principal));
    }

    @GetMapping("/audit-logs")
    @Operation(summary = "List administrative and business audit logs")
    public ResponseEntity<PageResponse<AuditLogResponse>> listAuditLogs(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) UUID actorId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(auditLogService.list(
                action, actorId, PageRequestFactory.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))));
    }
}
