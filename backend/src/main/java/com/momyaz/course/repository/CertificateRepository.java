package com.momyaz.course.repository;

import com.momyaz.course.domain.Certificate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CertificateRepository extends JpaRepository<Certificate, UUID> {
    Optional<Certificate> findByCourseIdAndStudentId(UUID courseId, UUID studentId);
    List<Certificate> findByStudentIdOrderByIssuedAtDesc(UUID studentId);
}
