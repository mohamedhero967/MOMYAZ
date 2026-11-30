package com.momyaz.auth.repository;

import com.momyaz.auth.domain.MfaRecoveryCode;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MfaRecoveryCodeRepository extends JpaRepository<MfaRecoveryCode, UUID> {
    List<MfaRecoveryCode> findByUserIdAndUsedFalse(UUID userId);
    void deleteByUserId(UUID userId);
}
