package com.examforge.attempt.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.attempt.AnswerOutcome;
import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptAnswerRepository;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.GradingSource;
import com.examforge.attempt.GradingStatus;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.exam.ExamRepository;
import com.examforge.exam.ExamStatus;
import com.examforge.exam.MultiSelectScoring;
import com.examforge.exam.ResultVisibility;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.Difficulty;
import com.examforge.question.Question;
import com.examforge.question.QuestionRepository;
import com.examforge.question.QuestionType;
import com.examforge.security.CookieOrHeaderBearerTokenResolver;
import com.examforge.subject.Subject;
import com.examforge.subject.SubjectRepository;
import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

class AttemptActivityEventIT extends AbstractIntegrationTest {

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
    AttemptActivityEventRepository activityEventRepository;

    private Exam activeExam;

    @AfterEach
    void closeActiveAttempts() {
        if (activeExam == null) {
            return;
        }
        List<ExamAttempt> remaining = examAttemptRepository.findAll((root, query, cb) -> cb.and(
                cb.equal(root.get("examId"), activeExam.getId()),
                cb.equal(root.get("status"), AttemptStatus.IN_PROGRESS)));
        if (!remaining.isEmpty()) {
            remaining.forEach(a -> a.setStatus(AttemptStatus.VOIDED));
            examAttemptRepository.saveAllAndFlush(remaining);
        }
    }

    @Test
    void logsSignalsWithValidationOwnershipCapAndTeacherReviewPanel() throws Exception {
        Instant now = clock.instant();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User ownerTeacher = saveUser("act-ta-" + suffix + "@examforge.local", Role.TEACHER, null);
        User otherTeacher = saveUser("act-tb-" + suffix + "@examforge.local", Role.TEACHER, null);
        User studentA = saveUser("act-sa-" + suffix + "@examforge.local", Role.STUDENT, "ACT-A");
        User studentB = saveUser("act-sb-" + suffix + "@examforge.local", Role.STUDENT, "ACT-B");

        Subject subject = subjectRepository.saveAndFlush(
                new Subject("ACT" + suffix.substring(0, 6).toUpperCase(), "Systems", null, ownerTeacher.getId()));
        activeExam = createExam(subject.getId(), ownerTeacher.getId(), now);

        Question q = questionRepository.saveAndFlush(new Question(
                subject.getId(),
                null,
                QuestionType.SHORT_ANSWER,
                Difficulty.MEDIUM,
                "Explain ACID atomicity.",
                null,
                new BigDecimal("5.00"),
                null,
                null,
                "All or nothing",
                ownerTeacher.getId()));
        ExamQuestion eq = examQuestionRepository.saveAndFlush(new ExamQuestion(
                activeExam,
                q.getId(),
                1,
                new BigDecimal("5.00"),
                new QuestionSnapshot(
                        q.getId(),
                        QuestionType.SHORT_ANSWER,
                        Difficulty.MEDIUM,
                        q.getStem(),
                        null,
                        List.of(),
                        null,
                        null,
                        "All or nothing")));

        ExamAttempt attempt =
                createAttempt(activeExam.getId(), studentA.getId(), eq.getId(), now, AttemptStatus.IN_PROGRESS);
        String studentABearer = tokens.bearerFor(studentA.getId(), studentA.getEmail(), Role.STUDENT);
        String studentBBearer = tokens.bearerFor(studentB.getId(), studentB.getEmail(), Role.STUDENT);
        String ownerTeacherBearer = tokens.bearerFor(ownerTeacher.getId(), ownerTeacher.getEmail(), Role.TEACHER);
        String otherTeacherBearer = tokens.bearerFor(otherTeacher.getId(), otherTeacher.getEmail(), Role.TEACHER);

        String validBody = """
                {"eventType":"TAB_HIDDEN","clientTimestamp":"2026-12-01T08:05:00Z"}
                """;

        // 1. Valid TAB_HIDDEN -> 202 Accepted
        mvc.perform(post("/api/v1/attempts/{attemptId}/events", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, studentABearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isAccepted());

        // 2. Invalid eventType -> 400 Bad Request
        mvc.perform(post("/api/v1/attempts/{attemptId}/events", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, studentABearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventType\":\"WEBCAM_SNAPSHOT\"}"))
                .andExpect(status().isBadRequest());

        // 3. Other student -> 403 Forbidden
        mvc.perform(post("/api/v1/attempts/{attemptId}/events", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, studentBBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isForbidden());

        // Record 2 more TAB_HIDDEN + 1 WINDOW_BLUR + 1 COPY_ATTEMPT to reach 3 focus switches
        clock.set(now.plusSeconds(10));
        mvc.perform(post("/api/v1/attempts/{attemptId}/events", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, studentABearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isAccepted());
        mvc.perform(post("/api/v1/attempts/{attemptId}/events", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, studentABearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isAccepted());
        mvc.perform(post("/api/v1/attempts/{attemptId}/events", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, studentABearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventType\":\"WINDOW_BLUR\"}"))
                .andExpect(status().isAccepted());
        mvc.perform(post("/api/v1/attempts/{attemptId}/events", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, studentABearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventType\":\"COPY_ATTEMPT\"}"))
                .andExpect(status().isAccepted());

        // 4. Owner teacher views counts & timeline -> 200; non-owner teacher -> 403
        mvc.perform(get("/api/v1/attempts/{attemptId}/events", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, ownerTeacherBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tabHiddenCount").value(3))
                .andExpect(jsonPath("$.windowBlurCount").value(1))
                .andExpect(jsonPath("$.copyPasteCount").value(1))
                .andExpect(jsonPath("$.events", hasSize(5)))
                .andExpect(jsonPath("$.events[0].eventType").value("TAB_HIDDEN"));

        mvc.perform(get("/api/v1/attempts/{attemptId}/events", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, otherTeacherBearer))
                .andExpect(status().isForbidden());

        // 5. Submit attempt -> submissions table shows "3 focus switches" and grade view shows Activity Timeline
        attempt.setStatus(AttemptStatus.SUBMITTED);
        attempt.setSubmittedAt(clock.instant());
        attempt.setGradingStatus(GradingStatus.PENDING_REVIEW);
        examAttemptRepository.saveAndFlush(attempt);

        mvc.perform(post("/api/v1/attempts/{attemptId}/events", attempt.getId())
                        .header(HttpHeaders.AUTHORIZATION, studentABearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isConflict());

        Cookie teacherCookie = new Cookie(
                CookieOrHeaderBearerTokenResolver.ACCESS_COOKIE_NAME,
                tokens.rawFor(
                        ownerTeacher.getId(),
                        ownerTeacher.getEmail(),
                        ownerTeacher.getFullName(),
                        ownerTeacher.getRole()));

        mvc.perform(get("/teacher/exams/{examId}/submissions", activeExam.getId())
                        .cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("3 focus switches")));

        mvc.perform(get("/teacher/attempts/{attemptId}/grade", attempt.getId()).cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Activity Timeline")))
                .andExpect(content().string(containsString("3 focus switches")))
                .andExpect(content().string(containsString("WINDOW_BLUR")));

        // 6. Rate cap prevents persisting more than 200 events per attempt
        ExamAttempt noisyAttempt =
                createAttempt(activeExam.getId(), studentB.getId(), eq.getId(), now, AttemptStatus.IN_PROGRESS);
        for (int i = 0; i < 205; i++) {
            mvc.perform(post("/api/v1/attempts/{attemptId}/events", noisyAttempt.getId())
                            .header(HttpHeaders.AUTHORIZATION, studentBBearer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"eventType\":\"WINDOW_BLUR\"}"))
                    .andExpect(status().isAccepted());
        }
        assertThat(activityEventRepository.countByAttemptId(noisyAttempt.getId()))
                .isEqualTo(AttemptActivityService.MAX_EVENTS_PER_ATTEMPT);
    }

    private User saveUser(String email, Role role, String code) {
        User u = new User(
                email,
                "$2a$10$dummyhashforattemptactivityit000000000000",
                role.name() + " User",
                role,
                UserStatus.ACTIVE,
                code,
                "CS");
        u.touchCreated(clock.instant());
        return userRepository.saveAndFlush(u);
    }

    private Exam createExam(Long subjectId, Long teacherId, Instant now) {
        Exam exam = new Exam("Activity Telemetry Exam", "Desc", "Instr", subjectId, teacherId);
        exam.setStatus(ExamStatus.PUBLISHED);
        exam.setWindowStart(now.minus(1, ChronoUnit.HOURS));
        exam.setWindowEnd(now.plus(2, ChronoUnit.HOURS));
        exam.setDurationMinutes(60);
        exam.setTotalMarks(new BigDecimal("5.00"));
        exam.setPassingMarks(new BigDecimal("2.50"));
        exam.setMultiSelectScoring(MultiSelectScoring.ALL_OR_NOTHING);
        exam.setMaxAttempts(1);
        exam.setResultVisibility(ResultVisibility.FULL_BREAKDOWN);
        exam.setPublishedAt(now.minus(2, ChronoUnit.HOURS));
        return examRepository.saveAndFlush(exam);
    }

    private ExamAttempt createAttempt(Long examId, Long studentId, Long eqId, Instant now, AttemptStatus status) {
        ExamAttempt attempt = new ExamAttempt(
                examId,
                studentId,
                1,
                now.minus(15, ChronoUnit.MINUTES),
                now.plus(45, ChronoUnit.MINUTES),
                11L,
                List.of(eqId),
                "127.0.0.1",
                "JUnit");
        attempt.setStatus(status);
        attempt = examAttemptRepository.saveAndFlush(attempt);

        AttemptAnswer ans = new AttemptAnswer(attempt, eqId);
        ans.setAnswer(new AnswerPayload.ShortAnswer("Atomicity guarantees all-or-nothing writes."));
        ans.setOutcome(AnswerOutcome.PENDING);
        ans.setGradingSource(GradingSource.MANUAL);
        ans.setClientSeq(1);
        attemptAnswerRepository.saveAndFlush(ans);
        return attempt;
    }
}
