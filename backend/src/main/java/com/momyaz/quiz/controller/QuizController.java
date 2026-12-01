package com.momyaz.quiz.controller;

import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.PageRequestFactory;
import com.momyaz.common.api.PageResponse;
import com.momyaz.quiz.dto.QuizDtos.*;
import com.momyaz.quiz.service.QuizAuthoringService;
import com.momyaz.quiz.service.QuizTakingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Quizzes", description = "AI-assisted quiz draft generation, publishing, student attempts, auto MCQ scoring, and short-answer review")
public class QuizController {

    private final QuizAuthoringService authoringService;
    private final QuizTakingService takingService;

    public QuizController(QuizAuthoringService authoringService, QuizTakingService takingService) {
        this.authoringService = authoringService;
        this.takingService = takingService;
    }

    @PostMapping("/courses/{courseId}/quizzes/generate")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Generate an editable MCQ + short-answer quiz draft from selected course materials")
    public ResponseEntity<QuizDetailResponse> generateDraft(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody GenerateQuizRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(authoringService.generateDraft(courseId, request, principal));
    }

    @GetMapping("/courses/{courseId}/quizzes")
    @Operation(summary = "List quizzes for a course")
    public ResponseEntity<PageResponse<QuizSummaryResponse>> listQuizzes(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(authoringService.listByCourse(
                courseId, principal, PageRequestFactory.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))));
    }

    @GetMapping("/quizzes/{quizId}")
    @Operation(summary = "Get quiz details", description = "Answer keys are withheld from students.")
    public ResponseEntity<QuizDetailResponse> getQuiz(
            @PathVariable UUID quizId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(authoringService.getQuiz(quizId, principal));
    }

    @PutMapping("/quizzes/{quizId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Edit a DRAFT quiz and its questions")
    public ResponseEntity<QuizDetailResponse> updateDraft(
            @PathVariable UUID quizId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody UpdateQuizRequest request) {
        return ResponseEntity.ok(authoringService.updateDraft(quizId, request, principal));
    }

    @PostMapping("/quizzes/{quizId}/publish")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Publish a quiz and notify enrolled students")
    public ResponseEntity<QuizDetailResponse> publishQuiz(
            @PathVariable UUID quizId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(authoringService.publish(quizId, principal));
    }

    @PostMapping("/quizzes/{quizId}/attempts")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Start a student quiz attempt", description = "Returns quiz questions without answer keys.")
    public ResponseEntity<AttemptResponse> startAttempt(
            @PathVariable UUID quizId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(takingService.start(quizId, principal));
    }

    @GetMapping("/quizzes/{quizId}/attempts")
    @Operation(summary = "List quiz attempts", description = "Students see their own attempts; instructors see all.")
    public ResponseEntity<PageResponse<AttemptResponse>> listAttempts(
            @PathVariable UUID quizId,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(takingService.listAttempts(
                quizId, principal, PageRequestFactory.of(page, size, Sort.by(Sort.Direction.DESC, "startedAt"))));
    }

    @GetMapping("/quiz-attempts/{attemptId}")
    @Operation(summary = "Get a quiz attempt by ID")
    public ResponseEntity<AttemptResponse> getAttempt(
            @PathVariable UUID attemptId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(takingService.getAttempt(attemptId, principal));
    }

    @PostMapping("/quiz-attempts/{attemptId}/submit")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Submit a quiz attempt", description = "Auto-scores MCQs and marks short answers for instructor review.")
    public ResponseEntity<AttemptResponse> submitAttempt(
            @PathVariable UUID attemptId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody SubmitAttemptRequest request) {
        return ResponseEntity.ok(takingService.submit(attemptId, request, principal));
    }

    @PutMapping("/quiz-attempts/{attemptId}/review")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Review and score short-answer responses for a quiz attempt")
    public ResponseEntity<AttemptResponse> reviewShortAnswers(
            @PathVariable UUID attemptId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ReviewAttemptRequest request) {
        return ResponseEntity.ok(takingService.reviewShortAnswers(attemptId, request, principal));
    }
}
