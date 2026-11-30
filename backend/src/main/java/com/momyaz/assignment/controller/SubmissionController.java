package com.momyaz.assignment.controller;

import com.momyaz.assignment.dto.AssignmentDtos.*;
import com.momyaz.assignment.service.AssignmentService;
import com.momyaz.auth.security.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/submissions")
@Tag(name = "Submissions & Grading", description = "Submission inspection, revision file download, and instructor grading")
public class SubmissionController {

    private final AssignmentService assignmentService;

    public SubmissionController(AssignmentService assignmentService) {
        this.assignmentService = assignmentService;
    }

    @GetMapping("/{submissionId}")
    @Operation(summary = "Get a submission by ID", description = "Students may only read their own submission.")
    public ResponseEntity<SubmissionResponse> getSubmission(
            @PathVariable UUID submissionId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(assignmentService.getSubmission(submissionId, principal));
    }

    @GetMapping("/{submissionId}/revisions/{revisionNumber}/download")
    @Operation(summary = "Download a specific submission revision file")
    public ResponseEntity<byte[]> downloadRevision(
            @PathVariable UUID submissionId,
            @PathVariable int revisionNumber,
            @AuthenticationPrincipal UserPrincipal principal) {
        AssignmentService.DownloadedRevision file = assignmentService.downloadRevision(submissionId, revisionNumber, principal);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(file.contentType()));
        headers.setContentDisposition(ContentDisposition.attachment().filename(file.filename()).build());
        return ResponseEntity.ok().headers(headers).body(file.content());
    }

    @PutMapping("/{submissionId}/grade")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Grade a student submission and provide written feedback")
    public ResponseEntity<SubmissionResponse> gradeSubmission(
            @PathVariable UUID submissionId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody GradeSubmissionRequest request) {
        return ResponseEntity.ok(assignmentService.gradeSubmission(submissionId, request, principal));
    }
}
