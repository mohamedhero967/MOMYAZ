package com.momyaz.live.repository;

import com.momyaz.live.domain.AttendanceSummary;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttendanceSummaryRepository extends JpaRepository<AttendanceSummary, UUID> {
    Optional<AttendanceSummary> findBySessionIdAndUserId(UUID sessionId, UUID userId);
    List<AttendanceSummary> findBySessionIdOrderByFirstJoinedAtAsc(UUID sessionId);
}
