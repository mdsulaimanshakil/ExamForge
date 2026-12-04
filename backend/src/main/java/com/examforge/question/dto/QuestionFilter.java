package com.examforge.question.dto;

import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;

public record QuestionFilter(
        String q,
        Long subjectId,
        Long topicId,
        QuestionType type,
        Difficulty difficulty,
        String tag,
        Boolean mine,
        Boolean deleted) {}
