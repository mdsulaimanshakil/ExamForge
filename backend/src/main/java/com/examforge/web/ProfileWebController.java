package com.examforge.web;

import com.examforge.auth.AuthCookieService;
import com.examforge.common.exception.ApiException;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import com.examforge.user.profile.ProfileDtos.UpdateProfileRequest;
import com.examforge.user.profile.ProfileService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Thymeleaf controller for self-service user profile and password management. */
@Controller
@RequestMapping("/profile")
@PreAuthorize("isAuthenticated()")
public class ProfileWebController {

    private final ProfileService profileService;
    private final AuthCookieService authCookieService;

    public ProfileWebController(ProfileService profileService, AuthCookieService authCookieService) {
        this.profileService = profileService;
        this.authCookieService = authCookieService;
    }

    @GetMapping
    public String view(@CurrentUser AuthenticatedUser user, Model model) {
        model.addAttribute("profile", profileService.getProfile(user.id()));
        return "profile/index";
    }

    @PostMapping
    public String updateProfile(
            @RequestParam String fullName,
            @RequestParam(required = false) String studentCode,
            @RequestParam(required = false) String department,
            @CurrentUser AuthenticatedUser user,
            RedirectAttributes redirect) {
        if (fullName == null || fullName.trim().isEmpty() || fullName.trim().length() > 120) {
            redirect.addFlashAttribute("errorMessage", "Full name is required (max 120 chars).");
            return "redirect:/profile";
        }
        try {
            UpdateProfileRequest req = new UpdateProfileRequest(fullName, studentCode, department);
            profileService.updateProfile(user.id(), req);
            redirect.addFlashAttribute("successMessage", "Profile updated.");
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/profile";
    }

    @PostMapping("/change-password")
    public String changePassword(
            @RequestParam String currentPassword,
            @RequestParam String newPassword,
            @RequestParam(required = false) String confirmPassword,
            @CurrentUser AuthenticatedUser user,
            HttpServletRequest request,
            RedirectAttributes redirect) {
        if (confirmPassword != null && !confirmPassword.equals(newPassword)) {
            redirect.addFlashAttribute("errorMessage", "New password and confirmation do not match.");
            return "redirect:/profile";
        }
        try {
            String rawRefresh = extractRefreshCookie(request);
            profileService.changePassword(user.id(), currentPassword, newPassword, rawRefresh);
            redirect.addFlashAttribute("successMessage", "Password updated successfully.");
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/profile";
    }

    private String extractRefreshCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        String cookieName = authCookieService.refreshCookieName();
        for (Cookie cookie : cookies) {
            if (cookieName.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}

