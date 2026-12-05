package com.examforge.question.importexport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.question.Difficulty;
import com.examforge.question.QuestionRepository;
import com.examforge.question.QuestionType;
import com.examforge.question.dto.QuestionOptionRequest;
import com.examforge.question.dto.QuestionRequest;
import com.examforge.question.service.QuestionService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CookieOrHeaderBearerTokenResolver;
import com.examforge.subject.Subject;
import com.examforge.subject.SubjectRepository;
import com.examforge.subject.Topic;
import com.examforge.subject.TopicRepository;
import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

class QuestionImportExportIT extends AbstractIntegrationTest {

    private static final String HEADER_LINE = "subject_code,topic_name,type,difficulty,default_marks,prompt_markdown,"
            + "option_a,option_b,option_c,option_d,correct_answers,reference_answer,"
            + "explanation_markdown,tags\n";

    @Autowired
    UserRepository userRepository;

    @Autowired
    SubjectRepository subjectRepository;

    @Autowired
    TopicRepository topicRepository;

    @Autowired
    QuestionRepository questionRepository;

    @Autowired
    QuestionService questionService;

    @Test
    void imp01_04_templateDryRunAtomicRollbackFormulaSanitizeRoundTripAndRbac() throws Exception {
        User teacher = saveUser(Role.TEACHER);
        User student = saveUser(Role.STUDENT);

        String subCode = "IMP" + UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Subject subject = new Subject(subCode, "Data Structures", null, teacher.getId());
        subject.touchCreated(clock.instant());
        Long subjectId = subjectRepository.save(subject).getId();

        Topic topic = new Topic(subjectId, "Trees", 1);
        topic.touchCreated(clock.instant());
        topicRepository.save(topic);

        Cookie teacherCookie = accessCookie(teacher);
        Cookie studentCookie = accessCookie(student);

        // IMP-01: template download returns valid headers and 4 example rows
        MvcResult tplRes = mvc.perform(get("/api/v1/questions/import/template").cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("subject_code,topic_name,type")))
                .andExpect(content().string(containsString("MULTI_SELECT")))
                .andExpect(content().string(containsString("SHORT_ANSWER")))
                .andReturn();
        assertThat(tplRes.getResponse().getContentAsString().lines().count()).isEqualTo(5);

        // IMP-02: valid 5-row CSV dry-run leaves DB unchanged, commit inserts all 5
        String fiveRows = HEADER_LINE
                + subCode + ",Trees,MCQ,EASY,1.00,What is tree root?,Top node,Leaf,Edge,Path,A,,Root is top,trees\n"
                + subCode + ",Trees,MCQ,MEDIUM,2.00,What is tree height?,Max depth,Min depth,,,A,,Max depth,trees\n"
                + subCode + ",Trees,MULTI_SELECT,MEDIUM,2.00,Pick traversals:,Inorder,Preorder,Hash,,A;B,,DFS orders,\n"
                + subCode + ",Trees,NUMERIC,EASY,1.00,Edges in 4-node tree?,,,,,,3,n-1 edges,\n"
                + subCode + ",Trees,SHORT_ANSWER,HARD,3.00,Define BST invariant.,,,,,,Left < Root < Right,,\n";
        MockMultipartFile validFile =
                new MockMultipartFile("file", "valid.csv", "text/csv", fiveRows.getBytes(StandardCharsets.UTF_8));

        long countBefore = countForSubject(subjectId);
        mvc.perform(multipart("/api/v1/questions/import")
                        .file(validFile)
                        .param("dryRun", "true")
                        .cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dryRun").value(true))
                .andExpect(jsonPath("$.validCount").value(5))
                .andExpect(jsonPath("$.errorCount").value(0))
                .andExpect(jsonPath("$.importedCount").value(0));
        assertThat(countForSubject(subjectId)).isEqualTo(countBefore);

        mvc.perform(multipart("/api/v1/questions/import")
                        .file(validFile)
                        .param("dryRun", "false")
                        .cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(5));
        assertThat(countForSubject(subjectId)).isEqualTo(countBefore + 5);

        // IMP-03: CSV with 2 valid rows + 1 invalid row rolls back ALL (0 inserted)
        String mixedRows = HEADER_LINE
                + subCode + ",Trees,MCQ,EASY,1.00,Rollback Row 1?,Opt 1,Opt 2,,,A,,,\n"
                + subCode + ",Trees,MCQ,EASY,1.00,Rollback Row 2?,Opt 1,Opt 2,,,A,,,\n"
                + subCode + ",Trees,MCQ,EASY,1.00,Bad Row 3?,Only one option,,,,A,,,\n";
        MockMultipartFile mixedFile =
                new MockMultipartFile("file", "mixed.csv", "text/csv", mixedRows.getBytes(StandardCharsets.UTF_8));

        long countMid = countForSubject(subjectId);
        mvc.perform(multipart("/api/v1/questions/import")
                        .file(mixedFile)
                        .param("dryRun", "false")
                        .cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errorCount").value(1))
                .andExpect(jsonPath("$.importedCount").value(0))
                .andExpect(jsonPath("$.errors[0].rowNumber").value(3));
        assertThat(countForSubject(subjectId)).isEqualTo(countMid);

        // IMP-04: formula neutralization on export, round-trip re-import, and student 403
        String exportUrl = "/api/v1/questions/export";
        MvcResult exportRes = mvc.perform(
                        get(exportUrl).param("subjectId", subjectId.toString()).cookie(teacherCookie))
                .andExpect(status().isOk())
                .andReturn();
        String exportedCsv = exportRes.getResponse().getContentAsString();
        assertThat(exportedCsv).contains("What is tree root?");

        MockMultipartFile reimportFile =
                new MockMultipartFile("file", "export.csv", "text/csv", exportedCsv.getBytes(StandardCharsets.UTF_8));
        mvc.perform(multipart("/api/v1/questions/import")
                        .file(reimportFile)
                        .param("dryRun", "false")
                        .cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(5));
        assertThat(countForSubject(subjectId)).isEqualTo(countMid + 5);

        // Formula injection payload in a second subject is neutralized with leading apostrophe on export
        String fCode = "FRM" + UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Subject fSubj = new Subject(fCode, "Spreadsheets", null, teacher.getId());
        fSubj.touchCreated(clock.instant());
        Long fSubjId = subjectRepository.save(fSubj).getId();
        AuthenticatedUser teacherAuth = new AuthenticatedUser(teacher.getId(), teacher.getEmail(), Role.TEACHER);
        questionService.create(
                new QuestionRequest(
                        QuestionType.MCQ,
                        fSubjId,
                        null,
                        Difficulty.EASY,
                        "=1+1",
                        null,
                        BigDecimal.ONE,
                        List.of(),
                        List.of(new QuestionOptionRequest("A", true), new QuestionOptionRequest("B", false)),
                        null,
                        null,
                        null,
                        null),
                teacherAuth);
        MvcResult fExport = mvc.perform(
                        get(exportUrl).param("subjectId", fSubjId.toString()).cookie(teacherCookie))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(fExport.getResponse().getContentAsString()).contains("'=1+1");

        // Web multipart POST handler redirects cleanly
        mvc.perform(multipart("/teacher/questions/import")
                        .file(validFile)
                        .param("dryRun", "true")
                        .with(csrf())
                        .cookie(teacherCookie))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/questions"));

        // Student forbidden on import/export REST & web routes
        mvc.perform(get("/api/v1/questions/import/template").cookie(studentCookie))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/questions/export").cookie(studentCookie)).andExpect(status().isForbidden());
        mvc.perform(multipart("/api/v1/questions/import").file(validFile).cookie(studentCookie))
                .andExpect(status().isForbidden());
    }

    private long countForSubject(Long subjectId) {
        return questionRepository.findAll().stream()
                .filter(q -> q.getSubjectId().equals(subjectId) && q.getDeletedAt() == null)
                .count();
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
