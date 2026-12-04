package com.examforge.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.exam.Exam;
import com.examforge.exam.ExamRepository;
import com.examforge.exam.ExamStatus;
import com.examforge.exam.ResultVisibility;
import com.examforge.exam.dto.ExamDtos.ExamDetail;
import com.examforge.exam.service.ExamService;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.question.dto.QuestionOptionRequest;
import com.examforge.question.dto.QuestionRequest;
import com.examforge.question.dto.QuestionResponse;
import com.examforge.question.service.QuestionService;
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
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

class ExamWizardWebControllerIT extends AbstractIntegrationTest {

    @Autowired
    UserRepository userRepository;

    @Autowired
    SubjectRepository subjectRepository;

    @Autowired
    QuestionService questionService;

    @Autowired
    ExamService examService;

    @Autowired
    ExamRepository examRepository;

    @Test
    void teacherCompletesFourStepWizardAndPublishesFrozenSnapshots() throws Exception {
        User teacher = saveUser(Role.TEACHER);
        User student = saveUser(Role.STUDENT);

        String subCode = "WIZ" + UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Subject subject = new Subject(subCode, "Algorithms", null, teacher.getId());
        subject.touchCreated(clock.instant());
        Long subjectId = subjectRepository.save(subject).getId();

        AuthenticatedUser teacherAuth = new AuthenticatedUser(teacher.getId(), teacher.getEmail(), Role.TEACHER);
        QuestionResponse q1 = createMcq(teacherAuth, subjectId, "What is binary search complexity?");
        QuestionResponse q2 = createMcq(teacherAuth, subjectId, "What is Dijkstra's algorithm used for?");

        Cookie teacherCookie = accessCookie(teacher);
        Cookie studentCookie = accessCookie(student);

        // Role guard: STUDENT gets 403 / /403 on wizard
        String newUrl = "/teacher/exams/new";
        mvc.perform(get(newUrl).cookie(studentCookie)).andExpect(status().isForbidden());
        mvc.perform(get(newUrl).cookie(studentCookie).header(HttpHeaders.ACCEPT, MediaType.TEXT_HTML_VALUE))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/403"));

        // Step 1: render empty wizard and create draft
        mvc.perform(get("/teacher/exams/new").cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Create New Exam")));

        String title = "Algorithms Wizard Exam " + UUID.randomUUID();
        mvc.perform(post("/teacher/exams/wizard/step1")
                        .param("title", title)
                        .param("subjectId", subjectId.toString())
                        .param("description", "Graphs and greedy")
                        .param("instructions", "Show no mercy")
                        .with(csrf())
                        .cookie(teacherCookie))
                .andExpect(status().is3xxRedirection());

        Exam created = examRepository.findAll().stream()
                .filter(e -> e.getTitle().equals(title) && e.getDeletedAt() == null)
                .findFirst()
                .orElseThrow();
        assertThat(created.getStatus()).isEqualTo(ExamStatus.DRAFT);

        String editUrl = "/teacher/exams/" + created.getId() + "/edit";
        String step2Url = "/teacher/exams/" + created.getId() + "/wizard/step2";
        String pickerUrl = "/teacher/exams/" + created.getId() + "/wizard/question-picker";
        String questionsUrl = "/teacher/exams/" + created.getId() + "/wizard/questions";
        String publishUrl = "/teacher/exams/" + created.getId() + "/wizard/publish";

        // Step 2: load schedule form and save rules
        mvc.perform(get(editUrl).param("step", "2").cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Window Start")));

        Instant start = clock.instant().plus(Duration.ofHours(2));
        Instant end = start.plus(Duration.ofHours(3));
        String startStr = utcInput(start);
        String endStr = utcInput(end);

        mvc.perform(post(step2Url)
                        .param("windowStart", startStr)
                        .param("windowEnd", endStr)
                        .param("durationMinutes", "90")
                        .param("passingMarks", "2.00")
                        .param("maxAttempts", "2")
                        .param("shuffleQuestions", "true")
                        .param("resultVisibility", ResultVisibility.FULL_BREAKDOWN.name())
                        .param("accessCode", "QUIZ42")
                        .param("version", String.valueOf(created.getVersion()))
                        .with(csrf())
                        .cookie(teacherCookie))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(editUrl + "?step=3"));

        // Step 3: HTMX question-picker search, add 2 questions, save marks override
        mvc.perform(get(pickerUrl).param("q", "binary search").cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(q1.stem())));

        mvc.perform(post(questionsUrl)
                        .param("action", "add")
                        .param("addQuestionId", q1.id().toString())
                        .with(csrf())
                        .cookie(teacherCookie))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(editUrl + "?step=3"));

        mvc.perform(post(questionsUrl)
                        .param("action", "add")
                        .param("addQuestionId", q2.id().toString())
                        .with(csrf())
                        .cookie(teacherCookie))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(editUrl + "?step=3"));

        mvc.perform(post(questionsUrl)
                        .param("action", "save")
                        .param("questionIds", q1.id().toString(), q2.id().toString())
                        .param("marks", "3.00", "2.00")
                        .with(csrf())
                        .cookie(teacherCookie))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(editUrl + "?step=3"));

        ExamDetail withQuestions = examService.getDetail(created.getId(), teacherAuth);
        assertThat(withQuestions.totalMarks()).isEqualByComparingTo("5.00");
        assertThat(withQuestions.questions()).hasSize(2);

        // Step 4: readiness checklist and publish freeze
        mvc.perform(get(editUrl).param("step", "4").cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Readiness Checklist")))
                .andExpect(content().string(containsString("PASS")));

        mvc.perform(post(publishUrl).with(csrf()).cookie(teacherCookie))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/exams/" + created.getId()));

        ExamDetail published = examService.getDetail(created.getId(), teacherAuth);
        assertThat(published.status()).isEqualTo(ExamStatus.PUBLISHED);
        assertThat(published.questions()).hasSize(2);

        // Published exam wizard is read-only and blocks question mutation
        mvc.perform(get(editUrl).param("step", "1").cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("read-only")));

        mvc.perform(post(questionsUrl)
                        .param("action", "remove")
                        .param("removeQuestionId", q1.id().toString())
                        .with(csrf())
                        .cookie(teacherCookie))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(editUrl + "?step=3"))
                .andExpect(flash().attributeExists("errorMessage"));
    }

    private QuestionResponse createMcq(AuthenticatedUser auth, Long subjectId, String stem) {
        return questionService.create(
                new QuestionRequest(
                        QuestionType.MCQ,
                        subjectId,
                        null,
                        Difficulty.MEDIUM,
                        stem,
                        null,
                        new BigDecimal("1.00"),
                        List.of(),
                        List.of(
                                new QuestionOptionRequest("Option A", true),
                                new QuestionOptionRequest("Option B", false)),
                        null,
                        null,
                        null,
                        null),
                auth);
    }

    private static String utcInput(Instant instant) {
        String iso = LocalDateTime.ofInstant(instant, ZoneOffset.UTC).toString();
        return iso.substring(0, 16);
    }

    private Cookie accessCookie(User user) {
        String token = tokens.rawFor(user.getId(), user.getEmail(), user.getFullName(), user.getRole());
        return new Cookie(CookieOrHeaderBearerTokenResolver.ACCESS_COOKIE_NAME, token);
    }

    private User saveUser(Role role) {
        String email = role.name().toLowerCase() + "-" + UUID.randomUUID() + "@examforge.local";
        User user = new User(email, "hashed", role.name() + " User", role, UserStatus.ACTIVE, null, null);
        user.touchCreated(clock.instant());
        return userRepository.save(user);
    }
}
