package com.momyaz.course.repository;

import com.momyaz.course.domain.Enrollment;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EnrollmentRepository extends JpaRepository<Enrollment, UUID> {
    boolean existsByCourseIdAndStudentId(UUID courseId, UUID studentId);
    Optional<Enrollment> findByCourseIdAndStudentId(UUID courseId, UUID studentId);
    Page<Enrollment> findByCourseId(UUID courseId, Pageable pageable);
    List<Enrollment> findByCourseId(UUID courseId);
    List<Enrollment> findByStudentIdOrderByEnrolledAtDesc(UUID studentId);
    Page<Enrollment> findByStudentId(UUID studentId, Pageable pageable);
    long countByCourseId(UUID courseId);
    long countByStudentId(UUID studentId);
}
