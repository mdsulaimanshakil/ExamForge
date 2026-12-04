package com.examforge.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.Role;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@Import(SecurityChainIT.ProbeControllers.class)
class SecurityChainIT extends AbstractIntegrationTest {

    @Test
    void apiUnauthenticatedReturns401ProblemJsonWhileWebRedirectsToLogin() throws Exception {
        // SEC-01 API
        mvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        // SEC-01 Web browser redirect
        mvc.perform(get("/probe/web-protected").header(HttpHeaders.ACCEPT, MediaType.TEXT_HTML_VALUE))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void invalidForgedAndExpiredJwtAreRejected401() throws Exception {
        // SEC-02 malformed & forged
        mvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        mvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, tokens.forged()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        // SEC-03 expired
        mvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, tokens.expired()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void wrongRoleGets403ProblemJsonOnApiAndRedirect403OnWeb() throws Exception {
        // SEC-04 API 403
        mvc.perform(get("/api/v1/probe/admin-only").header(HttpHeaders.AUTHORIZATION, tokens.student(42L)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // Admin succeeds
        mvc.perform(get("/api/v1/probe/admin-only").header(HttpHeaders.AUTHORIZATION, tokens.admin(1L)))
                .andExpect(status().isOk())
                .andExpect(content().string("admin-ok"));

        // Web browser 403 redirects to /403
        String studentJwt = tokens.rawFor(42L, "stu@examforge.local", "Stu", Role.STUDENT);
        mvc.perform(get("/probe/web-admin-only")
                        .header(HttpHeaders.ACCEPT, MediaType.TEXT_HTML_VALUE)
                        .cookie(new Cookie("ef_access", studentJwt)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/403"));
    }

    @Test
    void webChainSilentlyRefreshesExpiredAccessCookieUsingRefreshCookie() throws Exception {
        String email = "silent-" + UUID.randomUUID() + "@examforge.local";
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Silent User\",\"email\":\"" + email
                                + "\",\"password\":\"Silent123\"}"))
                .andExpect(status().isCreated());

        MvcResult login = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Silent123\"}"))
                .andExpect(status().isOk())
                .andReturn();
        List<String> cookies = login.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
        String refresh = cookies.stream()
                .filter(c -> c.startsWith("ef_refresh="))
                .map(c -> c.substring("ef_refresh=".length(), c.indexOf(';')))
                .findFirst()
                .orElseThrow();

        String expiredRaw = tokens.expired().substring("Bearer ".length());

        mvc.perform(get("/probe/web-protected")
                        .header(HttpHeaders.ACCEPT, MediaType.TEXT_HTML_VALUE)
                        .cookie(new Cookie("ef_access", expiredRaw), new Cookie("ef_refresh", refresh)))
                .andExpect(status().isOk())
                .andExpect(header().exists(HttpHeaders.SET_COOKIE))
                .andExpect(content().string("web-ok:" + email));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ProbeControllers {

        @RestController
        static class ProbeController {

            @GetMapping("/api/v1/probe/admin-only")
            @PreAuthorize("hasRole('ADMIN')")
            String apiAdminOnly() {
                return "admin-ok";
            }

            @GetMapping("/probe/web-protected")
            String webProtected(@CurrentUser AuthenticatedUser user) {
                return "web-ok:" + user.email();
            }

            @GetMapping("/probe/web-admin-only")
            @PreAuthorize("hasRole('ADMIN')")
            String webAdminOnly() {
                return "web-admin-ok";
            }
        }
    }
}
