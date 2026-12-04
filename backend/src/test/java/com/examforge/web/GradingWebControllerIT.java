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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

class GradingWebControllerIT extends AbstractIntegrationTest {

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
    ExamAttemptRepository attemptRepository;

    @Autowired
    AttemptAnswerRepository answerRepository;

    @Autowired
    GradingService gradingService;

    @Test
    void ui08_ownerTeacherGradesAndFinalizesWhileOtherTeacherAndStudentAreForbidden() throws Exception {
        Instant t0 = clock.instant();
        User ownerTeacher = saveUser(Role.TEACHER, "Owner Teacher");
        User otherTeacher = saveUser(Role.TEACHER, "Other Teacher");
        User student = saveUser(Role.STUDENT, "Grace Hopper");

        String code = "GRD" + UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Subject subject = new Subject(code, "Distributed Systems", null, ownerTeacher.getId());
        subject.touchCreated(t0);
        subject = subjectRepository.saveAndFlush(subject);

        Exam exam = new Exam("Manual Grading UI Exam", "Desc", "Instr", subject.getId(), ownerTeacher.getId());
        exam.setStatus(ExamStatus.PUBLISHED);
        exam.setWindowStart(t0.minus(2, ChronoUnit.HOURS));
        exam.setWindowEnd(t0.plus(2, ChronoUnit.HOURS));
        exam.setDurationMinutes(60);
        exam.setTotalMarks(new BigDecimal("10.00"));
        exam.setPassingMarks(new BigDecimal("5.00"));
        exam.setPublishedAt(t0.minus(3, ChronoUnit.HOURS));
        exam = examRepository.saveAndFlush(exam);

        QuestionSnapshot mcqSnap = new QuestionSnapshot(
                901L,
                QuestionType.MCQ,
                Difficulty.EASY,
                "2 + 2?",
                null,
                List.of(new OptionSnapshot(1L, "4", true), new OptionSnapshot(2L, "5", false)),
                null,
                null,
                null);
        QuestionSnapshot shortSnap = new QuestionSnapshot(
                902L,
                QuestionType.SHORT_ANSWER,
                Difficulty.MEDIUM,
                "Explain **ACID** properties. <script>alert(1)</script>",
                null,
                List.of(),
                null,
                null,
                "Atomicity, Consistency, Isolation, Durability");

        ExamQuestion mcq = saveExamQuestion(exam, ownerTeacher.getId(), 1, new BigDecimal("4.00"), mcqSnap);
        ExamQuestion shortQ = saveExamQuestion(exam, ownerTeacher.getId(), 2, new BigDecimal("6.00"), shortSnap);

        ExamAttempt attempt = new ExamAttempt(
                exam.getId(),
                student.getId(),
                1,
                t0.minus(30, ChronoUnit.MINUTES),
                t0.plus(30, ChronoUnit.MINUTES),
                555L,
                List.of(mcq.getId(), shortQ.getId()),
                "127.0.0.1",
                "JUnit");
        attempt.setStatus(AttemptStatus.SUBMITTED);
        attempt.setSubmittedAt(t0);
        attempt = attemptRepository.saveAndFlush(attempt);

        saveAnswer(attempt, mcq.getId(), new AnswerPayload.McqAnswer(1L));
        saveAnswer(attempt, shortQ.getId(), new AnswerPayload.ShortAnswer("Atomicity and Isolation"));
        gradingService.gradeAttempt(attempt);

        Cookie ownerCookie = accessCookie(ownerTeacher);
        Cookie otherCookie = accessCookie(otherTeacher);
        Cookie studentCookie = accessCookie(student);

        // Student -> 403 (and /403 redirect for HTML requests)
        mvc.perform(get("/teacher/exams/{id}/submissions", exam.getId()).cookie(studentCookie))
                .andExpect(status().isForbidden());
        mvc.perform(get("/teacher/attempts/{id}/grade", attempt.getId())
                        .cookie(studentCookie)
                        .header(HttpHeaders.ACCEPT, MediaType.TEXT_HTML_VALUE))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/403"));

        // Non-owner teacher -> 403
        mvc.perform(get("/teacher/exams/{id}/submissions", exam.getId()).cookie(otherCookie))
                .andExpect(status().isForbidden());
        mvc.perform(get("/teacher/attempts/{id}/grade", attempt.getId()).cookie(otherCookie))
                .andExpect(status().isForbidden());

        // Owner teacher opens submissions list & grade page (200)
        mvc.perform(get("/teacher/exams/{id}/submissions", exam.getId())
                        .param("gradingStatus", "PENDING_REVIEW")
                        .cookie(ownerCookie))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("Grace Hopper")))
                .andExpect(content().string(containsString("Needs review")));

        mvc.perform(get("/teacher/attempts/{id}/grade", attempt.getId()).cookie(ownerCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<strong>ACID</strong>")))
                .andExpect(content().string(not(containsString("alert(1)"))))
                .andExpect(content().string(containsString("Atomicity and Isolation")))
                .andExpect(content().string(containsString("Atomicity, Consistency, Isolation, Durability")));

        // Invalid marks (> max) re-renders form with error banner
        mvc.perform(post("/teacher/attempts/{id}/grade", attempt.getId())
                        .with(csrf())
                        .cookie(ownerCookie)
                        .param("grades[0].examQuestionId", shortQ.getId().toString())
                        .param("grades[0].awardedMarks", "8.00"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Awarded marks must be between 0 and 6.00")));

        // Valid short-answer marks -> 302 PRG redirect
        mvc.perform(post("/teacher/attempts/{id}/grade", attempt.getId())
                        .with(csrf())
                        .cookie(ownerCookie)
                        .param("grades[0].examQuestionId", shortQ.getId().toString())
                        .param("grades[0].awardedMarks", "4.50")
                        .param("grades[0].feedback", "Strong explanation")
                        .param("teacherComment", "Well written"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/attempts/" + attempt.getId() + "/grade"));

        AttemptAnswer updatedShort = answerRepository
                .findByAttemptIdAndExamQuestionId(attempt.getId(), shortQ.getId())
                .orElseThrow();
        assertThat(updatedShort.getAwardedMarks()).isEqualByComparingTo("4.50");
        assertThat(updatedShort.getOutcome()).isEqualTo(AnswerOutcome.PARTIAL);
        assertThat(updatedShort.getGradingSource()).isEqualTo(GradingSource.MANUAL);

        // Finalize -> 302 redirect to submissions list & attempt FINALIZED in DB
        mvc.perform(post("/teacher/attempts/{id}/finalize", attempt.getId())
                        .with(csrf())
                        .cookie(ownerCookie))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/exams/" + exam.getId() + "/submissions"));

        ExamAttempt finalized = attemptRepository.findById(attempt.getId()).orElseThrow();
        assertThat(finalized.getGradingStatus()).isEqualTo(GradingStatus.FINALIZED);
        assertThat(finalized.getScore()).isEqualByComparingTo("8.50");
        assertThat(finalized.getPassed()).isTrue();
    }

    private ExamQuestion saveExamQuestion(
            Exam exam, Long teacherId, int position, BigDecimal marks, QuestionSnapshot snapshot) {
        Question q = new Question(
                exam.getSubjectId(),
                null,
                snapshot.type(),
                snapshot.difficulty(),
                snapshot.stem(),
                snapshot.explanation(),
                marks,
                null,
                null,
                snapshot.referenceAnswer(),
                teacherId);
        q = questionRepository.saveAndFlush(q);
        return examQuestionRepository.saveAndFlush(new ExamQuestion(exam, q.getId(), position, marks, snapshot));
    }

    private void saveAnswer(ExamAttempt attempt, Long examQuestionId, AnswerPayload payload) {
        AttemptAnswer answer = new AttemptAnswer(attempt, examQuestionId);
        answer.setAnswer(payload);
        answer.setClientSeq(1);
        answerRepository.saveAndFlush(answer);
    }

    private Cookie accessCookie(User user) {
        String token = tokens.rawFor(user.getId(), user.getEmail(), user.getFullName(), user.getRole());
        return new Cookie(CookieOrHeaderBearerTokenResolver.ACCESS_COOKIE_NAME, token);
    }

    private User saveUser(Role role, String fullNamePrefix) {
        String email = "ui08-" + role.name().toLowerCase() + "-" + UUID.randomUUID() + "@examforge.local";
        User user = new User(
                email,
                "hashed",
                fullNamePrefix,
                role,
                UserStatus.ACTIVE,
                role == Role.STUDENT ? "STU-" + UUID.randomUUID().toString().substring(0, 6) : null,
                "CS");
        user.touchCreated(clock.instant());
        return userRepository.saveAndFlush(user);
    }
}
