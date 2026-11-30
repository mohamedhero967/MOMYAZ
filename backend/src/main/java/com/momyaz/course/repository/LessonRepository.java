package com.momyaz.course.repository;

import com.momyaz.course.domain.Lesson;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LessonRepository extends JpaRepository<Lesson, UUID> {
    List<Lesson> findByModuleIdOrderBySortOrderAscCreatedAtAsc(UUID moduleId);
}
