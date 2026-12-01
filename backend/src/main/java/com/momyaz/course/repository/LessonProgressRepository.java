package com.momyaz.course.repository;

import com.momyaz.course.domain.LessonProgress;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LessonProgressRepository extends JpaRepository<LessonProgress, UUID> {
    Optional<LessonProgress> findByStudentIdAndLessonId(UUID studentId, UUID lessonId);
    List<LessonProgress> findByStudentIdAndCourseId(UUID studentId, UUID courseId);
    List<LessonProgress> findByStudentId(UUID studentId);
    long countByStudentIdAndCourseIdAndCompletedTrue(UUID studentId, UUID courseId);
    long countByCourseIdAndCompletedTrue(UUID courseId);
    void deleteByLessonId(UUID lessonId);
}
