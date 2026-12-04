package com.examforge.subject;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.security.CookieOrHeaderBearerTokenResolver;
import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

class SubjectWebControllerIT extends AbstractIntegrationTest {

    @Autowired
    UserRepository userRepository;

    @Test
    void teacherRendersSubjectsPageAndCanManageSubjectsWhileStudentGets403() throws Exception {
        User teacher = saveUser(Role.TEACHER);
        User student = saveUser(Role.STUDENT);

        Cookie teacherCookie = new Cookie(
                CookieOrHeaderBearerTokenResolver.ACCESS_COOKIE_NAME,
                tokens.rawFor(teacher.getId(), teacher.getEmail(), teacher.getFullName(), Role.TEACHER));
        Cookie studentCookie = new Cookie(
                CookieOrHeaderBearerTokenResolver.ACCESS_COOKIE_NAME,
                tokens.rawFor(student.getId(), student.getEmail(), student.getFullName(), Role.STUDENT));

        mvc.perform(get("/teacher/subjects").cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("Subjects &amp; topics")));

        mvc.perform(get("/teacher/subjects").cookie(studentCookie))
                .andExpect(status().isForbidden());

        mvc.perform(get("/teacher/subjects")
                        .cookie(studentCookie)
                        .header(HttpHeaders.ACCEPT, MediaType.TEXT_HTML_VALUE))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/403"));

        String code = "WEB" + UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        mvc.perform(post("/teacher/subjects")
                        .with(csrf())
                        .cookie(teacherCookie)
                        .param("code", code)
                        .param("name", "Databases"))
                .andExpect(status().is3xxRedirection());

        mvc.perform(get("/teacher/subjects").cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(code)))
                .andExpect(content().string(containsString("Databases")));
    }

    private User saveUser(Role role) {
        String email = role.name().toLowerCase() + "-" + UUID.randomUUID() + "@examforge.local";
        User user = new User(email, "hashed", role.name() + " User", role, UserStatus.ACTIVE, null, null);
        user.touchCreated(clock.instant());
        return userRepository.save(user);
    }
}

