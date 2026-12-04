package com.examforge.attempt;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttemptAnswerRepository extends JpaRepository<AttemptAnswer, Long> {

    List<AttemptAnswer> findByAttemptIdOrderByExamQuestionIdAsc(Long attemptId);

    Optional<AttemptAnswer> findByAttemptIdAndExamQuestionId(Long attemptId, Long examQuestionId);
}
