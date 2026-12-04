package com.examforge.question.dto;

import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record QuestionResponse(
        Long id,
        Long subjectId,
        Long topicId,
        QuestionType type,
        Difficulty difficulty,
        String stem,
        String explanation,
        BigDecimal defaultMarks,
        BigDecimal numericAnswer,
        BigDecimal numericTolerance,
        String referenceAnswer,
        List<QuestionOptionResponse> options,
        List<String> tags,
        Long createdBy,
        Instant createdAt,
        Instant updatedAt,
        Instant deletedAt,
        long version) {}
