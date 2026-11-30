package com.momyaz.quiz.repository;

import com.momyaz.quiz.domain.QuizAnswer;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuizAnswerRepository extends JpaRepository<QuizAnswer, UUID> {
    List<QuizAnswer> findByAttemptId(UUID attemptId);
    Optional<QuizAnswer> findByAttemptIdAndQuestionId(UUID attemptId, UUID questionId);
}
