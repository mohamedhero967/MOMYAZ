package com.momyaz.live.repository;

import com.momyaz.live.domain.LiveChatMessage;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LiveChatMessageRepository extends JpaRepository<LiveChatMessage, UUID> {
    Page<LiveChatMessage> findBySessionIdOrderByCreatedAtAsc(UUID sessionId, Pageable pageable);
}
