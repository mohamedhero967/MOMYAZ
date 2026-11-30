package com.momyaz.quiz.repository;

import com.momyaz.quiz.domain.Quiz;
import com.momyaz.quiz.domain.QuizStatus;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuizRepository extends JpaRepository<Quiz, UUID> {
    Page<Quiz> findByCourseId(UUID courseId, Pageable pageable);
    Page<Quiz> findByCourseIdAndStatus(UUID courseId, QuizStatus status, Pageable pageable);
}
