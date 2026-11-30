package com.momyaz.assignment.repository;

import com.momyaz.assignment.domain.Assignment;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssignmentRepository extends JpaRepository<Assignment, UUID> {
    Page<Assignment> findByCourseId(UUID courseId, Pageable pageable);
    Page<Assignment> findByCourseIdAndPublishedTrue(UUID courseId, Pageable pageable);
}
