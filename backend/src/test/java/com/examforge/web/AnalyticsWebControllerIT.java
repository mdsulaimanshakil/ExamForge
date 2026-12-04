package com.examforge.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptAnswerRepository;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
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
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class AnalyticsWebControllerIT extends AbstractIntegrationTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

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
    GradingService gradingService;

    @Test
    void ui14_teacherStudentAndAdminAnalyticsRenderKpisJsonDataEmptyStateAndEnforceRbac() throws Exception {
        Instant t0 = clock.instant();
        User admin = saveUser(Role.ADMIN, "Platform Admin", null);
        User teacher = saveUser(Role.TEACHER, "Lead Teacher", null);
        User otherTeacher = saveUser(Role.TEACHER, "Other Teacher", null);
        User s1 = saveUser(Role.STUDENT, "Alice Top", "ANL-1");
        User s2 = saveUser(Role.STUDENT, "Bob Upper", "ANL-2");
        User s3 = saveUser(Role.STUDENT, "Cara Mid", "ANL-3");
        User s4 = saveUser(Role.STUDENT, "Dan Low", "ANL-4");

        Subject subject = subjectRepository.saveAndFlush(new Subject(
                "ANL" + UUID.randomUUID().toString().substring(0, 4).toUpperCase(),
                "Operating Systems",
                null,
                teacher.getId()));

        // Empty-attempt exam (0 finalized attempts)
        Exam emptyExam = createExam(
                "Empty Quiz Analytics",
                subject.getId(),
                teacher.getId(),
                new BigDecimal("10.00"),
                new BigDecimal("5.00"),
                t0.minus(1, ChronoUnit.HOURS),
                t0.plus(1, ChronoUnit.HOURS),
                null);

        String emptyHtml = mvc.perform(get("/teacher/exams/" + emptyExam.getId() + "/analytics")
                        .cookie(accessCookie(teacher)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No finalized attempts yet")))
                .andExpect(content().string(containsString("analytics-charts.js")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode emptyJson = jsonMapper.readTree(
                Jsoup.parse(emptyHtml).selectFirst("#exam-analytics-data").data());
        assertThat(emptyJson.get("finalized").asLong()).isZero();
        assertThat(emptyJson.get("histogramLabels")).hasSize(10);

        // Populated published exam with results published (4 finalized attempts for item flags)
        Exam populatedExam = createExam(
                "Populated Midterm",
                subject.getId(),
                teacher.getId(),
                new BigDecimal("10.00"),
                new BigDecimal("5.00"),
                t0.minus(3, ChronoUnit.HOURS),
                t0.minus(1, ChronoUnit.HOURS),
                t0.minus(30, ChronoUnit.MINUTES));

        ExamQuestion qHard = addQuestion(
                populatedExam,
                teacher.getId(),
                1,
                new BigDecimal("5.00"),
                new QuestionSnapshot(
                        3001L,
                        QuestionType.MCQ,
                        Difficulty.HARD,
                        "**Kernel trap** mechanism?<script>alert(1)</script>",
                        "Trap switches privilege mode",
                        List.of(
                                new OptionSnapshot(1L, "Interrupt vector", true),
                                new OptionSnapshot(2L, "DMA poll", false)),
                        null,
                        null,
                        null));
        ExamQuestion qEasy = addQuestion(
                populatedExam,
                teacher.getId(),
                2,
                new BigDecimal("5.00"),
                new QuestionSnapshot(
                        3002L,
                        QuestionType.MCQ,
                        Difficulty.EASY,
                        "CPU scheduling basics?",
                        "Scheduler selects next thread",
                        List.of(
                                new OptionSnapshot(3L, "Ready queue", true),
                                new OptionSnapshot(4L, "Swap partition", false)),
                        null,
                        null,
                        null));

        // 4 students: all miss qHard (0% -> TOO_HARD), all get qEasy right (100% -> TOO_EASY)
        for (User student : List.of(s1, s2, s3, s4)) {
            ExamAttempt attempt =
                    saveSubmittedAttempt(populatedExam, student.getId(), List.of(qHard.getId(), qEasy.getId()), t0);
            saveAnswer(attempt, qHard.getId(), new AnswerPayload.McqAnswer(2L));
            saveAnswer(attempt, qEasy.getId(), new AnswerPayload.McqAnswer(3L));
            gradingService.gradeAttempt(attempt);
        }

        // Teacher landing redirects cleanly
        mvc.perform(get("/teacher/analytics").cookie(accessCookie(teacher))).andExpect(status().is3xxRedirection());

        // Teacher exam analytics renders KPI values, Too Hard/Too Easy badges, valid JSON, no alert(1)
        String popHtml = mvc.perform(get("/teacher/exams/" + populatedExam.getId() + "/analytics")
                        .cookie(accessCookie(teacher)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Populated Midterm")))
                .andExpect(content().string(containsString("5.00")))
                .andExpect(content().string(containsString("100.00%")))
                .andExpect(content().string(containsString("Too Hard")))
                .andExpect(content().string(containsString("Too Easy")))
                .andExpect(content().string(containsString("Kernel trap mechanism?")))
                .andExpect(content().string(not(containsString("alert(1)"))))
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode popJson = jsonMapper.readTree(
                Jsoup.parse(popHtml).selectFirst("#exam-analytics-data").data());
        assertThat(popJson.get("finalized").asLong()).isEqualTo(4L);
        assertThat(popJson.get("participation").get("submitted").asLong()).isEqualTo(4L);

        // Student views own trend
        String studentHtml = mvc.perform(get("/student/analytics").cookie(accessCookie(s1)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Alice Top")))
                .andExpect(content().string(containsString("Populated Midterm")))
                .andExpect(content().string(containsString("50.00%")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode studentJson = jsonMapper.readTree(
                Jsoup.parse(studentHtml).selectFirst("#student-analytics-data").data());
        assertThat(studentJson.get("labels").toString()).contains("Populated Midterm");

        // Admin views platform analytics
        String adminHtml = mvc.perform(get("/admin/analytics").cookie(accessCookie(admin)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Platform analytics")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String overallPassRate = Jsoup.parse(adminHtml).select("p").stream()
                .filter(p -> p.text().equals("Overall Pass Rate"))
                .map(p -> p.parent().select("p").get(1).text())
                .findFirst()
                .orElseThrow();
        assertThat(overallPassRate).matches("\\d+\\.\\d{2}%");
        JsonNode adminJson = jsonMapper.readTree(
                Jsoup.parse(adminHtml).selectFirst("#admin-analytics-data").data());
        assertThat(adminJson.get("dailyCounts")).hasSize(14);

        // RBAC & ownership gates -> 403
        mvc.perform(get("/teacher/exams/" + populatedExam.getId() + "/analytics")
                        .cookie(accessCookie(s1)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/teacher/exams/" + populatedExam.getId() + "/analytics")
                        .cookie(accessCookie(otherTeacher)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/admin/analytics").cookie(accessCookie(s1))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/analytics").cookie(accessCookie(teacher))).andExpect(status().isForbidden());
    }

    private Cookie accessCookie(User user) {
        String token = tokens.rawFor(user.getId(), user.getEmail(), user.getFullName(), user.getRole());
        return new Cookie(CookieOrHeaderBearerTokenResolver.ACCESS_COOKIE_NAME, token);
    }

    private User saveUser(Role role, String fullName, String studentCode) {
        String email = role.name().toLowerCase() + "-" + UUID.randomUUID() + "@examforge.local";
        User user = new User(
                email,
                "$2a$10$dummyhashforanalyticswebcontrollerit000000000000",
                fullName,
                role,
                UserStatus.ACTIVE,
                studentCode,
                "CS");
        user.touchCreated(clock.instant());
        return userRepository.saveAndFlush(user);
    }

    private Exam createExam(
            String title,
            Long subjectId,
            Long teacherId,
            BigDecimal totalMarks,
            BigDecimal passingMarks,
            Instant windowStart,
            Instant windowEnd,
            Instant resultsPublishedAt) {
        Exam exam = new Exam(title, "Desc", "Instr", subjectId, teacherId);
        exam.setStatus(ExamStatus.PUBLISHED);
        exam.setWindowStart(windowStart);
        exam.setWindowEnd(windowEnd);
        exam.setDurationMinutes(60);
        exam.setTotalMarks(totalMarks);
        exam.setPassingMarks(passingMarks);
        exam.setNegativeMarkingEnabled(false);
        exam.setNegativeMarkRatio(BigDecimal.ZERO);
        exam.setMultiSelectScoring(MultiSelectScoring.ALL_OR_NOTHING);
        exam.setMaxAttempts(2);
        exam.setResultVisibility(ResultVisibility.FULL_BREAKDOWN);
        exam.setPublishedAt(windowStart.minus(1, ChronoUnit.HOURS));
        exam.setResultsPublishedAt(resultsPublishedAt);
        return examRepository.saveAndFlush(exam);
    }

    private ExamQuestion addQuestion(
            Exam exam, Long teacherId, int position, BigDecimal marks, QuestionSnapshot snapshot) {
        Question q = questionRepository.saveAndFlush(new Question(
                exam.getSubjectId(),
                null,
                snapshot.type(),
                snapshot.difficulty(),
                snapshot.stem(),
                snapshot.explanation(),
                marks,
                snapshot.numericAnswer(),
                snapshot.numericTolerance(),
                snapshot.referenceAnswer(),
                teacherId));
        return examQuestionRepository.saveAndFlush(new ExamQuestion(exam, q.getId(), position, marks, snapshot));
    }

    private ExamAttempt saveSubmittedAttempt(Exam exam, Long studentId, List<Long> eqIds, Instant now) {
        ExamAttempt attempt = new ExamAttempt(
                exam.getId(),
                studentId,
                1,
                now.minus(20, ChronoUnit.MINUTES),
                now.plus(40, ChronoUnit.MINUTES),
                99L,
                eqIds,
                "127.0.0.1",
                "JUnit");
        attempt.setStatus(AttemptStatus.SUBMITTED);
        attempt.setSubmittedAt(now);
        return examAttemptRepository.saveAndFlush(attempt);
    }

    private void saveAnswer(ExamAttempt attempt, Long eqId, AnswerPayload payload) {
        AttemptAnswer answer = new AttemptAnswer(attempt, eqId);
        answer.setAnswer(payload);
        answer.setClientSeq(1);
        attemptAnswerRepository.saveAndFlush(answer);
    }
}
