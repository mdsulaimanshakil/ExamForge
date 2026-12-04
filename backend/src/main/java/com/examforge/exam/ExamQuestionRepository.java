package com.examforge.exam;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExamQuestionRepository extends JpaRepository<ExamQuestion, Long> {

    List<ExamQuestion> findByExamIdOrderByPositionAsc(Long examId);

    Optional<ExamQuestion> findByExamIdAndId(Long examId, Long examQuestionId);

    long countByExamId(Long examId);

    void deleteByExamId(Long examId);
}
