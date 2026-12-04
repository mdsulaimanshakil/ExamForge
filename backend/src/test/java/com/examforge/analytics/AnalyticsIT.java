package com.examforge.analytics;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.attempt.AnswerOutcome;
import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.GradingStatus;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamStatus;
import com.examforge.grading.OptionSnapshot;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.subject.Subject;
import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.Role;
import com.examforge.user.User;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;

class AnalyticsIT extends AbstractIntegrationTest {

    @Autowired
    AnalyticsFixtures fixtures;

    @Test
    void anl01_to_anl04_computesSummaryHistogramItemAnalysisAndTopPerformers() throws Exception {
        Instant t0 = clock.instant();
        User teacher = fixtures.createUser(Role.TEACHER, "Analytics Teacher");
        User otherTeacher = fixtures.createUser(Role.TEACHER, "Other Teacher");
        User s1 = fixtures.createUser(Role.STUDENT, "Student Top");
        User s2 = fixtures.createUser(Role.STUDENT, "Student Second");
        User s3 = fixtures.createUser(Role.STUDENT, "Student Third");
        User s4 = fixtures.createUser(Role.STUDENT, "Student Fourth");
        User s5 = fixtures.createUser(Role.STUDENT, "Student Fifth");
        Subject subject = fixtures.createSubject(teacher.getId());

        BigDecimal totalMarks = new BigDecimal("40.00");
        BigDecimal passingMarks = new BigDecimal("20.00");
        Exam exam = fixtures.createExam(
                "Algorithms Midterm",
                subject.getId(),
                teacher.getId(),
                ExamStatus.PUBLISHED,
                t0.minus(Duration.ofHours(3)),
                t0.minus(Duration.ofMinutes(10)),
                totalMarks,
                passingMarks,
                t0);

        ExamQuestion q1 = fixtures.createExamQuestion(
                exam,
                teacher.getId(),
                1,
                new BigDecimal("20.00"),
                new QuestionSnapshot(
                        801L,
                        QuestionType.MCQ,
                        Difficulty.MEDIUM,
                        "Binary search complexity?",
                        null,
                        List.of(new OptionSnapshot(1L, "O(log n)", true), new OptionSnapshot(2L, "O(n)", false)),
                        null,
                        null,
                        null));
        ExamQuestion q2 = fixtures.createExamQuestion(
                exam,
                teacher.getId(),
                2,
                new BigDecimal("20.00"),
                new QuestionSnapshot(
                        802L,
                        QuestionType.MCQ,
                        Difficulty.EASY,
                        "2 + 2?",
                        null,
                        List.of(new OptionSnapshot(3L, "4", true), new OptionSnapshot(4L, "5", false)),
                        null,
                        null,
                        null));
        List<Long> qIds = List.of(q1.getId(), q2.getId());

        // Scores: [40, 30, 20, 20, 10] -> avg 24.00, median 20.00, high 40.00, low 10.00, stdDev 10.20, passRate 80.00%
        ExamAttempt a1 = fixtures.createAttempt(
                exam,
                s1.getId(),
                1,
                AttemptStatus.SUBMITTED,
                GradingStatus.FINALIZED,
                t0.minus(Duration.ofHours(2)),
                t0.minus(Duration.ofMinutes(30)),
                new BigDecimal("40.00"),
                totalMarks,
                true,
                qIds);
        fixtures.createGradedAnswer(
                a1, q1.getId(), new AnswerPayload.McqAnswer(1L), new BigDecimal("20.00"), AnswerOutcome.CORRECT, t0);
        fixtures.createGradedAnswer(
                a1, q2.getId(), new AnswerPayload.McqAnswer(3L), new BigDecimal("20.00"), AnswerOutcome.CORRECT, t0);

        ExamAttempt a2 = fixtures.createAttempt(
                exam,
                s2.getId(),
                1,
                AttemptStatus.SUBMITTED,
                GradingStatus.FINALIZED,
                t0.minus(Duration.ofHours(2)),
                t0.minus(Duration.ofMinutes(40)),
                new BigDecimal("30.00"),
                totalMarks,
                true,
                qIds);
        fixtures.createGradedAnswer(
                a2, q1.getId(), new AnswerPayload.McqAnswer(1L), new BigDecimal("20.00"), AnswerOutcome.CORRECT, t0);
        fixtures.createGradedAnswer(
                a2, q2.getId(), new AnswerPayload.McqAnswer(4L), new BigDecimal("10.00"), AnswerOutcome.INCORRECT, t0);

        // s3 & s4 both scored 20.00; s4 submitted earlier so s4 precedes s3 in top-performers tie-break
        ExamAttempt a3 = fixtures.createAttempt(
                exam,
                s3.getId(),
                1,
                AttemptStatus.AUTO_SUBMITTED,
                GradingStatus.FINALIZED,
                t0.minus(Duration.ofHours(2)),
                t0.minus(Duration.ofMinutes(15)),
                new BigDecimal("20.00"),
                totalMarks,
                true,
                qIds);
        fixtures.createGradedAnswer(
                a3, q1.getId(), new AnswerPayload.McqAnswer(2L), BigDecimal.ZERO, AnswerOutcome.INCORRECT, t0);
        fixtures.createGradedAnswer(
                a3, q2.getId(), new AnswerPayload.McqAnswer(3L), new BigDecimal("20.00"), AnswerOutcome.CORRECT, t0);

        ExamAttempt a4 = fixtures.createAttempt(
                exam,
                s4.getId(),
                1,
                AttemptStatus.SUBMITTED,
                GradingStatus.FINALIZED,
                t0.minus(Duration.ofHours(2)),
                t0.minus(Duration.ofMinutes(50)),
                new BigDecimal("20.00"),
                totalMarks,
                true,
                qIds);
        fixtures.createGradedAnswer(
                a4, q1.getId(), new AnswerPayload.McqAnswer(2L), BigDecimal.ZERO, AnswerOutcome.INCORRECT, t0);
        fixtures.createGradedAnswer(
                a4, q2.getId(), new AnswerPayload.McqAnswer(3L), new BigDecimal("20.00"), AnswerOutcome.CORRECT, t0);

        ExamAttempt a5 = fixtures.createAttempt(
                exam,
                s5.getId(),
                1,
                AttemptStatus.SUBMITTED,
                GradingStatus.FINALIZED,
                t0.minus(Duration.ofHours(2)),
                t0.minus(Duration.ofMinutes(20)),
                new BigDecimal("10.00"),
                totalMarks,
                false,
                qIds);
        fixtures.createGradedAnswer(a5, q1.getId(), null, BigDecimal.ZERO, AnswerOutcome.UNANSWERED, t0);
        fixtures.createGradedAnswer(
                a5, q2.getId(), new AnswerPayload.McqAnswer(4L), new BigDecimal("10.00"), AnswerOutcome.INCORRECT, t0);

        String teacherBearer = tokens.bearerFor(teacher.getId(), teacher.getEmail(), Role.TEACHER);
        String otherBearer = tokens.bearerFor(otherTeacher.getId(), otherTeacher.getEmail(), Role.TEACHER);

        // ANL-01: summary
        mvc.perform(get("/api/v1/analytics/exams/{examId}/summary", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attempts").value(5))
                .andExpect(jsonPath("$.finalized").value(5))
                .andExpect(jsonPath("$.average").value(24.00))
                .andExpect(jsonPath("$.median").value(20.00))
                .andExpect(jsonPath("$.highest").value(40.00))
                .andExpect(jsonPath("$.lowest").value(10.00))
                .andExpect(jsonPath("$.stdDev").value(10.20))
                .andExpect(jsonPath("$.passRate").value(80.00))
                .andExpect(jsonPath("$.participation.submitted").value(4))
                .andExpect(jsonPath("$.participation.autoSubmitted").value(1))
                .andExpect(jsonPath("$.participation.inProgress").value(0));

        // ANL-02: score distribution (100% -> bin 9, 75% -> bin 7, 50% -> bin 5 (x2), 25% -> bin 2)
        mvc.perform(get("/api/v1/analytics/exams/{examId}/score-distribution", exam.getId())
                        .param("bins", "10")
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(10)))
                .andExpect(jsonPath("$[2].count").value(1))
                .andExpect(jsonPath("$[5].count").value(2))
                .andExpect(jsonPath("$[7].count").value(1))
                .andExpect(jsonPath("$[9].count").value(1));

        // ANL-03: item analysis (Q1: 4 attempted, 2 correct -> pValue 0.50, discrimination 1.00, unansweredRate 0.20)
        mvc.perform(get("/api/v1/analytics/exams/{examId}/questions", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].attempted").value(4))
                .andExpect(jsonPath("$[0].correct").value(2))
                .andExpect(jsonPath("$[0].pValue").value(0.50))
                .andExpect(jsonPath("$[0].discrimination").value(1.00))
                .andExpect(jsonPath("$[0].unansweredRate").value(0.20))
                .andExpect(jsonPath("$[0].flag").value("BALANCED"));

        // ANL-04: top performers ordered score DESC, submittedAt ASC
        mvc.perform(get("/api/v1/analytics/exams/{examId}/top-performers", exam.getId())
                        .param("limit", "4")
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[0].studentId").value(s1.getId()))
                .andExpect(jsonPath("$[1].studentId").value(s2.getId()))
                .andExpect(jsonPath("$[2].studentId").value(s4.getId()))
                .andExpect(jsonPath("$[3].studentId").value(s3.getId()));

        // Other teacher -> 403 ACCESS_DENIED
        mvc.perform(get("/api/v1/analytics/exams/{examId}/summary", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, otherBearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void anl05_emptyExamAnalyticsReturnsCleanZeros() throws Exception {
        Instant t0 = clock.instant();
        User teacher = fixtures.createUser(Role.TEACHER, "Empty Exam Teacher");
        Subject subject = fixtures.createSubject(teacher.getId());
        Exam exam = fixtures.createExam(
                "Zero Attempts Exam",
                subject.getId(),
                teacher.getId(),
                ExamStatus.PUBLISHED,
                t0.minus(Duration.ofHours(2)),
                t0.plus(Duration.ofHours(2)),
                new BigDecimal("10.00"),
                new BigDecimal("5.00"),
                null);
        fixtures.createExamQuestion(
                exam,
                teacher.getId(),
                1,
                new BigDecimal("10.00"),
                new QuestionSnapshot(
                        803L,
                        QuestionType.NUMERIC,
                        Difficulty.EASY,
                        "1+1?",
                        null,
                        List.of(),
                        new BigDecimal("2"),
                        BigDecimal.ZERO,
                        null));

        String teacherBearer = tokens.bearerFor(teacher.getId(), teacher.getEmail(), Role.TEACHER);

        mvc.perform(get("/api/v1/analytics/exams/{examId}/summary", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attempts").value(0))
                .andExpect(jsonPath("$.finalized").value(0))
                .andExpect(jsonPath("$.average").value(0.00))
                .andExpect(jsonPath("$.median").value(0.00))
                .andExpect(jsonPath("$.stdDev").value(0.00))
                .andExpect(jsonPath("$.passRate").value(0.00));

        mvc.perform(get("/api/v1/analytics/exams/{examId}/score-distribution", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(10)))
                .andExpect(jsonPath("$[0].count").value(0));

        mvc.perform(get("/api/v1/analytics/exams/{examId}/questions", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].pValue").value(0.00))
                .andExpect(jsonPath("$[0].discrimination").value(0.00))
                .andExpect(jsonPath("$[0].flag").value("INSUFFICIENT_DATA"));

        mvc.perform(get("/api/v1/analytics/exams/{examId}/top-performers", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void anl06_studentPerformanceAllowsOwnOrTeacherAdminAndBlocksOtherStudentWith403() throws Exception {
        Instant t0 = clock.instant();
        User teacher = fixtures.createUser(Role.TEACHER, "Perf Teacher");
        User studentA = fixtures.createUser(Role.STUDENT, "Student A");
        User studentB = fixtures.createUser(Role.STUDENT, "Student B");
        Subject subject = fixtures.createSubject(teacher.getId());

        Exam publishedExam = fixtures.createExam(
                "Published Perf Exam",
                subject.getId(),
                teacher.getId(),
                ExamStatus.PUBLISHED,
                t0.minus(Duration.ofHours(3)),
                t0.minus(Duration.ofHours(1)),
                new BigDecimal("10.00"),
                new BigDecimal("5.00"),
                t0.minus(Duration.ofMinutes(30)));
        Exam unpublishedExam = fixtures.createExam(
                "Unpublished Perf Exam",
                subject.getId(),
                teacher.getId(),
                ExamStatus.PUBLISHED,
                t0.minus(Duration.ofHours(3)),
                t0.minus(Duration.ofHours(1)),
                new BigDecimal("10.00"),
                new BigDecimal("5.00"),
                null);

        fixtures.createAttempt(
                publishedExam,
                studentA.getId(),
                1,
                AttemptStatus.SUBMITTED,
                GradingStatus.FINALIZED,
                t0.minus(Duration.ofHours(2)),
                t0.minus(Duration.ofHours(1)),
                new BigDecimal("9.00"),
                new BigDecimal("10.00"),
                true,
                List.of(1L));
        fixtures.createAttempt(
                unpublishedExam,
                studentA.getId(),
                1,
                AttemptStatus.SUBMITTED,
                GradingStatus.FINALIZED,
                t0.minus(Duration.ofHours(2)),
                t0.minus(Duration.ofHours(1)),
                new BigDecimal("4.00"),
                new BigDecimal("10.00"),
                false,
                List.of(1L));

        String studentABearer = tokens.bearerFor(studentA.getId(), studentA.getEmail(), Role.STUDENT);
        String studentBBearer = tokens.bearerFor(studentB.getId(), studentB.getEmail(), Role.STUDENT);
        String teacherBearer = tokens.bearerFor(teacher.getId(), teacher.getEmail(), Role.TEACHER);

        // Own performance via /me sees only published exam
        mvc.perform(get("/api/v1/analytics/students/me/performance").header(HttpHeaders.AUTHORIZATION, studentABearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.examsTaken").value(1))
                .andExpect(jsonPath("$.averagePercentage").value(90.00))
                .andExpect(jsonPath("$.bestRank").value(1))
                .andExpect(jsonPath("$.history", hasSize(1)));

        // Student B reading Student A -> 403 ACCESS_DENIED
        mvc.perform(get("/api/v1/analytics/students/{studentId}/performance", studentA.getId())
                        .header(HttpHeaders.AUTHORIZATION, studentBBearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // Teacher reading Student A -> 200 (sees all finalized attempts)
        mvc.perform(get("/api/v1/analytics/students/{studentId}/performance", studentA.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.examsTaken").value(2));
    }

    @Test
    void anl07_roleDashboardsReturnScopedSummariesAndEnforceRoles() throws Exception {
        Instant t0 = clock.instant();
        User admin = fixtures.createUser(Role.ADMIN, "Dash Admin");
        User teacher = fixtures.createUser(Role.TEACHER, "Dash Teacher");
        User student = fixtures.createUser(Role.STUDENT, "Dash Student");
        Subject subject = fixtures.createSubject(teacher.getId());

        Exam liveExam = fixtures.createExam(
                "Live Exam",
                subject.getId(),
                teacher.getId(),
                ExamStatus.PUBLISHED,
                t0.minus(Duration.ofMinutes(30)),
                t0.plus(Duration.ofHours(1)),
                new BigDecimal("10.00"),
                new BigDecimal("5.00"),
                null);
        Exam upcomingExam = fixtures.createExam(
                "Upcoming Exam",
                subject.getId(),
                teacher.getId(),
                ExamStatus.PUBLISHED,
                t0.plus(Duration.ofHours(2)),
                t0.plus(Duration.ofHours(4)),
                new BigDecimal("10.00"),
                new BigDecimal("5.00"),
                null);
        ExamQuestion eq = fixtures.createExamQuestion(
                liveExam,
                teacher.getId(),
                1,
                new BigDecimal("10.00"),
                new QuestionSnapshot(
                        804L,
                        QuestionType.SHORT_ANSWER,
                        Difficulty.MEDIUM,
                        "Write summary.",
                        null,
                        List.of(),
                        null,
                        null,
                        "Ref"));

        // Pending review attempt + in-progress attempt + audit log + unread notification
        fixtures.createAttempt(
                liveExam,
                student.getId(),
                1,
                AttemptStatus.SUBMITTED,
                GradingStatus.PENDING_REVIEW,
                t0.minus(Duration.ofMinutes(25)),
                t0.minus(Duration.ofMinutes(5)),
                null,
                new BigDecimal("10.00"),
                null,
                List.of(eq.getId()));
        fixtures.createAttempt(
                liveExam,
                student.getId(),
                2,
                AttemptStatus.IN_PROGRESS,
                GradingStatus.NOT_GRADED,
                t0.minus(Duration.ofMinutes(2)),
                null,
                null,
                new BigDecimal("10.00"),
                null,
                List.of(eq.getId()));
        fixtures.createAuditLog(admin, "EXAM_PUBLISHED", "EXAM", String.valueOf(upcomingExam.getId()), t0);
        fixtures.createNotification(student.getId(), "Live Exam Open", t0);

        String adminBearer = tokens.bearerFor(admin.getId(), admin.getEmail(), Role.ADMIN);
        String teacherBearer = tokens.bearerFor(teacher.getId(), teacher.getEmail(), Role.TEACHER);
        String studentBearer = tokens.bearerFor(student.getId(), student.getEmail(), Role.STUDENT);

        mvc.perform(get("/api/v1/dashboard/admin").header(HttpHeaders.AUTHORIZATION, adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dailyAttempts14d", hasSize(14)))
                .andExpect(jsonPath("$.liveExams").isNumber())
                .andExpect(jsonPath("$.recentAuditLogs").isArray());

        mvc.perform(get("/api/v1/dashboard/teacher").header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownQuestionCount").value(1))
                .andExpect(jsonPath("$.pendingReviews").value(1))
                .andExpect(jsonPath("$.needsGrading", hasSize(1)))
                .andExpect(jsonPath("$.liveAndUpcomingExams", hasSize(2)));

        mvc.perform(get("/api/v1/dashboard/student").header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inProgressAttempt.examId").value(liveExam.getId()))
                .andExpect(jsonPath("$.nextUpcomingExam.examId").isNumber())
                .andExpect(jsonPath("$.unreadNotificationCount").value(1))
                .andExpect(jsonPath("$.unreadNotifications", hasSize(1)));

        // Role enforcement across dashboard endpoints
        mvc.perform(get("/api/v1/dashboard/admin").header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/dashboard/teacher").header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/dashboard/student").header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isForbidden());
    }
}
