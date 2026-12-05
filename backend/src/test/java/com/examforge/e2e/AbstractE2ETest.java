package com.examforge.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.htmlunit.BrowserVersion;
import org.htmlunit.HttpMethod;
import org.htmlunit.Page;
import org.htmlunit.SilentCssErrorHandler;
import org.htmlunit.WebClient;
import org.htmlunit.WebRequest;
import org.htmlunit.html.DomElement;
import org.htmlunit.html.HtmlButton;
import org.htmlunit.html.HtmlElement;
import org.htmlunit.html.HtmlForm;
import org.htmlunit.html.HtmlInput;
import org.htmlunit.html.HtmlPage;
import org.htmlunit.util.NameValuePair;

/**
 * Shared HtmlUnit and HTTP client harness for live black-box E2E tests.
 */
public abstract class AbstractE2ETest {

    private static final Pattern ACCESS_TOKEN_PATTERN =
            Pattern.compile("\"accessToken\"\\s*:\\s*\"([^\"]+)\"");

    protected String baseUrl() {
        String configured = firstNonBlank(
                System.getProperty("e2e.baseUrl"),
                System.getProperty("examforge.e2e.baseUrl"),
                System.getenv("E2E_BASE_URL"));
        String raw = configured != null ? configured : "http://127.0.0.1:8080";
        return raw.endsWith("/") ? raw.substring(0, raw.length() - 1) : raw;
    }

    protected String url(String path) {
        String normalized = path.startsWith("/") ? path : "/" + path;
        return baseUrl() + normalized;
    }

    protected String adminEmail() {
        String configured = firstNonBlank(
                System.getProperty("e2e.adminEmail"), System.getenv("ADMIN_EMAIL"));
        return configured != null ? configured : "admin@examforge.local";
    }

    protected String adminPassword() {
        String configured = firstNonBlank(
                System.getProperty("e2e.adminPassword"), System.getenv("ADMIN_PASSWORD"));
        return configured != null ? configured : "AdminPass123!";
    }

    protected String teacherEmail() {
        return "teacher1@examforge.local";
    }

    protected String teacherPassword() {
        return "Demo1234!";
    }

    protected String studentEmail() {
        return "student1@examforge.local";
    }

    protected String studentPassword() {
        return "Demo1234!";
    }

    protected WebClient createWebClient() {
        WebClient client = new WebClient(BrowserVersion.CHROME);
        client.getOptions().setJavaScriptEnabled(false);
        client.getOptions().setCssEnabled(false);
        client.getOptions().setThrowExceptionOnFailingStatusCode(false);
        client.getOptions().setThrowExceptionOnScriptError(false);
        client.getOptions().setRedirectEnabled(true);
        client.setCssErrorHandler(new SilentCssErrorHandler());
        return client;
    }

    protected HttpClient createNoRedirectHttpClient() {
        return HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    protected HtmlPage loginViaUi(WebClient client, String email, String password)
            throws IOException {
        HtmlPage loginPage = getHtmlPage(client, "/login");
        assertThat(statusCode(loginPage)).isEqualTo(200);
        HtmlForm loginForm = findFormByActionContaining(loginPage, "/login");
        loginForm.getInputByName("email").setValue(email);
        loginForm.getInputByName("password").setValue(password);
        Page result = clickSubmit(loginForm);
        assertThat(result).isInstanceOf(HtmlPage.class);
        return (HtmlPage) result;
    }

    protected HtmlPage getHtmlPage(WebClient client, String path) throws IOException {
        Page page = client.getPage(url(path));
        assertThat(page).isInstanceOf(HtmlPage.class);
        return (HtmlPage) page;
    }

    protected Page getRawPage(WebClient client, String path) throws IOException {
        return client.getPage(url(path));
    }

    protected int statusCode(Page page) {
        return page.getWebResponse().getStatusCode();
    }

    protected HtmlForm findFormByActionContaining(HtmlPage page, String actionFragment) {
        return page.getForms().stream()
                .filter(form -> form.getActionAttribute().contains(actionFragment))
                .findFirst()
                .orElseThrow(
                        () -> new AssertionError(
                                "No form found with action containing: " + actionFragment));
    }

    protected Page clickSubmit(HtmlForm form) throws IOException {
        for (HtmlElement element : form.getHtmlElementDescendants()) {
            if (element instanceof HtmlButton button
                    && !"button".equalsIgnoreCase(button.getTypeAttribute())
                    && !"reset".equalsIgnoreCase(button.getTypeAttribute())) {
                return button.click();
            }
            if (element instanceof HtmlInput input
                    && "submit".equalsIgnoreCase(input.getTypeAttribute())) {
                return input.click();
            }
        }
        throw new AssertionError(
                "No submit button found inside form: " + form.getActionAttribute());
    }

    protected HtmlPage submitPostWithCsrf(
            WebClient client,
            HtmlPage contextPage,
            String actionPath,
            Map<String, String> fields)
            throws IOException {
        List<NameValuePair> params = new ArrayList<>();
        fields.forEach((key, value) -> params.add(new NameValuePair(key, value)));
        return submitPostWithCsrf(client, contextPage, actionPath, params);
    }

    protected HtmlPage submitPostWithCsrf(
            WebClient client,
            HtmlPage contextPage,
            String actionPath,
            List<NameValuePair> fields)
            throws IOException {
        String csrfToken = extractCsrfToken(client, contextPage, actionPath);
        List<NameValuePair> payload = new ArrayList<>(fields);
        if (csrfToken != null && !csrfToken.isBlank()) {
            payload.add(new NameValuePair("_csrf", csrfToken));
        }
        WebRequest request =
                new WebRequest(URI.create(url(actionPath)).toURL(), HttpMethod.POST);
        request.setCharset(StandardCharsets.UTF_8);
        request.setRequestParameters(payload);
        Page response = client.getPage(request);
        assertThat(response).isInstanceOf(HtmlPage.class);
        return (HtmlPage) response;
    }

    protected String extractCsrfToken(
            WebClient client, HtmlPage page, String preferredAction) {
        for (HtmlForm form : page.getForms()) {
            if (preferredAction == null || form.getActionAttribute().contains(preferredAction)) {
                String token = readCsrfFromForm(form);
                if (token != null) {
                    return token;
                }
            }
        }
        for (HtmlForm form : page.getForms()) {
            String token = readCsrfFromForm(form);
            if (token != null) {
                return token;
            }
        }
        for (DomElement meta : page.getElementsByTagName("meta")) {
            if ("_csrf".equals(meta.getAttribute("name"))) {
                String content = meta.getAttribute("content");
                if (!content.isBlank()) {
                    return content;
                }
            }
        }
        var xsrfCookie = client.getCookieManager().getCookie("XSRF-TOKEN");
        if (xsrfCookie != null && xsrfCookie.getValue() != null && !xsrfCookie.getValue().isBlank()) {
            return xsrfCookie.getValue();
        }
        return null;
    }

    protected String loginViaApi(String email, String password)
            throws IOException, InterruptedException {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        String body =
                "{\"email\":\""
                        + escapeJson(email)
                        + "\",\"password\":\""
                        + escapeJson(password)
                        + "\"}";
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url("/api/v1/auth/login")))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response =
                http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(response.statusCode()).isEqualTo(200);
        Matcher matcher = ACCESS_TOKEN_PATTERN.matcher(response.body());
        assertThat(matcher.find())
                .as("API login response should include accessToken")
                .isTrue();
        return matcher.group(1);
    }

    protected HttpResponse<String> apiGet(String path, String bearerToken)
            throws IOException, InterruptedException {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url(path)))
                .timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json")
                .GET();
        if (bearerToken != null && !bearerToken.isBlank()) {
            builder.header("Authorization", "Bearer " + bearerToken);
        }
        return http.send(
                builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private String readCsrfFromForm(HtmlForm form) {
        try {
            HtmlInput csrfInput = form.getInputByName("_csrf");
            String value = csrfInput.getValue();
            return value == null || value.isBlank() ? null : value;
        } catch (Exception ignored) {
            return null;
        }
    }

    private String firstNonBlank(String... candidates) {
        for (String candidate : candidates) {
            if (candidate != null && !candidate.isBlank()) {
                return candidate.trim();
            }
        }
        return null;
    }

    private String escapeJson(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
