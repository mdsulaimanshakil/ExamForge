package com.examforge.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.examforge.analytics.dto.AnalyticsDtos.AdminDashboardResponse;
import com.examforge.analytics.dto.AnalyticsDtos.ExamAnalyticsSummary;
import com.examforge.analytics.dto.AnalyticsDtos.ExamSwitchOption;
import com.examforge.analytics.dto.AnalyticsDtos.ParticipationStats;
import com.examforge.analytics.dto.AnalyticsDtos.QuestionItemAnalysis;
import com.examforge.analytics.dto.AnalyticsDtos.ScoreBinDto;
import com.examforge.analytics.dto.AnalyticsDtos.StudentDashboardResponse;
import com.examforge.analytics.dto.AnalyticsDtos.StudentPerformanceResponse;
import com.examforge.analytics.dto.AnalyticsDtos.TeacherDashboardResponse;
import com.examforge.analytics.dto.AnalyticsDtos.TopPerformerRow;
import com.examforge.analytics.query.AnalyticsQueryRepository;
import com.examforge.analytics.query.AnalyticsQueryRepository.RankResult;
import com.examforge.attempt.AnswerOutcome;
import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.GradingStatus;
import com.examforge.audit.AuditLog;
import com.examforge.common.exception.ForbiddenException;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamAccessPolicy;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamStatus;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.notification.Notification;
import com.examforge.notification.NotificationType;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.security.AuthenticatedUser;
import com.examforge.subject.Subject;
import com.examforge.support.MutableClock;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserStatus;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class AnalyticsServiceUnitTest {

    private AnalyticsQueryRepository queryRepository;
    private ExamAccessPolicy examAccessPolicy;
    private MutableClock clock;
    private AnalyticsService service;

    private AuthenticatedUser teacher;
    private AuthenticatedUser student;
    private Exam exam;

    @BeforeEach
    void setUp() {
        queryRepository = mock(AnalyticsQueryRepository.class);
        examAccessPolicy = mock(ExamAccessPolicy.class);
        clock = new MutableClock(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);
        service = new AnalyticsService(queryRepository, examAccessPolicy, clock);

        teacher = new AuthenticatedUser(7L, "teacher@examforge.local", Role.TEACHER);
        student = new AuthenticatedUser(20L, "student@examforge.local", Role.STUDENT);

        exam = new Exam("Midterm", "Desc", "Instr", 1L, 7L);
        ReflectionTestUtils.setField(exam, "id", 10L);
        exam.setStatus(ExamStatus.PUBLISHED);
        exam.setWindowStart(clock.instant().minus(Duration.ofHours(3)));
        exam.setWindowEnd(clock.instant().plus(Duration.ofHours(1)));
        exam.setTotalMarks(new BigDecimal("40.00"));
        exam.setPassingMarks(new BigDecimal("20.00"));
        exam.setResultsPublishedAt(clock.instant().minus(Duration.ofMinutes(10)));
    }

    @Test
    void computesExamSummaryHistogramItemAnalysisAndTopPerformers() {
        when(examAccessPolicy.loadManageable(10L, teacher)).thenReturn(exam);
        when(queryRepository.countAllNonVoidedAttemptsForExam(10L)).thenReturn(4L);
        when(queryRepository.getParticipationStats(10L)).thenReturn(new ParticipationStats(10, 3, 1, 0));

        ExamAttempt a1 = attempt(1L, 10L, 20L, new BigDecimal("40.00"), new BigDecimal("100.00"), true, 30);
        ExamAttempt a2 = attempt(2L, 10L, 21L, new BigDecimal("30.00"), new BigDecimal("75.00"), true, 40);
        ExamAttempt a3 = attempt(3L, 10L, 22L, new BigDecimal("20.00"), new BigDecimal("50.00"), true, 20);
        ExamAttempt a4 = attempt(4L, 10L, 23L, new BigDecimal("10.00"), new BigDecimal("25.00"), false, 10);
        // Second attempt by student 23 with higher score shouldn't duplicate student in top-performers
        when(queryRepository.findFinalizedAttemptsForExam(10L)).thenReturn(List.of(a1, a2, a3, a4));

        ExamAnalyticsSummary summary = service.getExamSummary(10L, teacher);
        assertThat(summary.finalized()).isEqualTo(4);
        assertThat(summary.average()).isEqualByComparingTo("25.00");
        assertThat(summary.median()).isEqualByComparingTo("25.00");
        assertThat(summary.highest()).isEqualByComparingTo("40.00");
        assertThat(summary.lowest()).isEqualByComparingTo("10.00");
        assertThat(summary.passRate()).isEqualByComparingTo("75.00");

        // Clamps bins to [2, 20]
        List<ScoreBinDto> minBins = service.getScoreDistribution(10L, 1, teacher);
        assertThat(minBins).hasSize(2);
        List<ScoreBinDto> maxBins = service.getScoreDistribution(10L, 99, teacher);
        assertThat(maxBins).hasSize(20);

        ExamQuestion q1 = new ExamQuestion(
                exam,
                1L,
                1,
                new BigDecimal("40.00"),
                new QuestionSnapshot(1L, QuestionType.MCQ, Difficulty.EASY, "Stem", null, List.of(), null, null, null));
        ReflectionTestUtils.setField(q1, "id", 101L);
        when(queryRepository.findExamQuestions(10L)).thenReturn(List.of(q1));

        AttemptAnswer ans1 = gradedAnswer(a1, 101L, new BigDecimal("40.00"), AnswerOutcome.CORRECT);
        AttemptAnswer ans2 = gradedAnswer(a2, 101L, new BigDecimal("30.00"), AnswerOutcome.CORRECT);
        AttemptAnswer ans3 = gradedAnswer(a3, 101L, new BigDecimal("20.00"), AnswerOutcome.INCORRECT);
        AttemptAnswer ans4 = gradedAnswer(a4, 101L, BigDecimal.ZERO, AnswerOutcome.UNANSWERED);
        when(queryRepository.findAnswersForFinalizedAttempts(10L)).thenReturn(List.of(ans1, ans2, ans3, ans4));

        List<QuestionItemAnalysis> analysis = service.getQuestionItemAnalysis(10L, teacher);
        assertThat(analysis).hasSize(1);
        assertThat(analysis.get(0).attempted()).isEqualTo(3);
        assertThat(analysis.get(0).correct()).isEqualTo(2);
        assertThat(analysis.get(0).pValue()).isEqualByComparingTo("0.67");
        assertThat(analysis.get(0).discrimination()).isEqualByComparingTo("1.00");
        assertThat(analysis.get(0).unansweredRate()).isEqualByComparingTo("0.25");
        assertThat(analysis.get(0).flag()).isEqualTo("BALANCED");

        User u1 = user(20L, "Top Student", Role.STUDENT);
        when(queryRepository.findUsersByIds(any())).thenReturn(Map.of(20L, u1));
        List<TopPerformerRow> top = service.getTopPerformers(10L, 1, teacher);
        assertThat(top).hasSize(1);
        assertThat(top.get(0).studentName()).isEqualTo("Top Student");
    }

    @Test
    void enforcesStudentPerformanceAccessAndBuildsDashboards() {
        User targetStudent = user(20L, "Ada Student", Role.STUDENT);
        when(queryRepository.findUserById(20L)).thenReturn(Optional.of(targetStudent));

        AuthenticatedUser otherStudent = new AuthenticatedUser(99L, "other@examforge.local", Role.STUDENT);
        assertThatThrownBy(() -> service.getStudentPerformance(20L, otherStudent))
                .isInstanceOf(ForbiddenException.class);

        ExamAttempt pubAttempt = attempt(1L, 10L, 20L, new BigDecimal("36.00"), new BigDecimal("90.00"), true, 15);
        when(queryRepository.findStudentFinalizedAttempts(20L)).thenReturn(List.of(pubAttempt));
        when(queryRepository.findNonDeletedExamsByIds(any())).thenReturn(Map.of(10L, exam));
        when(queryRepository.findStudentDenseRank(10L, 20L)).thenReturn(new RankResult(1, 5));

        StudentPerformanceResponse perf = service.getStudentPerformance(20L, student);
        assertThat(perf.examsTaken()).isEqualTo(1);
        assertThat(perf.averagePercentage()).isEqualByComparingTo("90.00");
        assertThat(perf.bestRank()).isEqualTo(1);

        // Dashboards
        when(queryRepository.countUsersByRole())
                .thenReturn(Map.of(Role.ADMIN, 1L, Role.TEACHER, 2L, Role.STUDENT, 10L));
        when(queryRepository.countLiveExams(any())).thenReturn(1L);
        when(queryRepository.countPendingReviewsAll()).thenReturn(2L);
        when(queryRepository.findAllFinalizedPassedFlags()).thenReturn(List.of(true, true, false));
        when(queryRepository.findAttemptStartInstantsSince(any())).thenReturn(List.of(clock.instant()));
        when(queryRepository.findRecentAuditLogs(10))
                .thenReturn(List.of(new AuditLog(
                        1L, "admin@examforge.local", "EXAM_PUBLISHED", "EXAM", "10", Map.of(), null, clock.instant())));

        AdminDashboardResponse adminDash = service.getAdminDashboard();
        assertThat(adminDash.usersByRole().total()).isEqualTo(13);
        assertThat(adminDash.attemptsToday()).isEqualTo(1);
        assertThat(adminDash.dailyAttempts14d()).hasSize(14);
        assertThat(adminDash.overallPassRate()).isEqualByComparingTo("66.67");
        assertThat(adminDash.recentAuditLogs()).hasSize(1);

        Subject subject = new Subject("CS101", "Intro CS", null, 7L);
        ReflectionTestUtils.setField(subject, "id", 1L);
        when(queryRepository.countQuestionsByCreator(7L)).thenReturn(12L);
        when(queryRepository.findTeacherExams(7L)).thenReturn(List.of(exam));
        when(queryRepository.findSubjectsByIds(any())).thenReturn(Map.of(1L, subject));
        when(queryRepository.countSubmittedByExamIds(any())).thenReturn(Map.of(10L, 4L));
        when(queryRepository.countTeacherPendingReviewAttempts(any())).thenReturn(1L);
        when(queryRepository.findTeacherPendingReviewAttempts(any(), anyInt())).thenReturn(List.of(pubAttempt));
        when(queryRepository.findUsersByIds(any())).thenReturn(Map.of(20L, targetStudent));
        when(queryRepository.findTeacherFinalizedPercentagesSince(any(), any()))
                .thenReturn(List.of(new BigDecimal("80.00"), new BigDecimal("90.00")));
        when(queryRepository.findTeacherRecentFinalizedAttempts(any(), anyInt()))
                .thenReturn(List.of(pubAttempt));

        TeacherDashboardResponse teacherDash = service.getTeacherDashboard(7L);
        assertThat(teacherDash.ownQuestionCount()).isEqualTo(12);
        assertThat(teacherDash.activeExamCount()).isEqualTo(1);
        assertThat(teacherDash.avgScoreLast30d()).isEqualByComparingTo("85.00");

        when(queryRepository.findStudentInProgressAttempt(20L)).thenReturn(Optional.of(pubAttempt));
        when(queryRepository.findNextUpcomingPublishedExam(any())).thenReturn(Optional.of(exam));
        when(queryRepository.countUnreadNotifications(20L)).thenReturn(1L);
        when(queryRepository.findUnreadNotifications(eq(20L), anyInt()))
                .thenReturn(List.of(new Notification(
                        20L,
                        NotificationType.RESULTS_PUBLISHED,
                        "Published",
                        "Msg",
                        "/student/results",
                        Map.of(),
                        clock.instant())));

        StudentDashboardResponse studentDash = service.getStudentDashboard(20L);
        assertThat(studentDash.inProgressAttempt()).isNotNull();
        assertThat(studentDash.unreadNotificationCount()).isEqualTo(1);
        assertThat(studentDash.bestRank()).isEqualTo(1);

        // Exam switcher options (TEACHER vs ADMIN)
        AuthenticatedUser admin = new AuthenticatedUser(1L, "admin@examforge.local", Role.ADMIN);
        when(queryRepository.findNonDeletedExamsForSwitcher(7L)).thenReturn(List.of(exam));
        when(queryRepository.findNonDeletedExamsForSwitcher(null)).thenReturn(List.of(exam));
        List<ExamSwitchOption> teacherOptions = service.listAnalyticsExamOptions(teacher);
        List<ExamSwitchOption> adminOptions = service.listAnalyticsExamOptions(admin);
        assertThat(teacherOptions).hasSize(1);
        assertThat(adminOptions).hasSize(1);
    }

    @Test
    void classifiesItemFlagsAndDeduplicatesMultipleStudentAttemptsInTopPerformers() {
        when(examAccessPolicy.loadManageable(10L, teacher)).thenReturn(exam);

        ExamAttempt a1 = attempt(1L, 10L, 20L, new BigDecimal("40.00"), new BigDecimal("100.00"), true, 30);
        ExamAttempt a1Retry = attempt(2L, 10L, 20L, new BigDecimal("40.00"), new BigDecimal("100.00"), true, 45);
        ExamAttempt a2 = attempt(3L, 10L, 21L, new BigDecimal("30.00"), new BigDecimal("75.00"), true, 20);
        ExamAttempt a3 = attempt(4L, 10L, 22L, new BigDecimal("20.00"), new BigDecimal("50.00"), true, 25);
        ExamAttempt a4 = attempt(5L, 10L, 23L, new BigDecimal("10.00"), new BigDecimal("25.00"), false, 15);
        when(queryRepository.findFinalizedAttemptsForExam(10L)).thenReturn(List.of(a1, a1Retry, a2, a3, a4));

        // Top performers keeps student 20's earlier 40.00 attempt (id=2) once
        User u20 = user(20L, "S20", Role.STUDENT);
        User u21 = user(21L, "S21", Role.STUDENT);
        when(queryRepository.findUsersByIds(any())).thenReturn(Map.of(20L, u20, 21L, u21));
        List<TopPerformerRow> top = service.getTopPerformers(10L, 2, teacher);
        assertThat(top).hasSize(2);
        assertThat(top.get(0).studentId()).isEqualTo(20L);
        assertThat(top.get(0).submittedAt()).isEqualTo(a1Retry.getSubmittedAt());

        // Question 1: TOO_HARD (0/5 correct, all attempted); Question 2: TOO_EASY (5/5 correct);
        // Question 3: POOR_DISCRIMINATION (top wrong, bottom right -> negative D);
        // Question 4: INSUFFICIENT_DATA (0 attempted)
        ExamQuestion qHard = examQuestion(101L, 1, QuestionType.MCQ, Difficulty.HARD);
        ExamQuestion qEasy = examQuestion(102L, 2, QuestionType.MCQ, Difficulty.EASY);
        ExamQuestion qPoor = examQuestion(103L, 3, QuestionType.MCQ, Difficulty.MEDIUM);
        ExamQuestion qUnattempted = examQuestion(104L, 4, QuestionType.SHORT_ANSWER, Difficulty.MEDIUM);
        when(queryRepository.findExamQuestions(10L)).thenReturn(List.of(qHard, qEasy, qPoor, qUnattempted));

        List<ExamAttempt> fiveAttempts = List.of(a1, a1Retry, a2, a3, a4);
        List<AttemptAnswer> answers = List.of(
                gradedAnswer(a1, 101L, BigDecimal.ZERO, AnswerOutcome.INCORRECT),
                gradedAnswer(a1Retry, 101L, BigDecimal.ZERO, AnswerOutcome.INCORRECT),
                gradedAnswer(a2, 101L, BigDecimal.ZERO, AnswerOutcome.INCORRECT),
                gradedAnswer(a3, 101L, BigDecimal.ZERO, AnswerOutcome.INCORRECT),
                gradedAnswer(a4, 101L, BigDecimal.ZERO, AnswerOutcome.INCORRECT),
                gradedAnswer(a1, 102L, new BigDecimal("10.00"), AnswerOutcome.CORRECT),
                gradedAnswer(a1Retry, 102L, new BigDecimal("10.00"), AnswerOutcome.CORRECT),
                gradedAnswer(a2, 102L, new BigDecimal("10.00"), AnswerOutcome.CORRECT),
                gradedAnswer(a3, 102L, new BigDecimal("10.00"), AnswerOutcome.CORRECT),
                gradedAnswer(a4, 102L, new BigDecimal("10.00"), AnswerOutcome.CORRECT),
                gradedAnswer(a1, 103L, BigDecimal.ZERO, AnswerOutcome.INCORRECT),
                gradedAnswer(a1Retry, 103L, BigDecimal.ZERO, AnswerOutcome.INCORRECT),
                gradedAnswer(a2, 103L, new BigDecimal("10.00"), AnswerOutcome.CORRECT),
                gradedAnswer(a3, 103L, BigDecimal.ZERO, AnswerOutcome.INCORRECT),
                gradedAnswer(a4, 103L, new BigDecimal("10.00"), AnswerOutcome.CORRECT));
        when(queryRepository.findAnswersForFinalizedAttempts(10L)).thenReturn(answers);
        assertThat(fiveAttempts).hasSize(5);

        List<QuestionItemAnalysis> analyzed = service.getQuestionItemAnalysis(10L, teacher);
        assertThat(analyzed)
                .extracting(QuestionItemAnalysis::flag)
                .containsExactly("TOO_HARD", "TOO_EASY", "POOR_DISCRIMINATION", "INSUFFICIENT_DATA");
    }

    private ExamQuestion examQuestion(Long id, int position, QuestionType type, Difficulty difficulty) {
        ExamQuestion eq = new ExamQuestion(
                exam,
                id,
                position,
                new BigDecimal("10.00"),
                new QuestionSnapshot(id, type, difficulty, "Q" + position, null, List.of(), null, null, null));
        ReflectionTestUtils.setField(eq, "id", id);
        return eq;
    }

    private ExamAttempt attempt(
            Long id,
            Long examId,
            Long studentId,
            BigDecimal score,
            BigDecimal percentage,
            boolean passed,
            int minutesAgo) {
        ExamAttempt a = new ExamAttempt(
                examId,
                studentId,
                1,
                clock.instant().minus(Duration.ofHours(1)),
                clock.instant().plus(Duration.ofHours(1)),
                1L,
                List.of(101L),
                "127.0.0.1",
                "JUnit");
        ReflectionTestUtils.setField(a, "id", id);
        a.setStatus(AttemptStatus.SUBMITTED);
        a.setGradingStatus(GradingStatus.FINALIZED);
        a.setScore(score);
        a.setPercentage(percentage);
        a.setPassed(passed);
        a.setSubmittedAt(clock.instant().minus(Duration.ofMinutes(minutesAgo)));
        return a;
    }

    private static AttemptAnswer gradedAnswer(ExamAttempt attempt, Long eqId, BigDecimal marks, AnswerOutcome outcome) {
        AttemptAnswer answer = new AttemptAnswer(attempt, eqId);
        answer.setAwardedMarks(marks);
        answer.setOutcome(outcome);
        return answer;
    }

    private static User user(Long id, String fullName, Role role) {
        User u = new User("u" + id + "@examforge.local", "hash", fullName, role, UserStatus.ACTIVE, "S" + id, "CS");
        ReflectionTestUtils.setField(u, "id", id);
        return u;
    }
}
