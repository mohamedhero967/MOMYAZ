package com.momyaz.course.service;

import com.momyaz.auth.domain.Role;
import com.momyaz.auth.domain.User;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.api.PageResponse;
import com.momyaz.course.domain.Certificate;
import com.momyaz.course.domain.Course;
import com.momyaz.course.domain.CourseReview;
import com.momyaz.course.repository.CertificateRepository;
import com.momyaz.course.repository.CourseReviewRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReviewAndCertificateService {

    private final CourseReviewRepository reviewRepo;
    private final CertificateRepository certRepo;
    private final UserRepository userRepo;
    private final CourseAccessService accessService;
    private final LearningProgressService progressService;

    public ReviewAndCertificateService(
            CourseReviewRepository reviewRepo,
            CertificateRepository certRepo,
            UserRepository userRepo,
            CourseAccessService accessService,
            LearningProgressService progressService) {
        this.reviewRepo = reviewRepo;
        this.certRepo = certRepo;
        this.userRepo = userRepo;
        this.accessService = accessService;
        this.progressService = progressService;
    }

    @Transactional
    public ReviewResponse createReview(UUID courseId, int rating, String comment, UserPrincipal actor) {
        if (actor.getRole() != Role.STUDENT) {
            throw ApiException.forbidden("Only enrolled students can review courses");
        }
        Course course = accessService.requireCanViewCourse(courseId, actor);
        if (rating < 1 || rating > 5) {
            throw ApiException.badRequest("Rating must be between 1 and 5");
        }
        if (reviewRepo.findByCourseIdAndStudentId(courseId, actor.getId()).isPresent()) {
            throw ApiException.conflict("You have already reviewed this course");
        }
        User student = userRepo.findById(actor.getId())
                .orElseThrow(() -> ApiException.notFound("Student not found"));

        CourseReview review = new CourseReview();
        review.setCourse(course);
        review.setStudent(student);
        review.setRating(rating);
        review.setComment(comment != null ? comment.trim() : null);
        return ReviewResponse.from(reviewRepo.save(review));
    }

    @Transactional(readOnly = true)
    public PageResponse<ReviewResponse> listCourseReviews(UUID courseId, Pageable pageable) {
        accessService.getCourseOrThrow(courseId);
        return PageResponse.from(reviewRepo.findByCourseId(courseId, pageable).map(ReviewResponse::from));
    }

    @Transactional
    public ReviewResponse updateReview(UUID reviewId, Integer rating, String comment, UserPrincipal actor) {
        CourseReview review = reviewRepo.findById(reviewId)
                .orElseThrow(() -> ApiException.notFound("Review not found"));
        if (actor.getRole() != Role.ADMIN && !review.getStudent().getId().equals(actor.getId())) {
            throw ApiException.forbidden("Cannot edit another user's review");
        }
        if (rating != null) {
            if (rating < 1 || rating > 5) {
                throw ApiException.badRequest("Rating must be between 1 and 5");
            }
            review.setRating(rating);
        }
        if (comment != null) {
            review.setComment(comment.trim());
        }
        return ReviewResponse.from(reviewRepo.save(review));
    }

    @Transactional
    public void deleteReview(UUID reviewId, UserPrincipal actor) {
        CourseReview review = reviewRepo.findById(reviewId)
                .orElseThrow(() -> ApiException.notFound("Review not found"));
        if (actor.getRole() != Role.ADMIN && !review.getStudent().getId().equals(actor.getId())) {
            throw ApiException.forbidden("Cannot delete another user's review");
        }
        reviewRepo.delete(review);
    }

    @Transactional
    public CertificateResponse issueCertificate(UUID courseId, UserPrincipal actor) {
        if (actor.getRole() != Role.STUDENT) {
            throw ApiException.forbidden("Only enrolled students can claim completion certificates");
        }
        Course course = accessService.requireCanViewCourse(courseId, actor);
        var existing = certRepo.findByCourseIdAndStudentId(courseId, actor.getId());
        if (existing.isPresent()) {
            return CertificateResponse.from(existing.get());
        }

        var progress = progressService.buildCourseProgress(course, actor.getId());
        if (progress.totalLessons() == 0 || progress.completionPercentage() < 100) {
            throw ApiException.badRequest("All course lessons must be completed (100%) before issuing a certificate");
        }

        User student = userRepo.findById(actor.getId())
                .orElseThrow(() -> ApiException.notFound("Student not found"));

        Certificate cert = new Certificate();
        cert.setCourse(course);
        cert.setStudent(student);
        cert.setCompletionPercentage(progress.completionPercentage());
        cert.setIssuedAt(Instant.now());
        cert.setVerificationCode("MOMYAZ-" + course.getCode().toUpperCase(Locale.ROOT) + "-"
                + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT));
        return CertificateResponse.from(certRepo.save(cert));
    }

    @Transactional(readOnly = true)
    public List<CertificateResponse> listMyCertificates(UserPrincipal actor) {
        return certRepo.findByStudentIdOrderByIssuedAtDesc(actor.getId()).stream()
                .map(CertificateResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public CertificateResponse getCertificate(UUID certificateId, UserPrincipal actor) {
        Certificate cert = certRepo.findById(certificateId)
                .orElseThrow(() -> ApiException.notFound("Certificate not found"));
        boolean staff = accessService.canManageCourse(cert.getCourse(), actor);
        if (!staff && !cert.getStudent().getId().equals(actor.getId())) {
            throw ApiException.forbidden("Cannot view another student's certificate");
        }
        return CertificateResponse.from(cert);
    }

    @Transactional(readOnly = true)
    public CertificateVerificationResponse verifyCertificate(UUID certificateId) {
        Certificate cert = certRepo.findById(certificateId)
                .orElseThrow(() -> ApiException.notFound("Certificate not found"));
        return new CertificateVerificationResponse(
                true, cert.getId(), cert.getVerificationCode(),
                cert.getStudent().getFullName(), cert.getCourse().getCode(), cert.getCourse().getTitle(),
                cert.getCompletionPercentage(), cert.getIssuedAt()
        );
    }

    public record ReviewResponse(
            UUID id, UUID courseId, UUID studentId, String studentName,
            int rating, String comment, Instant createdAt, Instant updatedAt) {
        public static ReviewResponse from(CourseReview r) {
            return new ReviewResponse(r.getId(), r.getCourse().getId(), r.getStudent().getId(),
                    r.getStudent().getFullName(), r.getRating(), r.getComment(), r.getCreatedAt(), r.getUpdatedAt());
        }
    }

    public record CertificateResponse(
            UUID id, UUID courseId, String courseCode, String courseTitle,
            UUID studentId, String studentName, String verificationCode,
            int completionPercentage, Instant issuedAt) {
        public static CertificateResponse from(Certificate c) {
            return new CertificateResponse(c.getId(), c.getCourse().getId(), c.getCourse().getCode(),
                    c.getCourse().getTitle(), c.getStudent().getId(), c.getStudent().getFullName(),
                    c.getVerificationCode(), c.getCompletionPercentage(), c.getIssuedAt());
        }
    }

    public record CertificateVerificationResponse(
            boolean valid, UUID certificateId, String verificationCode,
            String recipientName, String courseCode, String courseTitle,
            int completionPercentage, Instant issuedAt) {}
}
