package com.examforge.web;

import com.examforge.common.exception.ApiException;
import com.examforge.common.web.PageResponse;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import com.examforge.user.Role;
import com.examforge.user.UserStatus;
import com.examforge.user.admin.AdminUserDtos.AdminUserSummary;
import com.examforge.user.admin.AdminUserDtos.CreateUserRequest;
import com.examforge.user.admin.AdminUserService;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Thymeleaf controller for admin user directory, provisioning, roles, status, and resets. */
@Controller
@RequestMapping("/admin/users")
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserWebController {

    private final AdminUserService adminUserService;

    public AdminUserWebController(AdminUserService adminUserService) {
        this.adminUserService = adminUserService;
    }

    @GetMapping
    public String list(
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20) Pageable pageable,
            @CurrentUser AuthenticatedUser actor,
            Model model) {
        PageResponse<AdminUserSummary> page = adminUserService.listUsers(role, status, q, pageable);
        model.addAttribute("page", page);
        model.addAttribute("role", role);
        model.addAttribute("status", status);
        model.addAttribute("q", q);
        model.addAttribute("roles", Role.values());
        model.addAttribute("statuses", UserStatus.values());
        model.addAttribute("currentAdminId", actor.id());
        return "admin/users/list";
    }

    @GetMapping("/new")
    public String newForm(Model model) {
        model.addAttribute("roles", Role.values());
        model.addAttribute("defaultRole", Role.TEACHER);
        return "admin/users/form";
    }

    @PostMapping
    public String create(
            @RequestParam String email,
            @RequestParam String fullName,
            @RequestParam Role role,
            @RequestParam String temporaryPassword,
            @RequestParam(required = false) String studentCode,
            @RequestParam(required = false) String department,
            @CurrentUser AuthenticatedUser actor,
            RedirectAttributes redirect) {
        try {
            CreateUserRequest req = new CreateUserRequest(
                    email,
                    fullName,
                    role,
                    temporaryPassword,
                    null,
                    studentCode,
                    department);
            AdminUserSummary created = adminUserService.createUser(req, actor.id());
            redirect.addFlashAttribute("successMessage", "Created user " + created.email() + ".");
            return "redirect:/admin/users";
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/admin/users/new";
        }
    }

    @PostMapping("/{id}/role")
    public String updateRole(
            @PathVariable Long id,
            @RequestParam Role role,
            @CurrentUser AuthenticatedUser actor,
            RedirectAttributes redirect) {
        try {
            adminUserService.updateUserRole(id, role, actor.id());
            redirect.addFlashAttribute("successMessage", "User role updated.");
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/admin/users";
    }

    @PostMapping("/{id}/status")
    public String updateStatus(
            @PathVariable Long id,
            @RequestParam UserStatus status,
            @CurrentUser AuthenticatedUser actor,
            RedirectAttributes redirect) {
        try {
            adminUserService.updateUserStatus(id, status, actor.id());
            redirect.addFlashAttribute("successMessage", "User status updated.");
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/admin/users";
    }

    @PostMapping("/{id}/reset-password")
    public String resetPassword(
            @PathVariable Long id,
            @RequestParam String temporaryPassword,
            @CurrentUser AuthenticatedUser actor,
            RedirectAttributes redirect) {
        try {
            adminUserService.resetPassword(id, temporaryPassword, actor.id());
            redirect.addFlashAttribute("successMessage", "Password reset and active sessions revoked.");
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/admin/users";
    }
}
