package com.examforge.exam.dto;

import com.examforge.exam.ExamAvailability;
import com.examforge.exam.ExamStatus;
import com.examforge.exam.MultiSelectScoring;
import com.examforge.exam.ResultVisibility;
import com.examforge.grading.OptionSnapshot;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Co-located DTO records for the exam management module (lean codebase rule). */
public final class ExamDtos {

    private ExamDtos() {}

    public record ExamRequest(
            @NotBlank @Size(max = 200) String title,
            String description,
            String instructions,
            @NotNull Long subjectId,
            Instant windowStart,
            Instant windowEnd,
            Integer durationMinutes,
            @DecimalMin("0.00") BigDecimal passingMarks,
            Boolean shuffleQuestions,
            Boolean shuffleOptions,
            Boolean negativeMarkingEnabled,
            BigDecimal negativeMarkRatio,
            MultiSelectScoring multiSelectScoring,
            Integer maxAttempts,
            @Size(max = 32) String accessCode,
            ResultVisibility resultVisibility,
            Long version) {}

    public record ExamQuestionsRequest(
            @NotNull List<@Valid ExamQuestionItem> items,
            @NotNull Long version) {}

    public record ExamQuestionItem(
            @NotNull Long questionId, @DecimalMin("0.01") BigDecimal marks) {}

    public record ExamSummary(
            Long id,
            String title,
            Long subjectId,
            ExamStatus status,
            ExamAvailability availability,
            Instant windowStart,
            Instant windowEnd,
            Integer durationMinutes,
            BigDecimal totalMarks,
            BigDecimal passingMarks,
            long questionCount,
            long attemptCount,
            Long createdBy,
            Instant createdAt,
            Instant updatedAt,
            long version) {}

    public record CancelExamRequest(@Size(max = 500) String reason) {}

    public record ExamQuestionResponse(
            Long id,
            Long questionId,
            int position,
            BigDecimal marks,
            QuestionType type,
            Difficulty difficulty,
            String stem,
            List<OptionSnapshot> options) {}

    public record ExamDetail(
            Long id,
            String title,
            String description,
            String instructions,
            Long subjectId,
            Long createdBy,
            ExamStatus status,
            ExamAvailability availability,
            Instant windowStart,
            Instant windowEnd,
            Integer durationMinutes,
            BigDecimal totalMarks,
            BigDecimal passingMarks,
            boolean shuffleQuestions,
            boolean shuffleOptions,
            boolean negativeMarkingEnabled,
            BigDecimal negativeMarkRatio,
            MultiSelectScoring multiSelectScoring,
            int maxAttempts,
            String accessCode,
            ResultVisibility resultVisibility,
            Instant publishedAt,
            Instant resultsPublishedAt,
            Instant createdAt,
            Instant updatedAt,
            long version,
            List<ExamQuestionResponse> questions) {}
}
