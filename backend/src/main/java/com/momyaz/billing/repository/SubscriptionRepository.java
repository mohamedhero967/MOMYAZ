package com.momyaz.billing.repository;

import com.momyaz.billing.domain.Subscription;
import com.momyaz.billing.domain.SubscriptionStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubscriptionRepository extends JpaRepository<Subscription, UUID> {
    Optional<Subscription> findByProviderSubscriptionId(String providerSubscriptionId);
    Optional<Subscription> findFirstByUserIdOrderByCreatedAtDesc(UUID userId);
    List<Subscription> findByUserIdAndStatus(UUID userId, SubscriptionStatus status);
    Page<Subscription> findByUserId(UUID userId, Pageable pageable);
}
