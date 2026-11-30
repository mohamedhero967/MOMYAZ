package com.momyaz.ai.controller;

import com.momyaz.ai.dto.CourseAiDtos.*;
import com.momyaz.ai.service.CourseAiService;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.course.dto.CourseDtos.MaterialResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/courses/{courseId}")
@Tag(name = "Course AI (RAG & Hints)", description = "Course-scoped RAG Q&A with citations, assignment hint mode, and material re-indexing")
public class CourseAiController {

    private final CourseAiService aiService;

    public CourseAiController(CourseAiService aiService) {
        this.aiService = aiService;
    }

    @PostMapping("/ai/ask")
    @Operation(summary = "Ask the course-scoped AI tutor",
            description = "Retrieves only from authorized course materials and returns grounded answers with file and page/slide citations.")
    public ResponseEntity<AskCourseAiResponse> ask(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody AskCourseAiRequest request) {
        return ResponseEntity.ok(aiService.ask(courseId, request, principal));
    }

    @PostMapping("/ai/hint")
    @Operation(summary = "Request a guided assignment hint",
            description = "Guides students without revealing an answer key or completed solution.")
    public ResponseEntity<AssignmentHintResponse> hint(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody AssignmentHintRequest request) {
        return ResponseEntity.ok(aiService.generateHint(courseId, request, principal));
    }

    @PostMapping("/materials/{materialId}/reindex")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Re-index a course material synchronously",
            description = "Safely deletes stale chunks and re-parses PDF/PPTX content with embeddings.")
    public ResponseEntity<MaterialResponse> reindex(
            @PathVariable UUID courseId,
            @PathVariable UUID materialId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(aiService.reindexMaterial(courseId, materialId, principal));
    }
}
