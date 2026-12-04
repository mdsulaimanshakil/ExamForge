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
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

class QuestionWebControllerIT extends AbstractIntegrationTest {

    @Autowired
    UserRepository userRepository;

    @Autowired
    SubjectRepository subjectRepository;

    @Autowired
    QuestionRepository questionRepository;

    @Test
    void ui07_teacherQuestionBankLifecycleAndStudentForbidden() throws Exception {
        User teacher = saveUser(Role.TEACHER);
        User student = saveUser(Role.STUDENT);

        String code = "QBK" + UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Subject subject = new Subject(code, "Compilers", null, teacher.getId());
        subject.touchCreated(clock.instant());
        subject = subjectRepository.save(subject);

        Cookie teacherCookie = accessCookie(teacher);
        Cookie studentCookie = accessCookie(student);

        // STUDENT receives 403 (and /403 redirect for HTML browser requests)
        mvc.perform(get("/teacher/questions").cookie(studentCookie)).andExpect(status().isForbidden());
        mvc.perform(get("/teacher/questions")
                        .cookie(studentCookie)
                        .header(HttpHeaders.ACCEPT, MediaType.TEXT_HTML_VALUE))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/403"));

        // TEACHER opens list & new editor
        mvc.perform(get("/teacher/questions").cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("Question bank")));

        mvc.perform(get("/teacher/questions/new").cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Live student preview")));

        // TEACHER creates MCQ & NUMERIC questions
        String mcqStem = "What is **LL(1)** parsing? <script>alert(1)</script> " + UUID.randomUUID();
        mvc.perform(post("/teacher/questions")
                        .with(csrf())
                        .cookie(teacherCookie)
                        .param("type", "MCQ")
                        .param("subjectId", subject.getId().toString())
                        .param("difficulty", "MEDIUM")
                        .param("defaultMarks", "2.00")
                        .param("stem", mcqStem)
                        .param("tagsText", "parsing, compilers")
                        .param("options[0].content", "Top-down")
                        .param("options[0].correct", "true")
                        .param("options[1].content", "Bottom-up")
                        .param("options[1].correct", "false"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/questions"));

        String numStem = "How many tokens in `int x = 1;`? " + UUID.randomUUID();
        mvc.perform(post("/teacher/questions")
                        .with(csrf())
                        .cookie(teacherCookie)
                        .param("type", "NUMERIC")
                        .param("subjectId", subject.getId().toString())
                        .param("difficulty", "HARD")
                        .param("defaultMarks", "1.00")
                        .param("stem", numStem)
                        .param("numericAnswer", "5")
                        .param("numericTolerance", "0"))
                .andExpect(status().is3xxRedirection());

        List<Question> created = questionRepository.findAll().stream()
                .filter(q -> q.getSubjectId().equals(subject.getId()))
                .toList();
        assertThat(created).hasSize(2);

        Question mcq = created.stream()
                .filter(q -> q.getType() == QuestionType.MCQ)
                .findFirst()
                .orElseThrow();

        // Preview renders sanitized Markdown without <script>
        mvc.perform(get("/teacher/questions/" + mcq.getId() + "/preview").cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<strong>LL(1)</strong>")))
                .andExpect(content().string(not(containsString("<script>"))));

        // Filter by type=NUMERIC and difficulty=HARD
        mvc.perform(get("/teacher/questions")
                        .cookie(teacherCookie)
                        .param("subjectId", subject.getId().toString())
                        .param("type", "NUMERIC")
                        .param("difficulty", "HARD"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("How many tokens")))
                .andExpect(content().string(not(containsString("LL(1)"))));

        // Duplicate, soft-delete, and restore
        mvc.perform(post("/teacher/questions/" + mcq.getId() + "/duplicate")
                        .with(csrf())
                        .cookie(teacherCookie))
                .andExpect(status().is3xxRedirection());

        long countAfterDup = questionRepository.findAll().stream()
                .filter(q -> q.getSubjectId().equals(subject.getId()) && q.getDeletedAt() == null)
                .count();
        assertThat(countAfterDup).isEqualTo(3);

        mvc.perform(post("/teacher/questions/" + mcq.getId() + "/delete")
                        .with(csrf())
                        .cookie(teacherCookie))
                .andExpect(status().is3xxRedirection());
        assertThat(questionRepository.findByIdAndDeletedAtIsNull(mcq.getId())).isEmpty();

        mvc.perform(post("/teacher/questions/" + mcq.getId() + "/restore")
                        .with(csrf())
                        .cookie(teacherCookie))
                .andExpect(status().is3xxRedirection());
        assertThat(questionRepository.findByIdAndDeletedAtIsNull(mcq.getId())).isPresent();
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
