package com.momyaz.quiz.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.momyaz.ai.domain.MaterialChunk;
import com.momyaz.ai.provider.LlmProvider;
import com.momyaz.ai.repository.MaterialChunkRepository;
import com.momyaz.ai.repository.VectorSearchService.ScoredChunk;
import com.momyaz.auth.domain.User;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.api.PageResponse;
import com.momyaz.course.domain.Course;
import com.momyaz.course.domain.CourseMaterial;
import com.momyaz.course.repository.CourseMaterialRepository;
import com.momyaz.course.service.CourseAccessService;
import com.momyaz.notification.domain.NotificationType;
import com.momyaz.notification.service.NotificationService;
import com.momyaz.quiz.domain.QuestionType;
import com.momyaz.quiz.domain.Quiz;
import com.momyaz.quiz.domain.QuizQuestion;
import com.momyaz.quiz.domain.QuizStatus;
import com.momyaz.quiz.dto.QuizDtos.*;
import com.momyaz.quiz.repository.QuizQuestionRepository;
import com.momyaz.quiz.repository.QuizRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuizAuthoringService {

    private final QuizRepository quizRepo;
    private final QuizQuestionRepository questionRepo;
    private final CourseMaterialRepository materialRepo;
    private final MaterialChunkRepository chunkRepo;
    private final UserRepository userRepo;
    private final CourseAccessService accessService;
    private final LlmProvider llmProvider;
    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;

    public QuizAuthoringService(
            QuizRepository quizRepo,
            QuizQuestionRepository questionRepo,
            CourseMaterialRepository materialRepo,
            MaterialChunkRepository chunkRepo,
            UserRepository userRepo,
            CourseAccessService accessService,
            LlmProvider llmProvider,
            NotificationService notificationService,
            ObjectMapper objectMapper) {
        this.quizRepo = quizRepo;
        this.questionRepo = questionRepo;
        this.materialRepo = materialRepo;
        this.chunkRepo = chunkRepo;
        this.userRepo = userRepo;
        this.accessService = accessService;
        this.llmProvider = llmProvider;
        this.notificationService = notificationService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public QuizDetailResponse generateDraft(UUID courseId, GenerateQuizRequest req, UserPrincipal actor) {
        Course course = accessService.requireCanManageCourse(courseId, actor);
        if (req.mcqCount() + req.shortAnswerCount() < 1) {
            throw ApiException.badRequest("At least one question must be requested");
        }
        List<CourseMaterial> materials = materialRepo.findByCourseIdAndIdIn(courseId, req.materialIds());
        if (materials.size() != req.materialIds().size()) {
            throw ApiException.badRequest("Selected materials must belong to this course");
        }
        List<MaterialChunk> chunks = chunkRepo.findByCourseIdAndMaterialIdIn(courseId, req.materialIds());
        if (chunks.isEmpty()) {
            throw ApiException.badRequest("Selected materials have no indexed content yet");
        }

        List<ScoredChunk> context = chunks.stream()
                .map(c -> new ScoredChunk(
                        c.getId(), c.getMaterial().getId(), c.getMaterial().getOriginalFilename(),
                        c.getPageOrSlideNumber(), c.getLocationLabel(), c.getContent(), 1.0))
                .toList();

        List<LlmProvider.GeneratedQuestion> items = llmProvider.generateQuizQuestions(
                course.getTitle(), context, req.mcqCount(), req.shortAnswerCount());

        User creator = userRepo.findById(actor.getId())
                .orElseThrow(() -> ApiException.notFound("User not found"));

        Quiz quiz = new Quiz();
        quiz.setCourse(course);
        quiz.setCreatedBy(creator);
        quiz.setTitle(req.title().trim());
        quiz.setDescription(req.description());
        quiz.setStatus(QuizStatus.DRAFT);
        quiz.setTimeLimitMinutes(req.timeLimitMinutes());
        quiz.setSourceMaterialIds(toJson(req.materialIds()));
        quiz = quizRepo.save(quiz);

        int idx = 0;
        for (LlmProvider.GeneratedQuestion g : items) {
            QuizQuestion q = new QuizQuestion();
            q.setQuiz(quiz);
            q.setSortOrder(idx++);
            q.setQuestionType(QuestionType.valueOf(g.type()));
            q.setPrompt(g.prompt());
            q.setOptionsJson(g.options() != null ? toJson(g.options()) : null);
            q.setCorrectOptionIndex(g.correctOptionIndex());
            q.setModelAnswer(g.modelAnswer());
            q.setPoints(q.getQuestionType() == QuestionType.MCQ ? BigDecimal.ONE : BigDecimal.valueOf(2));
            q.setSourceMaterialId(g.sourceMaterialId() != null ? UUID.fromString(g.sourceMaterialId()) : null);
            q.setSourcePageOrSlide(g.sourcePageOrSlide());
            questionRepo.save(q);
        }

        return mapDetail(quiz, true);
    }

    @Transactional
    public QuizDetailResponse updateDraft(UUID quizId, UpdateQuizRequest req, UserPrincipal actor) {
        Quiz quiz = findQuiz(quizId);
        accessService.requireCanManageCourse(quiz.getCourse().getId(), actor);
        if (quiz.getStatus() != QuizStatus.DRAFT) {
            throw ApiException.conflict("Only DRAFT quizzes can be modified");
        }

        quiz.setTitle(req.title().trim());
        quiz.setDescription(req.description());
        quiz.setTimeLimitMinutes(req.timeLimitMinutes());
        quiz = quizRepo.save(quiz);

        questionRepo.deleteByQuizId(quizId);
        questionRepo.flush();

        int idx = 0;
        for (EditableQuestionRequest qReq : req.questions()) {
            validateQuestionRequest(qReq);
            QuizQuestion q = new QuizQuestion();
            q.setQuiz(quiz);
            q.setSortOrder(idx++);
            q.setQuestionType(qReq.questionType());
            q.setPrompt(qReq.prompt().trim());
            q.setOptionsJson(qReq.options() != null ? toJson(qReq.options()) : null);
            q.setCorrectOptionIndex(qReq.correctOptionIndex());
            q.setModelAnswer(qReq.modelAnswer());
            q.setPoints(qReq.points() != null ? qReq.points() : BigDecimal.ONE);
            q.setSourceMaterialId(qReq.sourceMaterialId());
            q.setSourcePageOrSlide(qReq.sourcePageOrSlide());
            questionRepo.save(q);
        }

        return mapDetail(quiz, true);
    }

    @Transactional
    public QuizDetailResponse publish(UUID quizId, UserPrincipal actor) {
        Quiz quiz = findQuiz(quizId);
        accessService.requireCanManageCourse(quiz.getCourse().getId(), actor);
        if (questionRepo.findByQuizIdOrderBySortOrderAscCreatedAtAsc(quizId).isEmpty()) {
            throw ApiException.badRequest("Quiz has no questions to publish");
        }
        quiz.setStatus(QuizStatus.PUBLISHED);
        quiz.setPublishedAt(Instant.now());
        quiz = quizRepo.save(quiz);

        notificationService.notifyCourseStudents(
                quiz.getCourse().getId(),
                NotificationType.QUIZ_PUBLISHED,
                "Quiz published: " + quiz.getTitle(),
                "A new quiz is available in " + quiz.getCourse().getCode(),
                "QUIZ",
                quiz.getId()
        );
        return mapDetail(quiz, true);
    }

    @Transactional(readOnly = true)
    public PageResponse<QuizSummaryResponse> listByCourse(UUID courseId, UserPrincipal actor, Pageable pageable) {
        Course course = accessService.requireCanViewCourse(courseId, actor);
        Page<Quiz> page = accessService.canManageCourse(course, actor)
                ? quizRepo.findByCourseId(courseId, pageable)
                : quizRepo.findByCourseIdAndStatus(courseId, QuizStatus.PUBLISHED, pageable);
        return PageResponse.from(page.map(q -> new QuizSummaryResponse(
                q.getId(), q.getCourse().getId(), q.getTitle(), q.getDescription(),
                q.getStatus(), q.getTimeLimitMinutes(), q.getPublishedAt(), q.getCreatedAt())));
    }

    @Transactional(readOnly = true)
    public QuizDetailResponse getQuiz(UUID quizId, UserPrincipal actor) {
        Quiz quiz = findQuiz(quizId);
        Course course = accessService.requireCanViewCourse(quiz.getCourse().getId(), actor);
        boolean instructorView = accessService.canManageCourse(course, actor);
        if (!instructorView && quiz.getStatus() != QuizStatus.PUBLISHED) {
            throw ApiException.notFound("Quiz not found");
        }
        return mapDetail(quiz, instructorView);
    }

    public Quiz findQuiz(UUID quizId) {
        return quizRepo.findById(quizId).orElseThrow(() -> ApiException.notFound("Quiz not found"));
    }

    public QuizQuestionResponse mapQuestion(QuizQuestion q, boolean includeKeys) {
        return new QuizQuestionResponse(
                q.getId(), q.getSortOrder(), q.getQuestionType(), q.getPrompt(),
                fromJsonList(q.getOptionsJson()),
                includeKeys ? q.getCorrectOptionIndex() : null,
                includeKeys ? q.getModelAnswer() : null,
                q.getPoints(), q.getSourceMaterialId(), q.getSourcePageOrSlide()
        );
    }

    private void validateQuestionRequest(EditableQuestionRequest qReq) {
        if (qReq.questionType() == QuestionType.MCQ) {
            if (qReq.options() == null || qReq.options().size() < 2) {
                throw ApiException.badRequest("MCQ questions require at least 2 options");
            }
            if (qReq.correctOptionIndex() == null || qReq.correctOptionIndex() < 0
                    || qReq.correctOptionIndex() >= qReq.options().size()) {
                throw ApiException.badRequest("Invalid MCQ correctOptionIndex");
            }
        }
    }

    private QuizDetailResponse mapDetail(Quiz quiz, boolean includeKeys) {
        List<QuizQuestionResponse> questions = questionRepo
                .findByQuizIdOrderBySortOrderAscCreatedAtAsc(quiz.getId()).stream()
                .map(q -> mapQuestion(q, includeKeys))
                .toList();
        return new QuizDetailResponse(
                quiz.getId(), quiz.getCourse().getId(), quiz.getTitle(), quiz.getDescription(),
                quiz.getStatus(), quiz.getTimeLimitMinutes(), quiz.getPublishedAt(), questions);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize JSON", ex);
        }
    }

    private List<String> fromJsonList(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return null;
        }
    }
}
