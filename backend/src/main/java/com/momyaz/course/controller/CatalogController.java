package com.momyaz.course.controller;

import com.momyaz.common.api.PageRequestFactory;
import com.momyaz.common.api.PageResponse;
import com.momyaz.course.dto.CourseDtos.CatalogCourseResponse;
import com.momyaz.course.dto.CourseDtos.CategoryRequest;
import com.momyaz.course.dto.CourseDtos.CategoryResponse;
import com.momyaz.course.service.CatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Catalog & Categories", description = "Public published-course discovery, search, filtering, and course categories")
public class CatalogController {

    private static final Set<String> CATALOG_SORT_FIELDS = Set.of("createdAt", "title", "priceAmount", "code");

    private final CatalogService catalogService;

    public CatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/catalog/courses")
    @SecurityRequirements
    @Operation(summary = "Browse and search published courses", description = "Public visitor-safe catalog with pagination, search, category/instructor/price/difficulty filters, and sorting.")
    public ResponseEntity<PageResponse<CatalogCourseResponse>> browseCatalog(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) UUID instructorId,
            @RequestParam(required = false) Boolean freeOnly,
            @RequestParam(required = false) String difficulty,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "DESC") String sortDirection) {
        return ResponseEntity.ok(catalogService.searchPublishedCourses(
                search, categoryId, instructorId, freeOnly, difficulty,
                PageRequestFactory.of(page, size, sortBy, sortDirection, CATALOG_SORT_FIELDS, "createdAt")));
    }

    @GetMapping("/catalog/courses/{courseId}")
    @SecurityRequirements
    @Operation(summary = "Get visitor-safe details for a published course")
    public ResponseEntity<CatalogCourseResponse> getCatalogCourse(@PathVariable UUID courseId) {
        return ResponseEntity.ok(catalogService.getPublishedCourseDetails(courseId));
    }

    @GetMapping("/categories")
    @SecurityRequirements
    @Operation(summary = "List course categories")
    public ResponseEntity<List<CategoryResponse>> listCategories() {
        return ResponseEntity.ok(catalogService.listCategories());
    }

    @PostMapping("/categories")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create a course category (admin)")
    public ResponseEntity<CategoryResponse> createCategory(@Valid @RequestBody CategoryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(catalogService.createCategory(request));
    }

    @PatchMapping("/categories/{categoryId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update a course category (admin)")
    public ResponseEntity<CategoryResponse> updateCategory(
            @PathVariable UUID categoryId,
            @Valid @RequestBody CategoryRequest request) {
        return ResponseEntity.ok(catalogService.updateCategory(categoryId, request));
    }

    @DeleteMapping("/categories/{categoryId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Delete a course category (admin)")
    public ResponseEntity<Void> deleteCategory(@PathVariable UUID categoryId) {
        catalogService.deleteCategory(categoryId);
        return ResponseEntity.noContent().build();
    }
}
