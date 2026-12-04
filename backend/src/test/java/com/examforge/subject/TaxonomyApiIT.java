package com.examforge.subject;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.question.Difficulty;
import com.examforge.question.Question;
import com.examforge.question.QuestionRepository;
import com.examforge.question.QuestionType;
import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class TaxonomyApiIT extends AbstractIntegrationTest {

    @Autowired
    UserRepository userRepository;

    @Autowired
    SubjectRepository subjectRepository;

    @Autowired
    TagRepository tagRepository;

    @Autowired
    QuestionRepository questionRepository;

    @Test
    void tax01_createSubjectAndDuplicateCodeReturns409AndUpdateChecksVersion() throws Exception {
        User teacher = saveUser(Role.TEACHER);
        String bearer = tokens.bearerFor(teacher.getId(), teacher.getEmail(), Role.TEACHER);
        String code = "CS-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();

        MvcResult created = mvc.perform(post("/api/v1/subjects")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"name\":\"Algorithms\",\"description\":\"Core\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.version").value(0))
                .andReturn();

        Long subjectId = subjectRepository
                .findByCodeIgnoreCaseAndDeletedAtIsNull(code)
                .orElseThrow()
                .getId();
        assertThat(created.getResponse().getHeader(HttpHeaders.LOCATION)).endsWith("/api/v1/subjects/" + subjectId);

        // Case-insensitive duplicate code -> 409 DUPLICATE_RESOURCE
        mvc.perform(post("/api/v1/subjects")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code.toLowerCase() + "\",\"name\":\"Dup\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));

        // Optimistic locking stale version -> 409 STALE_VERSION
        mvc.perform(put("/api/v1/subjects/" + subjectId)
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"name\":\"Updated\",\"version\":99}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));
    }

    @Test
    void tax02_studentForbiddenAndUnauthenticatedUnauthorized() throws Exception {
        mvc.perform(post("/api/v1/subjects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"MATH101\",\"name\":\"Calculus\"}"))
                .andExpect(status().isUnauthorized());

        User student = saveUser(Role.STUDENT);
        String studentBearer = tokens.bearerFor(student.getId(), student.getEmail(), Role.STUDENT);
        mvc.perform(post("/api/v1/subjects")
                        .header(HttpHeaders.AUTHORIZATION, studentBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"MATH101\",\"name\":\"Calculus\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void tax03_deleteReferencedSubjectReturns409InvalidState() throws Exception {
        User teacher = saveUser(Role.TEACHER);
        String bearer = tokens.bearerFor(teacher.getId(), teacher.getEmail(), Role.TEACHER);
        String code = "REF" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();

        Subject subject = new Subject(code, "Operating Systems", null, teacher.getId());
        subject.touchCreated(clock.instant());
        subject = subjectRepository.save(subject);

        Question question = new Question(
                subject.getId(),
                null,
                QuestionType.SHORT_ANSWER,
                Difficulty.EASY,
                "Define a process.",
                null,
                new BigDecimal("2.00"),
                null,
                null,
                null,
                teacher.getId());
        question.touchCreated(clock.instant());
        questionRepository.save(question);

        mvc.perform(delete("/api/v1/subjects/" + subject.getId()).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE"));
    }

    @Test
    void tax04_duplicateTopicWithinSameSubjectReturns409() throws Exception {
        User teacher = saveUser(Role.TEACHER);
        String bearer = tokens.bearerFor(teacher.getId(), teacher.getEmail(), Role.TEACHER);
        String code = "TOP" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();

        Subject subject = new Subject(code, "Discrete Math", null, teacher.getId());
        subject.touchCreated(clock.instant());
        subject = subjectRepository.save(subject);

        mvc.perform(post("/api/v1/subjects/" + subject.getId() + "/topics")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Graph Theory\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Graph Theory"));

        mvc.perform(post("/api/v1/subjects/" + subject.getId() + "/topics")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"graph theory\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
    }

    @Test
    void tax05_upsertTagStoresLowercaseOnce() throws Exception {
        User teacher = saveUser(Role.TEACHER);
        String bearer = tokens.bearerFor(teacher.getId(), teacher.getEmail(), Role.TEACHER);
        String rawTag = "Recursion-" + UUID.randomUUID().toString().substring(0, 6);

        mvc.perform(post("/api/v1/tags")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + rawTag + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(rawTag.toLowerCase()));

        mvc.perform(post("/api/v1/tags")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + rawTag.toUpperCase() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(rawTag.toLowerCase()));

        assertThat(tagRepository.findByNameIgnoreCase(rawTag)).isPresent();
        mvc.perform(get("/api/v1/tags")
                        .param("q", rawTag.substring(0, 6))
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == '" + rawTag.toLowerCase() + "')]").exists());
    }

    private User saveUser(Role role) {
        String email = role.name().toLowerCase() + "-" + UUID.randomUUID() + "@examforge.local";
        User user = new User(email, "hashed", role.name() + " User", role, UserStatus.ACTIVE, null, null);
        user.touchCreated(clock.instant());
        return userRepository.save(user);
    }
}

