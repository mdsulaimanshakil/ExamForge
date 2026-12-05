package com.examforge.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.support.WebTestUtils;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.test.web.servlet.MvcResult;

class AuthWebControllerIT extends AbstractIntegrationTest {

    @Autowired
    UserRepository userRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    ServletContext servletContext;

    @Test
    void ui04_publicAuthPagesRenderAndProtectedBrowserRouteRedirectsToLogin() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("ExamForge")))
                .andExpect(content().string(containsString("Welcome back")));

        mvc.perform(get("/register"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("Create student account")));

        mvc.perform(get("/teacher").accept(MediaType.TEXT_HTML))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void ui05_registerMismatchShowsInlineErrorAndValidSubmitCreatesStudent() throws Exception {
        String email = "reg-" + UUID.randomUUID() + "@examforge.local";

        mvc.perform(post("/register")
                        .with(csrf())
                        .param("fullName", "Mehedi Hasan")
                        .param("email", email)
                        .param("studentCode", "2023-1-60-001")
                        .param("department", "CSE")
                        .param("password", "Secret123")
                        .param("confirmPassword", "Mismatch123"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/register"))
                .andExpect(model().attributeHasFieldErrors("registerForm", "confirmPassword"))
                .andExpect(content().string(containsString("Passwords do not match.")))
                .andExpect(content().string(containsString("Mehedi Hasan")));

        assertThat(userRepository.findByEmailIgnoreCase(email)).isEmpty();

        mvc.perform(post("/register")
                        .with(csrf())
                        .param("fullName", "Mehedi Hasan")
                        .param("email", email)
                        .param("studentCode", "2023-1-60-001")
                        .param("department", "CSE")
                        .param("password", "Secret123")
                        .param("confirmPassword", "Secret123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?registered=1"));

        User created = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        assertThat(created.getRole()).isEqualTo(Role.STUDENT);
        assertThat(created.getFullName()).isEqualTo("Mehedi Hasan");
    }

    @Test
    void ui06_loginSetsHttpOnlyCookiesRedirectsByRoleRejectsBadLoginAndLogoutClearsCookies() throws Exception {
        User admin = saveUser(Role.ADMIN);
        User teacher = saveUser(Role.TEACHER);
        User student = saveUser(Role.STUDENT);

        MvcResult adminLogin = mvc.perform(post("/login")
                        .with(csrf())
                        .param("email", admin.getEmail())
                        .param("password", "Pass1234"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin"))
                .andReturn();

        List<String> setCookies = adminLogin.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
        assertThat(setCookies)
                .anySatisfy(h -> assertThat(h).contains("ef_access=").contains("HttpOnly"))
                .anySatisfy(h -> assertThat(h).contains("ef_refresh=").contains("HttpOnly"));

        mvc.perform(post("/login")
                        .with(csrf())
                        .param("email", teacher.getEmail())
                        .param("password", "Pass1234"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher"));

        mvc.perform(post("/login")
                        .with(csrf())
                        .param("email", student.getEmail())
                        .param("password", "Pass1234")
                        .param("next", "//evil.example.com"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/student"));

        mvc.perform(post("/login")
                        .with(csrf())
                        .param("email", student.getEmail())
                        .param("password", "WrongPass1"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/login"))
                .andExpect(content().string(containsString("Invalid email or password.")));

        String rawRefresh = extractCookieValue(setCookies, "ef_refresh");
        MvcResult logoutResult = mvc.perform(post("/logout").with(csrf()).cookie(new Cookie("ef_refresh", rawRefresh)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?loggedOut=1"))
                .andReturn();

        List<String> clearedCookies = logoutResult.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
        assertThat(clearedCookies)
                .anySatisfy(h -> assertThat(h).contains("ef_access=;").contains("Max-Age=0"))
                .anySatisfy(h -> assertThat(h).contains("ef_refresh=;").contains("Max-Age=0"));
    }

    @Test
    void ui07_statelessAuthenticatedGetRequestsDoNotRotateXsrfCookieBeforeLogout() throws Exception {
        // Prior MockMvc .with(csrf()) calls replace CsrfFilter's CookieCsrfTokenRepository in the
        // shared Spring context with TestCsrfTokenRepository(HttpSessionCsrfTokenRepository).
        MockHttpServletRequest webChainProbe = get("/register").buildRequest(servletContext);
        CsrfTokenRepository previousRepo = WebTestUtils.getCsrfTokenRepository(webChainProbe);
        WebTestUtils.setCsrfTokenRepository(webChainProbe, CookieCsrfTokenRepository.withHttpOnlyFalse());
        try {
            String email = "logout-flow-" + UUID.randomUUID() + "@examforge.local";

            MvcResult registerPage =
                    mvc.perform(get("/register")).andExpect(status().isOk()).andReturn();
            String xsrf =
                    extractCookieValue(registerPage.getResponse().getHeaders(HttpHeaders.SET_COOKIE), "XSRF-TOKEN");
            String registerCsrf = Jsoup.parse(registerPage.getResponse().getContentAsString())
                    .selectFirst("form[action='/register'] input[name='_csrf']")
                    .val();

            mvc.perform(post("/register")
                            .cookie(new Cookie("XSRF-TOKEN", xsrf))
                            .param("_csrf", registerCsrf)
                            .param("fullName", "Logout Flow Student")
                            .param("email", email)
                            .param("password", "Secret123")
                            .param("confirmPassword", "Secret123"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/login?registered=1"));

            MvcResult loginPage = mvc.perform(get("/login?registered=1").cookie(new Cookie("XSRF-TOKEN", xsrf)))
                    .andExpect(status().isOk())
                    .andReturn();
            String loginCsrf = Jsoup.parse(loginPage.getResponse().getContentAsString())
                    .selectFirst("form[action='/login'] input[name='_csrf']")
                    .val();

            MvcResult loginResult = mvc.perform(post("/login")
                            .cookie(new Cookie("XSRF-TOKEN", xsrf))
                            .param("_csrf", loginCsrf)
                            .param("email", email)
                            .param("password", "Secret123"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/student"))
                    .andReturn();

            List<String> authHeaders = loginResult.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
            Cookie accessCookie = new Cookie("ef_access", extractCookieValue(authHeaders, "ef_access"));
            Cookie refreshCookie = new Cookie("ef_refresh", extractCookieValue(authHeaders, "ef_refresh"));
            Cookie xsrfCookie = new Cookie("XSRF-TOKEN", xsrf);

            MvcResult studentPage = mvc.perform(get("/student").cookie(accessCookie, refreshCookie, xsrfCookie))
                    .andExpect(status().isOk())
                    .andReturn();
            assertThat(studentPage.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                    .noneSatisfy(h -> assertThat(h).startsWith("XSRF-TOKEN="));

            String logoutCsrf = Jsoup.parse(studentPage.getResponse().getContentAsString())
                    .selectFirst("form[action='/logout'] input[name='_csrf']")
                    .val();

            // Simulate HTMX bell widget load/poll happening while the dashboard is open.
            MvcResult bellResult = mvc.perform(get("/notifications/bell")
                            .header("HX-Request", "true")
                            .cookie(accessCookie, refreshCookie, xsrfCookie))
                    .andExpect(status().isOk())
                    .andReturn();
            assertThat(bellResult.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                    .noneSatisfy(h -> assertThat(h).startsWith("XSRF-TOKEN="));

            mvc.perform(post("/logout")
                            .header(HttpHeaders.ACCEPT, MediaType.TEXT_HTML_VALUE)
                            .cookie(accessCookie, refreshCookie, xsrfCookie)
                            .param("_csrf", logoutCsrf))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/login?loggedOut=1"));
        } finally {
            WebTestUtils.setCsrfTokenRepository(webChainProbe, previousRepo);
        }
    }

    private User saveUser(Role role) {
        String email = role.name().toLowerCase() + "-" + UUID.randomUUID() + "@examforge.local";
        User user = new User(
                email, passwordEncoder.encode("Pass1234"), role.name() + " User", role, UserStatus.ACTIVE, null, null);
        user.touchCreated(clock.instant());
        return userRepository.save(user);
    }

    private static String extractCookieValue(List<String> setCookieHeaders, String name) {
        for (String header : setCookieHeaders) {
            if (header.startsWith(name + "=")) {
                int end = header.indexOf(';');
                return end > 0 ? header.substring(name.length() + 1, end) : header.substring(name.length() + 1);
            }
        }
        throw new AssertionError("Missing Set-Cookie header for " + name);
    }
}
