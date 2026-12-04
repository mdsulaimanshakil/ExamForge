package com.examforge.attempt;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExamAttemptRepository extends JpaRepository<ExamAttempt, Long>, JpaSpecificationExecutor<ExamAttempt> {

    Optional<ExamAttempt> findByExamIdAndStudentIdAndStatus(Long examId, Long studentId, AttemptStatus status);

    int countByExamIdAndStudentId(Long examId, Long studentId);

    List<ExamAttempt> findByExamIdAndGradingStatus(Long examId, GradingStatus gradingStatus);

    /** Acquires PostgreSQL {@code FOR SHARE} row lock so concurrent autosaves never interleave with finalization. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT a FROM ExamAttempt a WHERE a.id = :id")
    Optional<ExamAttempt> findByIdForShare(@Param("id") Long id);

    /** Acquires PostgreSQL {@code FOR UPDATE} row lock for atomic, idempotent attempt finalization. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM ExamAttempt a WHERE a.id = :id")
    Optional<ExamAttempt> findByIdForUpdate(@Param("id") Long id);

    @Query("SELECT a.id FROM ExamAttempt a WHERE a.status = com.examforge.attempt.AttemptStatus.IN_PROGRESS "
            + "AND a.deadlineAt < :cutoff ORDER BY a.deadlineAt ASC")
    List<Long> findExpiredInProgressIds(@Param("cutoff") Instant cutoff, Pageable pageable);
}
