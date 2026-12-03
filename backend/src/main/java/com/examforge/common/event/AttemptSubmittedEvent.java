package com.examforge.common.event;

import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.GradingStatus;

public record AttemptSubmittedEvent(
        Long attemptId, Long examId, Long studentId, AttemptStatus submissionType, GradingStatus gradingStatus) {}
