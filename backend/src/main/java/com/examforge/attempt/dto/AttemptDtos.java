package com.examforge.attempt.dto;

import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptStatus;
import com.examforge.exam.ExamAvailability;
import com.examforge.exam.MultiSelectScoring;
import com.examforge.question.QuestionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Co-located Part A attempt DTO records (lean codebase rule).
 *
 * <p>SECURITY CRITICAL: {@link StudentQuestionDto} and {@link StudentOptionDto} intentionally omit
 * all answer-key fields ({@code correct}, {@code numericAnswer}, {@code numericTolerance},
 * {@code referenceAnswer}, {@code explanation}) so keys can never serialize into student responses.
 */
public final class AttemptDtos {

    private AttemptDtos() {}

    public record StudentExamCard(
            Long examId,
            String title,
            String subject,
            Instant windowStart,
            Instant windowEnd,
            Integer durationMinutes,
            BigDecimal totalMarks,
            long questionCount,
            int attemptsUsed,
            int maxAttempts,
            boolean requiresAccessCode,
            Long inProgressAttemptId,
            ExamAvailability availability) {}

    public record StudentExamInstructions(
            Long examId,
            String title,
            String description,
            String instructions,
            String subject,
            Instant windowStart,
            Instant windowEnd,
            Integer durationMinutes,
            int effectiveDurationMinutes,
            BigDecimal totalMarks,
            BigDecimal passingMarks,
            long questionCount,
            boolean shuffleQuestions,
            boolean shuffleOptions,
            boolean negativeMarkingEnabled,
            BigDecimal negativeMarkRatio,
            MultiSelectScoring multiSelectScoring,
            int attemptsUsed,
            int maxAttempts,
            boolean requiresAccessCode,
            Long inProgressAttemptId,
            ExamAvailability availability,
            Instant serverTime) {}

    public record StartAttemptRequest(String accessCode) {}

    public record StudentOptionDto(Long id, String content) {}

    public record StudentQuestionDto(
            Long examQuestionId,
            int position,
            QuestionType type,
            BigDecimal marks,
            String stem,
            List<StudentOptionDto> options) {}

    public record AttemptAnswerDto(Long examQuestionId, AnswerPayload answer, boolean bookmarked, int clientSeq) {}

    public record AttemptSessionResponse(
            Long attemptId,
            Long examId,
            String examTitle,
            AttemptStatus status,
            int attemptNumber,
            Instant startedAt,
            Instant deadlineAt,
            Instant serverTime,
            BigDecimal totalMarks,
            boolean negativeMarkingEnabled,
            List<StudentQuestionDto> questions,
            List<AttemptAnswerDto> answers) {}

    public record StartAttemptResult(AttemptSessionResponse session, boolean created) {}
}
