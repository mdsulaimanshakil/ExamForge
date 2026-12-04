package com.examforge.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.common.event.AuditEvent;
import com.examforge.common.event.ResultsPublishedEvent;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ResultVisibility;
import com.examforge.grading.GradingService;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

@RecordApplicationEvents
class ResultPublicationIT extends AbstractIntegrationTest {

    @Autowired
    ResultFixtures fixtures;

    @Autowired
    GradingService gradingService;

    @Autowired
    ExamAttemptRepository attemptRepository;

    @Autowired
    ApplicationEvents applicationEvents;

    @Test
    void res04_res05_res06_publishEnforcesWindowAndPendingReviewsThenPublishesAndEmitsEvents() throws Exception {
        Instant t0 = clock.instant();
        User teacher = fixtures.createUser(Role.TEACHER, "Publisher");
        User student = fixtures.createUser(Role.STUDENT, "Candidate");
        Subject subject = fixtures.createSubject(teacher.getId());
        Exam exam = fixtures.createPublishedExam(
                subject.getId(),
                teacher.getId(),
                new BigDecimal("10.00"),
                new BigDecimal("5.00"),
                t0.minus(Duration.ofHours(2)),
                t0.plus(Duration.ofHours(1)),
                ResultVisibility.FULL_BREAKDOWN);

        ExamQuestion mcq = fixtures.createExamQuestion(
                exam,
                teacher.getId(),
                1,
                new BigDecimal("4.00"),
                new QuestionSnapshot(
                        501L,
                        QuestionType.MCQ,
                        Difficulty.EASY,
                        "2+2?",
                        "Arithmetic",
                        List.of(new OptionSnapshot(1L, "4", true), new OptionSnapshot(2L, "5", false)),
                        null,
                        null,
                        null));
        ExamQuestion shortQ = fixtures.createExamQuestion(
                exam,
                teacher.getId(),
                2,
                new BigDecimal("6.00"),
                new QuestionSnapshot(
                        502L,
                        QuestionType.SHORT_ANSWER,
                        Difficulty.MEDIUM,
                        "Explain ACID",
                        null,
                        List.of(),
                        null,
                        null,
                        "Atomicity..."));

        ExamAttempt attempt =
                fixtures.createSubmittedAttempt(exam, student.getId(), 1, List.of(mcq.getId(), shortQ.getId()), t0);
        fixtures.createAnswer(attempt, mcq.getId(), new AnswerPayload.McqAnswer(1L));
        fixtures.createAnswer(attempt, shortQ.getId(), new AnswerPayload.ShortAnswer("ACID response"));
        gradingService.gradeAttempt(attempt);

        String teacherBearer = tokens.bearerFor(teacher.getId(), teacher.getEmail(), Role.TEACHER);

        // RES-05: before windowEnd -> 409 RESULTS_NOT_READY
        mvc.perform(get("/api/v1/exams/{examId}/results/summary", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.windowEnded").value(false))
                .andExpect(jsonPath("$.pendingReview").value(1))
                .andExpect(jsonPath("$.published").value(false));

        mvc.perform(post("/api/v1/exams/{examId}/results/publish", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ResultErrorCodes.RESULTS_NOT_READY));

        // Advance past windowEnd, still has PENDING_REVIEW -> RES-04: 409 PENDING_REVIEWS_EXIST
        clock.advance(Duration.ofHours(2));
        teacherBearer = tokens.bearerFor(teacher.getId(), teacher.getEmail(), Role.TEACHER);

        mvc.perform(post("/api/v1/exams/{examId}/results/publish", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ResultErrorCodes.PENDING_REVIEWS_EXIST));

        // Grade & finalize via A02-A endpoints
        String gradeJson = """
                {"grades": [{"examQuestionId": %d, "awardedMarks": 5.00, "feedback": "Good"}]}
                """.formatted(shortQ.getId());
        mvc.perform(put("/api/v1/attempts/{attemptId}/manual-grades", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(gradeJson))
                .andExpect(status().isOk());

        mvc.perform(post("/api/v1/attempts/{attemptId}/finalize", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk());

        // RES-06: publish succeeds and emits ResultsPublishedEvent + AuditEvent
        mvc.perform(post("/api/v1/exams/{examId}/results/publish", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.examId").value(exam.getId()))
                .andExpect(jsonPath("$.finalizedAttempts").value(1))
                .andExpect(jsonPath("$.publishedAt").isNotEmpty());

        assertThat(applicationEvents.stream(ResultsPublishedEvent.class)
                        .filter(e -> e.examId().equals(exam.getId())
                                && e.studentIds().contains(student.getId())))
                .hasSize(1);
        assertThat(applicationEvents.stream(AuditEvent.class)
                        .filter(e -> "RESULTS_PUBLISHED".equals(e.action())
                                && String.valueOf(exam.getId()).equals(e.entityId())))
                .hasSize(1);
    }

    @Test
    void res07_res08_sec09_enforcesUnpublishedMaskingVisibilityAndOwnership404() throws Exception {
        Instant t0 = clock.instant();
        User teacher = fixtures.createUser(Role.TEACHER, "Instructor");
        User studentA = fixtures.createUser(Role.STUDENT, "Student A");
        User studentB = fixtures.createUser(Role.STUDENT, "Student B");
        Subject subject = fixtures.createSubject(teacher.getId());

        // Exam 1: SCORE_ONLY, unpublished initially
        Exam scoreOnlyExam = fixtures.createPublishedExam(
                subject.getId(),
                teacher.getId(),
                new BigDecimal("4.00"),
                new BigDecimal("2.00"),
                t0.minus(Duration.ofHours(3)),
                t0.minus(Duration.ofMinutes(10)),
                ResultVisibility.SCORE_ONLY);
        ExamQuestion q1 = fixtures.createExamQuestion(
                scoreOnlyExam,
                teacher.getId(),
                1,
                new BigDecimal("4.00"),
                new QuestionSnapshot(
                        601L,
                        QuestionType.MCQ,
                        Difficulty.EASY,
                        "Sky color?",
                        "Rayleigh scattering",
                        List.of(new OptionSnapshot(1L, "Blue", true), new OptionSnapshot(2L, "Green", false)),
                        null,
                        null,
                        null));
        ExamAttempt attemptA =
                fixtures.createSubmittedAttempt(scoreOnlyExam, studentA.getId(), 1, List.of(q1.getId()), t0);
        fixtures.createAnswer(attemptA, q1.getId(), new AnswerPayload.McqAnswer(1L));
        gradingService.gradeAttempt(attemptA);

        String teacherBearer = tokens.bearerFor(teacher.getId(), teacher.getEmail(), Role.TEACHER);
        String studentABearer = tokens.bearerFor(studentA.getId(), studentA.getEmail(), Role.STUDENT);
        String studentBBearer = tokens.bearerFor(studentB.getId(), studentB.getEmail(), Role.STUDENT);

        // RES-07: before publication, student list masks score/percentage/passed and detail returns 409
        mvc.perform(get("/api/v1/student/results").header(HttpHeaders.AUTHORIZATION, studentABearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].resultsPublished").value(false))
                .andExpect(jsonPath("$.content[0].score").value(nullValue()))
                .andExpect(jsonPath("$.content[0].percentage").value(nullValue()))
                .andExpect(jsonPath("$.content[0].passed").value(nullValue()));

        mvc.perform(get("/api/v1/student/results/{attemptId}", attemptA.getId())
                        .header(HttpHeaders.AUTHORIZATION, studentABearer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ResultErrorCodes.RESULTS_NOT_READY));

        // Publish SCORE_ONLY exam
        mvc.perform(post("/api/v1/exams/{examId}/results/publish", scoreOnlyExam.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk());

        // SEC-09: Student B requesting Student A's attempt gets 404 (never 403)
        mvc.perform(get("/api/v1/student/results/{attemptId}", attemptA.getId())
                        .header(HttpHeaders.AUTHORIZATION, studentBBearer))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        // RES-08: SCORE_ONLY omits correctAnswer and explanation
        mvc.perform(get("/api/v1/student/results/{attemptId}", attemptA.getId())
                        .header(HttpHeaders.AUTHORIZATION, studentABearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(4.00))
                .andExpect(jsonPath("$.questions[0].correctAnswer").value(nullValue()))
                .andExpect(jsonPath("$.questions[0].explanation").value(nullValue()));

        // Exam 2: FULL_BREAKDOWN -> includes correctAnswer, explanation, and breakdowns
        Exam fullExam = fixtures.createPublishedExam(
                subject.getId(),
                teacher.getId(),
                new BigDecimal("4.00"),
                new BigDecimal("2.00"),
                t0.minus(Duration.ofHours(3)),
                t0.minus(Duration.ofMinutes(10)),
                ResultVisibility.FULL_BREAKDOWN);
        ExamQuestion q2 = fixtures.createExamQuestion(
                fullExam,
                teacher.getId(),
                1,
                new BigDecimal("4.00"),
                new QuestionSnapshot(
                        602L,
                        QuestionType.MCQ,
                        Difficulty.MEDIUM,
                        "2*3?",
                        "Multiplication",
                        List.of(new OptionSnapshot(10L, "6", true), new OptionSnapshot(11L, "5", false)),
                        null,
                        null,
                        null));
        ExamAttempt attemptFull =
                fixtures.createSubmittedAttempt(fullExam, studentA.getId(), 1, List.of(q2.getId()), t0);
        fixtures.createAnswer(attemptFull, q2.getId(), new AnswerPayload.McqAnswer(10L));
        gradingService.gradeAttempt(attemptFull);

        mvc.perform(post("/api/v1/exams/{examId}/results/publish", fullExam.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/student/results/{attemptId}", attemptFull.getId())
                        .header(HttpHeaders.AUTHORIZATION, studentABearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questions[0].correctAnswer.optionId").value(10))
                .andExpect(jsonPath("$.questions[0].explanation").value("Multiplication"))
                .andExpect(jsonPath("$.breakdown.byType[0].type").value("MCQ"))
                .andExpect(jsonPath("$.breakdown.byType[0].earned").value(4.00))
                .andExpect(jsonPath("$.breakdown.byDifficulty[0].difficulty").value("MEDIUM"));
    }

    @Test
    void res09_res10_res11_computesDenseRankAcrossBestAttemptsAndRegradesAfterKeyCorrection() throws Exception {
        Instant t0 = clock.instant();
        User teacher = fixtures.createUser(Role.TEACHER, "Rank Teacher");
        User s1 = fixtures.createUser(Role.STUDENT, "Rank S1");
        User s2 = fixtures.createUser(Role.STUDENT, "Rank S2");
        User s3 = fixtures.createUser(Role.STUDENT, "Rank S3");
        Subject subject = fixtures.createSubject(teacher.getId());
        Exam exam = fixtures.createPublishedExam(
                subject.getId(),
                teacher.getId(),
                new BigDecimal("10.00"),
                new BigDecimal("5.00"),
                t0.minus(Duration.ofHours(3)),
                t0.minus(Duration.ofMinutes(10)),
                ResultVisibility.FULL_BREAKDOWN);

        ExamQuestion q1 = fixtures.createExamQuestion(
                exam,
                teacher.getId(),
                1,
                new BigDecimal("6.00"),
                new QuestionSnapshot(
                        701L,
                        QuestionType.MCQ,
                        Difficulty.EASY,
                        "Which option?",
                        "Initial key is 1",
                        List.of(new OptionSnapshot(1L, "A", true), new OptionSnapshot(2L, "B", false)),
                        null,
                        null,
                        null));
        ExamQuestion q2 = fixtures.createExamQuestion(
                exam,
                teacher.getId(),
                2,
                new BigDecimal("4.00"),
                new QuestionSnapshot(
                        702L,
                        QuestionType.NUMERIC,
                        Difficulty.MEDIUM,
                        "5 + 5?",
                        null,
                        List.of(),
                        new BigDecimal("10"),
                        BigDecimal.ZERO,
                        null));

        // S1: Attempt 1 scores 4.00, Attempt 2 scores 10.00 (best = 10.00)
        ExamAttempt s1a1 = fixtures.createSubmittedAttempt(exam, s1.getId(), 1, List.of(q1.getId(), q2.getId()), t0);
        fixtures.createAnswer(s1a1, q1.getId(), new AnswerPayload.McqAnswer(2L));
        fixtures.createAnswer(s1a1, q2.getId(), new AnswerPayload.NumericAnswer("10"));
        gradingService.gradeAttempt(s1a1);

        ExamAttempt s1a2 = fixtures.createSubmittedAttempt(
                exam, s1.getId(), 2, List.of(q1.getId(), q2.getId()), t0.plusSeconds(60));
        fixtures.createAnswer(s1a2, q1.getId(), new AnswerPayload.McqAnswer(1L));
        fixtures.createAnswer(s1a2, q2.getId(), new AnswerPayload.NumericAnswer("10"));
        gradingService.gradeAttempt(s1a2);

        // S2: scores 10.00 (tied rank 1)
        ExamAttempt s2a1 = fixtures.createSubmittedAttempt(exam, s2.getId(), 1, List.of(q1.getId(), q2.getId()), t0);
        fixtures.createAnswer(s2a1, q1.getId(), new AnswerPayload.McqAnswer(1L));
        fixtures.createAnswer(s2a1, q2.getId(), new AnswerPayload.NumericAnswer("10"));
        gradingService.gradeAttempt(s2a1);

        // S3: scores 4.00 (dense rank = 2 out of 3, NOT 3!)
        ExamAttempt s3a1 = fixtures.createSubmittedAttempt(exam, s3.getId(), 1, List.of(q1.getId(), q2.getId()), t0);
        fixtures.createAnswer(s3a1, q1.getId(), new AnswerPayload.McqAnswer(2L));
        fixtures.createAnswer(s3a1, q2.getId(), new AnswerPayload.NumericAnswer("10"));
        gradingService.gradeAttempt(s3a1);

        String teacherBearer = tokens.bearerFor(teacher.getId(), teacher.getEmail(), Role.TEACHER);
        String s1Bearer = tokens.bearerFor(s1.getId(), s1.getEmail(), Role.STUDENT);
        String s3Bearer = tokens.bearerFor(s3.getId(), s3.getEmail(), Role.STUDENT);

        mvc.perform(post("/api/v1/exams/{examId}/results/publish", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk());

        // RES-09: S1 is dense rank 1 of 3; S3 is dense rank 2 of 3
        mvc.perform(get("/api/v1/student/results/{attemptId}", s1a2.getId())
                        .header(HttpHeaders.AUTHORIZATION, s1Bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rank").value(1))
                .andExpect(jsonPath("$.rankOutOf").value(3))
                .andExpect(jsonPath("$.percentile").value(100.00));

        mvc.perform(get("/api/v1/student/results/{attemptId}", s3a1.getId())
                        .header(HttpHeaders.AUTHORIZATION, s3Bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rank").value(2))
                .andExpect(jsonPath("$.rankOutOf").value(3))
                .andExpect(jsonPath("$.percentile").value(33.33));

        // RES-10 & RES-11: Teacher corrects Q1 key to option 2 and regrades all 4 finalized attempts
        String keyCorrectionJson = """
                {"correctOptionId": 2, "explanation": "Option B is actually correct"}
                """;
        mvc.perform(put("/api/v1/exams/{examId}/questions/{eqId}/answer-key", exam.getId(), q1.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(keyCorrectionJson))
                .andExpect(status().isNoContent());

        mvc.perform(post("/api/v1/exams/{examId}/regrade", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.regraded").value(4))
                .andExpect(jsonPath("$.changed").value(4));

        // Now S3 scored 10.00 (rank 1!), S2 scored 4.00 (rank 2!)
        ExamAttempt s3After = attemptRepository.findById(s3a1.getId()).orElseThrow();
        assertThat(s3After.getScore()).isEqualByComparingTo("10.00");

        mvc.perform(get("/api/v1/student/results/{attemptId}", s3a1.getId())
                        .header(HttpHeaders.AUTHORIZATION, s3Bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(10.00))
                .andExpect(jsonPath("$.rank").value(1))
                .andExpect(jsonPath("$.questions[0].explanation").value("Option B is actually correct"));

        assertThat(applicationEvents.stream(AuditEvent.class).filter(e -> "ANSWER_KEY_CORRECTED".equals(e.action())))
                .hasSize(1);
        assertThat(applicationEvents.stream(AuditEvent.class).filter(e -> "ATTEMPTS_REGRADED".equals(e.action())))
                .hasSize(1);
    }
}
