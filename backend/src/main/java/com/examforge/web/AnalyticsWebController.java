package com.examforge.web;

import com.examforge.analytics.dto.AnalyticsDtos.AdminDashboardResponse;
import com.examforge.analytics.dto.AnalyticsDtos.ExamAnalyticsSummary;
import com.examforge.analytics.dto.AnalyticsDtos.ExamSwitchOption;
import com.examforge.analytics.dto.AnalyticsDtos.ParticipationStats;
import com.examforge.analytics.dto.AnalyticsDtos.QuestionItemAnalysis;
import com.examforge.analytics.dto.AnalyticsDtos.ScoreBinDto;
import com.examforge.analytics.dto.AnalyticsDtos.StudentPerformancePoint;
import com.examforge.analytics.dto.AnalyticsDtos.StudentPerformanceResponse;
import com.examforge.analytics.service.AnalyticsService;
import com.examforge.common.web.MarkdownService;
import com.examforge.exam.ExamStatus;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jsoup.Jsoup;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import tools.jackson.databind.json.JsonMapper;

/** Thymeleaf SSR controller providing teacher, student, and admin Chart.js analytics dashboards. */
@Controller
public class AnalyticsWebController {

    private static final int DEFAULT_BINS = 10;
    private static final DateTimeFormatter SHORT_DATE =
            DateTimeFormatter.ofPattern("MMM dd", Locale.ROOT).withZone(ZoneOffset.UTC);

    private final AnalyticsService analyticsService;
    private final MarkdownService markdownService;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public AnalyticsWebController(AnalyticsService analyticsService, MarkdownService markdownService) {
        this.analyticsService = analyticsService;
        this.markdownService = markdownService;
    }

    @GetMapping("/teacher/analytics")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String teacherAnalyticsLanding(@CurrentUser AuthenticatedUser user, Model model) {
        List<ExamSwitchOption> options = analyticsService.listAnalyticsExamOptions(user);
        if (options == null || options.isEmpty()) {
            model.addAttribute("hasExams", false);
            model.addAttribute("examOptions", List.of());
            model.addAttribute("analyticsJson", "{}");
            return "teacher/analytics/exam";
        }
        ExamSwitchOption preferred = options.stream()
                .filter(o -> o.status() == ExamStatus.PUBLISHED)
                .findFirst()
                .orElse(options.getFirst());
        return "redirect:/teacher/exams/" + preferred.examId() + "/analytics";
    }

    @GetMapping("/teacher/exams/{examId}/analytics")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String examAnalytics(@PathVariable Long examId, @CurrentUser AuthenticatedUser user, Model model) {
        ExamAnalyticsSummary summary = analyticsService.getExamSummary(examId, user);
        List<ScoreBinDto> bins = analyticsService.getScoreDistribution(examId, DEFAULT_BINS, user);
        List<QuestionItemAnalysis> items = analyticsService.getQuestionItemAnalysis(examId, user);
        List<ExamSwitchOption> examOptions = analyticsService.listAnalyticsExamOptions(user);

        Map<Long, String> cleanStems = new LinkedHashMap<>();
        if (items != null) {
            for (QuestionItemAnalysis item : items) {
                String plain = Jsoup.parse(markdownService.render(item.stem())).text();
                cleanStems.put(item.examQuestionId(), plain);
            }
        }

        model.addAttribute("hasExams", true);
        model.addAttribute("summary", summary);
        model.addAttribute("items", items != null ? items : List.of());
        model.addAttribute("cleanStems", cleanStems);
        model.addAttribute("examOptions", examOptions != null ? examOptions : List.of());
        model.addAttribute("analyticsJson", buildExamChartJson(summary, bins));
        return "teacher/analytics/exam";
    }

    @GetMapping("/student/analytics")
    @PreAuthorize("hasRole('STUDENT')")
    public String studentAnalytics(@CurrentUser AuthenticatedUser user, Model model) {
        StudentPerformanceResponse perf = analyticsService.getStudentPerformance(user.id(), user);
        Map<String, Object> chart = new LinkedHashMap<>();
        List<StudentPerformancePoint> history = perf.history() != null ? perf.history() : List.of();
        chart.put("labels", history.stream().map(p -> p.title()).toList());
        chart.put("percentages", history.stream().map(p -> p.percentage()).toList());

        model.addAttribute("perf", perf);
        model.addAttribute(
                "historyDates",
                history.stream()
                        .collect(
                                LinkedHashMap::new,
                                (m, p) -> m.put(p.examId(), p.date() != null ? SHORT_DATE.format(p.date()) : "—"),
                                Map::putAll));
        model.addAttribute("studentChartJson", toSafeScriptJson(chart));
        return "student/analytics/index";
    }

    @GetMapping("/admin/analytics")
    @PreAuthorize("hasRole('ADMIN')")
    public String adminAnalytics(Model model) {
        AdminDashboardResponse dashboard = analyticsService.getAdminDashboard();
        var daily = dashboard.dailyAttempts14d() != null
                ? dashboard.dailyAttempts14d()
                : List.<com.examforge.analytics.dto.AnalyticsDtos.DailyAttemptCount>of();

        Map<String, Object> chart = new LinkedHashMap<>();
        chart.put(
                "dailyLabels",
                daily.stream()
                        .map(d -> SHORT_DATE.format(d.date().atStartOfDay(ZoneOffset.UTC)))
                        .toList());
        chart.put("dailyCounts", daily.stream().map(d -> d.count()).toList());
        chart.put(
                "roles",
                List.of(
                        dashboard.usersByRole().admins(),
                        dashboard.usersByRole().teachers(),
                        dashboard.usersByRole().students()));

        model.addAttribute("dashboard", dashboard);
        model.addAttribute("adminChartJson", toSafeScriptJson(chart));
        return "admin/analytics/index";
    }

    private String buildExamChartJson(ExamAnalyticsSummary summary, List<ScoreBinDto> bins) {
        ParticipationStats p = summary.participation();
        long submitted = p != null ? p.submitted() : 0L;
        long autoSubmitted = p != null ? p.autoSubmitted() : 0L;
        long inProgress = p != null ? p.inProgress() : 0L;
        long eligible = p != null ? p.eligibleStudents() : 0L;
        long notAttempted = Math.max(0L, eligible - submitted - autoSubmitted - inProgress);

        List<ScoreBinDto> safeBins = bins != null ? bins : List.of();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("examId", summary.examId());
        payload.put("finalized", summary.finalized());
        payload.put("histogramLabels", safeBins.stream().map(ScoreBinDto::label).toList());
        payload.put("histogramCounts", safeBins.stream().map(ScoreBinDto::count).toList());
        payload.put(
                "participation",
                Map.of(
                        "submitted", submitted,
                        "autoSubmitted", autoSubmitted,
                        "inProgress", inProgress,
                        "notAttempted", notAttempted));
        return toSafeScriptJson(payload);
    }

    private String toSafeScriptJson(Object value) {
        return jsonMapper.writeValueAsString(value).replace("</", "<\\/");
    }
}
