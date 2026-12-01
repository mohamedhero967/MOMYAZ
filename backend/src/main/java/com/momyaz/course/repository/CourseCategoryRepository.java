package com.momyaz.course.repository;

import com.momyaz.course.domain.CourseCategory;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CourseCategoryRepository extends JpaRepository<CourseCategory, UUID> {
    Optional<CourseCategory> findBySlugIgnoreCase(String slug);
    boolean existsBySlugIgnoreCase(String slug);
}
