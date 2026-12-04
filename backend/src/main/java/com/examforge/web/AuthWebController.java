package com.examforge.web;

import com.examforge.auth.AuthCookieService;
import com.examforge.auth.AuthErrorCodes;
import com.examforge.auth.AuthService;
import com.examforge.auth.dto.LoginRequest;
import com.examforge.auth.dto.LoginResult;
import com.examforge.auth.dto.RegisterRequest;
import com.examforge.common.exception.ApiException;
import com.examforge.common.exception.ConflictException;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUserArgumentResolver;
import com.examforge.user.Role;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Thymeleaf controller for public landing redirect, browser login, student registration, and
 * cookie-clearing logout. Delegates credential verification and token minting to {@link AuthService}.
 */
@Controller
public class AuthWebController {

    private final AuthService authService;
    private final AuthCookieService authCookieService;

    public AuthWebController(AuthService authService, AuthCookieService authCookieService) {
        this.authService = authService;
        this.authCookieService = authCookieService;
    }

    @GetMapping("/")
    public String home() {
        AuthenticatedUser currentUser = CurrentUserArgumentResolver.resolveFromSecurityContext();
        if (currentUser != null) {
            return "redirect:" + dashboardPathFor(currentUser.role());
        }
        return "redirect:/login";
    }

    @GetMapping("/login")
    public String loginPage(@RequestParam(value = "next", required = false) String next, Model model) {
        AuthenticatedUser currentUser = CurrentUserArgumentResolver.resolveFromSecurityContext();
        if (currentUser != null) {
            return "redirect:" + dashboardPathFor(currentUser.role());
        }
        if (!model.containsAttribute("loginForm")) {
            model.addAttribute("loginForm", new LoginForm());
        }
        if (isSafeRelativeUrl(next)) {
            model.addAttribute("next", next);
        }
        return "auth/login";
    }

    @PostMapping("/login")
    public String submitLogin(
            @Valid @ModelAttribute("loginForm") LoginForm form,
            BindingResult bindingResult,
            @RequestParam(value = "next", required = false) String next,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent,
            HttpServletResponse response,
            Model model) {
        String safeNext = isSafeRelativeUrl(next) ? next : null;
        if (safeNext != null) {
            model.addAttribute("next", safeNext);
        }
        if (bindingResult.hasErrors()) {
            form.setPassword(null);
            return "auth/login";
        }
        try {
            LoginRequest request = new LoginRequest(form.getEmail(), form.getPassword());
            LoginResult result = authService.login(request, userAgent);
            authCookieService.addAuthCookies(response, result.accessToken(), result.rawRefreshToken());
            String target =
                    safeNext != null ? safeNext : dashboardPathFor(result.user().role());
            return "redirect:" + target;
        } catch (ApiException ex) {
            form.setPassword(null);
            model.addAttribute("loginError", ex.getMessage());
            if (AuthErrorCodes.ACCOUNT_LOCKED.equals(ex.getCode())) {
                Object lockedUntil = ex.getProperties().get("lockedUntil");
                if (lockedUntil instanceof Instant instant) {
                    model.addAttribute("lockedUntil", DateTimeFormatter.ISO_INSTANT.format(instant));
                }
            }
            return "auth/login";
        }
    }

    @GetMapping("/register")
    public String registerPage(Model model) {
        AuthenticatedUser currentUser = CurrentUserArgumentResolver.resolveFromSecurityContext();
        if (currentUser != null) {
            return "redirect:" + dashboardPathFor(currentUser.role());
        }
        if (!model.containsAttribute("registerForm")) {
            model.addAttribute("registerForm", new RegisterForm());
        }
        return "auth/register";
    }

    @PostMapping("/register")
    public String submitRegister(
            @Valid @ModelAttribute("registerForm") RegisterForm form,
            BindingResult bindingResult,
            RedirectAttributes redirectAttributes,
            Model model) {
        if (form.getPassword() != null && !form.getPassword().equals(form.getConfirmPassword())) {
            bindingResult.rejectValue("confirmPassword", "password.mismatch", "Passwords do not match.");
        }
        if (bindingResult.hasErrors()) {
            clearPasswords(form);
            return "auth/register";
        }
        try {
            authService.register(new RegisterRequest(
                    form.getFullName(),
                    form.getEmail(),
                    form.getPassword(),
                    form.getStudentCode(),
                    form.getDepartment()));
            redirectAttributes.addFlashAttribute(
                    "registeredMessage", "Account created successfully. Sign in to continue.");
            return "redirect:/login?registered=1";
        } catch (ConflictException ex) {
            clearPasswords(form);
            bindingResult.rejectValue("email", "email.duplicate", ex.getMessage());
            return "auth/register";
        } catch (ApiException ex) {
            clearPasswords(form);
            model.addAttribute("registerError", ex.getMessage());
            return "auth/register";
        }
    }

    @PostMapping("/logout")
    public String logout(HttpServletRequest request, HttpServletResponse response) {
        authService.logout(extractRefreshCookie(request));
        authCookieService.clearAuthCookies(response);
        return "redirect:/login?loggedOut=1";
    }

    static String dashboardPathFor(Role role) {
        if (role == null) {
            return "/login";
        }
        return switch (role) {
            case ADMIN -> "/admin";
            case TEACHER -> "/teacher";
            case STUDENT -> "/student";
        };
    }

    static boolean isSafeRelativeUrl(String next) {
        if (next == null || next.isBlank()) {
            return false;
        }
        return next.startsWith("/")
                && !next.startsWith("//")
                && !next.startsWith("/\\")
                && !next.contains("\r")
                && !next.contains("\n");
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

    private static void clearPasswords(RegisterForm form) {
        form.setPassword(null);
        form.setConfirmPassword(null);
    }

    public static class LoginForm {

        @NotBlank(message = "Email is required.")
        @Email(message = "Enter a valid email address.")
        private String email;

        @NotBlank(message = "Password is required.")
        private String password;

        public String getEmail() {
            return email;
        }

        public void setEmail(String email) {
            this.email = email;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }
    }

    public static class RegisterForm {

        @NotBlank(message = "Full name is required.")
        @Size(max = 120, message = "Full name must be at most 120 characters.")
        private String fullName;

        @NotBlank(message = "Email is required.")
        @Email(message = "Enter a valid email address.")
        @Size(max = 255, message = "Email must be at most 255 characters.")
        private String email;

        @Size(max = 40, message = "Student ID must be at most 40 characters.")
        private String studentCode;

        @Size(max = 120, message = "Department must be at most 120 characters.")
        private String department;

        @NotBlank(message = "Password is required.")
        @Size(min = 8, max = 72, message = "Password must be 8 to 72 characters.")
        @Pattern(
                regexp = "^(?=.*[A-Za-z])(?=.*\\d).+$",
                message = "Password must contain at least one letter and one digit.")
        private String password;

        @NotBlank(message = "Please confirm your password.")
        private String confirmPassword;

        public String getFullName() {
            return fullName;
        }

        public void setFullName(String fullName) {
            this.fullName = fullName;
        }

        public String getEmail() {
            return email;
        }

        public void setEmail(String email) {
            this.email = email;
        }

        public String getStudentCode() {
            return studentCode;
        }

        public void setStudentCode(String studentCode) {
            this.studentCode = studentCode;
        }

        public String getDepartment() {
            return department;
        }

        public void setDepartment(String department) {
            this.department = department;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public String getConfirmPassword() {
            return confirmPassword;
        }

        public void setConfirmPassword(String confirmPassword) {
            this.confirmPassword = confirmPassword;
        }
    }
}
