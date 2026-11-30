package com.momyaz.live.repository;

import com.momyaz.live.domain.LiveSession;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LiveSessionRepository extends JpaRepository<LiveSession, UUID> {
    Page<LiveSession> findByCourseId(UUID courseId, Pageable pageable);
    Optional<LiveSession> findByRoomName(String roomName);
}
