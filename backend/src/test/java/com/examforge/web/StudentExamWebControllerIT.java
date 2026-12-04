package com.examforge.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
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
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

class StudentExamWebControllerIT extends AbstractIntegrationTest {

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

    @Test
    void studentCatalogInstructionsTakeShellAndAuthorizationGuards() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User teacher = saveUser(Role.TEACHER, suffix);
        User studentA = saveUser(Role.STUDENT, suffix + "-a");
        User studentB = saveUser(Role.STUDENT, suffix + "-b");

        Subject subject = subjectRepository.save(
                new Subject("WEB" + suffix.toUpperCase(), "Distributed Systems", null, teacher.getId()));
        Exam exam = createPublishedExam(subject.getId(), teacher.getId(), "Midterm " + suffix);

        clock.set(Instant.parse("2026-12-01T09:15:00Z"));
        Cookie teacherCookie = accessCookie(teacher);
        Cookie studentACookie = accessCookie(studentA);
        Cookie studentBCookie = accessCookie(studentB);

        // UI-12: Teacher accessing /student/exams receives 403
        mvc.perform(get("/student/exams").cookie(teacherCookie)).andExpect(status().isForbidden());

        // UI-11: Student views /student/exams (200) and instructions (200)
        mvc.perform(get("/student/exams").cookie(studentACookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Midterm " + suffix)));

        mvc.perform(get("/student/exams/{id}", exam.getId()).cookie(studentACookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Examination Rules")))
                .andExpect(content().string(containsString("Start Exam")));

        // UI-11: Start exam -> 302 to /student/attempts/{attemptId}/take
        MvcResult startRes = mvc.perform(post("/student/exams/{id}/start", exam.getId())
                        .with(csrf())
                        .cookie(studentACookie))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/student/attempts/*/take"))
                .andReturn();

        String takeLocation = startRes.getResponse().getRedirectedUrl();
        long attemptId = Long.parseLong(takeLocation.split("/")[3]);

        // UI-11: Distraction-free shell renders all snapshot questions with ZERO answer keys/explanations
        mvc.perform(get(takeLocation).cookie(studentACookie))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("X-Sidebar"))
                .andExpect(content().string(containsString("What is consensus?")))
                .andExpect(content().string(containsString("Explain Raft.")))
                .andExpect(content().string(containsString("/js/exam-taking.js")))
                .andExpect(content().string(not(containsString("ef-sidebar"))))
                .andExpect(content().string(not(containsString("Secret explanation"))))
                .andExpect(content().string(not(containsString("Secret reference"))))
                .andExpect(content().string(not(containsString("\"correct\""))));

        // Static JS runner asset loads cleanly
        mvc.perform(get("/js/exam-taking.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("attempt-bootstrap")));

        // UI-12: Another student accessing /student/attempts/{id}/take receives 403
        mvc.perform(get(takeLocation).cookie(studentBCookie)).andExpect(status().isForbidden());

        // UI-12: Once submitted, GET /take redirects (302) to /submitted and renders receipt
        ExamAttempt stored = examAttemptRepository.findById(attemptId).orElseThrow();
        stored.setStatus(AttemptStatus.SUBMITTED);
        stored.setSubmittedAt(Instant.parse("2026-12-01T09:40:00Z"));
        examAttemptRepository.saveAndFlush(stored);

        mvc.perform(get(takeLocation).cookie(studentACookie))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/student/attempts/" + attemptId + "/submitted"));

        mvc.perform(get("/student/attempts/{id}/submitted", attemptId).cookie(studentACookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Submitted manually")))
                .andExpect(content().string(containsString("Midterm " + suffix)));
    }

    private Cookie accessCookie(User user) {
        String token = tokens.rawFor(user.getId(), user.getEmail(), user.getFullName(), user.getRole());
        return new Cookie(CookieOrHeaderBearerTokenResolver.ACCESS_COOKIE_NAME, token);
    }

    private User saveUser(Role role, String suffix) {
        User user = new User(
                role.name().toLowerCase() + "-" + suffix + "@examforge.local",
                "hashed",
                role.name() + " User",
                role,
                UserStatus.ACTIVE,
                null,
                null);
        user.touchCreated(clock.instant());
        return userRepository.save(user);
    }

    private Exam createPublishedExam(Long subjectId, Long teacherId, String title) {
        Exam exam = new Exam(title, "Overview **markdown**", "Read rules carefully.", subjectId, teacherId);
        exam.setStatus(ExamStatus.PUBLISHED);
        exam.setWindowStart(Instant.parse("2026-12-01T09:00:00Z"));
        exam.setWindowEnd(Instant.parse("2026-12-01T11:00:00Z"));
        exam.setDurationMinutes(60);
        exam.setTotalMarks(new BigDecimal("7.00"));
        exam.setPassingMarks(new BigDecimal("3.00"));
        exam.setMaxAttempts(1);
        exam.setPublishedAt(Instant.parse("2026-12-01T08:00:00Z"));
        exam = examRepository.saveAndFlush(exam);

        Question q1 = questionRepository.saveAndFlush(new Question(
                subjectId,
                null,
                QuestionType.MCQ,
                Difficulty.MEDIUM,
                "What is consensus?",
                "Secret explanation 1",
                new BigDecimal("2.00"),
                null,
                null,
                null,
                teacherId));
        Question q2 = questionRepository.saveAndFlush(new Question(
                subjectId,
                null,
                QuestionType.SHORT_ANSWER,
                Difficulty.HARD,
                "Explain Raft.",
                "Secret explanation 2",
                new BigDecimal("5.00"),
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
                                "What is consensus?",
                                "Secret explanation 1",
                                List.of(
                                        new OptionSnapshot(301L, "Agreement on state", true),
                                        new OptionSnapshot(302L, "Random failure", false)),
                                null,
                                null,
                                null)),
                new ExamQuestion(
                        exam,
                        q2.getId(),
                        2,
                        new BigDecimal("5.00"),
                        new QuestionSnapshot(
                                q2.getId(),
                                QuestionType.SHORT_ANSWER,
                                Difficulty.HARD,
                                "Explain Raft.",
                                "Secret explanation 2",
                                List.of(),
                                null,
                                null,
                                "Secret reference answer"))));
        return exam;
    }
}
