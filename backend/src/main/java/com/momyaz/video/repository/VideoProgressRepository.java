package com.momyaz.video.repository;

import com.momyaz.video.domain.VideoProgress;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VideoProgressRepository extends JpaRepository<VideoProgress, UUID> {
    Optional<VideoProgress> findByStudentIdAndVideoId(UUID studentId, UUID videoId);
}
