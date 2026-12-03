package com.examforge.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MvcResult;

class AuthFlowIT extends AbstractIntegrationTest {

    @Autowired
    UserRepository userRepository;

    @Autowired
    RefreshTokenRepository refreshTokenRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Test
    void registerSuccessDuplicateCaseInsensitiveAndRoleInjectionIgnored() throws Exception {
        String email = "student-" + UUID.randomUUID() + "@examforge.local";

        // AUTH-01 + AUTH-04 (role ADMIN in payload must be ignored)
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Nadia\",\"email\":\"" + email
                                + "\",\"password\":\"Pass1234\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("STUDENT"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        User saved = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        assertThat(saved.getRole()).isEqualTo(Role.STUDENT);
        assertThat(passwordEncoder.matches("Pass1234", saved.getPasswordHash())).isTrue();

        // AUTH-02 (case-insensitive duplicate)
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Dup\",\"email\":\"" + email.toUpperCase()
                                + "\",\"password\":\"Pass1234\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
    }

    @Test
    void loginRefreshRotationReuseDetectionLogoutAndMeFlow() throws Exception {
        String email = "flow-" + UUID.randomUUID() + "@examforge.local";
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Flow Student\",\"email\":\"" + email
                                + "\",\"password\":\"Secret123\"}"))
                .andExpect(status().isCreated());

        // AUTH-05 login sets ef_access and ef_refresh HttpOnly cookies
        MvcResult loginRes = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Secret123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.email").value(email))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist())
                .andReturn();

        List<String> setCookies = loginRes.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
        assertThat(setCookies)
                .anyMatch(c -> c.startsWith("ef_access=") && c.contains("HttpOnly") && c.contains("SameSite=Strict"));
        assertThat(setCookies)
                .anyMatch(c -> c.startsWith("ef_refresh=") && c.contains("HttpOnly") && c.contains("SameSite=Strict"));

        String access1 = extractCookieValue(setCookies, "ef_access");
        String refresh1 = extractCookieValue(setCookies, "ef_refresh");

        // AUTH-14 /me works via Bearer AND via ef_access cookie
        mvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + access1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        mvc.perform(get("/api/v1/auth/me").cookie(new Cookie("ef_access", access1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));

        // AUTH-09 refresh rotates cookie & marks old token used
        MvcResult refreshRes = mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("ef_refresh", refresh1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();
        String refresh2 = extractCookieValue(refreshRes.getResponse().getHeaders(HttpHeaders.SET_COOKIE), "ef_refresh");
        assertThat(refresh2).isNotEqualTo(refresh1);
        assertThat(refreshTokenRepository
                        .findByTokenHash(AuthService.sha256Hex(refresh1))
                        .orElseThrow()
                        .getUsedAt())
                .isNotNull();

        // AUTH-10 reusing old refresh1 fails 401 AND revokes entire family (refresh2 now fails too!)
        mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("ef_refresh", refresh1)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_INVALID"));

        mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("ef_refresh", refresh2)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_INVALID"));

        // AUTH-12 logout clears cookies and revokes family
        MvcResult login2 = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Secret123\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String refresh3 = extractCookieValue(login2.getResponse().getHeaders(HttpHeaders.SET_COOKIE), "ef_refresh");

        MvcResult logoutRes = mvc.perform(post("/api/v1/auth/logout").cookie(new Cookie("ef_refresh", refresh3)))
                .andExpect(status().isNoContent())
                .andReturn();
        assertThat(logoutRes.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .anyMatch(c -> c.startsWith("ef_refresh=") && c.contains("Max-Age=0"));

        mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("ef_refresh", refresh3)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_INVALID"));
    }

    @Test
    void loginLockoutDisabledUserAndNoUserEnumeration() throws Exception {
        String email = "lock-" + UUID.randomUUID() + "@examforge.local";
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Lock Test\",\"email\":\"" + email + "\",\"password\":\"Valid1234\"}"))
                .andExpect(status().isCreated());

        // AUTH-06 unknown email and wrong password return identical error code & message
        String unknownBody = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nobody-" + UUID.randomUUID()
                                + "@examforge.local\",\"password\":\"Wrong1234\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(unknownBody).contains("Invalid email or password.");

        // 4 failures -> 401; 5th failure locks -> 423 ACCOUNT_LOCKED
        for (int i = 0; i < 4; i++) {
            mvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + email + "\",\"password\":\"Wrong1234\"}"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        }
        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Wrong1234\"}"))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"))
                .andExpect(jsonPath("$.lockedUntil").exists());

        // AUTH-07 correct password still locked until +16 minutes
        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Valid1234\"}"))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));

        clock.advance(Duration.ofMinutes(16));
        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Valid1234\"}"))
                .andExpect(status().isOk());

        // AUTH-08 disabled user -> 401 INVALID_CREDENTIALS
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        user.setStatus(UserStatus.DISABLED);
        userRepository.saveAndFlush(user);

        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Valid1234\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void adminBootstrapCreatesExactlyOneAdminIdempotently() {
        String adminEmail = "boot-admin-" + UUID.randomUUID() + "@examforge.local";
        AdminBootstrapRunner runner =
                new AdminBootstrapRunner(userRepository, passwordEncoder, clock, adminEmail, "BootPass123!");

        runner.run(null);
        runner.run(null);

        User admin = userRepository.findByEmailIgnoreCase(adminEmail).orElseThrow();
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(passwordEncoder.matches("BootPass123!", admin.getPasswordHash()))
                .isTrue();
    }

    private static String extractCookieValue(List<String> setCookieHeaders, String name) {
        String prefix = name + "=";
        return setCookieHeaders.stream()
                .filter(h -> h.startsWith(prefix))
                .map(h -> h.substring(prefix.length(), h.indexOf(';')))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing cookie " + name));
    }
}
