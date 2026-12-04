package com.examforge.result.dto;

import com.examforge.attempt.AnswerOutcome;
import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.GradingSource;
import com.examforge.attempt.GradingStatus;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.QuestionType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Co-located DTO records for submissions review, manual short-answer grading, and finalization. */
public final class ResultDtos {

    private ResultDtos() {}

    public record SubmissionRow(
            Long attemptId,
            String studentName,
            String studentCode,
            int attemptNumber,
            Instant submittedAt,
            String submissionType,
            BigDecimal score,
            GradingStatus gradingStatus) {}

    public record AttemptReviewResponse(
            Long attemptId,
            Long examId,
            String examTitle,
            Long studentId,
            String studentName,
            String studentCode,
            int attemptNumber,
            AttemptStatus status,
            GradingStatus gradingStatus,
            Instant startedAt,
            Instant submittedAt,
            BigDecimal score,
            BigDecimal totalMarks,
            BigDecimal percentage,
            Boolean passed,
            String teacherComment,
            List<ReviewAnswerItem> answers,
            List<ReviewEventItem> events) {}

    public record ReviewAnswerItem(
            Long examQuestionId,
            int position,
            QuestionType type,
            BigDecimal maxMarks,
            QuestionSnapshot snapshot,
            AnswerPayload answer,
            BigDecimal awardedMarks,
            AnswerOutcome outcome,
            GradingSource gradingSource,
            String feedback,
            Long gradedBy,
            Instant gradedAt) {}

    public record ReviewEventItem(Long id, String type, Instant occurredAt, Map<String, Object> details) {}

    public record ManualGradesRequest(
            @NotNull @Valid List<ManualGradeItem> grades,
            @Size(max = 5000) String teacherComment) {}

    public record ManualGradeItem(
            @NotNull Long examQuestionId,
            @NotNull BigDecimal awardedMarks,
            @Size(max = 2000) String feedback) {}

    public record FinalizeAttemptResponse(
            Long attemptId,
            BigDecimal score,
            BigDecimal totalMarks,
            BigDecimal percentage,
            boolean passed,
            GradingStatus gradingStatus,
            Instant finalizedAt) {}
}
