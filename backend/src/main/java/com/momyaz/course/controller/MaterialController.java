package com.momyaz.course.controller;

import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.PageRequestFactory;
import com.momyaz.common.api.PageResponse;
import com.momyaz.course.dto.CourseDtos.MaterialResponse;
import com.momyaz.course.service.MaterialService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/courses/{courseId}/materials")
@Tag(name = "Course Materials", description = "Private S3-backed course materials with authorized download and AI indexing status")
public class MaterialController {

    private final MaterialService materialService;

    public MaterialController(MaterialService materialService) {
        this.materialService = materialService;
    }

    @GetMapping
    @Operation(summary = "List materials in a course")
    public ResponseEntity<PageResponse<MaterialResponse>> listMaterials(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(materialService.listMaterials(
                courseId, principal, PageRequestFactory.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))));
    }

    @GetMapping("/{materialId}")
    @Operation(summary = "Get material metadata and AI indexing status")
    public ResponseEntity<MaterialResponse> getMaterial(
            @PathVariable UUID courseId,
            @PathVariable UUID materialId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(materialService.getMaterial(courseId, materialId, principal));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Upload a course material", description = "Stores file privately in S3 and triggers async AI indexing for PDF/PPTX.")
    public ResponseEntity<MaterialResponse> uploadMaterial(
            @PathVariable UUID courseId,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) UUID moduleId,
            @RequestParam(required = false) UUID lessonId,
            @RequestPart("file") MultipartFile file,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(materialService.uploadMaterial(courseId, title, moduleId, lessonId, file, principal));
    }

    @PutMapping(value = "/{materialId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Replace an existing course material file", description = "Removes stale AI chunks and re-indexes the replacement file.")
    public ResponseEntity<MaterialResponse> replaceMaterial(
            @PathVariable UUID courseId,
            @PathVariable UUID materialId,
            @RequestParam(required = false) String title,
            @RequestPart("file") MultipartFile file,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(materialService.replaceMaterial(courseId, materialId, title, file, principal));
    }

    @DeleteMapping("/{materialId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Delete a course material and its indexed chunks")
    public ResponseEntity<Void> deleteMaterial(
            @PathVariable UUID courseId,
            @PathVariable UUID materialId,
            @AuthenticationPrincipal UserPrincipal principal) {
        materialService.deleteMaterial(courseId, materialId, principal);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{materialId}/download")
    @Operation(summary = "Download an authorized course material")
    public ResponseEntity<byte[]> downloadMaterial(
            @PathVariable UUID courseId,
            @PathVariable UUID materialId,
            @AuthenticationPrincipal UserPrincipal principal) {
        MaterialService.DownloadedMaterial file = materialService.downloadMaterial(courseId, materialId, principal);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(file.contentType()));
        headers.setContentDisposition(ContentDisposition.attachment().filename(file.filename()).build());
        return ResponseEntity.ok().headers(headers).body(file.content());
    }
}
