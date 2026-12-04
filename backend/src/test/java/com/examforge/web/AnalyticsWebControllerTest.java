package com.examforge.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.analytics.dto.AnalyticsDtos.AdminDashboardResponse;
import com.examforge.analytics.dto.AnalyticsDtos.DailyAttemptCount;
import com.examforge.analytics.dto.AnalyticsDtos.ExamAnalyticsSummary;
import com.examforge.analytics.dto.AnalyticsDtos.ExamSwitchOption;
import com.examforge.analytics.dto.AnalyticsDtos.ParticipationStats;
import com.examforge.analytics.dto.AnalyticsDtos.QuestionItemAnalysis;
import com.examforge.analytics.dto.AnalyticsDtos.ScoreBinDto;
import com.examforge.analytics.dto.AnalyticsDtos.StudentPerformancePoint;
import com.examforge.analytics.dto.AnalyticsDtos.StudentPerformanceResponse;
import com.examforge.analytics.dto.AnalyticsDtos.UsersByRoleCounts;
import com.examforge.analytics.service.AnalyticsService;
import com.examforge.common.exception.ForbiddenException;
import com.examforge.common.web.MarkdownService;
import com.examforge.exam.ExamStatus;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.SecurityConfig;
import com.examforge.support.TestClockConfig;
import com.examforge.user.Role;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(controllers = AnalyticsWebController.class)
@Import({SecurityConfig.class, TestClockConfig.class, MarkdownService.class})
class AnalyticsWebControllerTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AnalyticsService analyticsService;

    @Test
    void teacherLanding_redirectsToPreferredPublishedExamOrShowsEmptyState() throws Exception {
        AuthenticatedUser teacher = new AuthenticatedUser(10L, "teacher@examforge.local", Role.TEACHER);

        doReturn(List.of(
                        new ExamSwitchOption(1L, "Draft Exam", ExamStatus.DRAFT),
                        new ExamSwitchOption(2L, "Published Midterm", ExamStatus.PUBLISHED)))
                .when(analyticsService)
                .listAnalyticsExamOptions(teacher);

        mvc.perform(get("/teacher/analytics").with(authentication(auth(teacher))))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/exams/2/analytics"));

        doReturn(List.of()).when(analyticsService).listAnalyticsExamOptions(teacher);

        mvc.perform(get("/teacher/analytics").with(authentication(auth(teacher))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No exams to analyze")))
                .andExpect(content().string(containsString("analytics-charts.js")));
    }

    @Test
    void teacherExamAnalytics_rendersPopulatedAndEmptyStatesWithValidJsonAndSanitizedStems() throws Exception {
        AuthenticatedUser teacher = new AuthenticatedUser(10L, "teacher@examforge.local", Role.TEACHER);
        AuthenticatedUser otherTeacher = new AuthenticatedUser(11L, "other@examforge.local", Role.TEACHER);

        ExamAnalyticsSummary summary = new ExamAnalyticsSummary(
                42L,
                "Systems Midterm",
                5L,
                4L,
                new BigDecimal("72.50"),
                new BigDecimal("75.00"),
                new BigDecimal("95.00"),
                new BigDecimal("40.00"),
                new BigDecimal("18.20"),
                new BigDecimal("75.00"),
                new ParticipationStats(10L, 3L, 1L, 1L));

        List<ScoreBinDto> bins = List.of(
                new ScoreBinDto(BigDecimal.ZERO, new BigDecimal("50"), false, 1, "[0-50%)"),
                new ScoreBinDto(new BigDecimal("50"), new BigDecimal("100"), true, 3, "[50-100%]"));

        List<QuestionItemAnalysis> items = List.of(
                new QuestionItemAnalysis(
                        101L,
                        1,
                        QuestionType.MCQ,
                        Difficulty.HARD,
                        "**Tricky** question <script>alert(1)</script>",
                        4,
                        0,
                        new BigDecimal("0.00"),
                        new BigDecimal("-0.10"),
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        "TOO_HARD"),
                new QuestionItemAnalysis(
                        102L,
                        2,
                        QuestionType.MCQ,
                        Difficulty.MEDIUM,
                        "Fair question",
                        4,
                        2,
                        new BigDecimal("0.50"),
                        new BigDecimal("0.65"),
                        new BigDecimal("2.50"),
                        BigDecimal.ZERO,
                        "BALANCED"));

        doReturn(summary).when(analyticsService).getExamSummary(42L, teacher);
        doReturn(bins).when(analyticsService).getScoreDistribution(42L, 10, teacher);
        doReturn(items).when(analyticsService).getQuestionItemAnalysis(42L, teacher);
        doReturn(List.of(new ExamSwitchOption(42L, "Systems Midterm", ExamStatus.PUBLISHED)))
                .when(analyticsService)
                .listAnalyticsExamOptions(teacher);

        String html = mvc.perform(get("/teacher/exams/42/analytics").with(authentication(auth(teacher))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Systems Midterm")))
                .andExpect(content().string(containsString("72.50")))
                .andExpect(content().string(containsString("Too Hard")))
                .andExpect(content().string(containsString("Balanced")))
                .andExpect(content().string(containsString("Tricky question")))
                .andExpect(content().string(not(containsString("alert(1)"))))
                .andReturn()
                .getResponse()
                .getContentAsString();

        String rawJson = Jsoup.parse(html).selectFirst("#exam-analytics-data").data();
        JsonNode json = jsonMapper.readTree(rawJson);
        assertThat(json.get("examId").asLong()).isEqualTo(42L);
        assertThat(json.get("finalized").asLong()).isEqualTo(4L);
        assertThat(json.get("histogramLabels")).hasSize(2);
        assertThat(json.get("participation").get("notAttempted").asLong()).isEqualTo(5L);

        // 0-attempt empty state still renders valid JSON in #exam-analytics-data
        ExamAnalyticsSummary emptySummary = new ExamAnalyticsSummary(
                43L,
                "Fresh Quiz",
                0L,
                0L,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                new ParticipationStats(10L, 0L, 0L, 0L));
        doReturn(emptySummary).when(analyticsService).getExamSummary(43L, teacher);
        doReturn(List.of()).when(analyticsService).getScoreDistribution(43L, 10, teacher);
        doReturn(List.of()).when(analyticsService).getQuestionItemAnalysis(43L, teacher);

        String emptyHtml = mvc.perform(get("/teacher/exams/43/analytics").with(authentication(auth(teacher))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No finalized attempts yet")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode emptyJson = jsonMapper.readTree(
                Jsoup.parse(emptyHtml).selectFirst("#exam-analytics-data").data());
        assertThat(emptyJson.get("finalized").asLong()).isZero();

        // Non-owner teacher gets 403
        doThrow(new ForbiddenException("Forbidden")).when(analyticsService).getExamSummary(42L, otherTeacher);
        mvc.perform(get("/teacher/exams/42/analytics").with(authentication(auth(otherTeacher))))
                .andExpect(status().isForbidden());
    }

    @Test
    void studentAndAdminAnalytics_renderChartsAndEnforceRbac() throws Exception {
        AuthenticatedUser student = new AuthenticatedUser(20L, "student@examforge.local", Role.STUDENT);
        AuthenticatedUser teacher = new AuthenticatedUser(10L, "teacher@examforge.local", Role.TEACHER);
        AuthenticatedUser admin = new AuthenticatedUser(1L, "admin@examforge.local", Role.ADMIN);

        StudentPerformanceResponse perf = new StudentPerformanceResponse(
                20L,
                "Alice Candidate",
                1L,
                new BigDecimal("88.00"),
                new BigDecimal("88.00"),
                2,
                List.of(new StudentPerformancePoint(
                        42L,
                        "Systems Midterm",
                        Instant.parse("2026-12-01T10:00:00Z"),
                        new BigDecimal("44.00"),
                        new BigDecimal("50.00"),
                        new BigDecimal("88.00"),
                        2,
                        15,
                        true)));
        doReturn(perf).when(analyticsService).getStudentPerformance(eq(20L), eq(student));

        String studentHtml = mvc.perform(get("/student/analytics").with(authentication(auth(student))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Alice Candidate")))
                .andExpect(content().string(containsString("88.00%")))
                .andExpect(content().string(containsString("#2 / 15")))
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode studentJson = jsonMapper.readTree(
                Jsoup.parse(studentHtml).selectFirst("#student-analytics-data").data());
        assertThat(studentJson.get("labels").get(0).asText()).isEqualTo("Systems Midterm");

        AdminDashboardResponse adminDash = new AdminDashboardResponse(
                new UsersByRoleCounts(25L, 1L, 4L, 20L),
                3L,
                12L,
                2L,
                new BigDecimal("81.50"),
                List.of(new DailyAttemptCount(LocalDate.of(2026, 12, 4), 7L)),
                List.of());
        doReturn(adminDash).when(analyticsService).getAdminDashboard();

        String adminHtml = mvc.perform(get("/admin/analytics").with(authentication(auth(admin))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Platform analytics")))
                .andExpect(content().string(containsString("81.50%")))
                .andExpect(content().string(containsString("Admins 1")))
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode adminJson = jsonMapper.readTree(
                Jsoup.parse(adminHtml).selectFirst("#admin-analytics-data").data());
        assertThat(adminJson.get("dailyCounts").get(0).asLong()).isEqualTo(7L);
        assertThat(adminJson.get("roles").get(2).asLong()).isEqualTo(20L);

        // RBAC cross-role checks -> 403
        mvc.perform(get("/teacher/exams/42/analytics").with(authentication(auth(student))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/admin/analytics").with(authentication(auth(student)))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/analytics").with(authentication(auth(teacher)))).andExpect(status().isForbidden());
    }

    private static Authentication auth(AuthenticatedUser user) {
        return new TestingAuthenticationToken(
                user,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())));
    }
}
