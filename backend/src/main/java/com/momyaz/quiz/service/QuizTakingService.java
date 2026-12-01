package com.momyaz.quiz.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.momyaz.auth.domain.Role;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.api.PageResponse;
import com.momyaz.course.service.CourseAccessService;
import com.momyaz.quiz.domain.*;
import com.momyaz.quiz.dto.QuizDtos.*;
import com.momyaz.quiz.repository.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuizTakingService {

    private final QuizAuthoringService authoring;
    private final QuizQuestionRepository questionRepo;
    private final QuizAttemptRepository attemptRepo;
    private final QuizAnswerRepository answerRepo;
    private final UserRepository userRepo;
    private final CourseAccessService courseAccess;
    private final ObjectMapper objectMapper;

    public QuizTakingService(
            QuizAuthoringService authoring,
            QuizQuestionRepository questionRepo,
            QuizAttemptRepository attemptRepo,
            QuizAnswerRepository answerRepo,
            UserRepository userRepo,
            CourseAccessService courseAccess,
            ObjectMapper objectMapper) {
        this.authoring = authoring;
        this.questionRepo = questionRepo;
        this.attemptRepo = attemptRepo;
        this.answerRepo = answerRepo;
        this.userRepo = userRepo;
        this.courseAccess = courseAccess;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public AttemptResponse start(UUID quizId, UserPrincipal principal) {
        if (principal.getRole() != Role.STUDENT) {
            throw ApiException.forbidden("Only enrolled students may take quizzes");
        }
        Quiz quiz = authoring.findQuiz(quizId);
        courseAccess.requireCanViewCourse(quiz.getCourse().getId(), principal);
        if (quiz.getStatus() != QuizStatus.PUBLISHED) {
            throw ApiException.badRequest("Quiz is not open for attempts");
        }
        BigDecimal maxScore = questionRepo.findByQuizIdOrderBySortOrderAscCreatedAtAsc(quizId).stream()
                .map(QuizQuestion::getPoints).reduce(BigDecimal.ZERO, BigDecimal::add);

        QuizAttempt attempt = new QuizAttempt();
        attempt.setQuiz(quiz);
        attempt.setStudent(userRepo.findById(principal.getId()).orElseThrow(() -> ApiException.notFound("Student not found")));
        attempt.setStatus(AttemptStatus.IN_PROGRESS);
        attempt.setStartedAt(Instant.now());
        attempt.setMaxScore(maxScore);
        return mapAttempt(attemptRepo.save(attempt), false);
    }

    @Transactional
    public AttemptResponse submit(UUID attemptId, SubmitAttemptRequest req, UserPrincipal principal) {
        QuizAttempt attempt = attemptRepo.findById(attemptId)
                .orElseThrow(() -> ApiException.notFound("Quiz attempt not found"));
        if (!attempt.getStudent().getId().equals(principal.getId())) {
            throw ApiException.forbidden("Cannot submit another student's attempt");
        }
        if (attempt.getStatus() != AttemptStatus.IN_PROGRESS) {
            throw ApiException.conflict("Quiz attempt already submitted");
        }
        courseAccess.requireCanViewCourse(attempt.getQuiz().getCourse().getId(), principal);

        // Enforce server-side quiz time limit if configured.
        Instant expiresAt = computeExpiresAt(attempt);
        Instant now = Instant.now();
        if (expiresAt != null && now.isAfter(expiresAt)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "QUIZ_TIME_LIMIT_EXCEEDED",
                    "Quiz time limit expired at " + expiresAt);
        }

        Map<UUID, QuizQuestion> qMap = new HashMap<>();
        questionRepo.findByQuizIdOrderBySortOrderAscCreatedAtAsc(attempt.getQuiz().getId())
                .forEach(q -> qMap.put(q.getId(), q));

        // Pre-validate all submitted answers before persisting or scoring:
        // reject duplicate questionIds, unknown questions, and invalid MCQ option indexes.
        Set<UUID> seenQuestionIds = new HashSet<>();
        for (SubmitAnswerItem item : req.answers()) {
            if (!seenQuestionIds.add(item.questionId())) {
                throw ApiException.badRequest("Duplicate questionId in submission: " + item.questionId());
            }
            QuizQuestion q = qMap.get(item.questionId());
            if (q == null) {
                throw ApiException.badRequest("Invalid question ID: " + item.questionId());
            }
            if (q.getQuestionType() == QuestionType.MCQ) {
                List<String> options = parseOptions(q.getOptionsJson());
                if (item.selectedOptionIndex() == null || item.selectedOptionIndex() < 0
                        || item.selectedOptionIndex() >= options.size()) {
                    throw ApiException.badRequest("Invalid selectedOptionIndex for MCQ question " + q.getId());
                }
            }
        }

        for (SubmitAnswerItem item : req.answers()) {
            QuizQuestion q = qMap.get(item.questionId());
            QuizAnswer ans = answerRepo.findByAttemptIdAndQuestionId(attemptId, q.getId()).orElseGet(() -> {
                QuizAnswer a = new QuizAnswer();
                a.setAttempt(attempt);
                a.setQuestion(q);
                return a;
            });
            if (q.getQuestionType() == QuestionType.MCQ) {
                ans.setSelectedOptionIndex(item.selectedOptionIndex());
                BigDecimal pts = Objects.equals(item.selectedOptionIndex(), q.getCorrectOptionIndex())
                        ? q.getPoints() : BigDecimal.ZERO;
                ans.setPointsAwarded(pts);
                ans.setNeedsReview(false);
            } else {
                ans.setShortAnswerText(item.shortAnswerText());
                ans.setPointsAwarded(null);
                ans.setNeedsReview(true);
            }
            answerRepo.save(ans);
        }
        answerRepo.flush();

        // Compute score strictly from unique persisted answers and cap at maxScore.
        List<QuizAnswer> persisted = answerRepo.findByAttemptId(attemptId);
        BigDecimal autoScore = persisted.stream()
                .filter(a -> a.getQuestion().getQuestionType() == QuestionType.MCQ && a.getPointsAwarded() != null)
                .map(QuizAnswer::getPointsAwarded)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (autoScore.compareTo(attempt.getMaxScore()) > 0) {
            autoScore = attempt.getMaxScore();
        }
        boolean hasShortAnswer = persisted.stream().anyMatch(QuizAnswer::isNeedsReview);

        attempt.setSubmittedAt(now);
        attempt.setAutoScore(autoScore);
        attempt.setManualScore(BigDecimal.ZERO);
        attempt.setTotalScore(autoScore);
        attempt.setStatus(hasShortAnswer ? AttemptStatus.SUBMITTED : AttemptStatus.GRADED);
        return mapAttempt(attemptRepo.save(attempt), false);
    }

    @Transactional
    public AttemptResponse reviewShortAnswers(UUID attemptId, ReviewAttemptRequest req, UserPrincipal actor) {
        QuizAttempt attempt = attemptRepo.findById(attemptId)
                .orElseThrow(() -> ApiException.notFound("Quiz attempt not found"));
        courseAccess.requireCanManageCourse(attempt.getQuiz().getCourse().getId(), actor);
        if (attempt.getStatus() == AttemptStatus.IN_PROGRESS) {
            throw ApiException.badRequest("Attempt must be submitted before review");
        }
        Set<UUID> seen = new HashSet<>();
        for (ReviewShortAnswerItem item : req.reviews()) {
            if (!seen.add(item.questionId())) {
                throw ApiException.badRequest("Duplicate questionId in review: " + item.questionId());
            }
            QuizAnswer ans = answerRepo.findByAttemptIdAndQuestionId(attemptId, item.questionId())
                    .orElseThrow(() -> ApiException.notFound("Answer not found"));
            if (ans.getQuestion().getQuestionType() != QuestionType.SHORT_ANSWER) {
                throw ApiException.badRequest("Only SHORT_ANSWER questions support manual review");
            }
            if (item.pointsAwarded().compareTo(ans.getQuestion().getPoints()) > 0) {
                throw ApiException.badRequest("Awarded points exceed question max");
            }
            ans.setPointsAwarded(item.pointsAwarded());
            ans.setInstructorFeedback(item.instructorFeedback());
            ans.setNeedsReview(false);
            answerRepo.save(ans);
        }
        List<QuizAnswer> saved = answerRepo.findByAttemptId(attemptId);
        BigDecimal manual = saved.stream()
                .filter(a -> a.getQuestion().getQuestionType() == QuestionType.SHORT_ANSWER && a.getPointsAwarded() != null)
                .map(QuizAnswer::getPointsAwarded)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean stillPending = saved.stream().anyMatch(QuizAnswer::isNeedsReview);
        BigDecimal total = attempt.getAutoScore().add(manual);
        if (total.compareTo(attempt.getMaxScore()) > 0) {
            total = attempt.getMaxScore();
        }
        attempt.setManualScore(manual);
        attempt.setTotalScore(total);
        attempt.setStatus(stillPending ? AttemptStatus.SUBMITTED : AttemptStatus.GRADED);
        return mapAttempt(attemptRepo.save(attempt), true);
    }

    @Transactional(readOnly = true)
    public AttemptResponse getAttempt(UUID attemptId, UserPrincipal actor) {
        QuizAttempt attempt = attemptRepo.findById(attemptId)
                .orElseThrow(() -> ApiException.notFound("Quiz attempt not found"));
        boolean staff = courseAccess.canManageCourse(attempt.getQuiz().getCourse(), actor);
        if (!staff && !attempt.getStudent().getId().equals(actor.getId())) {
            throw ApiException.forbidden("Cannot view another student's quiz attempt");
        }
        return mapAttempt(attempt, staff);
    }

    @Transactional(readOnly = true)
    public PageResponse<AttemptResponse> listAttempts(UUID quizId, UserPrincipal actor, Pageable pageable) {
        Quiz quiz = authoring.findQuiz(quizId);
        courseAccess.requireCanViewCourse(quiz.getCourse().getId(), actor);
        boolean staff = courseAccess.canManageCourse(quiz.getCourse(), actor);
        var page = staff
                ? attemptRepo.findByQuizId(quizId, pageable)
                : attemptRepo.findByQuizIdAndStudentId(quizId, actor.getId(), pageable);
        return PageResponse.from(page.map(a -> mapAttempt(a, staff)));
    }

    public AttemptResponse mapAttempt(QuizAttempt attempt, boolean includeKeys) {
        List<QuizQuestionResponse> qs = questionRepo
                .findByQuizIdOrderBySortOrderAscCreatedAtAsc(attempt.getQuiz().getId()).stream()
                .map(q -> authoring.mapQuestion(q, includeKeys)).toList();
        List<AttemptAnswerResponse> as = answerRepo.findByAttemptId(attempt.getId()).stream()
                .map(a -> new AttemptAnswerResponse(
                        a.getQuestion().getId(), a.getQuestion().getQuestionType(),
                        a.getSelectedOptionIndex(), a.getShortAnswerText(),
                        a.getPointsAwarded(), a.getInstructorFeedback(), a.isNeedsReview())).toList();
        return new AttemptResponse(
                attempt.getId(), attempt.getQuiz().getId(),
                attempt.getStudent().getId(), attempt.getStudent().getFullName(),
                attempt.getStatus(), attempt.getStartedAt(), computeExpiresAt(attempt), attempt.getSubmittedAt(),
                attempt.getAutoScore(), attempt.getManualScore(), attempt.getTotalScore(), attempt.getMaxScore(),
                qs, as);
    }

    private Instant computeExpiresAt(QuizAttempt attempt) {
        Integer limit = attempt.getQuiz().getTimeLimitMinutes();
        if (limit == null || attempt.getStartedAt() == null) {
            return null;
        }
        return attempt.getStartedAt().plusSeconds(limit * 60L);
    }

    private List<String> parseOptions(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }
}
