package com.examforge.exam;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.question.Difficulty;
import com.examforge.question.Question;
import com.examforge.question.QuestionOption;
import com.examforge.question.QuestionRepository;
import com.examforge.question.QuestionType;
import com.examforge.subject.Subject;
import com.examforge.subject.SubjectRepository;
import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.json.JsonMapper;

class ExamDraftAndQuestionsIT extends AbstractIntegrationTest {

    @Autowired
    UserRepository userRepository;

    @Autowired
    SubjectRepository subjectRepository;

    @Autowired
    QuestionRepository questionRepository;

    @Autowired
    ExamRepository examRepository;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void draftCrudValidationQuestionAssignmentTotalsVisibilityAndOwnership() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User teacherA = createUser("ea-" + suffix + "@examforge.local", Role.TEACHER);
        User teacherB = createUser("eb-" + suffix + "@examforge.local", Role.TEACHER);
        User admin = createUser("eadm-" + suffix + "@examforge.local", Role.ADMIN);
        User student = createUser("estu-" + suffix + "@examforge.local", Role.STUDENT);

        Subject subject =
                subjectRepository.save(new Subject("EX" + suffix.toUpperCase(), "Exams CS", null, teacherA.getId()));
        Question q1 = createMcq(subject.getId(), teacherA.getId(), "Q1?", new BigDecimal("2.00"));
        Question q2 = createMcq(subject.getId(), teacherA.getId(), "Q2?", new BigDecimal("3.00"));

        // Student forbidden
        mvc.perform(post("/api/v1/exams")
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(student.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Hack\",\"subjectId\":" + subject.getId() + "}"))
                .andExpect(status().isForbidden());

        // EXM-02: windowEnd <= windowStart -> 400
        mvc.perform(post("/api/v1/exams")
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Bad Window",
                                  "subjectId": %d,
                                  "windowStart": "2026-12-01T12:00:00Z",
                                  "windowEnd": "2026-12-01T11:00:00Z"
                                }
                                """.formatted(subject.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("windowEnd"));

        // EXM-01: Create minimal draft -> 201 DRAFT
        MvcResult createRes = mvc.perform(post("/api/v1/exams")
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Midterm %s",
                                  "subjectId": %d,
                                  "durationMinutes": 60,
                                  "passingMarks": 4.00,
                                  "windowStart": "2026-12-01T10:00:00Z",
                                  "windowEnd": "2026-12-01T12:00:00Z"
                                }
                                """.formatted(suffix, subject.getId())))
                .andExpect(status().isCreated())
                .andExpect(header().exists(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.totalMarks").value(0.0))
                .andReturn();
        long examAId = jsonMapper
                .readTree(createRes.getResponse().getContentAsString())
                .get("id")
                .asLong();

        // Teacher B creates their own draft
        mvc.perform(post("/api/v1/exams")
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherB.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Other " + suffix + "\",\"subjectId\":" + subject.getId() + "}"))
                .andExpect(status().isCreated());

        // EXM-12: Teacher A sees only own; Admin sees both
        mvc.perform(get("/api/v1/exams")
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId()))
                        .param("subjectId", String.valueOf(subject.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mvc.perform(get("/api/v1/exams")
                        .header(HttpHeaders.AUTHORIZATION, tokens.admin(admin.getId()))
                        .param("subjectId", String.valueOf(subject.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        // SEC-06: Teacher B cannot update Teacher A's exam -> 403
        mvc.perform(put("/api/v1/exams/{id}", examAId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherB.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Hijack\",\"subjectId\":" + subject.getId() + ",\"version\":0}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // EXM-05: Replace questions with marks override -> totalMarks = 2.50 + 3.00 = 5.50
        mvc.perform(put("/api/v1/exams/{id}/questions", examAId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "version": 0,
                                  "items": [
                                    {"questionId": %d, "marks": 2.50},
                                    {"questionId": %d}
                                  ]
                                }
                                """.formatted(q1.getId(), q2.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalMarks").value(5.5))
                .andExpect(jsonPath("$.questions", hasSize(2)))
                .andExpect(jsonPath("$.questions[0].position").value(1))
                .andExpect(jsonPath("$.questions[1].marks").value(3.0));

        // EXM-05: Passing marks > totalMarks (6.00 > 5.50) -> 400
        long nextVersion = examRepository.findById(examAId).orElseThrow().getVersion();
        mvc.perform(put("/api/v1/exams/{id}", examAId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Midterm %s",
                                  "subjectId": %d,
                                  "passingMarks": 6.00,
                                  "version": %d
                                }
                                """.formatted(suffix, subject.getId(), nextVersion)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("passingMarks"));

        // EXM-13: Derived UPCOMING / LIVE / ENDED via MutableClock
        Exam published = examRepository.findById(examAId).orElseThrow();
        published.setStatus(ExamStatus.PUBLISHED);
        examRepository.saveAndFlush(published);

        clock.set(Instant.parse("2026-12-01T09:00:00Z"));
        mvc.perform(get("/api/v1/exams/{id}", examAId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availability").value("UPCOMING"));

        clock.advance(Duration.ofHours(2));
        mvc.perform(get("/api/v1/exams/{id}", examAId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availability").value("LIVE"));

        clock.advance(Duration.ofHours(2));
        mvc.perform(get("/api/v1/exams/{id}", examAId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availability").value("ENDED"));
    }

    private User createUser(String email, Role role) {
        return userRepository.save(new User(email, "$2a$10$hash", role.name(), role, UserStatus.ACTIVE, null, null));
    }

    private Question createMcq(Long subjectId, Long teacherId, String stem, BigDecimal marks) {
        Question q = new Question(
                subjectId, null, QuestionType.MCQ, Difficulty.MEDIUM, stem, null, marks, null, null, null, teacherId);
        q.addOption(new QuestionOption(1, "A", true));
        q.addOption(new QuestionOption(2, "B", false));
        return questionRepository.saveAndFlush(q);
    }
}
