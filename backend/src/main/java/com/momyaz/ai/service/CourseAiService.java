package com.momyaz.ai.service;

import com.momyaz.ai.dto.CourseAiDtos.*;
import com.momyaz.ai.ingestion.MaterialIngestionService;
import com.momyaz.ai.provider.EmbeddingProvider;
import com.momyaz.ai.provider.LlmProvider;
import com.momyaz.ai.repository.VectorSearchService;
import com.momyaz.ai.repository.VectorSearchService.ScoredChunk;
import com.momyaz.assignment.domain.Assignment;
import com.momyaz.assignment.service.AssignmentService;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.config.MomyazProperties;
import com.momyaz.course.domain.CourseMaterial;
import com.momyaz.course.dto.CourseDtos.MaterialResponse;
import com.momyaz.course.repository.CourseMaterialRepository;
import com.momyaz.course.service.CourseAccessService;
import com.momyaz.course.service.MaterialService;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CourseAiService {

    private final CourseAccessService accessService;
    private final CourseMaterialRepository materialRepository;
    private final MaterialService materialService;
    private final MaterialIngestionService ingestionService;
    private final AssignmentService assignmentService;
    private final EmbeddingProvider embeddingProvider;
    private final VectorSearchService vectorSearchService;
    private final LlmProvider llmProvider;
    private final MomyazProperties properties;

    public CourseAiService(
            CourseAccessService accessService,
            CourseMaterialRepository materialRepository,
            MaterialService materialService,
            MaterialIngestionService ingestionService,
            AssignmentService assignmentService,
            EmbeddingProvider embeddingProvider,
            VectorSearchService vectorSearchService,
            LlmProvider llmProvider,
            MomyazProperties properties) {
        this.accessService = accessService;
        this.materialRepository = materialRepository;
        this.materialService = materialService;
        this.ingestionService = ingestionService;
        this.assignmentService = assignmentService;
        this.embeddingProvider = embeddingProvider;
        this.vectorSearchService = vectorSearchService;
        this.llmProvider = llmProvider;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public AskCourseAiResponse ask(UUID courseId, AskCourseAiRequest request, UserPrincipal principal) {
        // Strict access check BEFORE any vector retrieval.
        accessService.requireCanViewCourse(courseId, principal);

        List<UUID> scopedMaterialIds = validateCourseMaterials(courseId, request.materialIds());
        int topK = request.topK() != null ? Math.max(1, Math.min(request.topK(), 10)) : 4;

        float[] queryEmbedding = embeddingProvider.embed(request.question());
        List<ScoredChunk> candidates = vectorSearchService.searchCourseChunks(courseId, scopedMaterialIds, queryEmbedding, topK);

        double threshold = properties.getAi().getRagMinSimilarity();
        List<ScoredChunk> relevant = candidates.stream()
                .filter(c -> c.score() >= threshold)
                .toList();

        if (relevant.isEmpty()) {
            return new AskCourseAiResponse(
                    false,
                    "Insufficient evidence in the selected course materials to answer this question accurately.",
                    List.of()
            );
        }

        String answer = llmProvider.generateGroundedAnswer(request.question(), relevant);
        List<CitationDto> citations = relevant.stream().map(this::toCitation).toList();
        return new AskCourseAiResponse(true, answer, citations);
    }

    @Transactional(readOnly = true)
    public AssignmentHintResponse generateHint(UUID courseId, AssignmentHintRequest request, UserPrincipal principal) {
        accessService.requireCanViewCourse(courseId, principal);
        Assignment assignment = assignmentService.getAssignmentOrThrow(request.assignmentId());
        if (!assignment.getCourse().getId().equals(courseId)) {
            throw ApiException.badRequest("Assignment does not belong to the specified course");
        }

        float[] queryEmbedding = embeddingProvider.embed(assignment.getTitle() + " " + request.question());
        List<ScoredChunk> relevant = vectorSearchService.searchCourseChunks(courseId, null, queryEmbedding, 3).stream()
                .filter(c -> c.score() >= properties.getAi().getRagMinSimilarity())
                .toList();

        LlmProvider.HintOutput hint = llmProvider.generateAssignmentHint(
                assignment.getTitle(),
                assignment.getDescription(),
                request.question(),
                relevant);
        List<CitationDto> citations = relevant.stream().map(this::toCitation).toList();
        return new AssignmentHintResponse(assignment.getId(), true, hint.guidance(), hint.nextSteps(), citations);
    }

    public MaterialResponse reindexMaterial(UUID courseId, UUID materialId, UserPrincipal principal) {
        accessService.requireCanManageCourse(courseId, principal);
        materialService.findMaterialInCourse(courseId, materialId);
        CourseMaterial indexed = ingestionService.indexMaterialNow(materialId);
        return MaterialResponse.from(indexed);
    }

    private List<UUID> validateCourseMaterials(UUID courseId, List<UUID> requestedIds) {
        if (requestedIds == null || requestedIds.isEmpty()) {
            return null;
        }
        List<CourseMaterial> found = materialRepository.findByCourseIdAndIdIn(courseId, requestedIds);
        if (found.size() != requestedIds.size()) {
            throw ApiException.forbidden("One or more requested materials do not belong to this course");
        }
        return requestedIds;
    }

    private CitationDto toCitation(ScoredChunk chunk) {
        String excerpt = chunk.content().length() > 200 ? chunk.content().substring(0, 200) + "..." : chunk.content();
        return new CitationDto(
                chunk.materialId(),
                chunk.filename(),
                chunk.pageOrSlideNumber(),
                chunk.locationLabel(),
                excerpt,
                Math.round(chunk.score() * 1000.0) / 1000.0
        );
    }
}
