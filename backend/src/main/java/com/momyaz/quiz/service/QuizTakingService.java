package com.momyaz.quiz.service;

import com.momyaz.auth.domain.Role;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.ApiException;
import com.momyaz.course.service.CourseAccessService;
import com.momyaz.quiz.domain.*;
import com.momyaz.quiz.dto.QuizDtos.*;
import com.momyaz.quiz.repository.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.momyaz.common.api.PageResponse;

@Service
public class QuizTakingService {

    private final QuizAuthoringService authoring;
    private final QuizQuestionRepository questionRepo;
    private final QuizAttemptRepository attemptRepo;
    private final QuizAnswerRepository answerRepo;
    private final UserRepository userRepo;
    private final CourseAccessService courseAccess;

    public QuizTakingService(
            QuizAuthoringService authoring,
            QuizQuestionRepository questionRepo,
            QuizAttemptRepository attemptRepo,
            QuizAnswerRepository answerRepo,
            UserRepository userRepo,
            CourseAccessService courseAccess) {
        this.authoring = authoring;
        this.questionRepo = questionRepo;
        this.attemptRepo = attemptRepo;
        this.answerRepo = answerRepo;
        this.userRepo = userRepo;
        this.courseAccess = courseAccess;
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
        QuizAttempt attempt = attemptRepo.findById(attemptId).orElseThrow(() -> ApiException.notFound("Quiz attempt not found"));
        if (!attempt.getStudent().getId().equals(principal.getId())) {
            throw ApiException.forbidden("Cannot submit another student's attempt");
        }
        if (attempt.getStatus() != AttemptStatus.IN_PROGRESS) {
            throw ApiException.conflict("Quiz attempt already submitted");
        }

        Map<UUID, QuizQuestion> qMap = new HashMap<>();
        questionRepo.findByQuizIdOrderBySortOrderAscCreatedAtAsc(attempt.getQuiz().getId())
                .forEach(q -> qMap.put(q.getId(), q));

        BigDecimal autoScore = BigDecimal.ZERO;
        boolean hasShortAnswer = false;
        for (SubmitAnswerItem item : req.answers()) {
            QuizQuestion q = qMap.get(item.questionId());
            if (q == null) {
                throw ApiException.badRequest("Invalid question ID: " + item.questionId());
            }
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
                autoScore = autoScore.add(pts);
            } else {
                ans.setShortAnswerText(item.shortAnswerText());
                ans.setPointsAwarded(null);
                ans.setNeedsReview(true);
                hasShortAnswer = true;
            }
            answerRepo.save(ans);
        }

        attempt.setSubmittedAt(Instant.now());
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
        for (ReviewShortAnswerItem item : req.reviews()) {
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
        attempt.setManualScore(manual);
        attempt.setTotalScore(attempt.getAutoScore().add(manual));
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
                attempt.getStatus(), attempt.getStartedAt(), attempt.getSubmittedAt(),
                attempt.getAutoScore(), attempt.getManualScore(), attempt.getTotalScore(), attempt.getMaxScore(),
                qs, as);
    }
}
