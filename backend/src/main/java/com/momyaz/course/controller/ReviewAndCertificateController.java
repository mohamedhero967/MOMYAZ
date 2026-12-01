package com.momyaz.course.controller;

import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.PageRequestFactory;
import com.momyaz.common.api.PageResponse;
import com.momyaz.course.service.ReviewAndCertificateService;
import com.momyaz.course.service.ReviewAndCertificateService.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Reviews & Certificates", description = "Course ratings/reviews and completion certificate issuance & verification")
public class ReviewAndCertificateController {

    private final ReviewAndCertificateService service;

    public ReviewAndCertificateController(ReviewAndCertificateService service) {
        this.service = service;
    }

    @PostMapping("/courses/{courseId}/reviews")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Submit a review and rating (1-5) for an enrolled course")
    public ResponseEntity<ReviewResponse> createReview(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateReviewRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.createReview(courseId, req.rating(), req.comment(), principal));
    }

    @GetMapping("/courses/{courseId}/reviews")
    @Operation(summary = "List reviews for a course")
    public ResponseEntity<PageResponse<ReviewResponse>> listReviews(
            @PathVariable UUID courseId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(service.listCourseReviews(
                courseId, PageRequestFactory.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))));
    }

    @PatchMapping("/reviews/{reviewId}")
    @Operation(summary = "Update own review (or admin)")
    public ResponseEntity<ReviewResponse> updateReview(
            @PathVariable UUID reviewId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody UpdateReviewRequest req) {
        return ResponseEntity.ok(service.updateReview(reviewId, req.rating(), req.comment(), principal));
    }

    @DeleteMapping("/reviews/{reviewId}")
    @Operation(summary = "Delete own review (or admin)")
    public ResponseEntity<Void> deleteReview(
            @PathVariable UUID reviewId,
            @AuthenticationPrincipal UserPrincipal principal) {
        service.deleteReview(reviewId, principal);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/courses/{courseId}/certificates/issue")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Issue completion certificate after 100% lesson completion")
    public ResponseEntity<CertificateResponse> issueCertificate(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.issueCertificate(courseId, principal));
    }

    @GetMapping("/me/certificates")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "List authenticated student's issued certificates")
    public ResponseEntity<List<CertificateResponse>> myCertificates(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(service.listMyCertificates(principal));
    }

    @GetMapping("/certificates/{certificateId}")
    @Operation(summary = "Get certificate details (owner, instructor, or admin)")
    public ResponseEntity<CertificateResponse> getCertificate(
            @PathVariable UUID certificateId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(service.getCertificate(certificateId, principal));
    }

    @GetMapping("/certificates/{certificateId}/verify")
    @SecurityRequirements
    @Operation(summary = "Publicly verify a certificate by ID")
    public ResponseEntity<CertificateVerificationResponse> verifyCertificate(@PathVariable UUID certificateId) {
        return ResponseEntity.ok(service.verifyCertificate(certificateId));
    }

    public record CreateReviewRequest(@Min(1) @Max(5) int rating, @Size(max = 2000) String comment) {}
    public record UpdateReviewRequest(@Min(1) @Max(5) Integer rating, @Size(max = 2000) String comment) {}
}
