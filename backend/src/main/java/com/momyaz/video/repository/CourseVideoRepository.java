package com.momyaz.video.repository;

import com.momyaz.video.domain.CourseVideo;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CourseVideoRepository extends JpaRepository<CourseVideo, UUID> {
    Page<CourseVideo> findByCourseId(UUID courseId, Pageable pageable);
    List<CourseVideo> findByLessonId(UUID lessonId);
}
