package com.examforge.analytics.dto;

import com.examforge.exam.ExamAvailability;
import com.examforge.exam.ExamStatus;
import com.examforge.notification.NotificationType;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Co-located DTO records for exam analytics, item analysis, student performance, and role dashboards. */
public final class AnalyticsDtos {

    private AnalyticsDtos() {}

    public record ParticipationStats(long eligibleStudents, long submitted, long autoSubmitted, long inProgress) {}

    public record ExamAnalyticsSummary(
            Long examId,
            String examTitle,
            long attempts,
            long finalized,
            BigDecimal average,
            BigDecimal median,
            BigDecimal highest,
            BigDecimal lowest,
            BigDecimal stdDev,
            BigDecimal passRate,
            ParticipationStats participation) {}

    public record ScoreBinDto(BigDecimal from, BigDecimal to, boolean upperInclusive, int count, String label) {}

    public record QuestionItemAnalysis(
            Long examQuestionId,
            int position,
            QuestionType type,
            Difficulty difficulty,
            String stem,
            int attempted,
            int correct,
            BigDecimal pValue,
            BigDecimal discrimination,
            BigDecimal avgMarks,
            BigDecimal unansweredRate,
            String flag) {}

    public record TopPerformerRow(
            int rank,
            Long studentId,
            String studentName,
            String studentCode,
            BigDecimal score,
            BigDecimal percentage,
            Instant submittedAt) {}

    public record StudentPerformancePoint(
            Long examId,
            String title,
            Instant date,
            BigDecimal score,
            BigDecimal totalMarks,
            BigDecimal percentage,
            Integer rank,
            Integer rankOutOf,
            Boolean passed) {}

    public record StudentPerformanceResponse(
            Long studentId,
            String studentName,
            long examsTaken,
            BigDecimal averagePercentage,
            BigDecimal highestPercentage,
            Integer bestRank,
            List<StudentPerformancePoint> history) {}

    public record ExamSwitchOption(Long examId, String title, ExamStatus status) {}

    public record UsersByRoleCounts(long total, long admins, long teachers, long students) {}

    public record DailyAttemptCount(LocalDate date, long count) {}

    public record AuditPreviewItem(
            Long id, String actorEmail, String action, String entityType, String entityId, Instant createdAt) {}

    public record AdminDashboardResponse(
            UsersByRoleCounts usersByRole,
            long liveExams,
            long attemptsToday,
            long pendingReviews,
            BigDecimal overallPassRate,
            List<DailyAttemptCount> dailyAttempts14d,
            List<AuditPreviewItem> recentAuditLogs) {}

    public record DashboardExamItem(
            Long examId,
            String title,
            String subjectName,
            Instant windowStart,
            Instant windowEnd,
            ExamAvailability availability,
            BigDecimal totalMarks,
            long submittedCount) {}

    public record DashboardPendingGradeItem(
            Long attemptId, Long examId, String examTitle, String studentName, Instant submittedAt) {}

    public record DashboardRecentResultItem(
            Long attemptId,
            Long examId,
            String examTitle,
            BigDecimal score,
            BigDecimal totalMarks,
            BigDecimal percentage,
            Boolean passed,
            Instant submittedAt) {}

    public record TeacherDashboardResponse(
            long ownQuestionCount,
            Map<ExamStatus, Long> examsByStatus,
            long activeExamCount,
            long pendingReviews,
            BigDecimal avgScoreLast30d,
            List<DashboardExamItem> liveAndUpcomingExams,
            List<DashboardPendingGradeItem> needsGrading,
            List<DashboardRecentResultItem> recentResults) {}

    public record StudentInProgressBanner(Long attemptId, Long examId, String examTitle, Instant deadlineAt) {}

    public record NotificationPreviewItem(
            Long id, NotificationType type, String title, String message, String link, Instant createdAt) {}

    public record StudentDashboardResponse(
            StudentInProgressBanner inProgressAttempt,
            DashboardExamItem nextUpcomingExam,
            long availableExamsCount,
            long examsTaken,
            BigDecimal averagePercentage,
            BigDecimal bestPercentage,
            Integer bestRank,
            List<DashboardRecentResultItem> recentPublishedResults,
            long unreadNotificationCount,
            List<NotificationPreviewItem> unreadNotifications) {}
}
