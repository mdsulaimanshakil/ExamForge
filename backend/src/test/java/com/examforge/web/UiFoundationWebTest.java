package com.examforge.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.security.SecurityConfig;
import com.examforge.support.TestClockConfig;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

@WebMvcTest(controllers = ErrorWebController.class)
@Import({SecurityConfig.class, TestClockConfig.class})
class UiFoundationWebTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    SpringTemplateEngine templateEngine;

    @Test
    void ui01_errorPagesRenderCleanlyWithBrandingAndNoStackTrace() throws Exception {
        mvc.perform(get("/403"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("ExamForge")))
                .andExpect(content().string(containsString("Access denied")))
                .andExpect(content().string(not(containsString("java.lang."))));

        mvc.perform(get("/404"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("ExamForge")))
                .andExpect(content().string(containsString("Page not found")))
                .andExpect(content().string(not(containsString("java.lang."))));

        mvc.perform(get("/500"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("ExamForge")))
                .andExpect(content().string(containsString("Something went wrong")))
                .andExpect(content().string(not(containsString("java.lang."))));
    }

    @Test
    void ui02_staticAssetsArePublicWithoutAuthentication() throws Exception {
        mvc.perform(get("/css/tokens.css"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("--primary")));

        mvc.perform(get("/js/app.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("efToast")));
    }

    @ParameterizedTest
    @CsvSource({
        "ADMIN, /admin/users, admin-overview",
        "TEACHER, /teacher/questions, teacher-overview",
        "STUDENT, /student/exams, student-overview"
    })
    void ui03_sidebarAndLayoutParseCleanlyForAllRoles(String role, String expectedLink, String activeNav) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        var app = JakartaServletWebApplication.buildApplication(request.getServletContext());
        IWebExchange exchange = app.buildExchange(request, response);
        WebContext context = new WebContext(exchange, Locale.ENGLISH);
        context.setVariable("userRole", role);
        context.setVariable("activeNav", activeNav);
        context.setVariable("title", "Dashboard");

        String sidebarHtml = templateEngine.process("fragments/sidebar", context);
        assertThat(sidebarHtml).contains("ExamForge").contains(expectedLink);

        String headHtml = templateEngine.process("fragments/head", context);
        assertThat(headHtml).contains("ef-theme").contains("/css/tokens.css");
    }
}
