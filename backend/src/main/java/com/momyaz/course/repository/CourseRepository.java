package com.momyaz.course.repository;

import com.momyaz.course.domain.Course;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CourseRepository extends JpaRepository<Course, UUID> {
    boolean existsByCodeIgnoreCase(String code);
    Page<Course> findByInstructorId(UUID instructorId, Pageable pageable);

    @Query("SELECT c FROM Course c JOIN Enrollment e ON e.course.id = c.id WHERE e.student.id = :studentId")
    Page<Course> findEnrolledByStudentId(@Param("studentId") UUID studentId, Pageable pageable);
}
