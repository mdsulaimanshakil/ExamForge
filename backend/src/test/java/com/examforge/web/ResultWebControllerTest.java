package com.examforge.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.analytics.dto.AnalyticsDtos.ExamAnalyticsSummary;
import com.examforge.analytics.dto.AnalyticsDtos.ParticipationStats;
import com.examforge.analytics.service.AnalyticsService;
import com.examforge.attempt.AnswerOutcome;
import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.GradingStatus;
import com.examforge.audit.AuditLog;
import com.examforge.audit.AuditLogRepository;
import com.examforge.common.exception.ConflictException;
import com.examforge.common.exception.ForbiddenException;
import com.examforge.common.exception.NotFoundException;
import com.examforge.common.web.MarkdownService;
import com.examforge.common.web.PageResponse;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamAccessPolicy;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.exam.ExamStatus;
import com.examforge.exam.ResultVisibility;
import com.examforge.grading.OptionSnapshot;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.result.ResultErrorCodes;
import com.examforge.result.dto.ResultPublicationDtos.CorrectAnswerInfo;
import com.examforge.result.dto.ResultPublicationDtos.DifficultyScoreBreakdown;
import com.examforge.result.dto.ResultPublicationDtos.PublishResultsResponse;
import com.examforge.result.dto.ResultPublicationDtos.QuestionResultItem;
import com.examforge.result.dto.ResultPublicationDtos.RegradeResponse;
import com.examforge.result.dto.ResultPublicationDtos.ResultBreakdown;
import com.examforge.result.dto.ResultPublicationDtos.ResultSummaryResponse;
import com.examforge.result.dto.ResultPublicationDtos.StudentResultDetail;
import com.examforge.result.dto.ResultPublicationDtos.StudentResultRow;
import com.examforge.result.dto.ResultPublicationDtos.TypeScoreBreakdown;
import com.examforge.result.service.ResultPublicationService;
import com.examforge.result.service.StudentResultQuery;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.SecurityConfig;
import com.examforge.support.TestClockConfig;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = ResultWebController.class)
@Import({SecurityConfig.class, TestClockConfig.class, MarkdownService.class})
class ResultWebControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ResultPublicationService resultPublicationService;

    @MockitoBean
    StudentResultQuery studentResultQuery;

    @MockitoBean
    AnalyticsService analyticsService;

    @MockitoBean
    ExamAccessPolicy examAccessPolicy;

    @MockitoBean
    ExamQuestionRepository examQuestionRepository;

    @MockitoBean
    ExamAttemptRepository examAttemptRepository;

    @MockitoBean
    UserRepository userRepository;

    @MockitoBean
    AuditLogRepository auditLogRepository;

    @Test
    void teacherResults_rendersChecklistLeaderboardAuditAndExportSlot() throws Exception {
        AuthenticatedUser teacher = new AuthenticatedUser(10L, "teacher@examforge.local", Role.TEACHER);
        Exam exam = createExam(42L, 10L, ResultVisibility.FULL_BREAKDOWN);

        doReturn(exam).when(examAccessPolicy).loadManageable(42L, teacher);
        doReturn(new ResultSummaryResponse(true, 1L, 1L, false, null))
                .when(resultPublicationService)
                .getSummary(42L, teacher);
        doReturn(new ExamAnalyticsSummary(
                        42L,
                        exam.getTitle(),
                        2L,
                        1L,
                        new BigDecimal("85.00"),
                        new BigDecimal("85.00"),
                        new BigDecimal("85.00"),
                        new BigDecimal("85.00"),
                        BigDecimal.ZERO,
                        new BigDecimal("100.00"),
                        new ParticipationStats(10L, 1L, 0L, 1L)))
                .when(analyticsService)
                .getExamSummary(42L, teacher);

        ExamQuestion eq = new ExamQuestion(
                exam,
                100L,
                1,
                new BigDecimal("5.00"),
                new QuestionSnapshot(
                        100L,
                        QuestionType.MCQ,
                        Difficulty.EASY,
                        "Select **best** protocol",
                        "Explanation",
                        List.of(new OptionSnapshot(1L, "TLS", true), new OptionSnapshot(2L, "FTP", false)),
                        null,
                        null,
                        null));
        ReflectionTestUtils.setField(eq, "id", 500L);
        doReturn(List.of(eq)).when(examQuestionRepository).findByExamIdOrderByPositionAsc(42L);

        ExamAttempt attempt = createAttempt(900L, 42L, 200L, new BigDecimal("85.00"), new BigDecimal("85.00"), true);
        doReturn(List.of(attempt))
                .when(examAttemptRepository)
                .findByExamIdAndGradingStatus(42L, GradingStatus.FINALIZED);

        User student =
                new User("s1@examforge.local", "hash", "Alice Student", Role.STUDENT, UserStatus.ACTIVE, "S-1", "CS");
        ReflectionTestUtils.setField(student, "id", 200L);
        doReturn(List.of(student)).when(userRepository).findAllById(any());
        doReturn(List.of()).when(auditLogRepository).findAll(any(Specification.class), any(Sort.class));

        mvc.perform(get("/teacher/exams/42/results").with(authentication(auth(teacher))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Publication readiness")))
                .andExpect(content().string(containsString("1 pending review")))
                .andExpect(
                        content().string(containsString("/teacher/exams/42/submissions?gradingStatus=PENDING_REVIEW")))
                .andExpect(content().string(containsString("1 attempt(s) still in progress")))
                .andExpect(content().string(containsString("<!-- EXPORT_ACTIONS_SLOT -->")))
                .andExpect(content().string(containsString("Alice Student")))
                .andExpect(content().string(containsString("#1")))
                .andExpect(content().string(containsString("Correct Answer Key &amp; Regrade")));
    }

    @Test
    void teacherPublishAndRegrade_validateReasonExecuteAndEnforceRoles() throws Exception {
        AuthenticatedUser teacher = new AuthenticatedUser(10L, "teacher@examforge.local", Role.TEACHER);
        AuthenticatedUser otherTeacher = new AuthenticatedUser(11L, "other@examforge.local", Role.TEACHER);
        AuthenticatedUser student = new AuthenticatedUser(20L, "student@examforge.local", Role.STUDENT);
        Exam exam = createExam(42L, 10L, ResultVisibility.FULL_BREAKDOWN);

        doReturn(exam).when(examAccessPolicy).loadManageable(42L, teacher);
        doThrow(new ForbiddenException("Forbidden")).when(examAccessPolicy).loadManageable(42L, otherTeacher);

        doReturn(new PublishResultsResponse(42L, Instant.parse("2026-12-01T12:00:00Z"), 3))
                .when(resultPublicationService)
                .publishResults(42L, teacher);

        mvc.perform(post("/teacher/exams/42/results/publish")
                        .with(authentication(auth(teacher)))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/exams/42/results"))
                .andExpect(flash().attribute("successMessage", "Results published (3 finalized attempts)."));

        // Missing reason -> error flash without calling services
        mvc.perform(post("/teacher/exams/42/results/regrade")
                        .with(authentication(auth(teacher)))
                        .with(csrf())
                        .param("examQuestionId", "500")
                        .param("correctOptionId", "2")
                        .param("reason", "   "))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/exams/42/results"))
                .andExpect(flash().attributeExists("errorMessage"));

        verify(resultPublicationService, never()).correctAnswerKey(any(), any(), any(), any());

        // Valid key correction + reason -> executes both and logs REGRADE_REASON
        doReturn(new RegradeResponse(4, 2)).when(resultPublicationService).regradeExam(42L, teacher);
        mvc.perform(post("/teacher/exams/42/results/regrade")
                        .with(authentication(auth(teacher)))
                        .with(csrf())
                        .param("examQuestionId", "500")
                        .param("correctOptionId", "2")
                        .param("reason", "Fixed ambiguity in option B"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/exams/42/results"))
                .andExpect(flash().attribute("successMessage", "4 attempts updated (2 changed)."));

        verify(resultPublicationService).correctAnswerKey(eq(42L), eq(500L), any(), eq(teacher));
        verify(resultPublicationService).regradeExam(42L, teacher);
        ArgumentCaptor<AuditLog> logCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(logCaptor.capture());
        assertThat(logCaptor.getValue().getAction()).isEqualTo("REGRADE_REASON");
        assertThat(logCaptor.getValue().getDetails()).containsEntry("reason", "Fixed ambiguity in option B");

        // Role / ownership gates -> 403
        mvc.perform(get("/teacher/exams/42/results").with(authentication(auth(student))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/teacher/exams/42/results").with(authentication(auth(otherTeacher))))
                .andExpect(status().isForbidden());
    }

    @Test
    void studentResultsListAndPendingView_maskUnpublishedScores() throws Exception {
        AuthenticatedUser student = new AuthenticatedUser(20L, "student@examforge.local", Role.STUDENT);
        Instant submittedAt = Instant.parse("2026-12-01T10:15:30Z");

        StudentResultRow unpublished = new StudentResultRow(
                901L,
                42L,
                "Algorithms Midterm",
                "CS",
                1,
                submittedAt,
                new BigDecimal("100.00"),
                null,
                null,
                null,
                GradingStatus.PENDING_REVIEW,
                false);
        StudentResultRow published = new StudentResultRow(
                902L,
                43L,
                "Databases Final",
                "CS",
                1,
                submittedAt,
                new BigDecimal("100.00"),
                new BigDecimal("85.00"),
                new BigDecimal("85.00"),
                true,
                GradingStatus.FINALIZED,
                true);

        PageResponse<StudentResultRow> page = new PageResponse<>(List.of(unpublished, published), 0, 10, 2L, 1, null);
        doReturn(page).when(studentResultQuery).listStudentResults(eq(20L), any());

        mvc.perform(get("/student/results").with(authentication(auth(student))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Algorithms Midterm")))
                .andExpect(content().string(containsString("Awaiting Results")))
                .andExpect(content().string(containsString("Databases Final")))
                .andExpect(content().string(containsString("Published")))
                .andExpect(content().string(containsString("85.00 / 100.00 (85.00%)")))
                .andExpect(content().string(containsString("Passed")));

        doThrow(new ConflictException(ResultErrorCodes.RESULTS_NOT_READY, "Not ready"))
                .when(studentResultQuery)
                .getStudentResultDetail(901L, 20L);

        mvc.perform(get("/student/results/901").with(authentication(auth(student))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Results Pending Publication")))
                .andExpect(content().string(containsString("Algorithms Midterm")))
                .andExpect(content().string(containsString("2026-12-01 10:15:30 UTC")))
                .andExpect(content().string(not(containsString("85.00"))));
    }

    @Test
    void studentResultDetail_enforcesScoreOnlyRedactionAndFullBreakdownXssSanitization() throws Exception {
        AuthenticatedUser student = new AuthenticatedUser(20L, "student@examforge.local", Role.STUDENT);

        ResultBreakdown breakdown = new ResultBreakdown(
                List.of(new TypeScoreBreakdown(QuestionType.MCQ, new BigDecimal("8.00"), new BigDecimal("10.00"))),
                List.of(new DifficultyScoreBreakdown(
                        Difficulty.MEDIUM, new BigDecimal("8.00"), new BigDecimal("10.00"))));

        // SCORE_ONLY must NOT render correct answers or explanations in HTML DOM even if populated
        StudentResultDetail scoreOnlyDetail = new StudentResultDetail(
                902L,
                43L,
                "Databases Final",
                1,
                ResultVisibility.SCORE_ONLY,
                new BigDecimal("8.00"),
                new BigDecimal("10.00"),
                new BigDecimal("80.00"),
                true,
                1,
                5,
                new BigDecimal("100.00"),
                Instant.parse("2026-12-01T10:15:00Z"),
                625L,
                "Great job! <script>alert(1)</script>",
                breakdown,
                List.of(new QuestionResultItem(
                        1,
                        QuestionType.MCQ,
                        Difficulty.MEDIUM,
                        "Secret question stem",
                        new AnswerPayload.McqAnswer(1L),
                        new CorrectAnswerInfo(1L, null, List.of("SECRET_CORRECT_OPTION"), null, null, null),
                        new BigDecimal("8.00"),
                        new BigDecimal("10.00"),
                        AnswerOutcome.CORRECT,
                        "SECRET_EXPLANATION_TEXT",
                        null)));

        doReturn(scoreOnlyDetail).when(studentResultQuery).getStudentResultDetail(902L, 20L);

        mvc.perform(get("/student/results/902").with(authentication(auth(student))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("8.00 / 10.00")))
                .andExpect(content().string(containsString("#1 of 5")))
                .andExpect(content().string(containsString("Score-only result policy")))
                .andExpect(content().string(containsString("Great job!")))
                .andExpect(content().string(not(containsString("alert(1)"))))
                .andExpect(content().string(not(containsString("SECRET_CORRECT_OPTION"))))
                .andExpect(content().string(not(containsString("SECRET_EXPLANATION_TEXT"))));

        // FULL_BREAKDOWN renders Markdown stem, option labels, correct answer, explanation safely
        Exam exam = createExam(43L, 10L, ResultVisibility.FULL_BREAKDOWN);
        ExamQuestion eq = new ExamQuestion(
                exam,
                101L,
                1,
                new BigDecimal("10.00"),
                new QuestionSnapshot(
                        101L,
                        QuestionType.MCQ,
                        Difficulty.MEDIUM,
                        "**Primary key** constraint?<script>alert(1)</script>",
                        "**Because** it enforces uniqueness<script>alert(1)</script>",
                        List.of(
                                new OptionSnapshot(1L, "Option Alpha", true),
                                new OptionSnapshot(2L, "Option Beta", false)),
                        null,
                        null,
                        null));
        doReturn(List.of(eq)).when(examQuestionRepository).findByExamIdOrderByPositionAsc(43L);

        StudentResultDetail fullDetail = new StudentResultDetail(
                903L,
                43L,
                "Databases Final",
                1,
                ResultVisibility.FULL_BREAKDOWN,
                new BigDecimal("10.00"),
                new BigDecimal("10.00"),
                new BigDecimal("100.00"),
                true,
                1,
                5,
                new BigDecimal("100.00"),
                Instant.parse("2026-12-01T10:15:00Z"),
                625L,
                null,
                breakdown,
                List.of(new QuestionResultItem(
                        1,
                        QuestionType.MCQ,
                        Difficulty.MEDIUM,
                        "**Primary key** constraint?<script>alert(1)</script>",
                        new AnswerPayload.McqAnswer(2L),
                        new CorrectAnswerInfo(1L, null, List.of("Option Alpha"), null, null, null),
                        BigDecimal.ZERO,
                        new BigDecimal("10.00"),
                        AnswerOutcome.INCORRECT,
                        "**Because** it enforces uniqueness<script>alert(1)</script>",
                        "Review chapter 3")));

        doReturn(fullDetail).when(studentResultQuery).getStudentResultDetail(903L, 20L);

        mvc.perform(get("/student/results/903").with(authentication(auth(student))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Question-by-question review")))
                .andExpect(content().string(containsString("<strong>Primary key</strong>")))
                .andExpect(content().string(containsString("Option Beta")))
                .andExpect(content().string(containsString("Option Alpha")))
                .andExpect(content().string(containsString("<strong>Because</strong>")))
                .andExpect(content().string(containsString("Review chapter 3")))
                .andExpect(content().string(not(containsString("alert(1)"))));

        // Cross-student ownership check -> 404
        doThrow(NotFoundException.of("Result", 999L)).when(studentResultQuery).getStudentResultDetail(999L, 20L);
        mvc.perform(get("/student/results/999").with(authentication(auth(student))))
                .andExpect(status().isNotFound());
    }

    private static Authentication auth(AuthenticatedUser user) {
        return new TestingAuthenticationToken(
                user,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())));
    }

    private static Exam createExam(Long id, Long teacherId, ResultVisibility visibility) {
        Exam exam = new Exam("Systems Exam", "Desc", "Instr", 1L, teacherId);
        ReflectionTestUtils.setField(exam, "id", id);
        exam.setStatus(ExamStatus.PUBLISHED);
        exam.setTotalMarks(new BigDecimal("100.00"));
        exam.setPassingMarks(new BigDecimal("50.00"));
        exam.setWindowEnd(Instant.parse("2026-12-01T09:00:00Z"));
        exam.setResultVisibility(visibility);
        return exam;
    }

    private static ExamAttempt createAttempt(
            Long id, Long examId, Long studentId, BigDecimal score, BigDecimal pct, Boolean passed) {
        ExamAttempt attempt = new ExamAttempt(
                examId,
                studentId,
                1,
                Instant.parse("2026-12-01T08:00:00Z"),
                Instant.parse("2026-12-01T09:00:00Z"),
                123L,
                List.of(),
                "127.0.0.1",
                "JUnit");
        ReflectionTestUtils.setField(attempt, "id", id);
        attempt.setStatus(AttemptStatus.SUBMITTED);
        attempt.setGradingStatus(GradingStatus.FINALIZED);
        attempt.setSubmittedAt(Instant.parse("2026-12-01T08:30:00Z"));
        attempt.setScore(score);
        attempt.setPercentage(pct);
        attempt.setPassed(passed);
        return attempt;
    }
}
