package com.examforge.analytics.controller;

import com.examforge.analytics.dto.AnalyticsDtos.ExamAnalyticsSummary;
import com.examforge.analytics.dto.AnalyticsDtos.QuestionItemAnalysis;
import com.examforge.analytics.dto.AnalyticsDtos.ScoreBinDto;
import com.examforge.analytics.dto.AnalyticsDtos.StudentPerformanceResponse;
import com.examforge.analytics.dto.AnalyticsDtos.TopPerformerRow;
import com.examforge.analytics.service.AnalyticsService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST API for exam analytics, score distribution, item analysis, and student performance. */
@RestController
@RequestMapping("/api/v1/analytics")
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    public AnalyticsController(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/exams/{examId}/summary")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ResponseEntity<ExamAnalyticsSummary> getExamSummary(
            @PathVariable Long examId, @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(analyticsService.getExamSummary(examId, user));
    }

    @GetMapping("/exams/{examId}/score-distribution")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ResponseEntity<List<ScoreBinDto>> getScoreDistribution(
            @PathVariable Long examId,
            @RequestParam(value = "bins", defaultValue = "10") int bins,
            @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(analyticsService.getScoreDistribution(examId, bins, user));
    }

    @GetMapping("/exams/{examId}/questions")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ResponseEntity<List<QuestionItemAnalysis>> getQuestionItemAnalysis(
            @PathVariable Long examId, @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(analyticsService.getQuestionItemAnalysis(examId, user));
    }

    @GetMapping("/exams/{examId}/top-performers")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ResponseEntity<List<TopPerformerRow>> getTopPerformers(
            @PathVariable Long examId,
            @RequestParam(value = "limit", defaultValue = "10") int limit,
            @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(analyticsService.getTopPerformers(examId, limit, user));
    }

    @GetMapping("/students/me/performance")
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<StudentPerformanceResponse> getMyPerformance(@CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(analyticsService.getStudentPerformance(user.id(), user));
    }

    @GetMapping("/students/{studentId}/performance")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<StudentPerformanceResponse> getStudentPerformance(
            @PathVariable Long studentId, @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(analyticsService.getStudentPerformance(studentId, user));
    }
}
