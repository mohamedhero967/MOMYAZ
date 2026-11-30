package com.momyaz.quiz.repository;

import com.momyaz.quiz.domain.QuizQuestion;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuizQuestionRepository extends JpaRepository<QuizQuestion, UUID> {
    List<QuizQuestion> findByQuizIdOrderBySortOrderAscCreatedAtAsc(UUID quizId);
    void deleteByQuizId(UUID quizId);
}
