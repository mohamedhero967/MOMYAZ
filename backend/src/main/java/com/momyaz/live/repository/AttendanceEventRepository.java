package com.momyaz.live.repository;

import com.momyaz.live.domain.AttendanceEvent;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttendanceEventRepository extends JpaRepository<AttendanceEvent, UUID> {
    boolean existsByEventId(String eventId);
    List<AttendanceEvent> findBySessionIdAndUserIdOrderByOccurredAtAsc(UUID sessionId, UUID userId);
}
