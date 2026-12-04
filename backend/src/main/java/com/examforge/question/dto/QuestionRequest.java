package com.examforge.question.dto;

import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

public record QuestionRequest(
        @NotNull QuestionType type,
        @NotNull Long subjectId,
        Long topicId,
        @NotNull Difficulty difficulty,
        @NotBlank String stem,
        String explanation,
        @NotNull @DecimalMin(value = "0.01") BigDecimal defaultMarks,
        List<@Size(max = 50) String> tags,
        List<@Valid QuestionOptionRequest> options,
        BigDecimal numericAnswer,
        BigDecimal numericTolerance,
        String referenceAnswer,
        Long version) {}
