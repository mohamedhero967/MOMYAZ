package com.momyaz.billing.repository;

import com.momyaz.billing.domain.Payment;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    Optional<Payment> findByProviderPaymentId(String providerPaymentId);
    Optional<Payment> findByIdempotencyKey(String idempotencyKey);
    Page<Payment> findByUserId(UUID userId, Pageable pageable);
}
