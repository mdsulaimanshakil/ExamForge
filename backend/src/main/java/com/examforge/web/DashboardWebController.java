package com.examforge.web;

import com.examforge.analytics.service.AnalyticsService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Thymeleaf controller for Admin, Teacher, and Student role overview dashboards. */
@Controller
public class DashboardWebController {

    private final AnalyticsService analyticsService;

    public DashboardWebController(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/admin")
    @PreAuthorize("hasRole('ADMIN')")
    public String adminDashboard(Model model) {
        model.addAttribute("dashboardRole", "ADMIN");
        model.addAttribute("pageTitle", "Admin Dashboard");
        model.addAttribute("activeNav", "admin-overview");
        model.addAttribute("admin", analyticsService.getAdminDashboard());
        return "dashboard/index";
    }

    @GetMapping("/teacher")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String teacherDashboard(@CurrentUser AuthenticatedUser user, Model model) {
        model.addAttribute("dashboardRole", "TEACHER");
        model.addAttribute("pageTitle", "Teacher Dashboard");
        model.addAttribute("activeNav", "teacher-overview");
        model.addAttribute("teacher", analyticsService.getTeacherDashboard(user.id()));
        return "dashboard/index";
    }

    @GetMapping("/student")
    @PreAuthorize("hasRole('STUDENT')")
    public String studentDashboard(@CurrentUser AuthenticatedUser user, Model model) {
        model.addAttribute("dashboardRole", "STUDENT");
        model.addAttribute("pageTitle", "Student Dashboard");
        model.addAttribute("activeNav", "student-overview");
        model.addAttribute("student", analyticsService.getStudentDashboard(user.id()));
        return "dashboard/index";
    }
}

