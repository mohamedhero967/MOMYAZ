package com.momyaz.course.repository;

import com.momyaz.course.domain.CourseReview;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CourseReviewRepository extends JpaRepository<CourseReview, UUID> {
    Page<CourseReview> findByCourseId(UUID courseId, Pageable pageable);
    Optional<CourseReview> findByCourseIdAndStudentId(UUID courseId, UUID studentId);
}
