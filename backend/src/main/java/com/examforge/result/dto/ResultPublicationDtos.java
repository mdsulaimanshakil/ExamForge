package com.examforge.result.dto;

import com.examforge.attempt.AnswerOutcome;
import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.GradingStatus;
import com.examforge.exam.ResultVisibility;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Co-located DTO records for result publication, answer-key correction, regrading, and student
 * result views.
 */
public final class ResultPublicationDtos {

    private ResultPublicationDtos() {}

    public record ResultSummaryResponse(
            boolean windowEnded, long pendingReview, long finalized, boolean published, Instant publishedAt) {}

    public record PublishResultsResponse(Long examId, Instant publishedAt, int finalizedAttempts) {}

    public record AnswerKeyCorrectionRequest(
            Long correctOptionId,
            List<Long> correctOptionIds,
            BigDecimal numericAnswer,
            @DecimalMin("0") BigDecimal numericTolerance,
            @Size(max = 5000) String explanation) {}

    public record RegradeResponse(int regraded, int changed) {}

    public record StudentResultRow(
            Long attemptId,
            Long examId,
            String examTitle,
            String subjectName,
            int attemptNumber,
            Instant submittedAt,
            BigDecimal totalMarks,
            BigDecimal score,
            BigDecimal percentage,
            Boolean passed,
            GradingStatus gradingStatus,
            boolean resultsPublished) {}

    public record StudentResultDetail(
            Long attemptId,
            Long examId,
            String examTitle,
            int attemptNumber,
            ResultVisibility resultVisibility,
            BigDecimal score,
            BigDecimal totalMarks,
            BigDecimal percentage,
            Boolean passed,
            int rank,
            int rankOutOf,
            BigDecimal percentile,
            Instant submittedAt,
            long timeTakenSeconds,
            String teacherComment,
            ResultBreakdown breakdown,
            List<QuestionResultItem> questions) {}

    public record ResultBreakdown(List<TypeScoreBreakdown> byType, List<DifficultyScoreBreakdown> byDifficulty) {}

    public record TypeScoreBreakdown(QuestionType type, BigDecimal earned, BigDecimal max) {}

    public record DifficultyScoreBreakdown(Difficulty difficulty, BigDecimal earned, BigDecimal max) {}

    public record QuestionResultItem(
            int position,
            QuestionType type,
            Difficulty difficulty,
            String stem,
            AnswerPayload yourAnswer,
            CorrectAnswerInfo correctAnswer,
            BigDecimal awardedMarks,
            BigDecimal maxMarks,
            AnswerOutcome outcome,
            String explanation,
            String feedback) {}

    public record CorrectAnswerInfo(
            Long optionId,
            List<Long> optionIds,
            List<String> optionTexts,
            BigDecimal numericAnswer,
            BigDecimal numericTolerance,
            String referenceAnswer) {}
}
