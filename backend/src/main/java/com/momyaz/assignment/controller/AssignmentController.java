package com.momyaz.assignment.controller;

import com.momyaz.assignment.dto.AssignmentDtos.*;
import com.momyaz.assignment.service.AssignmentService;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.PageRequestFactory;
import com.momyaz.common.api.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Assignments", description = "Assignment authoring, publishing, student file submissions, and revision history")
public class AssignmentController {

    private final AssignmentService assignmentService;

    public AssignmentController(AssignmentService assignmentService) {
        this.assignmentService = assignmentService;
    }

    @GetMapping("/courses/{courseId}/assignments")
    @Operation(summary = "List course assignments", description = "Students see published assignments only; instructors see all.")
    public ResponseEntity<PageResponse<AssignmentResponse>> listCourseAssignments(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(assignmentService.listCourseAssignments(
                courseId, principal, PageRequestFactory.of(page, size, Sort.by(Sort.Direction.ASC, "dueAt"))));
    }

    @PostMapping("/courses/{courseId}/assignments")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Create an assignment in a course")
    public ResponseEntity<AssignmentResponse> createAssignment(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateAssignmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(assignmentService.createAssignment(courseId, request, principal));
    }

    @GetMapping("/assignments/{assignmentId}")
    @Operation(summary = "Get assignment details")
    public ResponseEntity<AssignmentResponse> getAssignment(
            @PathVariable UUID assignmentId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(assignmentService.getAssignment(assignmentId, principal));
    }

    @PostMapping("/assignments/{assignmentId}/publish")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Publish a draft assignment and notify enrolled students")
    public ResponseEntity<AssignmentResponse> publishAssignment(
            @PathVariable UUID assignmentId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(assignmentService.publishAssignment(assignmentId, principal));
    }

    @PostMapping(value = "/assignments/{assignmentId}/submissions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Submit or revise a student assignment file",
            description = "Creates revision 1 or appends a new revision if revisions are enabled and the submission is not yet graded.")
    public ResponseEntity<SubmissionResponse> submitAssignment(
            @PathVariable UUID assignmentId,
            @RequestPart("file") MultipartFile file,
            @RequestParam(required = false) String notes,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(assignmentService.submitAssignment(assignmentId, file, notes, principal));
    }

    @GetMapping("/assignments/{assignmentId}/my-submission")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Get the current student's submission, revision history, grade, and feedback")
    public ResponseEntity<SubmissionResponse> getMySubmission(
            @PathVariable UUID assignmentId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(assignmentService.getMySubmission(assignmentId, principal));
    }

    @GetMapping("/assignments/{assignmentId}/submissions")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "List all student submissions for an assignment (instructor/admin only)")
    public ResponseEntity<PageResponse<SubmissionResponse>> listSubmissions(
            @PathVariable UUID assignmentId,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(assignmentService.listSubmissions(
                assignmentId, principal, PageRequestFactory.of(page, size, Sort.by(Sort.Direction.DESC, "submittedAt"))));
    }
}
