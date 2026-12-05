package com.examforge.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.attempt.AnswerOutcome;
import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.GradingSource;
import com.examforge.attempt.GradingStatus;
import com.examforge.attempt.activity.AttemptActivityDtos.ActivityEventItem;
import com.examforge.attempt.activity.AttemptActivityDtos.ActivityEventsResponse;
import com.examforge.attempt.activity.AttemptActivityEventType;
import com.examforge.attempt.activity.AttemptActivityService;
import com.examforge.common.exception.BadRequestException;
import com.examforge.common.exception.ConflictException;
import com.examforge.common.exception.ForbiddenException;
import com.examforge.common.web.MarkdownService;
import com.examforge.common.web.PageResponse;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamAccessPolicy;
import com.examforge.grading.OptionSnapshot;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.result.ResultErrorCodes;
import com.examforge.result.dto.ResultDtos.AttemptReviewResponse;
import com.examforge.result.dto.ResultDtos.FinalizeAttemptResponse;
import com.examforge.result.dto.ResultDtos.ReviewAnswerItem;
import com.examforge.result.dto.ResultDtos.SubmissionRow;
import com.examforge.result.service.ManualGradingService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.SecurityConfig;
import com.examforge.security.SecurityWebMvcConfig;
import com.examforge.support.TestClockConfig;
import com.examforge.user.Role;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = GradingWebController.class)
@Import({SecurityConfig.class, SecurityWebMvcConfig.class, TestClockConfig.class, MarkdownService.class})
class GradingWebControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ManualGradingService manualGradingService;

    @MockitoBean
    ExamAccessPolicy examAccessPolicy;

    @MockitoBean
    AttemptActivityService attemptActivityService;

    @Test
    void rendersSubmissionsAndGradeViewsWithSanitizedMarkdownAndJsStepper() throws Exception {
        AuthenticatedUser teacher = new AuthenticatedUser(7L, "t@examforge.local", Role.TEACHER);
        Exam exam = new Exam("Algorithms Quiz", "Desc", "Instr", 1L, 7L);
        ReflectionTestUtils.setField(exam, "id", 10L);
        exam.setTotalMarks(new BigDecimal("10.00"));

        SubmissionRow row = new SubmissionRow(
                100L,
                "Ada Lovelace",
                "STU-01",
                1,
                Instant.parse("2026-12-01T09:00:00Z"),
                "MANUAL",
                null,
                GradingStatus.PENDING_REVIEW);

        when(examAccessPolicy.loadManageable(10L, teacher)).thenReturn(exam);
        when(manualGradingService.listSubmissions(eq(10L), any(), any(), any(), eq(teacher)))
                .thenReturn(new PageResponse<>(List.of(row), 0, 20, 1, 1, "submittedAt,desc"));
        when(attemptActivityService.countTabHiddenByAttemptIds(List.of(100L))).thenReturn(Map.of(100L, 3L));

        mvc.perform(get("/teacher/exams/10/submissions").with(authentication(authFor(teacher))))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("Ada Lovelace")))
                .andExpect(content().string(containsString("3 focus switches")))
                .andExpect(content().string(containsString("Grade")));

        AttemptReviewResponse review = sampleReview();
        when(manualGradingService.getAttemptReview(100L, teacher)).thenReturn(review);
        when(attemptActivityService.getEvents(100L, teacher))
                .thenReturn(new ActivityEventsResponse(
                        100L,
                        3L,
                        1L,
                        0L,
                        List.of(new ActivityEventItem(
                                1L,
                                AttemptActivityEventType.TAB_HIDDEN,
                                Instant.parse("2026-12-01T08:40:00Z"),
                                Instant.parse("2026-12-01T08:40:01Z"),
                                Map.of("source", "visibilitychange")))));

        mvc.perform(get("/teacher/attempts/100/grade").with(authentication(authFor(teacher))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<strong>ACID</strong>")))
                .andExpect(content().string(not(containsString("alert(1)"))))
                .andExpect(content().string(containsString("Atomicity and Isolation")))
                .andExpect(content().string(containsString("Activity Timeline")))
                .andExpect(content().string(containsString("TAB_HIDDEN")))
                .andExpect(content().string(containsString("/js/grading.js")));

        mvc.perform(get("/js/grading.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("ef-marks-input")));
    }

    @Test
    void handlesValidationErrorsFinalizeConflictsAndUnauthorizedRoles() throws Exception {
        AuthenticatedUser teacher = new AuthenticatedUser(7L, "t@examforge.local", Role.TEACHER);
        AuthenticatedUser otherTeacher = new AuthenticatedUser(8L, "o@examforge.local", Role.TEACHER);
        AuthenticatedUser student = new AuthenticatedUser(20L, "s@examforge.local", Role.STUDENT);

        mvc.perform(get("/teacher/exams/10/submissions").with(authentication(authFor(student))))
                .andExpect(status().isForbidden());

        when(examAccessPolicy.loadManageable(10L, otherTeacher)).thenThrow(new ForbiddenException("Not owner"));
        mvc.perform(get("/teacher/exams/10/submissions").with(authentication(authFor(otherTeacher))))
                .andExpect(status().isForbidden());

        AttemptReviewResponse review = sampleReview();
        when(manualGradingService.getAttemptReview(100L, teacher)).thenReturn(review);
        when(manualGradingService.saveManualGrades(eq(100L), any(), eq(teacher)))
                .thenThrow(new BadRequestException(
                        ResultErrorCodes.INVALID_AWARDED_MARKS, "Awarded marks must be between 0 and 6.00."));

        mvc.perform(post("/teacher/attempts/100/grade")
                        .with(csrf())
                        .with(authentication(authFor(teacher)))
                        .param("grades[0].examQuestionId", "2")
                        .param("grades[0].awardedMarks", "9.00"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Awarded marks must be between 0 and 6.00.")));

        doThrow(new ConflictException(
                        ResultErrorCodes.PENDING_REVIEWS_EXIST, "All short-answer questions must be graded first."))
                .when(manualGradingService)
                .finalizeAttempt(100L, teacher);

        mvc.perform(post("/teacher/attempts/100/finalize").with(csrf()).with(authentication(authFor(teacher))))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/attempts/100/grade"))
                .andExpect(flash().attributeExists("errorMessage"));

        doReturn(new FinalizeAttemptResponse(
                        100L,
                        new BigDecimal("8.50"),
                        new BigDecimal("10.00"),
                        new BigDecimal("85.00"),
                        true,
                        GradingStatus.FINALIZED,
                        Instant.parse("2026-12-01T09:10:00Z")))
                .when(manualGradingService)
                .finalizeAttempt(100L, teacher);

        mvc.perform(post("/teacher/attempts/100/finalize").with(csrf()).with(authentication(authFor(teacher))))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/exams/10/submissions"))
                .andExpect(flash().attributeExists("successMessage"));
    }

    private static AttemptReviewResponse sampleReview() {
        ReviewAnswerItem mcq = new ReviewAnswerItem(
                1L,
                1,
                QuestionType.MCQ,
                new BigDecimal("4.00"),
                new QuestionSnapshot(
                        51L,
                        QuestionType.MCQ,
                        Difficulty.EASY,
                        "2+2?",
                        null,
                        List.of(new OptionSnapshot(1L, "4", true), new OptionSnapshot(2L, "5", false)),
                        null,
                        null,
                        null),
                new AnswerPayload.McqAnswer(1L),
                new BigDecimal("4.00"),
                AnswerOutcome.CORRECT,
                GradingSource.AUTO,
                null,
                null,
                Instant.parse("2026-12-01T09:00:00Z"));
        ReviewAnswerItem shortAns = new ReviewAnswerItem(
                2L,
                2,
                QuestionType.SHORT_ANSWER,
                new BigDecimal("6.00"),
                new QuestionSnapshot(
                        52L,
                        QuestionType.SHORT_ANSWER,
                        Difficulty.MEDIUM,
                        "Explain **ACID** <script>alert(1)</script>",
                        null,
                        List.of(),
                        null,
                        null,
                        "Atomicity, Consistency, Isolation, Durability"),
                new AnswerPayload.ShortAnswer("Atomicity and Isolation"),
                null,
                AnswerOutcome.PENDING,
                GradingSource.MANUAL,
                null,
                null,
                null);
        return new AttemptReviewResponse(
                100L,
                10L,
                "Algorithms Quiz",
                20L,
                "Ada Lovelace",
                "STU-01",
                1,
                AttemptStatus.SUBMITTED,
                GradingStatus.PENDING_REVIEW,
                Instant.parse("2026-12-01T08:30:00Z"),
                Instant.parse("2026-12-01T09:00:00Z"),
                null,
                new BigDecimal("10.00"),
                null,
                null,
                null,
                List.of(mcq, shortAns),
                List.of());
    }

    private static Authentication authFor(AuthenticatedUser user) {
        return new UsernamePasswordAuthenticationToken(
                user,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())));
    }
}
