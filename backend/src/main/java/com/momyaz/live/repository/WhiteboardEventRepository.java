package com.momyaz.live.repository;

import com.momyaz.live.domain.WhiteboardEvent;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WhiteboardEventRepository extends JpaRepository<WhiteboardEvent, UUID> {
    List<WhiteboardEvent> findBySessionIdAndSequenceNumberGreaterThanOrderBySequenceNumberAsc(UUID sessionId, long afterSeq);

    @Query("SELECT COALESCE(MAX(w.sequenceNumber), 0) FROM WhiteboardEvent w WHERE w.session.id = :sessionId")
    long findMaxSequenceNumber(@Param("sessionId") UUID sessionId);
}
