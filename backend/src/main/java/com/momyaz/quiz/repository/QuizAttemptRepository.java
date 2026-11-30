package com.momyaz.quiz.repository;

import com.momyaz.quiz.domain.QuizAttempt;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuizAttemptRepository extends JpaRepository<QuizAttempt, UUID> {
    Page<QuizAttempt> findByQuizId(UUID quizId, Pageable pageable);
    Page<QuizAttempt> findByQuizIdAndStudentId(UUID quizId, UUID studentId, Pageable pageable);
}
