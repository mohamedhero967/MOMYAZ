package com.momyaz.course.repository;

import com.momyaz.course.domain.Course;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CourseRepository extends JpaRepository<Course, UUID> {
    boolean existsByCodeIgnoreCase(String code);
    Page<Course> findByInstructorId(UUID instructorId, Pageable pageable);
    List<Course> findByInstructorId(UUID instructorId);
    long countByInstructorId(UUID instructorId);
    long countByPublishedTrueAndArchivedFalse();
    long countByPublishedFalse();
    long countByArchivedTrue();

    @Query("SELECT c FROM Course c JOIN Enrollment e ON e.course.id = c.id WHERE e.student.id = :studentId AND c.published = true AND c.archived = false")
    Page<Course> findEnrolledByStudentId(@Param("studentId") UUID studentId, Pageable pageable);

    @Query("""
            SELECT c FROM Course c
            WHERE c.published = true AND c.archived = false
              AND (:categoryId IS NULL OR c.category.id = :categoryId)
              AND (:instructorId IS NULL OR c.instructor.id = :instructorId)
              AND (:freeOnly IS NULL OR (:freeOnly = true AND c.priceAmount = 0) OR (:freeOnly = false AND c.priceAmount > 0))
              AND (:difficulty IS NULL OR UPPER(c.difficulty) = UPPER(:difficulty))
              AND (:search IS NULL OR LOWER(c.title) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(COALESCE(c.description, '')) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(c.code) LIKE LOWER(CONCAT('%', :search, '%')))
            """)
    Page<Course> searchCatalog(
            @Param("search") String search,
            @Param("categoryId") UUID categoryId,
            @Param("instructorId") UUID instructorId,
            @Param("freeOnly") Boolean freeOnly,
            @Param("difficulty") String difficulty,
            Pageable pageable);
}
