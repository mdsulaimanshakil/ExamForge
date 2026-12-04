package com.examforge.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptAnswerRepository;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.audit.AuditLog;
import com.examforge.audit.AuditLogRepository;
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
import com.examforge.result.dto.ResultDtos.ManualGradeItem;
import com.examforge.result.dto.ResultDtos.ManualGradesRequest;
import com.examforge.result.service.ManualGradingService;
import com.examforge.security.AuthenticatedUser;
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
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ResultWebControllerIT extends AbstractIntegrationTest {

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
    AuditLogRepository auditLogRepository;

    @Autowired
    GradingService gradingService;

    @Autowired
    ManualGradingService manualGradingService;

    @Test
    void ui10_teacherPublishesAndRegradesWhileStudentViewsPendingScoreOnlyAndFullBreakdown() throws Exception {
        Instant t0 = clock.instant();
        User teacher = saveUser(Role.TEACHER, "Instructor", null);
        User otherTeacher = saveUser(Role.TEACHER, "Intruder", null);
        User student1 = saveUser(Role.STUDENT, "Alice Top", "STU-A1");
        User student2 = saveUser(Role.STUDENT, "Bob Second", "STU-B2");

        Subject subject = subjectRepository.saveAndFlush(new Subject(
                "RES" + UUID.randomUUID().toString().substring(0, 4).toUpperCase(),
                "Distributed Systems",
                null,
                teacher.getId()));

        // Exam 1: FULL_BREAKDOWN with 1 MCQ + 1 SHORT_ANSWER, window still open
        Exam fullExam = createPublishedExam(
                "Midterm Full Breakdown",
                subject.getId(),
                teacher.getId(),
                new BigDecimal("10.00"),
                new BigDecimal("5.00"),
                t0.minus(1, ChronoUnit.HOURS),
                t0.plus(1, ChronoUnit.HOURS),
                ResultVisibility.FULL_BREAKDOWN);

        ExamQuestion mcq = addQuestion(
                fullExam,
                teacher.getId(),
                1,
                new BigDecimal("4.00"),
                new QuestionSnapshot(
                        1001L,
                        QuestionType.MCQ,
                        Difficulty.EASY,
                        "**Consensus** protocol?<script>alert(1)</script>",
                        "**Raft** uses leader election.<script>alert(1)</script>",
                        List.of(
                                new OptionSnapshot(1L, "Raft Algorithm", true),
                                new OptionSnapshot(2L, "Bubble Sort", false)),
                        null,
                        null,
                        null));

        ExamQuestion shortQ = addQuestion(
                fullExam,
                teacher.getId(),
                2,
                new BigDecimal("6.00"),
                new QuestionSnapshot(
                        1002L,
                        QuestionType.SHORT_ANSWER,
                        Difficulty.MEDIUM,
                        "Define quorum.",
                        null,
                        List.of(),
                        null,
                        null,
                        "Majority of nodes"));

        ExamAttempt a1 = saveAttempt(fullExam, student1.getId(), List.of(mcq.getId(), shortQ.getId()), t0);
        saveAnswer(a1, mcq.getId(), new AnswerPayload.McqAnswer(1L));
        saveAnswer(a1, shortQ.getId(), new AnswerPayload.ShortAnswer("Majority agreement"));
        gradingService.gradeAttempt(a1);

        ExamAttempt a2 = saveAttempt(fullExam, student2.getId(), List.of(mcq.getId(), shortQ.getId()), t0);
        saveAnswer(a2, mcq.getId(), new AnswerPayload.McqAnswer(2L));
        saveAnswer(a2, shortQ.getId(), new AnswerPayload.ShortAnswer("Two nodes"));
        gradingService.gradeAttempt(a2);

        // Before publication: student sees Awaiting Results + Pending Publication screen
        mvc.perform(get("/student/results").cookie(accessCookie(student1)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Awaiting Results")))
                .andExpect(content().string(not(containsString("10.00"))));

        mvc.perform(get("/student/results/" + a1.getId()).cookie(accessCookie(student1)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Results Pending Publication")))
                .andExpect(content().string(not(containsString("Raft Algorithm"))));

        // Teacher readiness view shows disabled publish + pending review link + export slot
        mvc.perform(get("/teacher/exams/" + fullExam.getId() + "/results").cookie(accessCookie(teacher)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("2 pending review")))
                .andExpect(content().string(containsString("<!-- EXPORT_ACTIONS_SLOT -->")));

        // Advance past windowEnd, finalize both attempts, and publish
        clock.advance(Duration.ofHours(2));
        AuthenticatedUser teacherAuth = new AuthenticatedUser(teacher.getId(), teacher.getEmail(), Role.TEACHER);
        manualGradingService.saveManualGrades(
                a1.getId(),
                new ManualGradesRequest(
                        List.of(new ManualGradeItem(shortQ.getId(), new BigDecimal("6.00"), "Exact")), "Well done"),
                teacherAuth);
        manualGradingService.finalizeAttempt(a1.getId(), teacherAuth);

        manualGradingService.saveManualGrades(
                a2.getId(),
                new ManualGradesRequest(
                        List.of(new ManualGradeItem(shortQ.getId(), new BigDecimal("2.00"), "Incomplete")), null),
                teacherAuth);
        manualGradingService.finalizeAttempt(a2.getId(), teacherAuth);

        mvc.perform(post("/teacher/exams/" + fullExam.getId() + "/results/publish")
                        .with(csrf())
                        .cookie(accessCookie(teacher)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/exams/" + fullExam.getId() + "/results"));

        // Teacher views published leaderboard & regrades MCQ key
        mvc.perform(get("/teacher/exams/" + fullExam.getId() + "/results").cookie(accessCookie(teacher)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Alice Top")))
                .andExpect(content().string(containsString("Bob Second")))
                .andExpect(content().string(containsString("10.00 / 10.00")));

        // Missing reason -> error flash without updating key
        mvc.perform(post("/teacher/exams/" + fullExam.getId() + "/results/regrade")
                        .with(csrf())
                        .cookie(accessCookie(teacher))
                        .param("examQuestionId", String.valueOf(mcq.getId()))
                        .param("correctOptionId", "2")
                        .param("reason", ""))
                .andExpect(status().is3xxRedirection());

        // Valid regrade switching MCQ correct option to 2
        mvc.perform(post("/teacher/exams/" + fullExam.getId() + "/results/regrade")
                        .with(csrf())
                        .cookie(accessCookie(teacher))
                        .param("examQuestionId", String.valueOf(mcq.getId()))
                        .param("correctOptionId", "2")
                        .param("reason", "Option 2 was intended key"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/exams/" + fullExam.getId() + "/results"));

        List<AuditLog> reasonLogs = auditLogRepository.findAll().stream()
                .filter(l -> "REGRADE_REASON".equals(l.getAction())
                        && String.valueOf(fullExam.getId()).equals(l.getEntityId()))
                .toList();
        assertThat(reasonLogs).hasSize(1);

        // Student1 views FULL_BREAKDOWN result detail safely
        mvc.perform(get("/student/results").cookie(accessCookie(student1)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Published")))
                .andExpect(content().string(containsString("6.00 / 10.00")));

        mvc.perform(get("/student/results/" + a1.getId()).cookie(accessCookie(student1)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<strong>Consensus</strong>")))
                .andExpect(content().string(containsString("Raft Algorithm")))
                .andExpect(content().string(containsString("Bubble Sort")))
                .andExpect(content().string(containsString("<strong>Raft</strong>")))
                .andExpect(content().string(not(containsString("alert(1)"))));

        // Cross-student isolation -> 404 (SEC-09)
        mvc.perform(get("/student/results/" + a1.getId()).cookie(accessCookie(student2)))
                .andExpect(status().isNotFound());

        // Role / ownership checks -> 403
        mvc.perform(get("/teacher/exams/" + fullExam.getId() + "/results").cookie(accessCookie(student1)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/teacher/exams/" + fullExam.getId() + "/results").cookie(accessCookie(otherTeacher)))
                .andExpect(status().isForbidden());

        // Exam 2: SCORE_ONLY published exam must NOT render per-question answers/explanations
        Instant t1 = clock.instant();
        Exam scoreOnlyExam = createPublishedExam(
                "Quiz Score Only",
                subject.getId(),
                teacher.getId(),
                new BigDecimal("5.00"),
                new BigDecimal("3.00"),
                t1.minus(2, ChronoUnit.HOURS),
                t1.minus(1, ChronoUnit.HOURS),
                ResultVisibility.SCORE_ONLY);
        ExamQuestion secretQ = addQuestion(
                scoreOnlyExam,
                teacher.getId(),
                1,
                new BigDecimal("5.00"),
                new QuestionSnapshot(
                        2001L,
                        QuestionType.MCQ,
                        Difficulty.HARD,
                        "Hidden stem text",
                        "TOP_SECRET_EXPLANATION_STRING",
                        List.of(
                                new OptionSnapshot(10L, "TOP_SECRET_CORRECT_OPTION", true),
                                new OptionSnapshot(11L, "Wrong Option", false)),
                        null,
                        null,
                        null));
        ExamAttempt scoreOnlyAttempt = saveAttempt(scoreOnlyExam, student1.getId(), List.of(secretQ.getId()), t1);
        saveAnswer(scoreOnlyAttempt, secretQ.getId(), new AnswerPayload.McqAnswer(10L));
        gradingService.gradeAttempt(scoreOnlyAttempt);

        mvc.perform(post("/teacher/exams/" + scoreOnlyExam.getId() + "/results/publish")
                        .with(csrf())
                        .cookie(accessCookie(teacher)))
                .andExpect(status().is3xxRedirection());

        mvc.perform(get("/student/results/" + scoreOnlyAttempt.getId()).cookie(accessCookie(student1)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("5.00 / 5.00")))
                .andExpect(content().string(containsString("Score-only result policy")))
                .andExpect(content().string(not(containsString("TOP_SECRET_CORRECT_OPTION"))))
                .andExpect(content().string(not(containsString("TOP_SECRET_EXPLANATION_STRING"))));
    }

    private Cookie accessCookie(User user) {
        String token = tokens.rawFor(user.getId(), user.getEmail(), user.getFullName(), user.getRole());
        return new Cookie(CookieOrHeaderBearerTokenResolver.ACCESS_COOKIE_NAME, token);
    }

    private User saveUser(Role role, String name, String studentCode) {
        String email = role.name().toLowerCase() + "-" + UUID.randomUUID() + "@examforge.local";
        User user = new User(
                email,
                "$2a$10$dummyhashforresultwebcontrollerit000000000000000",
                name,
                role,
                UserStatus.ACTIVE,
                studentCode,
                "CS");
        user.touchCreated(clock.instant());
        return userRepository.saveAndFlush(user);
    }

    private Exam createPublishedExam(
            String title,
            Long subjectId,
            Long teacherId,
            BigDecimal totalMarks,
            BigDecimal passingMarks,
            Instant windowStart,
            Instant windowEnd,
            ResultVisibility visibility) {
        Exam exam = new Exam(title, "Description", "Instructions", subjectId, teacherId);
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
        exam.setResultVisibility(visibility);
        exam.setPublishedAt(windowStart.minus(1, ChronoUnit.HOURS));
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

    private ExamAttempt saveAttempt(Exam exam, Long studentId, List<Long> eqIds, Instant now) {
        ExamAttempt attempt = new ExamAttempt(
                exam.getId(),
                studentId,
                1,
                now.minus(20, ChronoUnit.MINUTES),
                now.plus(40, ChronoUnit.MINUTES),
                42L,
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
