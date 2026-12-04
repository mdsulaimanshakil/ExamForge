package com.examforge.exam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.common.event.AuditEvent;
import com.examforge.common.event.ExamCancelledEvent;
import com.examforge.common.event.ExamPublishedEvent;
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
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.json.JsonMapper;

@RecordApplicationEvents
class ExamPublishAndLifecycleIT extends AbstractIntegrationTest {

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
    ApplicationEvents events;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void publishSnapshotsPostPublishEditDuplicateArchiveCancelAndSnapshotIsolation() throws Exception {
        clock.set(Instant.parse("2026-12-01T08:00:00Z"));
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User teacher = createUser("pub-" + suffix + "@examforge.local", Role.TEACHER);
        User student = createUser("stu-" + suffix + "@examforge.local", Role.STUDENT);
        Subject subject =
                subjectRepository.save(new Subject("PB" + suffix.toUpperCase(), "Publish CS", null, teacher.getId()));

        Question mcq = new Question(
                subject.getId(),
                null,
                QuestionType.MCQ,
                Difficulty.MEDIUM,
                "Original stem?",
                "Original explanation",
                new BigDecimal("2.00"),
                null,
                null,
                null,
                teacher.getId());
        mcq.addOption(new QuestionOption(1, "Original A", true));
        mcq.addOption(new QuestionOption(2, "Original B", false));
        mcq = questionRepository.saveAndFlush(mcq);

        Question numeric = questionRepository.saveAndFlush(new Question(
                subject.getId(),
                null,
                QuestionType.NUMERIC,
                Difficulty.EASY,
                "2 + 2?",
                null,
                new BigDecimal("3.00"),
                new BigDecimal("4.000000"),
                new BigDecimal("0.000000"),
                null,
                teacher.getId()));

        // Create draft with duration > window (120 min in 60 min window)
        MvcResult createRes = mvc.perform(post("/api/v1/exams")
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Final %s",
                                  "description": "Initial desc",
                                  "instructions": "Initial instr",
                                  "subjectId": %d,
                                  "windowStart": "2026-12-01T10:00:00Z",
                                  "windowEnd": "2026-12-01T11:00:00Z",
                                  "durationMinutes": 120,
                                  "passingMarks": 2.00
                                }
                                """.formatted(suffix, subject.getId())))
                .andExpect(status().isCreated())
                .andReturn();
        long examId = jsonMapper
                .readTree(createRes.getResponse().getContentAsString())
                .get("id")
                .asLong();

        // EXM-04: Publish with 0 questions -> 409 INVALID_STATE
        mvc.perform(post("/api/v1/exams/{id}/publish", examId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE"));

        // Assign 2 questions
        mvc.perform(put("/api/v1/exams/{id}/questions", examId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "version": 0,
                                  "items": [
                                    {"questionId": %d},
                                    {"questionId": %d}
                                  ]
                                }
                                """.formatted(mcq.getId(), numeric.getId())))
                .andExpect(status().isOk());

        // EXM-03: Duration (120) > window (60) -> 409 INVALID_STATE
        mvc.perform(post("/api/v1/exams/{id}/publish", examId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE"));

        // Fix duration to 45 min
        long v1 = examRepository.findById(examId).orElseThrow().getVersion();
        mvc.perform(put("/api/v1/exams/{id}", examId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Final %s",
                                  "description": "Initial desc",
                                  "instructions": "Initial instr",
                                  "subjectId": %d,
                                  "windowStart": "2026-12-01T10:00:00Z",
                                  "windowEnd": "2026-12-01T11:00:00Z",
                                  "durationMinutes": 45,
                                  "passingMarks": 2.00,
                                  "version": %d
                                }
                                """.formatted(suffix, subject.getId(), v1)))
                .andExpect(status().isOk());

        // EXM-06: Publish succeeds -> snapshots persisted, totalMarks=5.00, events emitted
        mvc.perform(post("/api/v1/exams/{id}/publish", examId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.totalMarks").value(5.0))
                .andExpect(jsonPath("$.publishedAt").isNotEmpty());

        List<ExamQuestion> publishedRows = examQuestionRepository.findByExamIdOrderByPositionAsc(examId);
        assertThat(publishedRows).hasSize(2);
        assertThat(publishedRows.get(0).getSnapshot()).isNotNull();
        assertThat(publishedRows.get(0).getSnapshot().stem()).isEqualTo("Original stem?");
        assertThat(publishedRows.get(0).getSnapshot().options()).hasSize(2);
        assertThat(publishedRows.get(1).getSnapshot().numericAnswer()).isEqualByComparingTo("4");
        assertThat(events.stream(ExamPublishedEvent.class)
                        .filter(e -> e.examId().equals(examId))
                        .count())
                .isEqualTo(1);
        assertThat(events.stream(AuditEvent.class)
                        .filter(e -> "EXAM_PUBLISHED".equals(e.action())
                                && e.entityId().equals(String.valueOf(examId)))
                        .count())
                .isEqualTo(1);

        // QB-12: Mutate source MCQ stem & option via Question Bank API after publish -> exam detail keeps snapshot
        mvc.perform(put("/api/v1/questions/{id}", mcq.getId())
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "type": "MCQ",
                                  "subjectId": %d,
                                  "difficulty": "MEDIUM",
                                  "stem": "MUTATED STEM",
                                  "defaultMarks": 2.00,
                                  "options": [
                                    {"content": "MUTATED OPTION", "correct": true},
                                    {"content": "Original B", "correct": false}
                                  ],
                                  "version": %d
                                }
                                """.formatted(subject.getId(), mcq.getVersion())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stem").value("MUTATED STEM"));

        mvc.perform(get("/api/v1/exams/{id}", examId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questions[0].stem").value("Original stem?"))
                .andExpect(jsonPath("$.questions[0].options[0].content").value("Original A"));

        // EXM-07: Changing duration or questions or deleting PUBLISHED exam -> 409 INVALID_STATE
        long vPub = examRepository.findById(examId).orElseThrow().getVersion();
        mvc.perform(put("/api/v1/exams/{id}", examId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Final %s",
                                  "subjectId": %d,
                                  "durationMinutes": 30,
                                  "version": %d
                                }
                                """.formatted(suffix, subject.getId(), vPub)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE"));

        mvc.perform(put("/api/v1/exams/{id}/questions", examId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + vPub + ",\"items\":[{\"questionId\":" + mcq.getId() + "}]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE"));

        mvc.perform(delete("/api/v1/exams/{id}", examId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE"));

        // EXM-08: Extend windowEnd + update description -> 200; shorten windowEnd -> 409
        mvc.perform(put("/api/v1/exams/{id}", examId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Final %s",
                                  "description": "Updated desc",
                                  "instructions": "Updated instr",
                                  "subjectId": %d,
                                  "windowEnd": "2026-12-01T12:00:00Z",
                                  "version": %d
                                }
                                """.formatted(suffix, subject.getId(), vPub)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Updated desc"))
                .andExpect(jsonPath("$.windowEnd").value("2026-12-01T12:00:00Z"));

        long vExt = examRepository.findById(examId).orElseThrow().getVersion();
        mvc.perform(put("/api/v1/exams/{id}", examId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Final %s",
                                  "subjectId": %d,
                                  "windowEnd": "2026-12-01T11:30:00Z",
                                  "version": %d
                                }
                                """.formatted(suffix, subject.getId(), vExt)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE"));

        // EXM-11: Duplicate published exam -> 201 DRAFT "Copy of ..." with null snapshots
        MvcResult dupRes = mvc.perform(post("/api/v1/exams/{id}/duplicate", examId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.title").value("Copy of Final " + suffix))
                .andReturn();
        long dupId = jsonMapper
                .readTree(dupRes.getResponse().getContentAsString())
                .get("id")
                .asLong();
        List<ExamQuestion> dupRows = examQuestionRepository.findByExamIdOrderByPositionAsc(dupId);
        assertThat(dupRows).hasSize(2);
        assertThat(dupRows).allMatch(eq -> eq.getSnapshot() == null);

        // EXM-10: Archive before windowEnd -> 409; after windowEnd -> 200 ARCHIVED; soft delete -> 204
        mvc.perform(post("/api/v1/exams/{id}/archive", examId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE"));

        clock.advance(Duration.ofHours(5)); // 13:00Z > 12:00Z windowEnd
        mvc.perform(post("/api/v1/exams/{id}/archive", examId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));

        mvc.perform(delete("/api/v1/exams/{id}", examId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId())))
                .andExpect(status().isNoContent());

        // EXM-09: Cancel published exam voids IN_PROGRESS attempts & emits ExamCancelledEvent
        clock.set(Instant.parse("2026-12-01T08:00:00Z"));
        mvc.perform(post("/api/v1/exams/{id}/publish", dupId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId())))
                .andExpect(status().isOk());

        ExamAttempt openAttempt = examAttemptRepository.saveAndFlush(new ExamAttempt(
                dupId,
                student.getId(),
                1,
                Instant.parse("2026-12-01T10:05:00Z"),
                Instant.parse("2026-12-01T10:50:00Z"),
                42L,
                List.of(dupRows.get(0).getId()),
                "127.0.0.1",
                "test"));

        clock.set(Instant.parse("2026-12-01T10:15:00Z")); // inside window
        mvc.perform(post("/api/v1/exams/{id}/cancel", dupId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Power outage\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertThat(examAttemptRepository
                        .findById(openAttempt.getId())
                        .orElseThrow()
                        .getStatus())
                .isEqualTo(AttemptStatus.VOIDED);
        assertThat(events.stream(ExamCancelledEvent.class)
                        .filter(e -> e.examId().equals(dupId) && "Power outage".equals(e.reason()))
                        .count())
                .isEqualTo(1);

        // Archive from CANCELLED succeeds
        mvc.perform(post("/api/v1/exams/{id}/archive", dupId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacher.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));
    }

    private User createUser(String email, Role role) {
        return userRepository.save(new User(email, "$2a$10$hash", role.name(), role, UserStatus.ACTIVE, null, null));
    }
}
