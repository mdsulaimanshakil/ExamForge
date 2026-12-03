package com.examforge.common.event;

public record AttemptsPendingReviewEvent(Long examId, Long teacherId, int count) {}
