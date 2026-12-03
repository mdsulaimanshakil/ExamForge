package com.examforge.common.event;

public record ExamCancelledEvent(Long examId, String title, Long cancelledBy, String reason) {}
