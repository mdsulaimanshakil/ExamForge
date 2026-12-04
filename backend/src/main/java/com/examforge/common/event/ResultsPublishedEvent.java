package com.examforge.common.event;

import java.util.List;

public record ResultsPublishedEvent(Long examId, String title, List<Long> studentIds) {}
