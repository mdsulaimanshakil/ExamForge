package com.examforge.grading;

import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import java.math.BigDecimal;
import java.util.List;

/** Server-only frozen snapshot of a question stored on {@code exam_questions.snapshot}. */
public record QuestionSnapshot(
        Long questionId,
        QuestionType type,
        Difficulty difficulty,
        String stem,
        String explanation,
        List<OptionSnapshot> options,
        BigDecimal numericAnswer,
        BigDecimal numericTolerance,
        String referenceAnswer) {}
