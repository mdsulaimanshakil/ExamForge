package com.examforge.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.attempt.AnswerOutcome;
import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptAnswerRepository;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.GradingSource;
import com.examforge.attempt.GradingStatus;
import com.examforge.common.event.AuditEvent;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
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
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

@RecordApplicationEvents
class ManualGradingIT extends AbstractIntegrationTest {

    @Autowired
    ResultFixtures fixtures;

    @Autowired
    GradingService gradingService;

    @Autowired
    ExamAttemptRepository attemptRepository;

    @Autowired
    AttemptAnswerRepository answerRepository;

    @Autowired
    ApplicationEvents applicationEvents;

    @Test
    void res01_listSubmissionsFiltersByGradingStatusAndSearchQueryAndValidatesSort() throws Exception {
        Instant t0 = clock.instant();
        User teacher = fixtures.createUser(Role.TEACHER, "Owner Teacher");
        User alice = fixtures.createUser(Role.STUDENT, "Alice Pending");
        User bob = fixtures.createUser(Role.STUDENT, "Bob Finalized");
        Subject subject = fixtures.createSubject(teacher.getId());
        Exam exam = fixtures.createPublishedExam(
                subject.getId(), teacher.getId(), new BigDecimal("10.00"), new BigDecimal("5.00"), t0);

        ExamQuestion mcq = fixtures.createExamQuestion(
                exam,
                teacher.getId(),
                1,
                new BigDecimal("4.00"),
                new QuestionSnapshot(
                        101L,
                        QuestionType.MCQ,
                        Difficulty.EASY,
                        "2+2?",
                        "Simple arithmetic",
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
                        102L,
                        QuestionType.SHORT_ANSWER,
                        Difficulty.MEDIUM,
                        "Explain indexing.",
                        null,
                        List.of(),
                        null,
                        null,
                        "B-Tree speeds up lookups."));

        // Alice answered the short question -> PENDING_REVIEW
        ExamAttempt aliceAttempt =
                fixtures.createSubmittedAttempt(exam, alice.getId(), 1, List.of(mcq.getId(), shortQ.getId()), t0);
        fixtures.createAnswer(aliceAttempt, mcq.getId(), new AnswerPayload.McqAnswer(1L));
        fixtures.createAnswer(aliceAttempt, shortQ.getId(), new AnswerPayload.ShortAnswer("Indexes speed up queries."));
        gradingService.gradeAttempt(aliceAttempt);

        // Bob left short question unanswered -> FINALIZED immediately
        ExamAttempt bobAttempt = fixtures.createSubmittedAttempt(
                exam, bob.getId(), 1, List.of(mcq.getId(), shortQ.getId()), t0.plusSeconds(30));
        fixtures.createAnswer(bobAttempt, mcq.getId(), new AnswerPayload.McqAnswer(1L));
        fixtures.createAnswer(bobAttempt, shortQ.getId(), null);
        gradingService.gradeAttempt(bobAttempt);

        String teacherBearer = tokens.bearerFor(teacher.getId(), teacher.getEmail(), Role.TEACHER);

        // Filter PENDING_REVIEW returns only Alice
        mvc.perform(get("/api/v1/exams/{examId}/submissions", exam.getId())
                        .param("gradingStatus", "PENDING_REVIEW")
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].attemptId").value(aliceAttempt.getId()))
                .andExpect(jsonPath("$.content[0].studentName").value(alice.getFullName()))
                .andExpect(jsonPath("$.content[0].gradingStatus").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.content[0].submissionType").value("MANUAL"));

        // Search by student name returns only Bob
        mvc.perform(get("/api/v1/exams/{examId}/submissions", exam.getId())
                        .param("q", "Bob Finalized")
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].attemptId").value(bobAttempt.getId()))
                .andExpect(jsonPath("$.content[0].gradingStatus").value("FINALIZED"));

        // Invalid sort property rejected with 400 INVALID_SORT
        mvc.perform(get("/api/v1/exams/{examId}/submissions", exam.getId())
                        .param("sort", "passwordHash,asc")
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SORT"));
    }

    @Test
    void res02_manualGradesAcceptsValidMarksAndRejectsOutOfRangeOrNonShortAnswer() throws Exception {
        Instant t0 = clock.instant();
        User teacher = fixtures.createUser(Role.TEACHER, "Grader");
        User student = fixtures.createUser(Role.STUDENT, "Candidate");
        Subject subject = fixtures.createSubject(teacher.getId());
        Exam exam = fixtures.createPublishedExam(
                subject.getId(), teacher.getId(), new BigDecimal("10.00"), new BigDecimal("5.00"), t0);

        ExamQuestion mcq = fixtures.createExamQuestion(
                exam,
                teacher.getId(),
                1,
                new BigDecimal("4.00"),
                new QuestionSnapshot(
                        201L,
                        QuestionType.MCQ,
                        Difficulty.EASY,
                        "Select A",
                        null,
                        List.of(new OptionSnapshot(1L, "A", true), new OptionSnapshot(2L, "B", false)),
                        null,
                        null,
                        null));
        ExamQuestion shortQ = fixtures.createExamQuestion(
                exam,
                teacher.getId(),
                2,
                new BigDecimal("6.00"),
                new QuestionSnapshot(
                        202L,
                        QuestionType.SHORT_ANSWER,
                        Difficulty.HARD,
                        "Describe ACID.",
                        null,
                        List.of(),
                        null,
                        null,
                        "Atomicity, Consistency, Isolation, Durability"));

        ExamAttempt attempt =
                fixtures.createSubmittedAttempt(exam, student.getId(), 1, List.of(mcq.getId(), shortQ.getId()), t0);
        fixtures.createAnswer(attempt, mcq.getId(), new AnswerPayload.McqAnswer(1L));
        fixtures.createAnswer(attempt, shortQ.getId(), new AnswerPayload.ShortAnswer("Atomicity and Isolation"));
        fixtures.createEvent(attempt.getId(), "FOCUS_LOST", t0.minusSeconds(60), Map.of("count", 1));
        gradingService.gradeAttempt(attempt);

        String teacherBearer = tokens.bearerFor(teacher.getId(), teacher.getEmail(), Role.TEACHER);

        // Review returns answers, snapshot keys, reference answer, and events
        mvc.perform(get("/api/v1/attempts/{attemptId}/review", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answers", hasSize(2)))
                .andExpect(jsonPath("$.answers[1].snapshot.referenceAnswer")
                        .value("Atomicity, Consistency, Isolation, Durability"))
                .andExpect(jsonPath("$.events", hasSize(1)))
                .andExpect(jsonPath("$.events[0].type").value("FOCUS_LOST"));

        // Valid manual grade -> 200
        String validPayload = """
                {
                  "grades": [
                    {
                      "examQuestionId": %d,
                      "awardedMarks": 4.50,
                      "feedback": "Good start, missing Durability"
                    }
                  ],
                  "teacherComment": "Solid effort"
                }
                """.formatted(shortQ.getId());

        mvc.perform(put("/api/v1/attempts/{attemptId}/manual-grades", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teacherComment").value("Solid effort"))
                .andExpect(jsonPath("$.answers[1].awardedMarks").value(4.50))
                .andExpect(jsonPath("$.answers[1].outcome").value("PARTIAL"))
                .andExpect(jsonPath("$.answers[1].gradingSource").value("MANUAL"))
                .andExpect(jsonPath("$.answers[1].feedback").value("Good start, missing Durability"));

        AttemptAnswer savedShort = answerRepository
                .findByAttemptIdAndExamQuestionId(attempt.getId(), shortQ.getId())
                .orElseThrow();
        assertThat(savedShort.getGradedBy()).isEqualTo(teacher.getId());
        assertThat(savedShort.getGradingSource()).isEqualTo(GradingSource.MANUAL);
        assertThat(savedShort.getOutcome()).isEqualTo(AnswerOutcome.PARTIAL);

        // Marks > max -> 400 INVALID_AWARDED_MARKS
        String overMaxPayload = """
                {
                  "grades": [{"examQuestionId": %d, "awardedMarks": 6.50}]
                }
                """.formatted(shortQ.getId());
        mvc.perform(put("/api/v1/attempts/{attemptId}/manual-grades", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(overMaxPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ResultErrorCodes.INVALID_AWARDED_MARKS));

        // Negative marks -> 400 INVALID_AWARDED_MARKS
        String negativePayload = """
                {
                  "grades": [{"examQuestionId": %d, "awardedMarks": -0.25}]
                }
                """.formatted(shortQ.getId());
        mvc.perform(put("/api/v1/attempts/{attemptId}/manual-grades", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(negativePayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ResultErrorCodes.INVALID_AWARDED_MARKS));

        // Manual grade targeting MCQ -> 400 NOT_SHORT_ANSWER
        String mcqTargetPayload = """
                {
                  "grades": [{"examQuestionId": %d, "awardedMarks": 4.00}]
                }
                """.formatted(mcq.getId());
        mvc.perform(put("/api/v1/attempts/{attemptId}/manual-grades", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mcqTargetPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ResultErrorCodes.NOT_SHORT_ANSWER));
    }

    @Test
    void res03_finalizeRejectsPendingReviewsThenFinalizesWithRecomputedTotalsAndAuditEvent() throws Exception {
        Instant t0 = clock.instant();
        User teacher = fixtures.createUser(Role.TEACHER, "Finalizer");
        User student = fixtures.createUser(Role.STUDENT, "Examinee");
        Subject subject = fixtures.createSubject(teacher.getId());
        Exam exam = fixtures.createPublishedExam(
                subject.getId(), teacher.getId(), new BigDecimal("10.00"), new BigDecimal("6.00"), t0);

        ExamQuestion mcq = fixtures.createExamQuestion(
                exam,
                teacher.getId(),
                1,
                new BigDecimal("4.00"),
                new QuestionSnapshot(
                        301L,
                        QuestionType.MCQ,
                        Difficulty.EASY,
                        "Q1",
                        null,
                        List.of(new OptionSnapshot(1L, "True", true), new OptionSnapshot(2L, "False", false)),
                        null,
                        null,
                        null));
        ExamQuestion shortQ = fixtures.createExamQuestion(
                exam,
                teacher.getId(),
                2,
                new BigDecimal("6.00"),
                new QuestionSnapshot(
                        302L,
                        QuestionType.SHORT_ANSWER,
                        Difficulty.MEDIUM,
                        "Q2",
                        null,
                        List.of(),
                        null,
                        null,
                        "Expected"));

        ExamAttempt attempt =
                fixtures.createSubmittedAttempt(exam, student.getId(), 1, List.of(mcq.getId(), shortQ.getId()), t0);
        fixtures.createAnswer(attempt, mcq.getId(), new AnswerPayload.McqAnswer(1L));
        fixtures.createAnswer(attempt, shortQ.getId(), new AnswerPayload.ShortAnswer("Student answer"));
        gradingService.gradeAttempt(attempt);

        String teacherBearer = tokens.bearerFor(teacher.getId(), teacher.getEmail(), Role.TEACHER);

        // Finalize before grading short answer -> 409 PENDING_REVIEWS_EXIST
        mvc.perform(post("/api/v1/attempts/{attemptId}/finalize", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ResultErrorCodes.PENDING_REVIEWS_EXIST));

        // Grade the short answer with full marks (6.00 -> CORRECT)
        String gradePayload = """
                {
                  "grades": [{"examQuestionId": %d, "awardedMarks": 6.00, "feedback": "Complete"}],
                  "teacherComment": "Well done"
                }
                """.formatted(shortQ.getId());
        mvc.perform(put("/api/v1/attempts/{attemptId}/manual-grades", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(gradePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answers[1].outcome").value("CORRECT"));

        clock.advance(Duration.ofMinutes(5));
        Instant expectedFinalizedAt = clock.instant();

        // Finalize succeeds -> recomputed score = 10.00 (100.00%), FINALIZED, AuditEvent emitted
        mvc.perform(post("/api/v1/attempts/{attemptId}/finalize", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attemptId").value(attempt.getId()))
                .andExpect(jsonPath("$.score").value(10.00))
                .andExpect(jsonPath("$.totalMarks").value(10.00))
                .andExpect(jsonPath("$.percentage").value(100.00))
                .andExpect(jsonPath("$.passed").value(true))
                .andExpect(jsonPath("$.gradingStatus").value("FINALIZED"));

        ExamAttempt finalized = attemptRepository.findById(attempt.getId()).orElseThrow();
        assertThat(finalized.getGradingStatus()).isEqualTo(GradingStatus.FINALIZED);
        assertThat(finalized.getScore()).isEqualByComparingTo("10.00");
        assertThat(finalized.getFinalizedAt()).isEqualTo(expectedFinalizedAt);

        assertThat(applicationEvents.stream(AuditEvent.class)
                        .filter(e -> "ATTEMPT_FINALIZED_MANUALLY".equals(e.action())
                                && String.valueOf(attempt.getId()).equals(e.entityId())))
                .hasSize(1);
    }

    @Test
    void sec07_otherTeacherGets403AndUnauthenticatedGets401AndAdminAllowed() throws Exception {
        Instant t0 = clock.instant();
        User teacherA = fixtures.createUser(Role.TEACHER, "Teacher A");
        User teacherB = fixtures.createUser(Role.TEACHER, "Teacher B");
        User admin = fixtures.createUser(Role.ADMIN, "Platform Admin");
        User student = fixtures.createUser(Role.STUDENT, "Student");
        Subject subject = fixtures.createSubject(teacherA.getId());
        Exam exam = fixtures.createPublishedExam(
                subject.getId(), teacherA.getId(), new BigDecimal("5.00"), new BigDecimal("3.00"), t0);

        ExamQuestion shortQ = fixtures.createExamQuestion(
                exam,
                teacherA.getId(),
                1,
                new BigDecimal("5.00"),
                new QuestionSnapshot(
                        401L,
                        QuestionType.SHORT_ANSWER,
                        Difficulty.EASY,
                        "Define polymorphism.",
                        null,
                        List.of(),
                        null,
                        null,
                        "Many forms"));
        ExamAttempt attempt = fixtures.createSubmittedAttempt(exam, student.getId(), 1, List.of(shortQ.getId()), t0);
        fixtures.createAnswer(attempt, shortQ.getId(), new AnswerPayload.ShortAnswer("Answer"));
        gradingService.gradeAttempt(attempt);

        String teacherBBearer = tokens.bearerFor(teacherB.getId(), teacherB.getEmail(), Role.TEACHER);
        String studentBearer = tokens.bearerFor(student.getId(), student.getEmail(), Role.STUDENT);
        String adminBearer = tokens.bearerFor(admin.getId(), admin.getEmail(), Role.ADMIN);

        // Unauthenticated -> 401
        mvc.perform(get("/api/v1/exams/{examId}/submissions", exam.getId()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        // Student -> 403
        mvc.perform(get("/api/v1/exams/{examId}/submissions", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // Teacher B (not owner) -> 403 on all 4 endpoints
        mvc.perform(get("/api/v1/exams/{examId}/submissions", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBBearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mvc.perform(get("/api/v1/attempts/{attemptId}/review", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBBearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        String gradeBody = """
                {"grades": [{"examQuestionId": %d, "awardedMarks": 3.00}]}
                """.formatted(shortQ.getId());
        mvc.perform(put("/api/v1/attempts/{attemptId}/manual-grades", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(gradeBody))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mvc.perform(post("/api/v1/attempts/{attemptId}/finalize", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, teacherBBearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // Admin -> 200
        mvc.perform(get("/api/v1/exams/{examId}/submissions", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)));
    }
}
