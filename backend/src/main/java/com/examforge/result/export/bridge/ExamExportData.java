package com.examforge.result.export.bridge;

import com.examforge.analytics.dto.AnalyticsDtos.ExamAnalyticsSummary;
import com.examforge.attempt.GradingStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Immutable data transfer model passed through {@link ExamResultReport} bridge abstractions. */
public record ExamExportData(
        Long examId,
        String examTitle,
        String subjectName,
        Instant generatedAt,
        boolean resultsPublished,
        ExamAnalyticsSummary summary,
        List<ExportCandidateRow> rows) {

    public record ExportCandidateRow(
            int rank,
            Long studentId,
            String studentName,
            String email,
            String studentCode,
            int attemptNumber,
            String submissionType,
            Instant submittedAt,
            BigDecimal autoScore,
            BigDecimal manualScore,
            BigDecimal totalScore,
            BigDecimal maxMarks,
            BigDecimal percentage,
            GradingStatus gradingStatus,
            Boolean passed) {}
}

