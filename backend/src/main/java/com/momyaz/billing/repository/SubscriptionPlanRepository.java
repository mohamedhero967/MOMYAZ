package com.momyaz.billing.repository;

import com.momyaz.billing.domain.SubscriptionPlan;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubscriptionPlanRepository extends JpaRepository<SubscriptionPlan, UUID> {
    List<SubscriptionPlan> findByActiveTrueOrderByPriceAmountAsc();
    Optional<SubscriptionPlan> findByCodeIgnoreCase(String code);
}
