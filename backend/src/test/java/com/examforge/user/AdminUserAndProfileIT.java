package com.examforge.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.common.exception.ConflictException;
import com.examforge.security.CookieOrHeaderBearerTokenResolver;
import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.admin.AdminUserService;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MvcResult;

class AdminUserAndProfileIT extends AbstractIntegrationTest {

    @Autowired
    UserRepository userRepository;

    @Autowired
    AdminUserService adminUserService;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Test
    void usr01_05_and_sec05_adminUserManagementProfileAndGuards() throws Exception {
        User admin = saveUser(Role.ADMIN, "TempPass123");
        User teacher = saveUser(Role.TEACHER, "TempPass123");
        User student = saveUser(Role.STUDENT, "TempPass123");

        Cookie adminCookie = accessCookie(admin);
        Cookie teacherCookie = accessCookie(teacher);
        Cookie studentCookie = accessCookie(student);

        // SEC-05: teacher and student forbidden on /api/v1/admin/users and /admin/users
        mvc.perform(get("/api/v1/admin/users").cookie(teacherCookie)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/users").cookie(studentCookie)).andExpect(status().isForbidden());
        mvc.perform(get("/admin/users").cookie(teacherCookie)).andExpect(status().isForbidden());
        mvc.perform(get("/admin/users").cookie(studentCookie).header(HttpHeaders.ACCEPT, MediaType.TEXT_HTML_VALUE))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/403"));

        // USR-01: admin creates a teacher via API (201), duplicate email -> 409
        String createdEmail = "newteacher-" + UUID.randomUUID() + "@examforge.local";
        String createBody = "{\"email\":\""
                + createdEmail
                + "\",\"fullName\":\"Dr. Karim\",\"role\":\"TEACHER\",\"temporaryPassword\":\"InitPass123\"}";
        mvc.perform(post("/api/v1/admin/users")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(createdEmail))
                .andExpect(jsonPath("$.role").value("TEACHER"));

        mvc.perform(post("/api/v1/admin/users")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isConflict());

        User createdUser = userRepository.findByEmailIgnoreCase(createdEmail).orElseThrow();

        // USR-02: search/filter paginated users via API & Thymeleaf UI
        mvc.perform(get("/api/v1/admin/users")
                        .param("role", "TEACHER")
                        .param("status", "ACTIVE")
                        .param("q", "Karim")
                        .cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].email").value(createdEmail));

        mvc.perform(get("/admin/users").param("q", "Karim").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Dr. Karim")));
        mvc.perform(get("/admin/users/new").cookie(adminCookie)).andExpect(status().isOk());

        // USR-03: login created user to mint refresh token, change role, disable -> refresh fails 401
        String loginJson = "{\"email\":\"" + createdEmail + "\",\"password\":\"InitPass123\"}";
        MvcResult loginRes = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson))
                .andExpect(status().isOk())
                .andReturn();
        List<String> setCookies = loginRes.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
        String refreshVal = extractCookie(setCookies, "ef_refresh");
        Cookie refreshCookie = new Cookie("ef_refresh", refreshVal);

        mvc.perform(patch("/api/v1/admin/users/" + createdUser.getId() + "/role")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));

        mvc.perform(patch("/api/v1/admin/users/" + createdUser.getId() + "/status")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISABLED"));

        mvc.perform(post("/api/v1/auth/refresh").cookie(refreshCookie)).andExpect(status().isUnauthorized());

        // USR-04: self-disable & self-role-change blocked with 409; last-admin guard blocked with 409
        mvc.perform(patch("/api/v1/admin/users/" + admin.getId() + "/status")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SELF_DISABLE_FORBIDDEN"));

        mvc.perform(patch("/api/v1/admin/users/" + admin.getId() + "/role")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"TEACHER\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SELF_ROLE_CHANGE_FORBIDDEN"));

        verifyLastAdminGuard(admin);

        // USR-05: profile view/update and password change (wrong current -> 400, valid -> login with new pw)
        mvc.perform(get("/profile").cookie(studentCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(student.getEmail())));

        mvc.perform(patch("/api/v1/profile")
                        .cookie(studentCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Updated Student\",\"studentCode\":\"S-99\",\"department\":\"CSE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Updated Student"))
                .andExpect(jsonPath("$.department").value("CSE"));

        mvc.perform(post("/api/v1/profile/change-password")
                        .cookie(studentCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"WrongPass\",\"newPassword\":\"NewPass123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CURRENT_PASSWORD"));

        mvc.perform(post("/api/v1/profile/change-password")
                        .cookie(studentCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"TempPass123\",\"newPassword\":\"NewPass123\"}"))
                .andExpect(status().isNoContent());

        String newLoginJson = "{\"email\":\"" + student.getEmail() + "\",\"password\":\"NewPass123\"}";
        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(newLoginJson))
                .andExpect(status().isOk());

        // Thymeleaf profile POST + admin web form actions work with CSRF
        mvc.perform(post("/profile")
                        .param("fullName", "Student Via Web")
                        .with(csrf())
                        .cookie(studentCookie))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/profile"));
    }

    private void verifyLastAdminGuard(User onlyAdmin) {
        List<User> otherAdmins = new ArrayList<>();
        for (User u : userRepository.findAll()) {
            if (!u.getId().equals(onlyAdmin.getId())
                    && u.getRole() == Role.ADMIN
                    && u.getStatus() == UserStatus.ACTIVE) {
                u.setStatus(UserStatus.DISABLED);
                otherAdmins.add(userRepository.save(u));
            }
        }
        try {
            assertThatThrownBy(() -> adminUserService.updateUserRole(onlyAdmin.getId(), Role.TEACHER, 0L))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("last active admin");
            assertThatThrownBy(() -> adminUserService.updateUserStatus(onlyAdmin.getId(), UserStatus.DISABLED, 0L))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("last active admin");
        } finally {
            for (User restored : otherAdmins) {
                restored.setStatus(UserStatus.ACTIVE);
            }
            if (!otherAdmins.isEmpty()) {
                userRepository.saveAll(otherAdmins);
            }
        }
    }

    private static String extractCookie(List<String> setCookies, String name) {
        for (String header : setCookies) {
            if (header.startsWith(name + "=")) {
                int end = header.indexOf(';');
                if (end > 0) {
                    return header.substring(name.length() + 1, end);
                }
                return header.substring(name.length() + 1);
            }
        }
        throw new AssertionError("Missing cookie " + name);
    }

    private Cookie accessCookie(User user) {
        String token = tokens.rawFor(user.getId(), user.getEmail(), user.getFullName(), user.getRole());
        return new Cookie(CookieOrHeaderBearerTokenResolver.ACCESS_COOKIE_NAME, token);
    }

    private User saveUser(Role role, String rawPassword) {
        String email = role.name().toLowerCase() + "-" + UUID.randomUUID() + "@examforge.local";
        User user = new User(
                email,
                passwordEncoder.encode(rawPassword),
                role.name() + " User",
                role,
                UserStatus.ACTIVE,
                null,
                null);
        user.touchCreated(clock.instant());
        return userRepository.save(user);
    }
}
