package com.examforge.attempt;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ExamAttemptRepository extends JpaRepository<ExamAttempt, Long>, JpaSpecificationExecutor<ExamAttempt> {

    Optional<ExamAttempt> findByExamIdAndStudentIdAndStatus(Long examId, Long studentId, AttemptStatus status);

    int countByExamIdAndStudentId(Long examId, Long studentId);

    List<ExamAttempt> findByExamIdAndGradingStatus(Long examId, GradingStatus gradingStatus);
}
