package com.momyaz.course.service;

import com.momyaz.common.api.ApiException;
import com.momyaz.common.api.PageResponse;
import com.momyaz.course.domain.Course;
import com.momyaz.course.domain.CourseCategory;
import com.momyaz.course.dto.CourseDtos.CatalogCourseResponse;
import com.momyaz.course.dto.CourseDtos.CategoryRequest;
import com.momyaz.course.dto.CourseDtos.CategoryResponse;
import com.momyaz.course.repository.CourseCategoryRepository;
import com.momyaz.course.repository.CourseModuleRepository;
import com.momyaz.course.repository.CourseRepository;
import com.momyaz.course.repository.EnrollmentRepository;
import com.momyaz.course.repository.LessonRepository;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CatalogService {

    private final CourseRepository courseRepo;
    private final CourseCategoryRepository categoryRepo;
    private final CourseModuleRepository moduleRepo;
    private final LessonRepository lessonRepo;
    private final EnrollmentRepository enrollmentRepo;
    private final JdbcTemplate jdbcTemplate;

    public CatalogService(
            CourseRepository courseRepo,
            CourseCategoryRepository categoryRepo,
            CourseModuleRepository moduleRepo,
            LessonRepository lessonRepo,
            EnrollmentRepository enrollmentRepo,
            JdbcTemplate jdbcTemplate) {
        this.courseRepo = courseRepo;
        this.categoryRepo = categoryRepo;
        this.moduleRepo = moduleRepo;
        this.lessonRepo = lessonRepo;
        this.enrollmentRepo = enrollmentRepo;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public PageResponse<CatalogCourseResponse> searchPublishedCourses(
            String search, UUID categoryId, UUID instructorId, Boolean freeOnly, String difficulty, Pageable pageable) {
        String cleanSearch = (search != null && !search.isBlank()) ? search.trim() : null;
        String cleanDiff = (difficulty != null && !difficulty.isBlank()) ? difficulty.trim() : null;
        return PageResponse.from(courseRepo
                .searchCatalog(cleanSearch, categoryId, instructorId, freeOnly, cleanDiff, pageable)
                .map(this::toCatalogDto));
    }

    @Transactional(readOnly = true)
    public CatalogCourseResponse getPublishedCourseDetails(UUID courseId) {
        Course course = courseRepo.findById(courseId)
                .filter(Course::isVisibleToStudents)
                .orElseThrow(() -> ApiException.notFound("Published course not found"));
        return toCatalogDto(course);
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> listCategories() {
        return categoryRepo.findAll().stream().map(CategoryResponse::from).toList();
    }

    @Transactional
    public CategoryResponse createCategory(CategoryRequest req) {
        String slug = req.slug().trim().toLowerCase(Locale.ROOT);
        if (categoryRepo.existsBySlugIgnoreCase(slug)) {
            throw ApiException.conflict("Category slug already exists: " + slug);
        }
        CourseCategory cat = new CourseCategory();
        cat.setSlug(slug);
        cat.setName(req.name().trim());
        cat.setDescription(req.description());
        return CategoryResponse.from(categoryRepo.save(cat));
    }

    @Transactional
    public CategoryResponse updateCategory(UUID categoryId, CategoryRequest req) {
        CourseCategory cat = categoryRepo.findById(categoryId)
                .orElseThrow(() -> ApiException.notFound("Category not found"));
        cat.setSlug(req.slug().trim().toLowerCase(Locale.ROOT));
        cat.setName(req.name().trim());
        cat.setDescription(req.description());
        return CategoryResponse.from(categoryRepo.save(cat));
    }

    @Transactional
    public void deleteCategory(UUID categoryId) {
        CourseCategory cat = categoryRepo.findById(categoryId)
                .orElseThrow(() -> ApiException.notFound("Category not found"));
        categoryRepo.delete(cat);
    }

    private CatalogCourseResponse toCatalogDto(Course c) {
        long modules = moduleRepo.findByCourseIdOrderBySortOrderAscCreatedAtAsc(c.getId()).size();
        long lessons = lessonRepo.countByCourseId(c.getId());
        long enrolled = enrollmentRepo.countByCourseId(c.getId());
        Double avgRating = null;
        long reviewCount = 0;
        try {
            var row = jdbcTemplate.queryForMap(
                    "SELECT COUNT(*) AS cnt, AVG(CAST(rating AS DOUBLE PRECISION)) AS avg_r FROM course_reviews WHERE course_id = ?",
                    c.getId());
            reviewCount = ((Number) row.get("cnt")).longValue();
            if (reviewCount > 0 && row.get("avg_r") != null) {
                avgRating = Math.round(((Number) row.get("avg_r")).doubleValue() * 100.0) / 100.0;
            }
        } catch (Exception ignored) {
        }
        return new CatalogCourseResponse(
                c.getId(), c.getCode(), c.getTitle(), c.getDescription(),
                c.getInstructor().getId(), c.getInstructor().getFullName(),
                c.getCategory() != null ? c.getCategory().getId() : null,
                c.getCategory() != null ? c.getCategory().getName() : null,
                c.getThumbnailUrl(), c.getPriceAmount(), c.getCurrency(), c.isPaid(),
                c.getDifficulty(), c.getEstimatedDurationMinutes(),
                c.getLearningObjectives(), c.getPrerequisites(), c.getLanguage(),
                c.isAllowSubscriptionAccess(), modules, lessons, enrolled, avgRating, reviewCount
        );
    }
}
