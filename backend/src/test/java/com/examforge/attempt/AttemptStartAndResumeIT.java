package com.examforge.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.attempt.dto.AttemptDtos.StartAttemptResult;
import com.examforge.attempt.service.AttemptStartService;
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
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class AttemptStartAndResumeIT extends AbstractIntegrationTest {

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

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void studentCatalogStartResumeKeySafetyOwnershipAndMaxAttempts() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User teacher = createUser("at-" + suffix + "@examforge.local", Role.TEACHER);
        User studentA = createUser("sa-" + suffix + "@examforge.local", Role.STUDENT);
        User studentB = createUser("sb-" + suffix + "@examforge.local", Role.STUDENT);

        Subject subject =
                subjectRepository.save(new Subject("AT" + suffix.toUpperCase(), "Algorithms", null, teacher.getId()));
        Exam exam = createPublishedExam(subject.getId(), teacher.getId(), "Midterm " + suffix, "SECRET-99", 1, true);

        // ATT-03: Before windowStart -> 409 EXAM_NOT_LIVE + UPCOMING bucket
        clock.set(Instant.parse("2026-12-01T08:30:00Z"));
        MvcResult upcomingRes = mvc.perform(get("/api/v1/student/exams")
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentA.getId()))
                        .param("bucket", "UPCOMING"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(upcomingRes.getResponse().getContentAsString()).doesNotContain("SECRET-99");

        mvc.perform(post("/api/v1/student/exams/{examId}/attempts", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accessCode\":\"SECRET-99\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EXAM_NOT_LIVE"));

        // Move clock inside LIVE window (window 09:00..11:00, duration 60)
        clock.set(Instant.parse("2026-12-01T09:10:00Z"));

        // Instructions endpoint: no questions, effectiveDurationMinutes = 60, requiresAccessCode = true, no raw code
        MvcResult instrRes = mvc.perform(get("/api/v1/student/exams/{examId}", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentA.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.effectiveDurationMinutes").value(60))
                .andExpect(jsonPath("$.requiresAccessCode").value(true))
                .andReturn();
        assertThat(instrRes.getResponse().getContentAsString()).doesNotContain("SECRET-99");

        // ATT-05: Wrong access code -> 403 INVALID_ACCESS_CODE
        mvc.perform(post("/api/v1/student/exams/{examId}/attempts", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accessCode\":\"WRONG\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVALID_ACCESS_CODE"));

        // ATT-01 & ATT-05: Correct access code -> 201 Created, deadlineAt = startedAt + 60m = 10:10:00Z
        MvcResult startRes = mvc.perform(post("/api/v1/student/exams/{examId}/attempts", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accessCode\":\"SECRET-99\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.deadlineAt").value("2026-12-01T10:10:00Z"))
                .andExpect(jsonPath("$.questions", hasSize(3)))
                .andExpect(jsonPath("$.answers", hasSize(3)))
                .andReturn();

        // SEC-12: Raw JSON MUST NOT contain any answer-key fields
        String rawStartJson = startRes.getResponse().getContentAsString();
        assertThat(rawStartJson)
                .doesNotContain("\"correct\"")
                .doesNotContain("\"numericAnswer\"")
                .doesNotContain("\"numericTolerance\"")
                .doesNotContain("\"referenceAnswer\"")
                .doesNotContain("\"explanation\"");

        JsonNode startNode = jsonMapper.readTree(rawStartJson);
        long attemptId = startNode.get("attemptId").asLong();

        // ATT-07 & ATT-09: Resume while IN_PROGRESS -> 200 OK, exact same attemptId & question/option order
        MvcResult resumeRes = mvc.perform(post("/api/v1/student/exams/{examId}/attempts", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentA.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attemptId").value(attemptId))
                .andReturn();
        JsonNode resumeNode = jsonMapper.readTree(resumeRes.getResponse().getContentAsString());
        assertThat(resumeNode.get("questions")).isEqualTo(startNode.get("questions"));

        // GET /api/v1/attempts/{id} works for owner and returns 404 (SEC-08) for other student
        mvc.perform(get("/api/v1/attempts/{id}", attemptId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentA.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attemptId").value(attemptId));

        mvc.perform(get("/api/v1/attempts/{id}", attemptId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentB.getId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        // ATT-06: Mark attempt submitted, then starting again exceeds maxAttempts=1 -> 409 MAX_ATTEMPTS_REACHED
        ExamAttempt stored = examAttemptRepository.findById(attemptId).orElseThrow();
        stored.setStatus(AttemptStatus.SUBMITTED);
        examAttemptRepository.saveAndFlush(stored);

        mvc.perform(post("/api/v1/student/exams/{examId}/attempts", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accessCode\":\"SECRET-99\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MAX_ATTEMPTS_REACHED"));

        // ATT-04: After windowEnd -> 409 EXAM_NOT_LIVE
        clock.advance(Duration.ofHours(3));
        mvc.perform(post("/api/v1/student/exams/{examId}/attempts", exam.getId())
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(studentB.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accessCode\":\"SECRET-99\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EXAM_NOT_LIVE"));
    }

    @Test
    void fiveSimultaneousStartRequestsCreateExactlyOneAttemptRow() throws Exception {
        // ATT-08: 5 concurrent starts -> exactly 1 DB row, all 5 return the same attemptId
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User teacher = createUser("ct-" + suffix + "@examforge.local", Role.TEACHER);
        User student = createUser("cs-" + suffix + "@examforge.local", Role.STUDENT);
        Subject subject =
                subjectRepository.save(new Subject("CC" + suffix.toUpperCase(), "Concurrency", null, teacher.getId()));
        Exam exam = createPublishedExam(subject.getId(), teacher.getId(), "Concurrent " + suffix, null, 2, false);

        clock.set(Instant.parse("2026-12-01T09:15:00Z"));

        int threads = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<StartAttemptResult>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    startGate.await();
                    return attemptStartService.startOrResume(exam.getId(), null, student.getId(), "127.0.0.1", "att08");
                }));
            }
            ready.await();
            startGate.countDown();

            Set<Long> returnedIds = new HashSet<>();
            for (Future<StartAttemptResult> f : futures) {
                StartAttemptResult res = f.get();
                assertThat(res).isNotNull();
                returnedIds.add(res.session().attemptId());
            }

            assertThat(returnedIds).hasSize(1);
            assertThat(examAttemptRepository.countByExamIdAndStudentId(exam.getId(), student.getId()))
                    .isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    private User createUser(String email, Role role) {
        return userRepository.save(new User(email, "$2a$10$hash", role.name(), role, UserStatus.ACTIVE, null, null));
    }

    private Exam createPublishedExam(
            Long subjectId, Long teacherId, String title, String accessCode, int maxAttempts, boolean shuffle) {
        Exam exam = new Exam(title, "Desc", "Read carefully", subjectId, teacherId);
        exam.setStatus(ExamStatus.PUBLISHED);
        exam.setWindowStart(Instant.parse("2026-12-01T09:00:00Z"));
        exam.setWindowEnd(Instant.parse("2026-12-01T11:00:00Z"));
        exam.setDurationMinutes(60);
        exam.setTotalMarks(new BigDecimal("6.00"));
        exam.setPassingMarks(new BigDecimal("3.00"));
        exam.setAccessCode(accessCode);
        exam.setMaxAttempts(maxAttempts);
        exam.setShuffleQuestions(shuffle);
        exam.setShuffleOptions(shuffle);
        exam.setPublishedAt(Instant.parse("2026-12-01T08:00:00Z"));
        exam = examRepository.saveAndFlush(exam);

        Question q1 = questionRepository.saveAndFlush(new Question(
                subjectId,
                null,
                QuestionType.MCQ,
                Difficulty.MEDIUM,
                "MCQ stem?",
                "Secret explanation",
                new BigDecimal("2.00"),
                null,
                null,
                null,
                teacherId));
        Question q2 = questionRepository.saveAndFlush(new Question(
                subjectId,
                null,
                QuestionType.NUMERIC,
                Difficulty.EASY,
                "Numeric stem?",
                "Secret explanation 2",
                new BigDecimal("2.00"),
                new BigDecimal("42.000000"),
                new BigDecimal("0.010000"),
                null,
                teacherId));
        Question q3 = questionRepository.saveAndFlush(new Question(
                subjectId,
                null,
                QuestionType.SHORT_ANSWER,
                Difficulty.HARD,
                "Short stem?",
                "Secret explanation 3",
                new BigDecimal("2.00"),
                null,
                null,
                "Secret reference answer",
                teacherId));

        examQuestionRepository.saveAllAndFlush(List.of(
                new ExamQuestion(
                        exam,
                        q1.getId(),
                        1,
                        new BigDecimal("2.00"),
                        new QuestionSnapshot(
                                q1.getId(),
                                QuestionType.MCQ,
                                Difficulty.MEDIUM,
                                "MCQ stem?",
                                "Secret explanation",
                                List.of(
                                        new OptionSnapshot(101L, "Option A", true),
                                        new OptionSnapshot(102L, "Option B", false),
                                        new OptionSnapshot(103L, "Option C", false)),
                                null,
                                null,
                                null)),
                new ExamQuestion(
                        exam,
                        q2.getId(),
                        2,
                        new BigDecimal("2.00"),
                        new QuestionSnapshot(
                                q2.getId(),
                                QuestionType.NUMERIC,
                                Difficulty.EASY,
                                "Numeric stem?",
                                "Secret explanation 2",
                                List.of(),
                                new BigDecimal("42.000000"),
                                new BigDecimal("0.010000"),
                                null)),
                new ExamQuestion(
                        exam,
                        q3.getId(),
                        3,
                        new BigDecimal("2.00"),
                        new QuestionSnapshot(
                                q3.getId(),
                                QuestionType.SHORT_ANSWER,
                                Difficulty.HARD,
                                "Short stem?",
                                "Secret explanation 3",
                                List.of(),
                                null,
                                null,
                                "Secret reference answer"))));
        return exam;
    }
}
