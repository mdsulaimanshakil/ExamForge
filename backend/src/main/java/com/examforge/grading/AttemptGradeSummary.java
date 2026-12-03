package com.examforge.grading;

import com.examforge.attempt.GradingStatus;
import java.math.BigDecimal;

public record AttemptGradeSummary(
        Long attemptId,
        BigDecimal score,
        BigDecimal percentage,
        Boolean passed,
        GradingStatus gradingStatus,
        int pendingReviewCount) {}
