package com.examforge.analytics.controller;

import com.examforge.analytics.dto.AnalyticsDtos.AdminDashboardResponse;
import com.examforge.analytics.dto.AnalyticsDtos.StudentDashboardResponse;
import com.examforge.analytics.dto.AnalyticsDtos.TeacherDashboardResponse;
import com.examforge.analytics.service.AnalyticsService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** REST API for role-specific dashboard summaries (Admin, Teacher, Student). */
@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {

    private final AnalyticsService analyticsService;

    public DashboardController(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/admin")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<AdminDashboardResponse> getAdminDashboard() {
        return ResponseEntity.ok(analyticsService.getAdminDashboard());
    }

    @GetMapping("/teacher")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ResponseEntity<TeacherDashboardResponse> getTeacherDashboard(@CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(analyticsService.getTeacherDashboard(user.id()));
    }

    @GetMapping("/student")
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<StudentDashboardResponse> getStudentDashboard(@CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(analyticsService.getStudentDashboard(user.id()));
    }
}
