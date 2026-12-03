package com.examforge.grading;

import com.examforge.attempt.ExamAttempt;

/** Cross-module grading contract implemented in A01-B and invoked inside AttemptFinalizer. */
public interface GradingService {

    /** Grades a just-finalized attempt inside the caller's transaction. Idempotent if already graded. */
    AttemptGradeSummary gradeAttempt(ExamAttempt attempt);

    /** Re-grades a finalized attempt from frozen snapshots (e.g. after answer-key correction). */
    AttemptGradeSummary regradeAttempt(ExamAttempt attempt);
}
