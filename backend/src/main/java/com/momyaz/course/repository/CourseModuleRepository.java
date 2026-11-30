package com.momyaz.course.repository;

import com.momyaz.course.domain.CourseModule;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CourseModuleRepository extends JpaRepository<CourseModule, UUID> {
    List<CourseModule> findByCourseIdOrderBySortOrderAscCreatedAtAsc(UUID courseId);
}
