package com.momyaz.assignment.service;

import com.momyaz.assignment.domain.Assignment;
import com.momyaz.assignment.domain.Submission;
import com.momyaz.assignment.domain.SubmissionRevision;
import com.momyaz.assignment.domain.SubmissionStatus;
import com.momyaz.assignment.dto.AssignmentDtos.*;
import com.momyaz.assignment.repository.AssignmentRepository;
import com.momyaz.assignment.repository.SubmissionRepository;
import com.momyaz.assignment.repository.SubmissionRevisionRepository;
import com.momyaz.audit.service.AuditLogService;
import com.momyaz.auth.domain.Role;
import com.momyaz.auth.domain.User;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.api.PageResponse;
import com.momyaz.common.config.MomyazProperties;
import com.momyaz.common.storage.FileValidationHelper;
import com.momyaz.common.storage.StorageService;
import com.momyaz.course.domain.Course;
import com.momyaz.course.service.CourseAccessService;
import com.momyaz.notification.domain.NotificationType;
import com.momyaz.notification.service.NotificationService;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class AssignmentService {

    private final AssignmentRepository assignmentRepo;
    private final SubmissionRepository submissionRepo;
    private final SubmissionRevisionRepository revisionRepo;
    private final UserRepository userRepo;
    private final CourseAccessService courseAccess;
    private final StorageService storage;
    private final NotificationService notifications;
    private final AuditLogService auditLogService;
    private final MomyazProperties props;

    public AssignmentService(
            AssignmentRepository assignmentRepo,
            SubmissionRepository submissionRepo,
            SubmissionRevisionRepository revisionRepo,
            UserRepository userRepo,
            CourseAccessService courseAccess,
            StorageService storage,
            NotificationService notifications,
            AuditLogService auditLogService,
            MomyazProperties props) {
        this.assignmentRepo = assignmentRepo;
        this.submissionRepo = submissionRepo;
        this.revisionRepo = revisionRepo;
        this.userRepo = userRepo;
        this.courseAccess = courseAccess;
        this.storage = storage;
        this.notifications = notifications;
        this.auditLogService = auditLogService;
        this.props = props;
    }

    @Transactional
    public AssignmentResponse createAssignment(UUID courseId, CreateAssignmentRequest req, UserPrincipal actor) {
        Course course = courseAccess.requireCanManageCourse(courseId, actor);
        User creator = userRepo.findById(actor.getId())
                .orElseThrow(() -> ApiException.notFound("User not found"));

        Assignment entity = new Assignment();
        entity.setCourse(course);
        entity.setCreatedBy(creator);
        entity.setTitle(req.title().trim());
        entity.setDescription(req.description());
        entity.setDueAt(req.dueAt());
        entity.setMaxScore(req.maxScore() != null ? req.maxScore() : BigDecimal.valueOf(100));
        entity.setPublished(Boolean.TRUE.equals(req.published()));
        entity.setAllowLateSubmissions(req.allowLateSubmissions() == null || req.allowLateSubmissions());
        entity.setLatePenaltyPercent(req.latePenaltyPercent() != null ? req.latePenaltyPercent() : 10);
        entity.setAllowRevisions(req.allowRevisions() == null || req.allowRevisions());
        entity.setMaxRevisions(req.maxRevisions() != null ? req.maxRevisions() : 5);
        entity = assignmentRepo.save(entity);

        if (entity.isPublished()) {
            sendPublishedAlerts(entity);
        }
        return AssignmentResponse.from(entity);
    }

    @Transactional
    public AssignmentResponse publishAssignment(UUID assignmentId, UserPrincipal actor) {
        Assignment entity = getAssignmentOrThrow(assignmentId);
        courseAccess.requireCanManageCourse(entity.getCourse().getId(), actor);
        if (!entity.isPublished()) {
            entity.setPublished(true);
            entity = assignmentRepo.save(entity);
            sendPublishedAlerts(entity);
        }
        return AssignmentResponse.from(entity);
    }

    @Transactional(readOnly = true)
    public PageResponse<AssignmentResponse> listCourseAssignments(UUID courseId, UserPrincipal actor, Pageable pageable) {
        Course course = courseAccess.requireCanViewCourse(courseId, actor);
        Page<Assignment> page = courseAccess.canManageCourse(course, actor)
                ? assignmentRepo.findByCourseId(courseId, pageable)
                : assignmentRepo.findByCourseIdAndPublishedTrue(courseId, pageable);
        return PageResponse.from(page.map(AssignmentResponse::from));
    }

    @Transactional(readOnly = true)
    public AssignmentResponse getAssignment(UUID assignmentId, UserPrincipal actor) {
        Assignment entity = getAssignmentOrThrow(assignmentId);
        Course course = courseAccess.requireCanViewCourse(entity.getCourse().getId(), actor);
        if (!entity.isPublished() && !courseAccess.canManageCourse(course, actor)) {
            throw ApiException.notFound("Assignment not found");
        }
        return AssignmentResponse.from(entity);
    }

    @Transactional
    public SubmissionResponse submitAssignment(UUID assignmentId, MultipartFile file, String notes, UserPrincipal actor) {
        if (actor.getRole() != Role.STUDENT) {
            throw ApiException.forbidden("Only enrolled students can submit assignments");
        }
        Assignment assignment = getAssignmentOrThrow(assignmentId);
        courseAccess.requireCanViewCourse(assignment.getCourse().getId(), actor);
        if (!assignment.isPublished()) {
            throw ApiException.badRequest("Assignment is not published");
        }

        Instant now = Instant.now();
        boolean late = now.isAfter(assignment.getDueAt());
        if (late && !assignment.isAllowLateSubmissions()) {
            throw ApiException.badRequest("Deadline passed and late submissions are disabled");
        }

        String safeName = FileValidationHelper.validateAndExtractFilename(
                file, props.getStorage().getMaxSubmissionSizeBytes(), FileValidationHelper.SUBMISSION_EXTENSIONS);
        byte[] data = extractBytes(file);
        String mime = file.getContentType() != null ? file.getContentType() : "application/octet-stream";

        User student = userRepo.findById(actor.getId())
                .orElseThrow(() -> ApiException.notFound("Student not found"));

        Submission submission = submissionRepo.findByAssignmentIdAndStudentId(assignmentId, actor.getId()).orElse(null);
        int revNumber;
        if (submission == null) {
            revNumber = 1;
            submission = new Submission();
            submission.setAssignment(assignment);
            submission.setStudent(student);
            submission.setCurrentRevisionNumber(1);
            submission.setSubmittedAt(now);
            submission.setLate(late);
            submission.setStatus(late ? SubmissionStatus.LATE : SubmissionStatus.SUBMITTED);
            submission = submissionRepo.save(submission);
        } else {
            if (submission.getStatus() == SubmissionStatus.GRADED) {
                throw ApiException.conflict("Graded submissions cannot be revised");
            }
            if (!assignment.isAllowRevisions()) {
                throw ApiException.conflict("Revisions are disabled for this assignment");
            }
            if (submission.getCurrentRevisionNumber() >= assignment.getMaxRevisions()) {
                throw ApiException.badRequest("Maximum revision limit reached");
            }
            revNumber = submission.getCurrentRevisionNumber() + 1;
            submission.setCurrentRevisionNumber(revNumber);
            submission.setSubmittedAt(now);
            submission.setLate(late);
            submission.setStatus(late ? SubmissionStatus.LATE : SubmissionStatus.SUBMITTED);
            submission = submissionRepo.save(submission);
        }

        String objectKey = "courses/" + assignment.getCourse().getId()
                + "/assignments/" + assignmentId
                + "/submissions/" + submission.getId()
                + "/rev-" + revNumber + "-" + UUID.randomUUID() + "-" + safeName;
        storage.putObject(objectKey, data, mime);

        SubmissionRevision rev = new SubmissionRevision();
        rev.setSubmission(submission);
        rev.setRevisionNumber(revNumber);
        rev.setOriginalFilename(safeName);
        rev.setContentType(mime);
        rev.setFileSizeBytes(data.length);
        rev.setStorageKey(objectKey);
        rev.setNotes(notes);
        rev.setLate(late);
        rev.setSubmittedAt(now);
        revisionRepo.save(rev);

        return mapSubmission(submission);
    }

    @Transactional(readOnly = true)
    public SubmissionResponse getMySubmission(UUID assignmentId, UserPrincipal actor) {
        Assignment assignment = getAssignmentOrThrow(assignmentId);
        courseAccess.requireCanViewCourse(assignment.getCourse().getId(), actor);
        Submission sub = submissionRepo.findByAssignmentIdAndStudentId(assignmentId, actor.getId())
                .orElseThrow(() -> ApiException.notFound("No submission found for this assignment"));
        return mapSubmission(sub);
    }

    @Transactional(readOnly = true)
    public PageResponse<SubmissionResponse> listSubmissions(UUID assignmentId, UserPrincipal actor, Pageable pageable) {
        Assignment assignment = getAssignmentOrThrow(assignmentId);
        courseAccess.requireCanManageCourse(assignment.getCourse().getId(), actor);
        return PageResponse.from(submissionRepo.findByAssignmentId(assignmentId, pageable).map(this::mapSubmission));
    }

    @Transactional(readOnly = true)
    public SubmissionResponse getSubmission(UUID submissionId, UserPrincipal actor) {
        Submission sub = getSubmissionOrThrow(submissionId);
        checkReadPermission(sub, actor);
        return mapSubmission(sub);
    }

    @Transactional(readOnly = true)
    public DownloadedRevision downloadRevision(UUID submissionId, int revisionNumber, UserPrincipal actor) {
        Submission sub = getSubmissionOrThrow(submissionId);
        checkReadPermission(sub, actor);
        SubmissionRevision rev = revisionRepo.findBySubmissionIdAndRevisionNumber(submissionId, revisionNumber)
                .orElseThrow(() -> ApiException.notFound("Revision not found"));
        return new DownloadedRevision(rev.getOriginalFilename(), rev.getContentType(), storage.getObject(rev.getStorageKey()));
    }

    @Transactional
    public SubmissionResponse gradeSubmission(UUID submissionId, GradeSubmissionRequest req, UserPrincipal actor) {
        Submission sub = getSubmissionOrThrow(submissionId);
        courseAccess.requireCanManageCourse(sub.getAssignment().getCourse().getId(), actor);
        BigDecimal maxScore = sub.getAssignment().getMaxScore();
        if (req.score().compareTo(BigDecimal.ZERO) < 0 || req.score().compareTo(maxScore) > 0) {
            throw ApiException.badRequest("Score must be between 0 and assignment maximum (" + maxScore + ")");
        }
        User grader = userRepo.findById(actor.getId())
                .orElseThrow(() -> ApiException.notFound("Grader not found"));

        // Instructor provides pre-penalty rawScore; configured latePenaltyPercent is applied once if late.
        BigDecimal rawScore = req.score().setScale(2, RoundingMode.HALF_UP);
        int appliedPenalty = 0;
        BigDecimal finalScore = rawScore;
        if (sub.isLate() && sub.getAssignment().getLatePenaltyPercent() > 0) {
            appliedPenalty = sub.getAssignment().getLatePenaltyPercent();
            BigDecimal factor = BigDecimal.valueOf(100 - appliedPenalty)
                    .divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
            finalScore = rawScore.multiply(factor).setScale(2, RoundingMode.HALF_UP);
            if (finalScore.compareTo(BigDecimal.ZERO) < 0) {
                finalScore = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            }
            if (finalScore.compareTo(maxScore) > 0) {
                finalScore = maxScore;
            }
        }

        sub.setRawScore(rawScore);
        sub.setLatePenaltyAppliedPercent(appliedPenalty);
        sub.setScore(finalScore);
        sub.setFeedback(req.feedback().trim());
        sub.setGradedBy(grader);
        sub.setGradedAt(Instant.now());
        sub.setStatus(SubmissionStatus.GRADED);
        sub = submissionRepo.save(sub);

        auditLogService.record(actor, "GRADE_SUBMISSION", "SUBMISSION", sub.getId(), Map.of(
                "assignmentId", sub.getAssignment().getId().toString(),
                "rawScore", rawScore.toString(),
                "latePenaltyAppliedPercent", appliedPenalty,
                "finalScore", finalScore.toString()
        ));

        notifications.notifyUser(
                sub.getStudent(),
                NotificationType.SUBMISSION_GRADED,
                "Graded: " + sub.getAssignment().getTitle(),
                "Score: " + sub.getScore() + " / " + maxScore
                        + (appliedPenalty > 0 ? " (includes " + appliedPenalty + "% late penalty)" : ""),
                "SUBMISSION",
                sub.getId()
        );
        return mapSubmission(sub);
    }

    public Assignment getAssignmentOrThrow(UUID assignmentId) {
        return assignmentRepo.findById(assignmentId)
                .orElseThrow(() -> ApiException.notFound("Assignment not found"));
    }

    private Submission getSubmissionOrThrow(UUID submissionId) {
        return submissionRepo.findById(submissionId)
                .orElseThrow(() -> ApiException.notFound("Submission not found"));
    }

    private void checkReadPermission(Submission sub, UserPrincipal actor) {
        if (courseAccess.canManageCourse(sub.getAssignment().getCourse(), actor)) {
            return;
        }
        if (sub.getStudent().getId().equals(actor.getId())) {
            return;
        }
        throw ApiException.forbidden("You cannot view another student's submission");
    }

    private void sendPublishedAlerts(Assignment assignment) {
        notifications.notifyCourseStudents(
                assignment.getCourse().getId(),
                NotificationType.ASSIGNMENT_PUBLISHED,
                "New assignment: " + assignment.getTitle(),
                "Course " + assignment.getCourse().getCode() + " - Due " + assignment.getDueAt(),
                "ASSIGNMENT",
                assignment.getId()
        );
    }

    private SubmissionResponse mapSubmission(Submission sub) {
        List<SubmissionRevisionResponse> revisions = revisionRepo
                .findBySubmissionIdOrderByRevisionNumberDesc(sub.getId()).stream()
                .map(SubmissionRevisionResponse::from)
                .toList();
        return SubmissionResponse.from(sub, revisions);
    }

    private byte[] extractBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw ApiException.badRequest("Unable to read submission upload");
        }
    }

    public record DownloadedRevision(String filename, String contentType, byte[] content) {}
}
