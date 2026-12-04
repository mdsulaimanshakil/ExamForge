package com.examforge.question;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.subject.Subject;
import com.examforge.subject.SubjectRepository;
import com.examforge.subject.Topic;
import com.examforge.subject.TopicRepository;
import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class QuestionBankIT extends AbstractIntegrationTest {

    @Autowired
    UserRepository userRepository;

    @Autowired
    SubjectRepository subjectRepository;

    @Autowired
    TopicRepository topicRepository;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void createSearchFilterSortOwnershipStaleVersionDeleteRestoreAndDuplicate() throws Exception {
        String tagSuffix = UUID.randomUUID().toString().substring(0, 8);
        User teacherA = createUser("ta-" + tagSuffix + "@examforge.local", Role.TEACHER);
        User teacherB = createUser("tb-" + tagSuffix + "@examforge.local", Role.TEACHER);
        User admin = createUser("adm-" + tagSuffix + "@examforge.local", Role.ADMIN);
        User student = createUser("stu-" + tagSuffix + "@examforge.local", Role.STUDENT);

        Subject subject1 = subjectRepository.save(
                new Subject("S1" + tagSuffix.toUpperCase(), "Algorithms", null, teacherA.getId()));
        Subject subject2 =
                subjectRepository.save(new Subject("S2" + tagSuffix.toUpperCase(), "Networks", null, teacherA.getId()));
        Topic topic1 = topicRepository.save(new Topic(subject1.getId(), "Searching", clock.instant()));
        Topic topic2 = topicRepository.save(new Topic(subject2.getId(), "TCP/IP", clock.instant()));

        // SEC-04: Student cannot create question
        mvc.perform(post("/api/v1/questions")
                        .header(HttpHeaders.AUTHORIZATION, tokens.student(student.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mcqJson(
                                subject1.getId(),
                                topic1.getId(),
                                "Binary search complexity?",
                                "1.00",
                                "search-" + tagSuffix,
                                null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // QB-01: Valid MCQ with 4 options, 1 correct -> 201
        MvcResult createRes = mvc.perform(post("/api/v1/questions")
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mcqJson(
                                subject1.getId(),
                                topic1.getId(),
                                "Binary search complexity?",
                                "2.00",
                                "Search-" + tagSuffix,
                                null)))
                .andExpect(status().isCreated())
                .andExpect(header().exists(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.type").value("MCQ"))
                .andExpect(jsonPath("$.options", hasSize(4)))
                .andExpect(jsonPath("$.tags", containsInAnyOrder("search-" + tagSuffix)))
                .andExpect(jsonPath("$.version").value(0))
                .andReturn();
        JsonNode createdNode = jsonMapper.readTree(createRes.getResponse().getContentAsString());
        long q1Id = createdNode.get("id").asLong();

        // QB-06: Topic from another subject -> 400 VALIDATION_FAILED
        mvc.perform(post("/api/v1/questions")
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mcqJson(
                                subject1.getId(), topic2.getId(), "Wrong topic?", "1.00", "net-" + tagSuffix, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("topicId"));

        // Seed 2 more questions for QB-07 search + pagination + sort
        mvc.perform(post("/api/v1/questions")
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mcqJson(
                                subject1.getId(),
                                topic1.getId(),
                                "Binary search tree height?",
                                "1.00",
                                "search-" + tagSuffix,
                                null)))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/questions")
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mcqJson(
                                subject1.getId(),
                                topic1.getId(),
                                "Binary search invariant?",
                                "3.00",
                                "search-" + tagSuffix,
                                null)))
                .andExpect(status().isCreated());

        // QB-07: Combined filters + page 1 size 2 + sort=defaultMarks,asc
        mvc.perform(get("/api/v1/questions")
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId()))
                        .param("q", "binary search")
                        .param("subjectId", String.valueOf(subject1.getId()))
                        .param("type", "MCQ")
                        .param("difficulty", "MEDIUM")
                        .param("tag", "search-" + tagSuffix)
                        .param("page", "1")
                        .param("size", "2")
                        .param("sort", "defaultMarks,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].defaultMarks").value(3.0));

        // QB-08: Disallowed sort field -> 400 INVALID_SORT
        mvc.perform(get("/api/v1/questions")
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId()))
                        .param("sort", "passwordHash,asc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SORT"));

        // QB-09: Teacher B cannot edit Teacher A's question -> 403
        mvc.perform(put("/api/v1/questions/{id}", q1Id)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherB.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mcqJson(
                                subject1.getId(), topic1.getId(), "Hijacked?", "2.00", "search-" + tagSuffix, 0L)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // Valid update by owner increments version
        mvc.perform(put("/api/v1/questions/{id}", q1Id)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mcqJson(
                                subject1.getId(),
                                topic1.getId(),
                                "Binary search updated?",
                                "2.50",
                                "search-" + tagSuffix,
                                0L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));

        // QB-10: Stale version 0 -> 409 STALE_VERSION
        mvc.perform(put("/api/v1/questions/{id}", q1Id)
                        .header(HttpHeaders.AUTHORIZATION, tokens.admin(admin.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mcqJson(
                                subject1.getId(), topic1.getId(), "Stale edit", "2.50", "search-" + tagSuffix, 0L)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));

        // Duplicate -> 201 owned by caller (Teacher B)
        mvc.perform(post("/api/v1/questions/{id}/duplicate", q1Id)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherB.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdBy").value(teacherB.getId()))
                .andExpect(jsonPath("$.options", hasSize(4)));

        // QB-11: Soft delete -> hidden from default list -> visible in deleted=true -> restore -> visible again
        mvc.perform(delete("/api/v1/questions/{id}", q1Id)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId())))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/questions")
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId()))
                        .param("q", "Binary search updated?"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1)); // Only Teacher B's duplicate remains active

        mvc.perform(get("/api/v1/questions")
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId()))
                        .param("deleted", "true")
                        .param("q", "Binary search updated?"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(q1Id));

        mvc.perform(post("/api/v1/questions/{id}/restore", q1Id)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedAt").doesNotExist());

        mvc.perform(get("/api/v1/questions/{id}", q1Id)
                        .header(HttpHeaders.AUTHORIZATION, tokens.teacher(teacherA.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(q1Id));
    }

    private User createUser(String email, Role role) {
        return userRepository.save(new User(email, "$2a$10$hash", role.name(), role, UserStatus.ACTIVE, null, null));
    }

    private static String mcqJson(Long subjectId, Long topicId, String stem, String marks, String tag, Long version) {
        String versionField = version == null ? "" : ",\"version\":" + version;
        return """
                {
                  "type": "MCQ",
                  "subjectId": %d,
                  "topicId": %d,
                  "difficulty": "MEDIUM",
                  "stem": "%s",
                  "explanation": "Halves search space.",
                  "defaultMarks": %s,
                  "tags": ["%s"],
                  "options": [
                    {"content": "O(1)", "correct": false},
                    {"content": "O(log n)", "correct": true},
                    {"content": "O(n)", "correct": false},
                    {"content": "O(n^2)", "correct": false}
                  ]%s
                }
                """.formatted(subjectId, topicId, stem, marks, tag, versionField);
    }
}
