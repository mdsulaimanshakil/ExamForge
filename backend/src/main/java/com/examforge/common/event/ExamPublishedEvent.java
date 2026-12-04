package com.examforge.common.event;

import java.time.Instant;

public record ExamPublishedEvent(Long examId, String title, Instant windowStart, Instant windowEnd, Long publishedBy) {}
