package com.momyaz.assignment.repository;

import com.momyaz.assignment.domain.SubmissionRevision;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubmissionRevisionRepository extends JpaRepository<SubmissionRevision, UUID> {
    List<SubmissionRevision> findBySubmissionIdOrderByRevisionNumberDesc(UUID submissionId);
    Optional<SubmissionRevision> findBySubmissionIdAndRevisionNumber(UUID submissionId, int revisionNumber);
}
