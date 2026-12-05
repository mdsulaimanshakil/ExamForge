package com.examforge.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptAnswerRepository;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.service.AttemptStartService;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.exam.ExamRepository;
import com.examforge.exam.ExamStatus;
import com.examforge.exam.MultiSelectScoring;
import com.examforge.exam.ResultVisibility;
import com.examforge.grading.GradingService;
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
import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class AccessControlMatrixIT extends AbstractIntegrationTest {

    enum Persona {
        ANON_API,
        ANON_HTML,
        ADMIN,
        TEACHER_A,
        TEACHER_B,
        STUDENT_A,
        STUDENT_B
    }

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
    AttemptAnswerRepository attemptAnswerRepository;

    @Autowired
    AttemptStartService attemptStartService;

    @Autowired
    GradingService gradingService;

    private User admin;
    private User teacherA;
    private User teacherB;
    private User studentA;
    private User studentB;
    private Subject subject;
    private Exam draftExam;
    private Exam endedPublishedExam;
    private Exam liveExam;
    private Exam scoreOnlyPublishedExam;
    private Long activeAttemptAId;
    private Long publishedFullAttemptAId;
    private Long publishedScoreOnlyAttemptAId;
    private Long endedMcqEqId;
    private Long liveMcqEqId;

    @BeforeEach
    void initFixtures() {
        Instant t0 = clock.instant();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        admin = saveUser("acm-adm-" + suffix + "@examforge.local", Role.ADMIN, null);
        teacherA = saveUser("acm-ta-" + suffix + "@examforge.local", Role.TEACHER, null);
        teacherB = saveUser("acm-tb-" + suffix + "@examforge.local", Role.TEACHER, null);
        studentA = saveUser("acm-sa-" + suffix + "@examforge.local", Role.STUDENT, "ACM-A");
        studentB = saveUser("acm-sb-" + suffix + "@examforge.local", Role.STUDENT, "ACM-B");

        subject = subjectRepository.saveAndFlush(
                new Subject("ACM" + suffix.toUpperCase(), "Security Matrix", null, teacherA.getId()));

        draftExam = createExam(
                "Draft Exam " + suffix,
                ExamStatus.DRAFT,
                t0.plus(Duration.ofHours(1)),
                t0.plus(Duration.ofHours(2)),
                null,
                ResultVisibility.FULL_BREAKDOWN);

        endedPublishedExam = createExam(
                "Ended Published " + suffix,
                ExamStatus.PUBLISHED,
                t0.minus(Duration.ofHours(3)),
                t0.minus(Duration.ofHours(1)),
                t0.minus(Duration.ofMinutes(15)),
                ResultVisibility.FULL_BREAKDOWN);

        ExamQuestion endedMcq = addQuestion(
                endedPublishedExam,
                1,
                new QuestionSnapshot(
                        6001L,
                        QuestionType.MCQ,
                        Difficulty.EASY,
                        "2 + 2?",
                        "Simple arithmetic",
                        List.of(new OptionSnapshot(1L, "4", true), new OptionSnapshot(2L, "5", false)),
                        null,
                        null,
                        null));
        endedMcqEqId = endedMcq.getId();

        ExamAttempt fullAttempt = saveSubmittedAttempt(endedPublishedExam, studentA.getId(), List.of(endedMcqEqId), t0);
        saveAnswer(fullAttempt, endedMcqEqId, new AnswerPayload.McqAnswer(1L));
        gradingService.gradeAttempt(fullAttempt);
        publishedFullAttemptAId = fullAttempt.getId();

        liveExam = createExam(
                "Live Security Exam " + suffix,
                ExamStatus.PUBLISHED,
                t0.minus(Duration.ofMinutes(30)),
                t0.plus(Duration.ofHours(2)),
                null,
                ResultVisibility.FULL_BREAKDOWN);

        ExamQuestion liveMcq = addQuestion(
                liveExam,
                1,
                new QuestionSnapshot(
                        6002L,
                        QuestionType.MCQ,
                        Difficulty.MEDIUM,
                        "Select SENTINEL_PROMPT_VISIBLE",
                        "SENTINEL_EXPLANATION",
                        List.of(
                                new OptionSnapshot(11L, "SENTINEL_CORRECT_OPTION", true),
                                new OptionSnapshot(12L, "Distractor Option", false)),
                        null,
                        null,
                        "SENTINEL_REF_ANSWER"));
        liveMcqEqId = liveMcq.getId();

        activeAttemptAId = attemptStartService
                .startOrResume(liveExam.getId(), null, studentA.getId(), "127.0.0.1", "sec14")
                .session()
                .attemptId();

        scoreOnlyPublishedExam = createExam(
                "ScoreOnly Exam " + suffix,
                ExamStatus.PUBLISHED,
                t0.minus(Duration.ofHours(4)),
                t0.minus(Duration.ofHours(2)),
                t0.minus(Duration.ofMinutes(20)),
                ResultVisibility.SCORE_ONLY);
        ExamQuestion secretMcq = addQuestion(
                scoreOnlyPublishedExam,
                1,
                new QuestionSnapshot(
                        6003L,
                        QuestionType.MCQ,
                        Difficulty.HARD,
                        "Secret Question?",
                        "SENTINEL_EXPLANATION",
                        List.of(
                                new OptionSnapshot(21L, "SENTINEL_CORRECT_OPTION", true),
                                new OptionSnapshot(22L, "Other Option", false)),
                        null,
                        null,
                        null));
        ExamAttempt scoreOnlyAttempt =
                saveSubmittedAttempt(scoreOnlyPublishedExam, studentA.getId(), List.of(secretMcq.getId()), t0);
        saveAnswer(scoreOnlyAttempt, secretMcq.getId(), new AnswerPayload.McqAnswer(21L));
        gradingService.gradeAttempt(scoreOnlyAttempt);
        publishedScoreOnlyAttemptAId = scoreOnlyAttempt.getId();
    }

    @AfterEach
    void cleanupInProgressAttempts() {
        if (liveExam == null) {
            return;
        }
        // Close IN_PROGRESS fixture attempts after each test so the shared DB never exceeds the sweeper's batch size.
        List<ExamAttempt> remaining = examAttemptRepository.findAll((root, query, cb) -> cb.and(
                cb.equal(root.get("examId"), liveExam.getId()),
                cb.equal(root.get("status"), AttemptStatus.IN_PROGRESS)));
        if (!remaining.isEmpty()) {
            remaining.forEach(attempt -> attempt.setStatus(AttemptStatus.VOIDED));
            examAttemptRepository.saveAllAndFlush(remaining);
        }
    }

    @ParameterizedTest(name = "{0} {1} as {2} -> {3}")
    @MethodSource("sec14MatrixCases")
    void sec14_enforcesRoleAndResourceOwnershipMatrix(
            HttpMethod method, String pathTemplate, Persona persona, int expectedStatus, String bodyJson)
            throws Exception {
        String path = resolvePath(pathTemplate);
        MockHttpServletRequestBuilder req = MockMvcRequestBuilders.request(method, path);

        if (method != HttpMethod.GET && !path.startsWith("/api/")) {
            req.with(csrf());
        }
        if (bodyJson != null) {
            String resolvedBody = bodyJson.replace("{endedMcqEqId}", String.valueOf(endedMcqEqId))
                    .replace("{liveMcqEqId}", String.valueOf(liveMcqEqId))
                    .replace("{subjectId}", String.valueOf(subject.getId()));
            req.contentType(MediaType.APPLICATION_JSON).content(resolvedBody);
        }

        if (persona == Persona.ANON_HTML) {
            req.header(HttpHeaders.ACCEPT, MediaType.TEXT_HTML_VALUE);
        } else if (persona != Persona.ANON_API) {
            User actor = actorFor(persona);
            if (path.startsWith("/api/")) {
                req.header(
                        HttpHeaders.AUTHORIZATION, tokens.bearerFor(actor.getId(), actor.getEmail(), actor.getRole()));
            } else {
                req.cookie(accessCookie(actor));
            }
        }

        var result = mvc.perform(req).andExpect(status().is(expectedStatus));
        if (persona == Persona.ANON_HTML && expectedStatus == 302) {
            result.andExpect(header().string(HttpHeaders.LOCATION, containsString("/login")));
        }
    }

    static Stream<Arguments> sec14MatrixCases() {
        String validAnswers =
                "{\"answers\":[{\"examQuestionId\":{liveMcqEqId},\"answer\":{\"type\":\"MCQ\",\"selectedOptionId\":11},\"bookmarked\":false,\"clientSeq\":1}]}";
        String validGrades = "{\"grades\":[]}";
        String validExamUpdate = "{\"title\":\"Hijack\",\"subjectId\":{subjectId},\"version\":0}";

        return Stream.of(
                // Anonymous API -> 401; Anonymous HTML web -> 302 /login
                Arguments.of(HttpMethod.GET, "/api/v1/admin/users", Persona.ANON_API, 401, null),
                Arguments.of(HttpMethod.GET, "/api/v1/exams/{endedExamId}", Persona.ANON_API, 401, null),
                Arguments.of(HttpMethod.GET, "/api/v1/student/exams", Persona.ANON_API, 401, null),
                Arguments.of(HttpMethod.GET, "/admin/users", Persona.ANON_HTML, 302, null),
                Arguments.of(HttpMethod.GET, "/teacher/exams/{endedExamId}/results", Persona.ANON_HTML, 302, null),
                Arguments.of(HttpMethod.GET, "/student/results", Persona.ANON_HTML, 302, null),

                // Admin privileges
                Arguments.of(HttpMethod.GET, "/api/v1/admin/users", Persona.ADMIN, 200, null),
                Arguments.of(HttpMethod.GET, "/admin/users", Persona.ADMIN, 200, null),
                Arguments.of(HttpMethod.GET, "/admin/analytics", Persona.ADMIN, 200, null),
                Arguments.of(HttpMethod.GET, "/admin/exams", Persona.ADMIN, 200, null),
                Arguments.of(
                        HttpMethod.GET,
                        "/api/v1/exams/{endedExamId}/results/export?format=csv",
                        Persona.ADMIN,
                        200,
                        null),

                // Teacher A (Resource owner) allowed routes + blocked admin/student routes
                Arguments.of(HttpMethod.GET, "/api/v1/admin/users", Persona.TEACHER_A, 403, null),
                Arguments.of(HttpMethod.GET, "/admin/users", Persona.TEACHER_A, 403, null),
                Arguments.of(HttpMethod.GET, "/admin/analytics", Persona.TEACHER_A, 403, null),
                Arguments.of(HttpMethod.GET, "/student/exams", Persona.TEACHER_A, 403, null),
                Arguments.of(HttpMethod.GET, "/api/v1/exams/{endedExamId}/submissions", Persona.TEACHER_A, 200, null),
                Arguments.of(HttpMethod.GET, "/api/v1/attempts/{fullAttemptId}/review", Persona.TEACHER_A, 200, null),
                Arguments.of(
                        HttpMethod.GET, "/api/v1/exams/{endedExamId}/results/summary", Persona.TEACHER_A, 200, null),
                Arguments.of(
                        HttpMethod.POST, "/api/v1/exams/{endedExamId}/results/publish", Persona.TEACHER_A, 200, null),
                Arguments.of(HttpMethod.POST, "/api/v1/exams/{endedExamId}/regrade", Persona.TEACHER_A, 200, null),
                Arguments.of(
                        HttpMethod.GET, "/api/v1/analytics/exams/{endedExamId}/summary", Persona.TEACHER_A, 200, null),
                Arguments.of(
                        HttpMethod.GET,
                        "/api/v1/exams/{endedExamId}/results/export?format=csv",
                        Persona.TEACHER_A,
                        200,
                        null),
                Arguments.of(
                        HttpMethod.GET,
                        "/api/v1/exams/{endedExamId}/results/export?format=pdf",
                        Persona.TEACHER_A,
                        200,
                        null),
                Arguments.of(HttpMethod.GET, "/teacher/exams/{endedExamId}", Persona.TEACHER_A, 200, null),
                Arguments.of(HttpMethod.GET, "/teacher/exams/{endedExamId}/results", Persona.TEACHER_A, 200, null),
                Arguments.of(HttpMethod.GET, "/teacher/exams/{endedExamId}/analytics", Persona.TEACHER_A, 200, null),

                // Teacher B (Non-owner teacher) MUST receive 403 on ALL Teacher A exams, submissions, grading,
                // publish, regrade, analytics, and CSV/PDF export!
                Arguments.of(HttpMethod.GET, "/api/v1/exams/{draftExamId}", Persona.TEACHER_B, 403, null),
                Arguments.of(HttpMethod.PUT, "/api/v1/exams/{draftExamId}", Persona.TEACHER_B, 403, validExamUpdate),
                Arguments.of(HttpMethod.POST, "/api/v1/exams/{draftExamId}/publish", Persona.TEACHER_B, 403, null),
                Arguments.of(HttpMethod.GET, "/api/v1/exams/{endedExamId}/submissions", Persona.TEACHER_B, 403, null),
                Arguments.of(HttpMethod.GET, "/api/v1/attempts/{fullAttemptId}/review", Persona.TEACHER_B, 403, null),
                Arguments.of(
                        HttpMethod.PUT,
                        "/api/v1/attempts/{fullAttemptId}/manual-grades",
                        Persona.TEACHER_B,
                        403,
                        validGrades),
                Arguments.of(
                        HttpMethod.POST, "/api/v1/exams/{endedExamId}/results/publish", Persona.TEACHER_B, 403, null),
                Arguments.of(HttpMethod.POST, "/api/v1/exams/{endedExamId}/regrade", Persona.TEACHER_B, 403, null),
                Arguments.of(
                        HttpMethod.GET, "/api/v1/analytics/exams/{endedExamId}/summary", Persona.TEACHER_B, 403, null),
                Arguments.of(
                        HttpMethod.GET,
                        "/api/v1/exams/{endedExamId}/results/export?format=csv",
                        Persona.TEACHER_B,
                        403,
                        null),
                Arguments.of(
                        HttpMethod.GET,
                        "/api/v1/exams/{endedExamId}/results/export?format=pdf",
                        Persona.TEACHER_B,
                        403,
                        null),
                Arguments.of(HttpMethod.GET, "/teacher/exams/{endedExamId}/results", Persona.TEACHER_B, 403, null),
                Arguments.of(HttpMethod.GET, "/teacher/exams/{endedExamId}/analytics", Persona.TEACHER_B, 403, null),
                Arguments.of(HttpMethod.GET, "/teacher/attempts/{fullAttemptId}/grade", Persona.TEACHER_B, 403, null),

                // Student A (Attempt owner) allowed vs admin/teacher denial
                Arguments.of(HttpMethod.GET, "/api/v1/student/exams", Persona.STUDENT_A, 200, null),
                Arguments.of(HttpMethod.GET, "/api/v1/attempts/{activeAttemptId}", Persona.STUDENT_A, 200, null),
                Arguments.of(HttpMethod.GET, "/student/attempts/{activeAttemptId}/take", Persona.STUDENT_A, 200, null),
                Arguments.of(HttpMethod.GET, "/api/v1/student/results/{fullAttemptId}", Persona.STUDENT_A, 200, null),
                Arguments.of(HttpMethod.GET, "/student/results/{fullAttemptId}", Persona.STUDENT_A, 200, null),
                Arguments.of(HttpMethod.GET, "/student/analytics", Persona.STUDENT_A, 200, null),
                Arguments.of(HttpMethod.GET, "/api/v1/admin/users", Persona.STUDENT_A, 403, null),
                Arguments.of(
                        HttpMethod.GET,
                        "/api/v1/exams/{endedExamId}/results/export?format=csv",
                        Persona.STUDENT_A,
                        403,
                        null),
                Arguments.of(HttpMethod.GET, "/teacher/exams/{endedExamId}/results", Persona.STUDENT_A, 403, null),
                Arguments.of(HttpMethod.GET, "/admin/users", Persona.STUDENT_A, 403, null),
                Arguments.of(HttpMethod.GET, "/admin/analytics", Persona.STUDENT_A, 403, null),

                // Student B (Non-owner student) isolated from Student A attempts & results
                Arguments.of(HttpMethod.GET, "/api/v1/attempts/{activeAttemptId}", Persona.STUDENT_B, 404, null),
                Arguments.of(
                        HttpMethod.PUT,
                        "/api/v1/attempts/{activeAttemptId}/answers",
                        Persona.STUDENT_B,
                        404,
                        validAnswers),
                Arguments.of(
                        HttpMethod.POST, "/api/v1/attempts/{activeAttemptId}/submit", Persona.STUDENT_B, 404, null),
                Arguments.of(HttpMethod.GET, "/student/attempts/{activeAttemptId}/take", Persona.STUDENT_B, 403, null),
                Arguments.of(HttpMethod.GET, "/api/v1/student/results/{fullAttemptId}", Persona.STUDENT_B, 404, null),
                Arguments.of(HttpMethod.GET, "/student/results/{fullAttemptId}", Persona.STUDENT_B, 404, null));
    }

    @Test
    void sec13_answerKeyNonLeakageAcrossCatalogStartAutosaveTakeSubmitAndScoreOnlyResults() throws Exception {
        String studentBearer = tokens.bearerFor(studentB.getId(), studentB.getEmail(), Role.STUDENT);
        Cookie studentCookie = accessCookie(studentB);

        // 1. Student exam detail JSON leaks zero keys
        String catalogDetail = mvc.perform(get("/api/v1/student/exams/{id}", liveExam.getId())
                        .header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoSecretLeakage(catalogDetail);

        // 2. Start attempt JSON leaks zero keys
        String startJson = mvc.perform(post("/api/v1/student/exams/{id}/attempts", liveExam.getId())
                        .header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoSecretLeakage(startJson);

        Long attemptBId = examAttemptRepository
                .findByExamIdAndStudentIdAndStatus(liveExam.getId(), studentB.getId(), AttemptStatus.IN_PROGRESS)
                .orElseThrow()
                .getId();

        // 3. Take page HTML & #attempt-bootstrap leak zero keys
        String takeHtml = mvc.perform(
                        get("/student/attempts/{id}/take", attemptBId).cookie(studentCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("SENTINEL_PROMPT_VISIBLE")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoSecretLeakage(takeHtml);

        // 4. Autosave JSON & Submit JSON leak zero keys
        String autosaveBody = """
                {"answers":[{"examQuestionId":%d,"answer":{"type":"MCQ","selectedOptionId":11},"bookmarked":false,"clientSeq":1}]}
                """.formatted(liveMcqEqId);
        String saveJson = mvc.perform(put("/api/v1/attempts/{id}/answers", attemptBId)
                        .header(HttpHeaders.AUTHORIZATION, studentBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(autosaveBody))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoSecretLeakage(saveJson);

        String submitJson = mvc.perform(post("/api/v1/attempts/{id}/submit", attemptBId)
                        .header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoSecretLeakage(submitJson);

        // 5. SCORE_ONLY published result detail (REST + HTML) leaks zero answer keys or explanations
        String studentABearer = tokens.bearerFor(studentA.getId(), studentA.getEmail(), Role.STUDENT);
        Cookie studentACookie = accessCookie(studentA);

        String scoreOnlyJson = mvc.perform(get("/api/v1/student/results/{id}", publishedScoreOnlyAttemptAId)
                        .header(HttpHeaders.AUTHORIZATION, studentABearer))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(scoreOnlyJson).doesNotContain("SENTINEL_CORRECT_OPTION").doesNotContain("SENTINEL_EXPLANATION");

        String scoreOnlyHtml = mvc.perform(get("/student/results/{id}", publishedScoreOnlyAttemptAId)
                        .cookie(studentACookie))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(scoreOnlyHtml).doesNotContain("SENTINEL_CORRECT_OPTION").doesNotContain("SENTINEL_EXPLANATION");
    }

    @Test
    void sec16_securityHeadersBrowserRedirectsAndCsrfProtectionAreEnforced() throws Exception {
        Cookie teacherCookie = accessCookie(teacherA);
        Cookie studentCookie = accessCookie(studentA);
        String studentBearer = tokens.bearerFor(studentA.getId(), studentA.getEmail(), Role.STUDENT);

        // Security response headers present on both API and SSR web responses
        mvc.perform(get("/api/v1/student/exams").header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"));

        mvc.perform(get("/student/exams").cookie(studentCookie))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"));

        // Browser HTML denial redirects cleanly to /403
        mvc.perform(get("/admin/users").cookie(studentCookie).header(HttpHeaders.ACCEPT, MediaType.TEXT_HTML_VALUE))
                .andExpect(status().isFound())
                .andExpect(header().string(HttpHeaders.LOCATION, "/403"));

        // State-changing web POST requests missing CSRF token MUST be rejected with 403
        mvc.perform(post("/teacher/exams/{id}/results/publish", endedPublishedExam.getId())
                        .cookie(teacherCookie))
                .andExpect(status().isForbidden());

        mvc.perform(post("/student/exams/{id}/start", liveExam.getId()).cookie(studentCookie))
                .andExpect(status().isForbidden());

        mvc.perform(post("/logout").cookie(studentCookie)).andExpect(status().isForbidden());

        // Same web POST WITH CSRF token succeeds
        mvc.perform(post("/teacher/exams/{id}/results/publish", endedPublishedExam.getId())
                        .with(csrf())
                        .cookie(teacherCookie))
                .andExpect(status().is3xxRedirection());
    }

    private static void assertNoSecretLeakage(String body) {
        assertThat(body)
                .doesNotContain("\"isCorrect\"")
                .doesNotContain("\"correct\":")
                .doesNotContain("correctOptionId")
                .doesNotContain("correctOptionIds")
                .doesNotContain("numericAnswer")
                .doesNotContain("numericTolerance")
                .doesNotContain("referenceAnswer")
                .doesNotContain("SENTINEL_EXPLANATION")
                .doesNotContain("SENTINEL_REF_ANSWER")
                .doesNotContain(notBlankOrEmpty("explanation"));
    }

    private static String notBlankOrEmpty(String key) {
        return "\"" + key + "\"";
    }

    private String resolvePath(String template) {
        return template.replace("{draftExamId}", String.valueOf(draftExam.getId()))
                .replace("{endedExamId}", String.valueOf(endedPublishedExam.getId()))
                .replace("{liveExamId}", String.valueOf(liveExam.getId()))
                .replace("{activeAttemptId}", String.valueOf(activeAttemptAId))
                .replace("{fullAttemptId}", String.valueOf(publishedFullAttemptAId))
                .replace("{scoreOnlyAttemptId}", String.valueOf(publishedScoreOnlyAttemptAId));
    }

    private User actorFor(Persona p) {
        return switch (p) {
            case ADMIN -> admin;
            case TEACHER_A -> teacherA;
            case TEACHER_B -> teacherB;
            case STUDENT_A -> studentA;
            case STUDENT_B -> studentB;
            default -> throw new IllegalArgumentException("No user for " + p);
        };
    }

    private Cookie accessCookie(User user) {
        String token = tokens.rawFor(user.getId(), user.getEmail(), user.getFullName(), user.getRole());
        return new Cookie(CookieOrHeaderBearerTokenResolver.ACCESS_COOKIE_NAME, token);
    }

    private User saveUser(String email, Role role, String code) {
        User u = new User(
                email,
                "$2a$10$dummyhashforaccesscontrolmatrixit00000000",
                role.name() + " User",
                role,
                UserStatus.ACTIVE,
                code,
                "CS");
        u.touchCreated(clock.instant());
        return userRepository.saveAndFlush(u);
    }

    private Exam createExam(
            String title,
            ExamStatus status,
            Instant windowStart,
            Instant windowEnd,
            Instant resultsPublishedAt,
            ResultVisibility visibility) {
        Exam exam = new Exam(title, "Description", "Instructions", subject.getId(), teacherA.getId());
        exam.setStatus(status);
        exam.setWindowStart(windowStart);
        exam.setWindowEnd(windowEnd);
        exam.setDurationMinutes(60);
        exam.setTotalMarks(new BigDecimal("5.00"));
        exam.setPassingMarks(new BigDecimal("2.50"));
        exam.setMultiSelectScoring(MultiSelectScoring.ALL_OR_NOTHING);
        exam.setMaxAttempts(3);
        exam.setResultVisibility(visibility);
        if (status == ExamStatus.PUBLISHED) {
            exam.setPublishedAt(windowStart.minus(Duration.ofHours(1)));
        }
        exam.setResultsPublishedAt(resultsPublishedAt);
        return examRepository.saveAndFlush(exam);
    }

    private ExamQuestion addQuestion(Exam exam, int position, QuestionSnapshot snapshot) {
        Question q = questionRepository.saveAndFlush(new Question(
                exam.getSubjectId(),
                null,
                snapshot.type(),
                snapshot.difficulty(),
                snapshot.stem(),
                snapshot.explanation(),
                new BigDecimal("5.00"),
                snapshot.numericAnswer(),
                snapshot.numericTolerance(),
                snapshot.referenceAnswer(),
                teacherA.getId()));
        return examQuestionRepository.saveAndFlush(
                new ExamQuestion(exam, q.getId(), position, new BigDecimal("5.00"), snapshot));
    }

    private ExamAttempt saveSubmittedAttempt(Exam exam, Long studentId, List<Long> eqIds, Instant now) {
        ExamAttempt attempt = new ExamAttempt(
                exam.getId(),
                studentId,
                1,
                now.minus(Duration.ofHours(2)),
                now.minus(Duration.ofHours(1)),
                7L,
                eqIds,
                "127.0.0.1",
                "JUnit");
        attempt.setStatus(AttemptStatus.SUBMITTED);
        attempt.setSubmittedAt(now.minus(Duration.ofMinutes(70)));
        return examAttemptRepository.saveAndFlush(attempt);
    }

    private void saveAnswer(ExamAttempt attempt, Long eqId, AnswerPayload payload) {
        AttemptAnswer ans = new AttemptAnswer(attempt, eqId);
        ans.setAnswer(payload);
        ans.setClientSeq(1);
        attemptAnswerRepository.saveAndFlush(ans);
    }
}
