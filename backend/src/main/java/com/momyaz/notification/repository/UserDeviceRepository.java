package com.momyaz.notification.repository;

import com.momyaz.notification.domain.UserDevice;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserDeviceRepository extends JpaRepository<UserDevice, UUID> {
    List<UserDevice> findByUserIdOrderByLastActiveAtDesc(UUID userId);
    Optional<UserDevice> findByDeviceToken(String deviceToken);
}
