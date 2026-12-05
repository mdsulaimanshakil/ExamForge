package com.examforge.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.htmlunit.WebClient;
import org.htmlunit.html.DomElement;
import org.htmlunit.html.DomNode;
import org.htmlunit.html.HtmlInput;
import org.htmlunit.html.HtmlLabel;
import org.htmlunit.html.HtmlOption;
import org.htmlunit.html.HtmlPage;
import org.htmlunit.html.HtmlSelect;
import org.htmlunit.html.HtmlTextArea;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * End-to-end semantic accessibility audit and role-based access control checks.
 */
@Tag("e2e")
class SecurityAccessE2EIT extends AbstractE2ETest {

    private static final Set<String> NON_LABELABLE_INPUT_TYPES =
            Set.of("hidden", "submit", "button", "reset", "image");

    @Test
    void semanticStructureAndAccessibilityAudit() throws IOException {
        try (WebClient anonClient = createWebClient()) {
            assertAccessiblePage(getHtmlPage(anonClient, "/login"), "/login");
        }

        try (WebClient adminClient = createWebClient()) {
            loginViaUi(adminClient, adminEmail(), adminPassword());
            assertAccessiblePage(getHtmlPage(adminClient, "/admin"), "/admin");
            assertAccessiblePage(getHtmlPage(adminClient, "/notifications"), "/notifications");
        }

        try (WebClient teacherClient = createWebClient()) {
            loginViaUi(teacherClient, teacherEmail(), teacherPassword());
            assertAccessiblePage(getHtmlPage(teacherClient, "/teacher"), "/teacher");
            assertAccessiblePage(
                    getHtmlPage(teacherClient, "/teacher/exams"), "/teacher/exams");
        }

        try (WebClient studentClient = createWebClient()) {
            loginViaUi(studentClient, studentEmail(), studentPassword());
            assertAccessiblePage(getHtmlPage(studentClient, "/student"), "/student");
            assertAccessiblePage(
                    getHtmlPage(studentClient, "/student/exams"), "/student/exams");
        }
    }

    @Test
    void roleBasedAccessControlDeniesUnauthorizedAccess()
            throws IOException, InterruptedException {
        try (WebClient studentClient = createWebClient()) {
            loginViaUi(studentClient, studentEmail(), studentPassword());
            for (String forbiddenPath :
                    List.of("/teacher/exams", "/admin/users", "/admin/audit-logs")) {
                HtmlPage denied = getHtmlPage(studentClient, forbiddenPath);
                assertThat(statusCode(denied))
                        .as("Student accessing %s should be forbidden", forbiddenPath)
                        .isEqualTo(403);
            }
        }

        try (WebClient teacherClient = createWebClient()) {
            loginViaUi(teacherClient, teacherEmail(), teacherPassword());
            for (String forbiddenPath : List.of("/admin/users", "/student/exams")) {
                HtmlPage denied = getHtmlPage(teacherClient, forbiddenPath);
                assertThat(statusCode(denied))
                        .as("Teacher accessing %s should be forbidden", forbiddenPath)
                        .isEqualTo(403);
            }
        }

        HttpClient noRedirectClient = createNoRedirectHttpClient();
        for (String protectedPath : List.of("/student", "/teacher", "/admin")) {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url(protectedPath)))
                    .timeout(Duration.ofSeconds(10))
                    .header("Accept", "text/html")
                    .GET()
                    .build();
            HttpResponse<Void> response =
                    noRedirectClient.send(request, HttpResponse.BodyHandlers.discarding());
            assertThat(response.statusCode())
                    .as("Unauthenticated %s should redirect to login", protectedPath)
                    .isEqualTo(302);
            assertThat(response.headers().firstValue("Location").orElse(""))
                    .contains("/login");
        }
    }

    private void assertAccessiblePage(HtmlPage page, String route) {
        assertThat(statusCode(page)).as("Status code for %s", route).isEqualTo(200);
        DomElement html = page.getDocumentElement();
        assertThat(html.getAttribute("lang").toLowerCase())
                .as("<html lang> on %s", route)
                .startsWith("en");
        assertThat(page.getTitleText().trim())
                .as("Non-empty <title> on %s", route)
                .isNotEmpty();
        assertThat(page.getElementsByTagName("main"))
                .as("Single <main> landmark on %s", route)
                .hasSize(1);
        assertThat(page.getElementsByTagName("h1"))
                .as("At least one <h1> heading on %s", route)
                .isNotEmpty();

        for (DomElement img : page.getElementsByTagName("img")) {
            assertThat(img.hasAttribute("alt"))
                    .as("Image alt attribute missing on %s", route)
                    .isTrue();
        }

        Set<String> labeledIds = collectLabelForTargets(page);
        for (DomElement element : page.getElementsByTagName("input")) {
            assertVisibleControlLabeled(element, labeledIds, route);
        }
        for (DomElement element : page.getElementsByTagName("select")) {
            assertVisibleControlLabeled(element, labeledIds, route);
        }
        for (DomElement element : page.getElementsByTagName("textarea")) {
            assertVisibleControlLabeled(element, labeledIds, route);
        }
    }

    private Set<String> collectLabelForTargets(HtmlPage page) {
        Set<String> targets = new HashSet<>();
        for (DomElement element : page.getElementsByTagName("label")) {
            String targetId = element.getAttribute("for");
            if (!targetId.isBlank() && !element.asNormalizedText().isBlank()) {
                targets.add(targetId);
            }
        }
        return targets;
    }

    private void assertVisibleControlLabeled(
            DomElement control, Set<String> labeledIds, String route) {
        if (isHiddenControl(control)) {
            return;
        }
        if (control instanceof HtmlInput input) {
            String type = input.getTypeAttribute().toLowerCase();
            if (NON_LABELABLE_INPUT_TYPES.contains(type)) {
                return;
            }
        }
        boolean hasLabel = hasAccessibleName(control, labeledIds);
        assertThat(hasLabel)
                .as(
                        "Visible control <%s name='%s' id='%s'> on %s lacks accessible label",
                        control.getTagName(),
                        control.getAttribute("name"),
                        control.getAttribute("id"),
                        route)
                .isTrue();
    }

    private boolean isHiddenControl(DomElement element) {
        if (element.hasAttribute("hidden")) {
            return true;
        }
        String classes = " " + element.getAttribute("class") + " ";
        return classes.contains(" hidden ") || classes.contains(" sr-only ");
    }

    private boolean hasAccessibleName(DomElement control, Set<String> labeledIds) {
        if (!control.getAttribute("aria-label").isBlank()
                || !control.getAttribute("aria-labelledby").isBlank()
                || !control.getAttribute("title").isBlank()
                || !control.getAttribute("placeholder").isBlank()) {
            return true;
        }
        String id = control.getAttribute("id");
        if (!id.isBlank() && labeledIds.contains(id)) {
            return true;
        }
        DomNode parent = control.getParentNode();
        while (parent != null) {
            if (parent instanceof HtmlLabel label && !label.asNormalizedText().isBlank()) {
                return true;
            }
            parent = parent.getParentNode();
        }
        if (control instanceof HtmlSelect select) {
            return select.getOptions().stream()
                    .map(HtmlOption::getText)
                    .anyMatch(text -> text != null && !text.isBlank());
        }
        if (control instanceof HtmlTextArea textarea) {
            return !textarea.getAttribute("placeholder").isBlank();
        }
        return false;
    }
}

