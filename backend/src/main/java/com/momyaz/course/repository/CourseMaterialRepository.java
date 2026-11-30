package com.momyaz.course.repository;

import com.momyaz.course.domain.CourseMaterial;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CourseMaterialRepository extends JpaRepository<CourseMaterial, UUID> {
    Page<CourseMaterial> findByCourseId(UUID courseId, Pageable pageable);
    List<CourseMaterial> findByCourseIdAndIdIn(UUID courseId, List<UUID> ids);
}
