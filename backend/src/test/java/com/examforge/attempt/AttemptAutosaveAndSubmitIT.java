package com.examforge.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.attempt.dto.AttemptDtos.SaveAnswerItem;
import com.examforge.attempt.dto.AttemptDtos.SaveAnswersRequest;
import com.examforge.attempt.dto.AttemptDtos.SubmissionResponse;
import com.examforge.attempt.service.AttemptAnswerService;
import com.examforge.attempt.service.AttemptDeadlineSweeper;
import com.examforge.attempt.service.AttemptDeadlineSweeper.SweepResult;
import com.examforge.attempt.service.AttemptFinalizer;
import com.examforge.attempt.service.AttemptStartService;
import com.examforge.common.event.AttemptSubmittedEvent;
import com.examforge.common.exception.ConflictException;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.exam.ExamRepository;
import com.examforge.exam.ExamStatus;
import com.examforge.grading.OptionSnapshot;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.Difficulty;
import com.examforge.question.Question;
import com.examforge.question.QuestionRepository;
import com.examforge.question.QuestionType;
import com.examforge.subject.Subject;
import com.examforge.subject.SubjectRepository;
import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@RecordApplicationEvents
class AttemptAutosaveAndSubmitIT extends AbstractIntegrationTest {

    @Autowired
    UserRepository userRepository;

    @Autowired
    SubjectRepository subjectRepository;

    @Autowired
    QuestionRepository questionRepository;

    @Autowired
    ExamRepository examRepository;

    @Autowired
    ExamQuestionRepository examQuestionRepository;

    @Autowired
    ExamAttemptRepository examAttemptRepository;

    @Autowired
    AttemptStartService attemptStartService;

    @Autowired
    AttemptAnswerService attemptAnswerService;

    @Autowired
    AttemptFinalizer attemptFinalizer;

    @Autowired
    AttemptDeadlineSweeper attemptDeadlineSweeper;

    @Autowired
    ApplicationEvents events;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void autosaveValidationClientSeqGuardGraceWindowOwnershipAndIdempotentSubmit() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User teacher = createUser("st-" + suffix + "@examforge.local", Role.TEACHER);
        User studentA = createUser("ssa-" + suffix + "@examforge.local", Role.STUDENT);
        User studentB = createUser("ssb-" + suffix + "@examforge.local", Role.STUDENT);
        Subject subject =
                subjectRepository.save(new Subject("SB" + suffix.toUpperCase(), "Systems", null, teacher.getId()));
        TestExamFixture fx = createPublishedObjectiveExam(subject.getId(), teacher.getId(), "Sub " + suffix);

        // Start attempt at 09:00 -> deadline = 10:00 (grace = 5s -> 10:00:05)
        clock.set(Instant.parse("2026-12-01T09:00:00Z"));
        Long attemptId = attemptStartService
                .startOrResume(fx.exam().getId(), null, studentA.getId(), "127.0.0.1", "test")
                .session()
                .attemptId();

        // ATT-11: Valid autosave batch (MCQ + NUMERIC + bookmark)
        mvc.perform(put("/api/v1/attempts/{id}/answers", attemptId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "answers": [
                                    {"examQuestionId": %d, "answer": {"type": "MCQ", "selectedOptionId": 201}, "bookmarked": true, "clientSeq": 5},
                                    {"examQuestionId": %d, "answer": {"type": "NUMERIC", "value": "42.0"}, "bookmarked": false, "clientSeq": 2}
                                  ]
                                }
                                """.formatted(fx.mcqEqId(), fx.numEqId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted", hasSize(2)))
                .andExpect(jsonPath("$.ignoredStale", hasSize(0)));

        // ATT-12: Stale seq 4 after seq 5 -> ignoredStale, seq 5 answer preserved
        mvc.perform(put("/api/v1/attempts/{id}/answers", attemptId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "answers": [
                                    {"examQuestionId": %d, "answer": {"type": "MCQ", "selectedOptionId": 202}, "bookmarked": false, "clientSeq": 4}
                                  ]
                                }
                                """.formatted(fx.mcqEqId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted", hasSize(0)))
                .andExpect(jsonPath("$.ignoredStale[0].clientSeq").value(4));

        // ATT-30: GET /attempts/{id} restores seq 5 answer & bookmark
        mvc.perform(get("/api/v1/attempts/{id}", attemptId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentA.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answers[0].answer.selectedOptionId").value(201))
                .andExpect(jsonPath("$.answers[0].bookmarked").value(true))
                .andExpect(jsonPath("$.answers[0].clientSeq").value(5));

        // ATT-15: Answer type mismatch -> 400 ANSWER_TYPE_MISMATCH
        mvc.perform(put("/api/v1/attempts/{id}/answers", attemptId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "answers": [
                                    {"examQuestionId": %d, "answer": {"type": "NUMERIC", "value": "1"}, "bookmarked": false, "clientSeq": 6}
                                  ]
                                }
                                """.formatted(fx.mcqEqId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ANSWER_TYPE_MISMATCH"));

        // ATT-16: Option ID not belonging to question -> 400
        mvc.perform(put("/api/v1/attempts/{id}/answers", attemptId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "answers": [
                                    {"examQuestionId": %d, "answer": {"type": "MCQ", "selectedOptionId": 99999}, "bookmarked": false, "clientSeq": 6}
                                  ]
                                }
                                """.formatted(fx.mcqEqId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        // ATT-17: Invalid numeric value "abc" -> 400 INVALID_NUMERIC_ANSWER
        mvc.perform(put("/api/v1/attempts/{id}/answers", attemptId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "answers": [
                                    {"examQuestionId": %d, "answer": {"type": "NUMERIC", "value": "abc"}, "bookmarked": false, "clientSeq": 6}
                                  ]
                                }
                                """.formatted(fx.numEqId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_NUMERIC_ANSWER"));

        // SEC-10: Student B cannot autosave or submit Student A's attempt -> 404
        mvc.perform(put("/api/v1/attempts/{id}/answers", attemptId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentB.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "answers": [
                                    {"examQuestionId": %d, "answer": {"type": "MCQ", "selectedOptionId": 202}, "bookmarked": false, "clientSeq": 99}
                                  ]
                                }
                                """.formatted(fx.mcqEqId())))
                .andExpect(status().isNotFound());

        mvc.perform(post("/api/v1/attempts/{id}/submit", attemptId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentB.getId())))
                .andExpect(status().isNotFound());

        // ATT-14: Save within grace (deadline + 3s = 10:00:03) -> 200 OK
        clock.set(Instant.parse("2026-12-01T10:00:03Z"));
        mvc.perform(put("/api/v1/attempts/{id}/answers", attemptId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "answers": [
                                    {"examQuestionId": %d, "answer": {"type": "NUMERIC", "value": "42"}, "bookmarked": false, "clientSeq": 3}
                                  ]
                                }
                                """.formatted(fx.numEqId())))
                .andExpect(status().isOk());

        // ATT-19 & ATT-25: Manual submit with final flush -> SUBMITTED, graded in-tx, event fired once
        MvcResult firstSubmit = mvc.perform(post("/api/v1/attempts/{id}/submit", attemptId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answers\":[]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.submissionType").value("MANUAL"))
                .andExpect(jsonPath("$.gradingStatus").value("FINALIZED"))
                .andExpect(jsonPath("$.answeredCount").value(2))
                .andExpect(jsonPath("$.lateAnswersIgnored").value(false))
                .andReturn();

        // ATT-20: Second submit is idempotent (identical submittedAt, single AttemptSubmittedEvent)
        MvcResult secondSubmit = mvc.perform(post("/api/v1/attempts/{id}/submit", attemptId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentA.getId())))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode s1 = jsonMapper.readTree(firstSubmit.getResponse().getContentAsString());
        JsonNode s2 = jsonMapper.readTree(secondSubmit.getResponse().getContentAsString());
        assertThat(s2.get("submittedAt")).isEqualTo(s1.get("submittedAt"));
        assertThat(events.stream(AttemptSubmittedEvent.class)
                        .filter(e -> e.attemptId().equals(attemptId))
                        .count())
                .isEqualTo(1);
        ExamAttempt graded = examAttemptRepository.findById(attemptId).orElseThrow();
        assertThat(graded.getScore()).isEqualByComparingTo("5.00");

        // ATT-13 & ATT-24: Late save past grace -> 409 ATTEMPT_CLOSED + lazy auto-submit
        clock.set(Instant.parse("2026-12-01T09:00:00Z"));
        Long lateAttemptId = attemptStartService
                .startOrResume(fx.exam().getId(), null, studentB.getId(), "127.0.0.1", "test")
                .session()
                .attemptId();
        clock.set(Instant.parse("2026-12-01T10:00:10Z")); // deadline + 10s > 5s grace
        mvc.perform(put("/api/v1/attempts/{id}/answers", lateAttemptId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentB.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "answers": [
                                    {"examQuestionId": %d, "answer": {"type": "MCQ", "selectedOptionId": 201}, "bookmarked": false, "clientSeq": 1}
                                  ]
                                }
                                """.formatted(fx.mcqEqId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ATTEMPT_CLOSED"));
        assertThat(examAttemptRepository.findById(lateAttemptId).orElseThrow().getStatus())
                .isEqualTo(AttemptStatus.AUTO_SUBMITTED);
    }

    @Test
    void eightConcurrentThreadsSubmittingAndAutosavingFinalizeExactlyOnce() throws Exception {
        // ATT-21: 8-thread concurrency test (concurrent submits + autosaves on the same attempt)
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User teacher = createUser("ct8-" + suffix + "@examforge.local", Role.TEACHER);
        User student = createUser("cs8-" + suffix + "@examforge.local", Role.STUDENT);
        Subject subject =
                subjectRepository.save(new Subject("C8" + suffix.toUpperCase(), "Conc8", null, teacher.getId()));
        TestExamFixture fx = createPublishedObjectiveExam(subject.getId(), teacher.getId(), "Conc8 " + suffix);

        clock.set(Instant.parse("2026-12-01T09:00:00Z"));
        Long attemptId = attemptStartService
                .startOrResume(fx.exam().getId(), null, student.getId(), "127.0.0.1", "att21")
                .session()
                .attemptId();

        // Pre-save MCQ answer so final score is deterministic
        attemptAnswerService.saveAnswers(
                attemptId,
                new SaveAnswersRequest(
                        List.of(new SaveAnswerItem(fx.mcqEqId(), new AnswerPayload.McqAnswer(201L), false, 1))),
                student.getId());

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch gate = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < threads; i++) {
                final int idx = i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    gate.await();
                    if (idx < 6) {
                        SubmissionResponse res =
                                attemptFinalizer.submitByStudent(attemptId, List.of(), student.getId());
                        assertThat(res.status()).isEqualTo(AttemptStatus.SUBMITTED);
                    } else {
                        try {
                            attemptAnswerService.saveAnswers(
                                    attemptId,
                                    new SaveAnswersRequest(List.of(new SaveAnswerItem(
                                            fx.numEqId(), new AnswerPayload.NumericAnswer("42"), false, idx + 2))),
                                    student.getId());
                        } catch (ConflictException expectedWhenAlreadyClosed) {
                            assertThat(expectedWhenAlreadyClosed.getCode()).isEqualTo(AttemptErrorCodes.ATTEMPT_CLOSED);
                        }
                    }
                    return null;
                }));
            }
            ready.await();
            gate.countDown();
            for (Future<?> f : futures) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }

        ExamAttempt finished = examAttemptRepository.findById(attemptId).orElseThrow();
        assertThat(finished.getStatus()).isEqualTo(AttemptStatus.SUBMITTED);
        assertThat(finished.getGradingStatus()).isEqualTo(GradingStatus.FINALIZED);
        assertThat(finished.getScore()).isNotNull();
        assertThat(events.stream(AttemptSubmittedEvent.class)
                        .filter(e -> e.attemptId().equals(attemptId))
                        .count())
                .isEqualTo(1);
    }

    @Test
    void sweeperFinalizesOnlyExpiredAttemptsPastGraceWindow() {
        // ATT-26: 3 attempts (expired, within grace, active) -> only expired one finalized
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User teacher = createUser("swt-" + suffix + "@examforge.local", Role.TEACHER);
        User sExpired = createUser("swe1-" + suffix + "@examforge.local", Role.STUDENT);
        User sGrace = createUser("swe2-" + suffix + "@examforge.local", Role.STUDENT);
        User sActive = createUser("swe3-" + suffix + "@examforge.local", Role.STUDENT);
        Subject subject =
                subjectRepository.save(new Subject("SW" + suffix.toUpperCase(), "Sweep", null, teacher.getId()));
        TestExamFixture fx = createPublishedObjectiveExam(subject.getId(), teacher.getId(), "Sweep " + suffix);

        clock.set(Instant.parse("2026-12-01T09:00:00Z"));
        Long expiredId = attemptStartService
                .startOrResume(fx.exam().getId(), null, sExpired.getId(), "127.0.0.1", "sw")
                .session()
                .attemptId();

        clock.set(Instant.parse("2026-12-01T09:01:00Z")); // deadline 10:01:00
        Long graceId = attemptStartService
                .startOrResume(fx.exam().getId(), null, sGrace.getId(), "127.0.0.1", "sw")
                .session()
                .attemptId();

        clock.set(Instant.parse("2026-12-01T09:10:00Z")); // deadline 10:10:00
        Long activeId = attemptStartService
                .startOrResume(fx.exam().getId(), null, sActive.getId(), "127.0.0.1", "sw")
                .session()
                .attemptId();

        // Now = 10:01:03 -> expiredId (10:00:00) is past 5s grace; graceId (10:01:00) is within grace; activeId active
        clock.set(Instant.parse("2026-12-01T10:01:03Z"));
        SweepResult sweep = attemptDeadlineSweeper.sweepExpiredAttempts();

        assertThat(sweep.swept()).isGreaterThanOrEqualTo(1);
        assertThat(sweep.errors()).isZero();
        assertThat(examAttemptRepository.findById(expiredId).orElseThrow().getStatus())
                .isEqualTo(AttemptStatus.AUTO_SUBMITTED);
        assertThat(examAttemptRepository.findById(graceId).orElseThrow().getStatus())
                .isEqualTo(AttemptStatus.IN_PROGRESS);
        assertThat(examAttemptRepository.findById(activeId).orElseThrow().getStatus())
                .isEqualTo(AttemptStatus.IN_PROGRESS);
    }

    private User createUser(String email, Role role) {
        return userRepository.save(new User(email, "$2a$10$hash", role.name(), role, UserStatus.ACTIVE, null, null));
    }

    private TestExamFixture createPublishedObjectiveExam(Long subjectId, Long teacherId, String title) {
        Exam exam = new Exam(title, "Desc", "Instr", subjectId, teacherId);
        exam.setStatus(ExamStatus.PUBLISHED);
        exam.setWindowStart(Instant.parse("2026-12-01T09:00:00Z"));
        exam.setWindowEnd(Instant.parse("2026-12-01T12:00:00Z"));
        exam.setDurationMinutes(60);
        exam.setTotalMarks(new BigDecimal("5.00"));
        exam.setPassingMarks(new BigDecimal("2.00"));
        exam.setMaxAttempts(2);
        exam.setPublishedAt(Instant.parse("2026-12-01T08:00:00Z"));
        exam = examRepository.saveAndFlush(exam);

        Question q1 = questionRepository.saveAndFlush(new Question(
                subjectId,
                null,
                QuestionType.MCQ,
                Difficulty.EASY,
                "MCQ?",
                null,
                new BigDecimal("2.00"),
                null,
                null,
                null,
                teacherId));
        Question q2 = questionRepository.saveAndFlush(new Question(
                subjectId,
                null,
                QuestionType.NUMERIC,
                Difficulty.MEDIUM,
                "Answer 42?",
                null,
                new BigDecimal("3.00"),
                new BigDecimal("42.000000"),
                new BigDecimal("0.010000"),
                null,
                teacherId));

        List<ExamQuestion> savedEqs = examQuestionRepository.saveAllAndFlush(List.of(
                new ExamQuestion(
                        exam,
                        q1.getId(),
                        1,
                        new BigDecimal("2.00"),
                        new QuestionSnapshot(
                                q1.getId(),
                                QuestionType.MCQ,
                                Difficulty.EASY,
                                "MCQ?",
                                null,
                                List.of(
                                        new OptionSnapshot(201L, "Right", true),
                                        new OptionSnapshot(202L, "Wrong", false)),
                                null,
                                null,
                                null)),
                new ExamQuestion(
                        exam,
                        q2.getId(),
                        2,
                        new BigDecimal("3.00"),
                        new QuestionSnapshot(
                                q2.getId(),
                                QuestionType.NUMERIC,
                                Difficulty.MEDIUM,
                                "Answer 42?",
                                null,
                                List.of(),
                                new BigDecimal("42.000000"),
                                new BigDecimal("0.010000"),
                                null))));
        return new TestExamFixture(
                exam, savedEqs.get(0).getId(), savedEqs.get(1).getId());
    }

    private record TestExamFixture(Exam exam, Long mcqEqId, Long numEqId) {}
}
