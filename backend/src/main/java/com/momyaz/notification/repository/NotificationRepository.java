package com.momyaz.notification.repository;

import com.momyaz.notification.domain.Notification;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {
    Page<Notification> findByUserId(UUID userId, Pageable pageable);
    Page<Notification> findByUserIdAndReadFalse(UUID userId, Pageable pageable);
    long countByUserIdAndReadFalse(UUID userId);
    List<Notification> findByUserIdAndReadFalse(UUID userId);
}
