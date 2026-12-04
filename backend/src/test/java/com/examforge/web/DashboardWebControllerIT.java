package com.examforge.web;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.question.dto.QuestionOptionRequest;
import com.examforge.question.dto.QuestionRequest;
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
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

class DashboardWebControllerIT extends AbstractIntegrationTest {

    @Autowired
    UserRepository userRepository;

    @Autowired
    SubjectRepository subjectRepository;

    @Autowired
    QuestionService questionService;

    @Test
    void roleDashboardsRenderKpisAndEnforceAccessGuards() throws Exception {
        User admin = saveUser(Role.ADMIN);
        User teacher = saveUser(Role.TEACHER);
        User student = saveUser(Role.STUDENT);

        String subCode = "DSH" + UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Subject subject = new Subject(subCode, "Networking", null, teacher.getId());
        subject.touchCreated(clock.instant());
        Long subjectId = subjectRepository.save(subject).getId();

        AuthenticatedUser teacherAuth = new AuthenticatedUser(teacher.getId(), teacher.getEmail(), Role.TEACHER);
        questionService.create(
                new QuestionRequest(
                        QuestionType.MCQ,
                        subjectId,
                        null,
                        Difficulty.EASY,
                        "What layer is TCP?",
                        null,
                        new BigDecimal("1.00"),
                        List.of(),
                        List.of(
                                new QuestionOptionRequest("Transport", true),
                                new QuestionOptionRequest("Network", false)),
                        null,
                        null,
                        null,
                        null),
                teacherAuth);

        Cookie adminCookie = accessCookie(admin);
        Cookie teacherCookie = accessCookie(teacher);
        Cookie studentCookie = accessCookie(student);

        // Role dashboards load 200 with KPI panels
        mvc.perform(get("/admin").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Admin Dashboard")))
                .andExpect(content().string(containsString("Total Users")));

        mvc.perform(get("/teacher").cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Teacher Dashboard")))
                .andExpect(content().string(containsString("Question Bank")));

        mvc.perform(get("/student").cookie(studentCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Student Dashboard")))
                .andExpect(content().string(containsString("Available Exams")));

        // Cross-role guards
        mvc.perform(get("/admin").cookie(studentCookie)).andExpect(status().isForbidden());
        mvc.perform(get("/teacher").cookie(studentCookie)).andExpect(status().isForbidden());
        mvc.perform(get("/admin").cookie(teacherCookie)).andExpect(status().isForbidden());
        mvc.perform(get("/admin").cookie(studentCookie).header(HttpHeaders.ACCEPT, MediaType.TEXT_HTML_VALUE))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/403"));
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

