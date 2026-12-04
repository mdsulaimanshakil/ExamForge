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

import com.examforge.exam.Exam;
import com.examforge.exam.ExamRepository;
import com.examforge.exam.ExamStatus;
import com.examforge.exam.dto.ExamDtos.ExamDetail;
import com.examforge.exam.dto.ExamDtos.ExamQuestionItem;
import com.examforge.exam.dto.ExamDtos.ExamQuestionsRequest;
import com.examforge.exam.dto.ExamDtos.ExamRequest;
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
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

class ExamWebControllerIT extends AbstractIntegrationTest {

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
    void teacherManagesOwnExamsAdminHasOversightAndUnauthorizedRolesGet403() throws Exception {
        User admin = saveUser(Role.ADMIN);
        User teacher = saveUser(Role.TEACHER);
        User otherTeacher = saveUser(Role.TEACHER);
        User student = saveUser(Role.STUDENT);

        String subCode = "EXM" + UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Subject subject = new Subject(subCode, "Operating Systems", null, teacher.getId());
        subject.touchCreated(clock.instant());
        Long subjectId = subjectRepository.save(subject).getId();

        AuthenticatedUser teacherAuth = new AuthenticatedUser(teacher.getId(), teacher.getEmail(), Role.TEACHER);
        AuthenticatedUser otherAuth =
                new AuthenticatedUser(otherTeacher.getId(), otherTeacher.getEmail(), Role.TEACHER);

        QuestionResponse q = questionService.create(
                new QuestionRequest(
                        QuestionType.MCQ,
                        subjectId,
                        null,
                        Difficulty.EASY,
                        "What is a mutex?",
                        null,
                        new BigDecimal("2.00"),
                        List.of(),
                        List.of(
                                new QuestionOptionRequest("Mutual exclusion lock", true),
                                new QuestionOptionRequest("Disk scheduler", false)),
                        null,
                        null,
                        null,
                        null),
                teacherAuth);

        Instant start = clock.instant().plus(Duration.ofHours(2));
        Instant end = start.plus(Duration.ofHours(3));
        ExamDetail exam = examService.create(
                new ExamRequest(
                        "OS Midterm " + UUID.randomUUID(),
                        "Covers concurrency",
                        "Answer all questions",
                        subjectId,
                        start,
                        end,
                        60,
                        new BigDecimal("1.00"),
                        false,
                        false,
                        false,
                        BigDecimal.ZERO,
                        null,
                        1,
                        null,
                        null,
                        null),
                teacherAuth);
        examService.replaceQuestions(
                exam.id(),
                new ExamQuestionsRequest(List.of(new ExamQuestionItem(q.id(), new BigDecimal("2.00"))), exam.version()),
                teacherAuth);

        ExamDetail otherExam = examService.create(
                new ExamRequest(
                        "Other Teacher Quiz " + UUID.randomUUID(),
                        null,
                        null,
                        subjectId,
                        start,
                        end,
                        30,
                        BigDecimal.ZERO,
                        false,
                        false,
                        false,
                        BigDecimal.ZERO,
                        null,
                        1,
                        null,
                        null,
                        null),
                otherAuth);

        Cookie teacherCookie = accessCookie(teacher);
        Cookie adminCookie = accessCookie(admin);
        Cookie studentCookie = accessCookie(student);

        // Role guards: STUDENT -> 403, TEACHER on /admin/exams -> 403
        mvc.perform(get("/teacher/exams").cookie(studentCookie)).andExpect(status().isForbidden());
        mvc.perform(get("/admin/exams").cookie(studentCookie)).andExpect(status().isForbidden());
        mvc.perform(get("/admin/exams").cookie(teacherCookie)).andExpect(status().isForbidden());
        mvc.perform(get("/admin/exams")
                        .cookie(teacherCookie)
                        .header(HttpHeaders.ACCEPT, MediaType.TEXT_HTML_VALUE))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/403"));

        // TEACHER sees own exam on /teacher/exams, not other teacher's exam
        mvc.perform(get("/teacher/exams").cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(exam.title())))
                .andExpect(content().string(not(containsString(otherExam.title()))));

        // TEACHER views detail and questions tab, then publishes
        mvc.perform(get("/teacher/exams/" + exam.id()).cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(exam.title())));

        mvc.perform(post("/teacher/exams/" + exam.id() + "/publish")
                        .with(csrf())
                        .cookie(teacherCookie))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/exams/" + exam.id()));

        Exam published = examRepository.findByIdAndDeletedAtIsNull(exam.id()).orElseThrow();
        assertThat(published.getStatus()).isEqualTo(ExamStatus.PUBLISHED);

        // TEACHER views frozen questions tab
        mvc.perform(get("/teacher/exams/" + exam.id()).param("tab", "questions").cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("immutable snapshots")));

        // TEACHER duplicates published exam -> creates Copy of ... DRAFT, then deletes copy
        mvc.perform(post("/teacher/exams/" + exam.id() + "/duplicate")
                        .with(csrf())
                        .cookie(teacherCookie))
                .andExpect(status().is3xxRedirection());

        Exam copy = examRepository.findAll().stream()
                .filter(e -> e.getTitle().equals("Copy of " + exam.title()) && e.getDeletedAt() == null)
                .findFirst()
                .orElseThrow();
        assertThat(copy.getStatus()).isEqualTo(ExamStatus.DRAFT);

        mvc.perform(post("/teacher/exams/" + copy.getId() + "/delete")
                        .with(csrf())
                        .cookie(teacherCookie))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/exams"));
        assertThat(examRepository.findByIdAndDeletedAtIsNull(copy.getId())).isEmpty();

        // ADMIN accesses /admin/exams and sees both teachers' exams with owner names
        mvc.perform(get("/admin/exams").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(exam.title())))
                .andExpect(content().string(containsString(otherExam.title())));

        mvc.perform(get("/admin/exams/" + otherExam.id()).cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(otherExam.title())));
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

