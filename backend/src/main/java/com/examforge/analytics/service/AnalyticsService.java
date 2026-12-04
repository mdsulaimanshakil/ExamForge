package com.examforge.analytics.service;

import com.examforge.analytics.dto.AnalyticsDtos.AdminDashboardResponse;
import com.examforge.analytics.dto.AnalyticsDtos.AuditPreviewItem;
import com.examforge.analytics.dto.AnalyticsDtos.DailyAttemptCount;
import com.examforge.analytics.dto.AnalyticsDtos.DashboardExamItem;
import com.examforge.analytics.dto.AnalyticsDtos.DashboardPendingGradeItem;
import com.examforge.analytics.dto.AnalyticsDtos.DashboardRecentResultItem;
import com.examforge.analytics.dto.AnalyticsDtos.ExamAnalyticsSummary;
import com.examforge.analytics.dto.AnalyticsDtos.ExamSwitchOption;
import com.examforge.analytics.dto.AnalyticsDtos.NotificationPreviewItem;
import com.examforge.analytics.dto.AnalyticsDtos.ParticipationStats;
import com.examforge.analytics.dto.AnalyticsDtos.QuestionItemAnalysis;
import com.examforge.analytics.dto.AnalyticsDtos.ScoreBinDto;
import com.examforge.analytics.dto.AnalyticsDtos.StudentDashboardResponse;
import com.examforge.analytics.dto.AnalyticsDtos.StudentInProgressBanner;
import com.examforge.analytics.dto.AnalyticsDtos.StudentPerformancePoint;
import com.examforge.analytics.dto.AnalyticsDtos.StudentPerformanceResponse;
import com.examforge.analytics.dto.AnalyticsDtos.TeacherDashboardResponse;
import com.examforge.analytics.dto.AnalyticsDtos.TopPerformerRow;
import com.examforge.analytics.dto.AnalyticsDtos.UsersByRoleCounts;
import com.examforge.analytics.math.AnalyticsCalculator;
import com.examforge.analytics.math.ItemMetric;
import com.examforge.analytics.math.ScoreBin;
import com.examforge.analytics.math.StudentItemPoint;
import com.examforge.analytics.math.SummaryStats;
import com.examforge.analytics.query.AnalyticsQueryRepository;
import com.examforge.analytics.query.AnalyticsQueryRepository.RankResult;
import com.examforge.attempt.AnswerOutcome;
import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.ExamAttempt;
import com.examforge.audit.AuditLog;
import com.examforge.common.exception.ForbiddenException;
import com.examforge.common.exception.NotFoundException;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamAccessPolicy;
import com.examforge.exam.ExamAvailability;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamStatus;
import com.examforge.exam.service.ExamAvailabilityCalculator;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.notification.Notification;
import com.examforge.security.AuthenticatedUser;
import com.examforge.subject.Subject;
import com.examforge.user.Role;
import com.examforge.user.User;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * GoF Facade coordinating analytics queries, psychometric math, ownership policies, and role
 * dashboard summaries for both REST endpoints and Thymeleaf web controllers.
 */
@Service
@Transactional(readOnly = true)
public class AnalyticsService {

    private static final int SCALE = 2;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE, ROUNDING);
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final BigDecimal TOO_HARD_THRESHOLD = new BigDecimal("0.25");
    private static final BigDecimal TOO_EASY_THRESHOLD = new BigDecimal("0.85");
    private static final BigDecimal POOR_DISCRIMINATION_THRESHOLD = new BigDecimal("0.20");
    private static final int MIN_STUDENTS_FOR_FLAGS = 4;

    private final AnalyticsQueryRepository queryRepository;
    private final ExamAccessPolicy examAccessPolicy;
    private final Clock clock;

    public AnalyticsService(AnalyticsQueryRepository queryRepository, ExamAccessPolicy examAccessPolicy, Clock clock) {
        this.queryRepository = queryRepository;
        this.examAccessPolicy = examAccessPolicy;
        this.clock = clock;
    }

    public ExamAnalyticsSummary getExamSummary(Long examId, AuthenticatedUser user) {
        Exam exam = examAccessPolicy.loadManageable(examId, user);
        List<ExamAttempt> finalized = queryRepository.findFinalizedAttemptsForExam(examId);
        long totalAttempts = queryRepository.countAllNonVoidedAttemptsForExam(examId);
        ParticipationStats participation = queryRepository.getParticipationStats(examId);

        List<BigDecimal> scores = finalized.stream()
                .map(ExamAttempt::getScore)
                .filter(Objects::nonNull)
                .toList();
        SummaryStats stats = AnalyticsCalculator.summarize(scores);

        long passedCount = finalized.stream()
                .filter(a -> Boolean.TRUE.equals(a.getPassed()))
                .count();
        BigDecimal passRate = finalized.isEmpty()
                ? ZERO
                : BigDecimal.valueOf(passedCount)
                        .multiply(ONE_HUNDRED)
                        .divide(BigDecimal.valueOf(finalized.size()), SCALE, ROUNDING);

        return new ExamAnalyticsSummary(
                exam.getId(),
                exam.getTitle(),
                totalAttempts,
                finalized.size(),
                stats.average(),
                stats.median(),
                stats.highest(),
                stats.lowest(),
                stats.stdDev(),
                passRate,
                participation);
    }

    public List<ScoreBinDto> getScoreDistribution(Long examId, int bins, AuthenticatedUser user) {
        examAccessPolicy.loadManageable(examId, user);
        int clampedBins = Math.clamp(bins, 2, 20);
        List<BigDecimal> percentages = queryRepository.findFinalizedAttemptsForExam(examId).stream()
                .map(ExamAttempt::getPercentage)
                .filter(Objects::nonNull)
                .toList();
        List<ScoreBin> computed = AnalyticsCalculator.scoreDistribution(percentages, clampedBins);
        return computed.stream()
                .map(bin -> new ScoreBinDto(
                        bin.lowerBound(), bin.upperBound(), bin.upperInclusive(), bin.count(), formatBinLabel(bin)))
                .toList();
    }

    public List<QuestionItemAnalysis> getQuestionItemAnalysis(Long examId, AuthenticatedUser user) {
        examAccessPolicy.loadManageable(examId, user);
        List<ExamQuestion> questions = queryRepository.findExamQuestions(examId);
        List<ExamAttempt> finalized = queryRepository.findFinalizedAttemptsForExam(examId);
        List<AttemptAnswer> answers = queryRepository.findAnswersForFinalizedAttempts(examId);

        Map<Long, Map<Long, AttemptAnswer>> answerByQuestionAndAttempt = new HashMap<>();
        for (AttemptAnswer answer : answers) {
            answerByQuestionAndAttempt
                    .computeIfAbsent(answer.getExamQuestionId(), ignored -> new HashMap<>())
                    .put(answer.getAttempt().getId(), answer);
        }

        int finalizedCount = finalized.size();
        List<QuestionItemAnalysis> items = new ArrayList<>(questions.size());

        for (ExamQuestion eq : questions) {
            QuestionSnapshot snapshot = eq.getSnapshot();
            Map<Long, AttemptAnswer> questionAnswers = answerByQuestionAndAttempt.getOrDefault(eq.getId(), Map.of());

            List<StudentItemPoint> points = new ArrayList<>(finalizedCount);
            BigDecimal marksSum = BigDecimal.ZERO;

            for (ExamAttempt attempt : finalized) {
                AttemptAnswer answer = questionAnswers.get(attempt.getId());
                BigDecimal attemptScore = attempt.getScore() != null ? attempt.getScore() : ZERO;
                boolean attempted = answer != null
                        && answer.getOutcome() != null
                        && answer.getOutcome() != AnswerOutcome.UNANSWERED
                        && answer.getOutcome() != AnswerOutcome.PENDING;
                boolean correct = attempted && answer.getOutcome() == AnswerOutcome.CORRECT;
                points.add(new StudentItemPoint(attemptScore, attempted, correct));
                if (answer != null && answer.getAwardedMarks() != null) {
                    marksSum = marksSum.add(answer.getAwardedMarks());
                }
            }

            ItemMetric metric = AnalyticsCalculator.itemAnalysis(points);
            BigDecimal avgMarks =
                    finalizedCount == 0 ? ZERO : marksSum.divide(BigDecimal.valueOf(finalizedCount), SCALE, ROUNDING);
            BigDecimal unansweredRate = finalizedCount == 0
                    ? ZERO
                    : BigDecimal.valueOf(finalizedCount - metric.attemptedCount())
                            .divide(BigDecimal.valueOf(finalizedCount), SCALE, ROUNDING);
            String flag = classifyItemFlag(finalizedCount, metric);

            items.add(new QuestionItemAnalysis(
                    eq.getId(),
                    eq.getPosition(),
                    snapshot != null ? snapshot.type() : null,
                    snapshot != null ? snapshot.difficulty() : null,
                    snapshot != null ? snapshot.stem() : null,
                    metric.attemptedCount(),
                    metric.correctCount(),
                    metric.pValue(),
                    metric.discrimination(),
                    avgMarks,
                    unansweredRate,
                    flag));
        }

        return items;
    }

    public List<TopPerformerRow> getTopPerformers(Long examId, int limit, AuthenticatedUser user) {
        examAccessPolicy.loadManageable(examId, user);
        int clampedLimit = Math.clamp(limit, 1, 50);
        List<ExamAttempt> finalized = queryRepository.findFinalizedAttemptsForExam(examId);

        // Keep each student's best finalized attempt (score DESC, earliest submittedAt ASC).
        Map<Long, ExamAttempt> bestByStudent = new LinkedHashMap<>();
        for (ExamAttempt attempt : finalized) {
            if (attempt.getScore() == null) {
                continue;
            }
            bestByStudent.merge(attempt.getStudentId(), attempt, (existing, candidate) -> {
                int scoreCmp = candidate.getScore().compareTo(existing.getScore());
                if (scoreCmp > 0) {
                    return candidate;
                }
                if (scoreCmp == 0
                        && candidate.getSubmittedAt() != null
                        && existing.getSubmittedAt() != null
                        && candidate.getSubmittedAt().isBefore(existing.getSubmittedAt())) {
                    return candidate;
                }
                return existing;
            });
        }

        List<ExamAttempt> orderedBest = bestByStudent.values().stream()
                .sorted(Comparator.comparing(ExamAttempt::getScore, Comparator.reverseOrder())
                        .thenComparing(ExamAttempt::getSubmittedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .limit(clampedLimit)
                .toList();

        Set<Long> studentIds =
                orderedBest.stream().map(ExamAttempt::getStudentId).collect(Collectors.toSet());
        Map<Long, User> studentsById = queryRepository.findUsersByIds(studentIds);

        List<TopPerformerRow> rows = new ArrayList<>(orderedBest.size());
        for (int i = 0; i < orderedBest.size(); i++) {
            ExamAttempt attempt = orderedBest.get(i);
            User student = studentsById.get(attempt.getStudentId());
            rows.add(new TopPerformerRow(
                    i + 1,
                    attempt.getStudentId(),
                    student != null ? student.getFullName() : null,
                    student != null ? student.getStudentCode() : null,
                    attempt.getScore(),
                    attempt.getPercentage(),
                    attempt.getSubmittedAt()));
        }
        return rows;
    }

    public StudentPerformanceResponse getStudentPerformance(Long targetStudentId, AuthenticatedUser caller) {
        if (caller.role() == Role.STUDENT && !caller.id().equals(targetStudentId)) {
            throw new ForbiddenException("You do not have permission to view another student's performance.");
        }
        User student = queryRepository
                .findUserById(targetStudentId)
                .orElseThrow(() -> NotFoundException.of("User", targetStudentId));

        boolean publishedOnly = caller.role() == Role.STUDENT;
        List<ExamAttempt> finalized = queryRepository.findStudentFinalizedAttempts(targetStudentId);
        Set<Long> examIds = finalized.stream().map(ExamAttempt::getExamId).collect(Collectors.toSet());
        Map<Long, Exam> examsById = queryRepository.findNonDeletedExamsByIds(examIds);

        // Best finalized attempt per eligible exam.
        Map<Long, ExamAttempt> bestByExam = new LinkedHashMap<>();
        for (ExamAttempt attempt : finalized) {
            Exam exam = examsById.get(attempt.getExamId());
            if (exam == null) {
                continue;
            }
            if (publishedOnly && exam.getResultsPublishedAt() == null) {
                continue;
            }
            bestByExam.merge(exam.getId(), attempt, (existing, candidate) -> {
                if (existing.getScore() == null) {
                    return candidate;
                }
                if (candidate.getScore() != null && candidate.getScore().compareTo(existing.getScore()) > 0) {
                    return candidate;
                }
                return existing;
            });
        }

        List<ExamAttempt> chronological = bestByExam.values().stream()
                .sorted(Comparator.comparing(
                        ExamAttempt::getSubmittedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();

        List<StudentPerformancePoint> history = new ArrayList<>(chronological.size());
        List<BigDecimal> percentages = new ArrayList<>(chronological.size());
        Integer bestRank = null;

        for (ExamAttempt attempt : chronological) {
            Exam exam = examsById.get(attempt.getExamId());
            RankResult rankResult = queryRepository.findStudentDenseRank(exam.getId(), targetStudentId);
            if (rankResult.rank() != null && (bestRank == null || rankResult.rank() < bestRank)) {
                bestRank = rankResult.rank();
            }
            if (attempt.getPercentage() != null) {
                percentages.add(attempt.getPercentage());
            }
            history.add(new StudentPerformancePoint(
                    exam.getId(),
                    exam.getTitle(),
                    attempt.getSubmittedAt(),
                    attempt.getScore(),
                    exam.getTotalMarks(),
                    attempt.getPercentage(),
                    rankResult.rank(),
                    rankResult.rankOutOf(),
                    attempt.getPassed()));
        }

        SummaryStats stats = AnalyticsCalculator.summarize(percentages);
        return new StudentPerformanceResponse(
                student.getId(),
                student.getFullName(),
                history.size(),
                stats.average(),
                stats.highest(),
                bestRank,
                history);
    }

    public List<ExamSwitchOption> listAnalyticsExamOptions(AuthenticatedUser user) {
        Long filterTeacherId = user.role() == Role.ADMIN ? null : user.id();
        return queryRepository.findNonDeletedExamsForSwitcher(filterTeacherId).stream()
                .map(e -> new ExamSwitchOption(e.getId(), e.getTitle(), e.getStatus()))
                .toList();
    }

    public AdminDashboardResponse getAdminDashboard() {
        Instant now = clock.instant();
        Map<Role, Long> roleCounts = queryRepository.countUsersByRole();
        long admins = roleCounts.getOrDefault(Role.ADMIN, 0L);
        long teachers = roleCounts.getOrDefault(Role.TEACHER, 0L);
        long students = roleCounts.getOrDefault(Role.STUDENT, 0L);
        UsersByRoleCounts usersByRole = new UsersByRoleCounts(admins + teachers + students, admins, teachers, students);

        long liveExams = queryRepository.countLiveExams(now);
        long pendingReviews = queryRepository.countPendingReviewsAll();

        List<Boolean> passedFlags = queryRepository.findAllFinalizedPassedFlags();
        long passedTotal = passedFlags.stream().filter(Boolean.TRUE::equals).count();
        BigDecimal overallPassRate = passedFlags.isEmpty()
                ? ZERO
                : BigDecimal.valueOf(passedTotal)
                        .multiply(ONE_HUNDRED)
                        .divide(BigDecimal.valueOf(passedFlags.size()), SCALE, ROUNDING);

        LocalDate todayUtc = LocalDate.ofInstant(now, ZoneOffset.UTC);
        LocalDate startDate = todayUtc.minusDays(13);
        Instant seriesStart = startDate.atStartOfDay(ZoneOffset.UTC).toInstant();
        List<Instant> startInstants = queryRepository.findAttemptStartInstantsSince(seriesStart);

        Map<LocalDate, Long> countsByDay = new HashMap<>();
        for (Instant startedAt : startInstants) {
            LocalDate day = LocalDate.ofInstant(startedAt, ZoneOffset.UTC);
            countsByDay.merge(day, 1L, Long::sum);
        }

        List<DailyAttemptCount> dailyAttempts14d = new ArrayList<>(14);
        for (int offset = 0; offset < 14; offset++) {
            LocalDate day = startDate.plusDays(offset);
            dailyAttempts14d.add(new DailyAttemptCount(day, countsByDay.getOrDefault(day, 0L)));
        }
        long attemptsToday = countsByDay.getOrDefault(todayUtc, 0L);

        List<AuditPreviewItem> recentAuditLogs = queryRepository.findRecentAuditLogs(10).stream()
                .map(AnalyticsService::toAuditPreviewItem)
                .toList();

        return new AdminDashboardResponse(
                usersByRole,
                liveExams,
                attemptsToday,
                pendingReviews,
                overallPassRate,
                dailyAttempts14d,
                recentAuditLogs);
    }

    public TeacherDashboardResponse getTeacherDashboard(Long teacherId) {
        Instant now = clock.instant();
        long ownQuestionCount = queryRepository.countQuestionsByCreator(teacherId);
        List<Exam> exams = queryRepository.findTeacherExams(teacherId);

        Map<ExamStatus, Long> examsByStatus = new EnumMap<>(ExamStatus.class);
        for (ExamStatus status : ExamStatus.values()) {
            examsByStatus.put(status, 0L);
        }
        for (Exam exam : exams) {
            examsByStatus.merge(exam.getStatus(), 1L, Long::sum);
        }

        Map<Long, Exam> examsById = exams.stream().collect(Collectors.toMap(Exam::getId, e -> e));
        Set<Long> examIds = examsById.keySet();
        Set<Long> subjectIds = exams.stream().map(Exam::getSubjectId).collect(Collectors.toSet());
        Map<Long, Subject> subjectsById = queryRepository.findSubjectsByIds(subjectIds);
        Map<Long, Long> submittedByExam = queryRepository.countSubmittedByExamIds(examIds);

        List<DashboardExamItem> liveAndUpcoming = new ArrayList<>();
        long activeExamCount = 0;
        for (Exam exam : exams) {
            ExamAvailability availability = ExamAvailabilityCalculator.compute(
                    exam.getStatus(), exam.getWindowStart(), exam.getWindowEnd(), now);
            if (availability == ExamAvailability.LIVE || availability == ExamAvailability.UPCOMING) {
                if (availability == ExamAvailability.LIVE) {
                    activeExamCount++;
                }
                Subject subject = subjectsById.get(exam.getSubjectId());
                liveAndUpcoming.add(new DashboardExamItem(
                        exam.getId(),
                        exam.getTitle(),
                        subject != null ? subject.getName() : null,
                        exam.getWindowStart(),
                        exam.getWindowEnd(),
                        availability,
                        exam.getTotalMarks(),
                        submittedByExam.getOrDefault(exam.getId(), 0L)));
            }
        }

        long pendingReviews = queryRepository.countTeacherPendingReviewAttempts(examIds);
        List<ExamAttempt> pendingAttempts = queryRepository.findTeacherPendingReviewAttempts(examIds, 10);
        Set<Long> pendingStudentIds =
                pendingAttempts.stream().map(ExamAttempt::getStudentId).collect(Collectors.toSet());
        Map<Long, User> studentsById = queryRepository.findUsersByIds(pendingStudentIds);

        List<DashboardPendingGradeItem> needsGrading = pendingAttempts.stream()
                .map(attempt -> {
                    Exam exam = examsById.get(attempt.getExamId());
                    User student = studentsById.get(attempt.getStudentId());
                    return new DashboardPendingGradeItem(
                            attempt.getId(),
                            attempt.getExamId(),
                            exam != null ? exam.getTitle() : null,
                            student != null ? student.getFullName() : null,
                            attempt.getSubmittedAt());
                })
                .toList();

        List<BigDecimal> percentagesLast30d =
                queryRepository.findTeacherFinalizedPercentagesSince(examIds, now.minus(Duration.ofDays(30)));
        BigDecimal avgScoreLast30d =
                AnalyticsCalculator.summarize(percentagesLast30d).average();

        List<DashboardRecentResultItem> recentResults =
                queryRepository.findTeacherRecentFinalizedAttempts(examIds, 5).stream()
                        .map(attempt -> {
                            Exam exam = examsById.get(attempt.getExamId());
                            return new DashboardRecentResultItem(
                                    attempt.getId(),
                                    attempt.getExamId(),
                                    exam != null ? exam.getTitle() : null,
                                    attempt.getScore(),
                                    exam != null ? exam.getTotalMarks() : null,
                                    attempt.getPercentage(),
                                    attempt.getPassed(),
                                    attempt.getSubmittedAt());
                        })
                        .toList();

        return new TeacherDashboardResponse(
                ownQuestionCount,
                examsByStatus,
                activeExamCount,
                pendingReviews,
                avgScoreLast30d,
                liveAndUpcoming.stream().limit(5).toList(),
                needsGrading,
                recentResults);
    }

    public StudentDashboardResponse getStudentDashboard(Long studentId) {
        Instant now = clock.instant();

        StudentInProgressBanner inProgressBanner = queryRepository
                .findStudentInProgressAttempt(studentId)
                .map(attempt -> {
                    Exam exam = queryRepository
                            .findNonDeletedExamsByIds(List.of(attempt.getExamId()))
                            .get(attempt.getExamId());
                    return new StudentInProgressBanner(
                            attempt.getId(),
                            attempt.getExamId(),
                            exam != null ? exam.getTitle() : null,
                            attempt.getDeadlineAt());
                })
                .orElse(null);

        DashboardExamItem nextUpcoming = queryRepository
                .findNextUpcomingPublishedExam(now)
                .map(exam -> {
                    Subject subject = queryRepository
                            .findSubjectsByIds(List.of(exam.getSubjectId()))
                            .get(exam.getSubjectId());
                    return new DashboardExamItem(
                            exam.getId(),
                            exam.getTitle(),
                            subject != null ? subject.getName() : null,
                            exam.getWindowStart(),
                            exam.getWindowEnd(),
                            ExamAvailability.UPCOMING,
                            exam.getTotalMarks(),
                            0L);
                })
                .orElse(null);

        long availableExamsCount = queryRepository.countLiveExams(now);

        AuthenticatedUser studentPrincipal = new AuthenticatedUser(studentId, "student@examforge.local", Role.STUDENT);
        StudentPerformanceResponse perf = getStudentPerformance(studentId, studentPrincipal);

        List<ExamAttempt> finalizedAttempts = queryRepository.findStudentFinalizedAttempts(studentId);
        Set<Long> examIds =
                finalizedAttempts.stream().map(ExamAttempt::getExamId).collect(Collectors.toSet());
        Map<Long, Exam> examsById = queryRepository.findNonDeletedExamsByIds(examIds);

        List<DashboardRecentResultItem> recentPublished = finalizedAttempts.stream()
                .filter(attempt -> {
                    Exam exam = examsById.get(attempt.getExamId());
                    return exam != null && exam.getResultsPublishedAt() != null;
                })
                .sorted(Comparator.comparing(
                        ExamAttempt::getSubmittedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(5)
                .map(attempt -> {
                    Exam exam = examsById.get(attempt.getExamId());
                    return new DashboardRecentResultItem(
                            attempt.getId(),
                            attempt.getExamId(),
                            exam.getTitle(),
                            attempt.getScore(),
                            exam.getTotalMarks(),
                            attempt.getPercentage(),
                            attempt.getPassed(),
                            attempt.getSubmittedAt());
                })
                .toList();

        long unreadCount = queryRepository.countUnreadNotifications(studentId);
        List<NotificationPreviewItem> unreadNotifications =
                queryRepository.findUnreadNotifications(studentId, 5).stream()
                        .map(AnalyticsService::toNotificationPreviewItem)
                        .toList();

        return new StudentDashboardResponse(
                inProgressBanner,
                nextUpcoming,
                availableExamsCount,
                perf.examsTaken(),
                perf.averagePercentage(),
                perf.highestPercentage(),
                perf.bestRank(),
                recentPublished,
                unreadCount,
                unreadNotifications);
    }

    private static String classifyItemFlag(int finalizedCount, ItemMetric metric) {
        if (finalizedCount < MIN_STUDENTS_FOR_FLAGS || metric.attemptedCount() == 0) {
            return "INSUFFICIENT_DATA";
        }
        if (metric.pValue().compareTo(TOO_HARD_THRESHOLD) < 0) {
            return "TOO_HARD";
        }
        if (metric.pValue().compareTo(TOO_EASY_THRESHOLD) > 0) {
            return "TOO_EASY";
        }
        if (metric.discrimination().compareTo(POOR_DISCRIMINATION_THRESHOLD) < 0) {
            return "POOR_DISCRIMINATION";
        }
        return "BALANCED";
    }

    private static String formatBinLabel(ScoreBin bin) {
        String closing = bin.upperInclusive() ? "]" : ")";
        return "[" + bin.lowerBound().stripTrailingZeros().toPlainString() + "-"
                + bin.upperBound().stripTrailingZeros().toPlainString() + "%" + closing;
    }

    private static AuditPreviewItem toAuditPreviewItem(AuditLog log) {
        return new AuditPreviewItem(
                log.getId(),
                log.getActorEmail(),
                log.getAction(),
                log.getEntityType(),
                log.getEntityId(),
                log.getCreatedAt());
    }

    private static NotificationPreviewItem toNotificationPreviewItem(Notification notification) {
        return new NotificationPreviewItem(
                notification.getId(),
                notification.getType(),
                notification.getTitle(),
                notification.getMessage(),
                notification.getLink(),
                notification.getCreatedAt());
    }
}
