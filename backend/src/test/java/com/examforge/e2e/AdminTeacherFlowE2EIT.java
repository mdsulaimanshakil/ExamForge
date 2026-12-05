package com.examforge.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.htmlunit.Page;
import org.htmlunit.WebClient;
import org.htmlunit.html.HtmlButton;
import org.htmlunit.html.HtmlCheckBoxInput;
import org.htmlunit.html.HtmlForm;
import org.htmlunit.html.HtmlInput;
import org.htmlunit.html.HtmlOption;
import org.htmlunit.html.HtmlPage;
import org.htmlunit.html.HtmlRadioButtonInput;
import org.htmlunit.html.HtmlSelect;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * End-to-end flows for Admin operations and Teacher authoring to Student visibility.
 */
@Tag("e2e")
class AdminTeacherFlowE2EIT extends AbstractE2ETest {

    private static final Pattern EXAM_ID_PATTERN =
            Pattern.compile("/teacher/exams/(\\d+)/edit");
    private static final DateTimeFormatter UTC_DATETIME_LOCAL =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm").withZone(ZoneOffset.UTC);

    @Test
    void adminManagesSubjectUserAuditAndDisable() throws IOException {
        String runId = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        String subjectCode = "E2E" + runId.substring(0, 6);
        String subjectName = "E2E Subject " + runId;
        String newTeacherEmail = "e2e.teacher." + runId.toLowerCase() + "@examforge.local";
        String newTeacherName = "E2E Teacher " + runId;
        String temporaryPassword = "TeacherPass123!";

        try (WebClient adminClient = createWebClient()) {
            HtmlPage adminHome = loginViaUi(adminClient, adminEmail(), adminPassword());
            assertThat(statusCode(adminHome)).isEqualTo(200);
            assertThat(adminHome.getUrl().getPath()).startsWith("/admin");

            HtmlPage subjectsPage = getHtmlPage(adminClient, "/teacher/subjects");
            assertThat(statusCode(subjectsPage)).isEqualTo(200);
            HtmlForm createSubjectForm = subjectsPage.getForms().stream()
                    .filter(f -> f.getActionAttribute().endsWith("/teacher/subjects"))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Create subject form not found"));
            createSubjectForm.getInputByName("code").setValue(subjectCode);
            createSubjectForm.getInputByName("name").setValue(subjectName);
            createSubjectForm
                    .getTextAreaByName("description")
                    .setText("Created by automated E2E admin flow.");
            HtmlPage afterSubject = (HtmlPage) clickSubmit(createSubjectForm);
            assertThat(statusCode(afterSubject)).isEqualTo(200);
            assertThat(afterSubject.asNormalizedText()).contains(subjectCode);

            HtmlPage newUserPage = getHtmlPage(adminClient, "/admin/users/new");
            assertThat(statusCode(newUserPage)).isEqualTo(200);
            HtmlForm createUserForm = newUserPage.getForms().stream()
                    .filter(f -> f.getActionAttribute().endsWith("/admin/users"))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Create user form not found"));
            createUserForm.getInputByName("fullName").setValue(newTeacherName);
            createUserForm.getInputByName("email").setValue(newTeacherEmail);
            createUserForm.getSelectByName("role").setSelectedAttribute("TEACHER", true);
            createUserForm.getInputByName("temporaryPassword").setValue(temporaryPassword);
            createUserForm.getInputByName("department").setValue("Computer Science");
            HtmlPage afterUserCreate = (HtmlPage) clickSubmit(createUserForm);
            assertThat(statusCode(afterUserCreate)).isEqualTo(200);

            String encodedEmail = URLEncoder.encode(newTeacherEmail, StandardCharsets.UTF_8);
            HtmlPage usersPage = getHtmlPage(adminClient, "/admin/users?q=" + encodedEmail);
            assertThat(statusCode(usersPage)).isEqualTo(200);
            assertThat(usersPage.asNormalizedText()).contains(newTeacherEmail);

            HtmlPage auditPage = getHtmlPage(adminClient, "/admin/audit-logs");
            assertThat(statusCode(auditPage)).isEqualTo(200);
            assertThat(auditPage.asNormalizedText())
                    .containsAnyOf(newTeacherEmail, adminEmail(), "USER");

            HtmlForm statusForm = usersPage.getForms().stream()
                    .filter(f -> f.getActionAttribute().contains("/admin/users/")
                            && f.getActionAttribute().endsWith("/status"))
                    .findFirst()
                    .orElseThrow(
                            () -> new AssertionError(
                                    "Disable status form not found for " + newTeacherEmail));
            HtmlPage afterDisable = submitPostWithCsrf(
                    adminClient,
                    usersPage,
                    statusForm.getActionAttribute(),
                    Map.of("status", "DISABLED"));
            assertThat(statusCode(afterDisable)).isEqualTo(200);

            HtmlPage verifyDisabled = getHtmlPage(adminClient, "/admin/users?q=" + encodedEmail);
            assertThat(statusCode(verifyDisabled)).isEqualTo(200);
            assertThat(verifyDisabled.asNormalizedText()).contains("DISABLED");
        }

        try (WebClient disabledClient = createWebClient()) {
            HtmlPage loginResult = loginViaUi(disabledClient, newTeacherEmail, temporaryPassword);
            assertThat(loginResult.getUrl().getPath()).isEqualTo("/login");
        }
    }

    @Test
    void teacherCreatesQuestionsBuildsAndPublishesExamVisibleToStudent()
            throws IOException, InterruptedException {
        String runId = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        String mcqStem = "E2E MCQ " + runId + ": Which structure is LIFO?";
        String shortStem = "E2E Short " + runId + ": Name HTTP 403 reason.";
        String examTitle = "E2E Midterm " + runId;

        try (WebClient teacherClient = createWebClient()) {
            HtmlPage teacherHome = loginViaUi(teacherClient, teacherEmail(), teacherPassword());
            assertThat(statusCode(teacherHome)).isEqualTo(200);
            assertThat(teacherHome.getUrl().getPath()).startsWith("/teacher");

            String subjectId = createQuestion(
                    teacherClient,
                    "MCQ",
                    mcqStem,
                    "2.00",
                    null,
                    List.of("Stack", "Queue"));
            createQuestion(
                    teacherClient,
                    "SHORT_ANSWER",
                    shortStem,
                    "2.00",
                    subjectId,
                    List.of());

            HtmlPage step1Page = getHtmlPage(teacherClient, "/teacher/exams/new");
            assertThat(statusCode(step1Page)).isEqualTo(200);
            HtmlForm step1Form = findFormByActionContaining(step1Page, "/teacher/exams/wizard/step1");
            step1Form.getInputByName("title").setValue(examTitle);
            step1Form.getSelectByName("subjectId").setSelectedAttribute(subjectId, true);
            step1Form.getTextAreaByName("description").setText("Automated teacher E2E exam.");
            step1Form.getTextAreaByName("instructions").setText("Answer all questions.");
            HtmlPage step2Page = (HtmlPage) clickSubmit(step1Form);
            assertThat(statusCode(step2Page)).isEqualTo(200);

            String examId = extractExamId(step2Page.getUrl().getPath());
            Instant start = Instant.now().plus(2, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MINUTES);
            Instant end = start.plus(2, ChronoUnit.HOURS);

            HtmlForm step2Form = findFormByActionContaining(
                    step2Page, "/teacher/exams/" + examId + "/wizard/step2");
            step2Form.getInputByName("windowStart").setValue(UTC_DATETIME_LOCAL.format(start));
            step2Form.getInputByName("windowEnd").setValue(UTC_DATETIME_LOCAL.format(end));
            step2Form.getInputByName("durationMinutes").setValue("30");
            step2Form.getInputByName("passingMarks").setValue("1.00");
            step2Form.getInputByName("maxAttempts").setValue("1");
            HtmlPage step3Page = (HtmlPage) clickSubmit(step2Form);
            assertThat(statusCode(step3Page)).isEqualTo(200);
            assertThat(step3Page.getUrl().getQuery()).contains("step=3");

            String pickerQuery = URLEncoder.encode(runId, StandardCharsets.UTF_8);
            HtmlPage pickerPage = getHtmlPage(
                    teacherClient,
                    "/teacher/exams/" + examId + "/wizard/question-picker?q=" + pickerQuery);
            assertThat(statusCode(pickerPage)).isEqualTo(200);

            List<String> questionIds = pickerPage.getForms().stream()
                    .filter(f -> f.getActionAttribute().contains("/wizard/questions"))
                    .map(f -> f.getInputByName("addQuestionId").getValue())
                    .toList();
            assertThat(questionIds).hasSizeGreaterThanOrEqualTo(2);

            String addActionPath = "/teacher/exams/" + examId + "/wizard/questions";
            for (String questionId : questionIds) {
                HtmlPage afterAdd = submitPostWithCsrf(
                        teacherClient,
                        step3Page,
                        addActionPath,
                        Map.of("action", "add", "addQuestionId", questionId));
                assertThat(statusCode(afterAdd)).isEqualTo(200);
                step3Page = afterAdd;
            }

            HtmlPage step4Page = getHtmlPage(
                    teacherClient, "/teacher/exams/" + examId + "/edit?step=4");
            assertThat(statusCode(step4Page)).isEqualTo(200);
            String step4Text = step4Page.asNormalizedText();
            assertThat(step4Text).doesNotContain("MISSING");
            assertThat(step4Text).doesNotContain("INVALID");

            HtmlPage publishedPage = submitPostWithCsrf(
                    teacherClient,
                    step4Page,
                    "/teacher/exams/" + examId + "/wizard/publish",
                    Map.of());
            assertThat(statusCode(publishedPage)).isEqualTo(200);
            assertThat(publishedPage.getUrl().getPath()).isEqualTo("/teacher/exams/" + examId);
            assertThat(publishedPage.asNormalizedText()).contains(examTitle);
            assertThat(publishedPage.asNormalizedText()).contains("PUBLISHED");
        }

        try (WebClient studentClient = createWebClient()) {
            HtmlPage studentHome = loginViaUi(studentClient, studentEmail(), studentPassword());
            assertThat(statusCode(studentHome)).isEqualTo(200);
            HtmlPage catalogPage = getHtmlPage(studentClient, "/student/exams");
            assertThat(statusCode(catalogPage)).isEqualTo(200);
            assertThat(catalogPage.asNormalizedText()).contains(examTitle);
        }

        String studentToken = loginViaApi(studentEmail(), studentPassword());
        HttpResponse<String> catalogApiResponse = apiGet("/api/v1/student/exams", studentToken);
        assertThat(catalogApiResponse.statusCode()).isEqualTo(200);
        assertThat(catalogApiResponse.body()).contains(examTitle);
    }

    private String createQuestion(
            WebClient client,
            String questionType,
            String stem,
            String marks,
            String preferredSubjectId,
            List<String> optionTexts)
            throws IOException {
        HtmlPage editorPage = getHtmlPage(client, "/teacher/questions/new");
        assertThat(statusCode(editorPage)).isEqualTo(200);
        HtmlForm form = findFormByActionContaining(editorPage, "/teacher/questions");

        for (HtmlInput radio : form.getInputsByName("type")) {
            if (radio instanceof HtmlRadioButtonInput rb
                    && questionType.equals(rb.getValueAttribute())) {
                rb.setChecked(true);
            }
        }

        HtmlSelect subjectSelect = form.getSelectByName("subjectId");
        String chosenSubjectId = preferredSubjectId;
        if (chosenSubjectId == null) {
            chosenSubjectId = subjectSelect.getOptions().stream()
                    .map(HtmlOption::getValueAttribute)
                    .filter(val -> val != null && !val.isBlank())
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("No subject options available"));
        }
        subjectSelect.setSelectedAttribute(chosenSubjectId, true);

        form.getSelectByName("difficulty").setSelectedAttribute("MEDIUM", true);
        form.getInputByName("defaultMarks").setValue(marks);
        form.getTextAreaByName("stem").setText(stem);

        if ("SHORT_ANSWER".equals(questionType)) {
            form.getTextAreaByName("referenceAnswer").setText("Forbidden");
        } else {
            for (int i = 0; i < optionTexts.size(); i++) {
                form.getInputByName("options[" + i + "].content").setValue(optionTexts.get(i));
                HtmlInput correctInput = form.getInputByName("options[" + i + "].correct");
                if (correctInput instanceof HtmlCheckBoxInput checkbox) {
                    checkbox.setChecked(i == 0);
                }
            }
        }

        HtmlButton saveButton = form.getButtonsByName("action").stream()
                .filter(b -> "save".equals(b.getValueAttribute()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Save question button not found"));
        Page saved = saveButton.click();
        assertThat(saved.getWebResponse().getStatusCode()).isEqualTo(200);
        assertThat(saved.getUrl().getPath()).isEqualTo("/teacher/questions");
        return chosenSubjectId;
    }

    private String extractExamId(String path) {
        Matcher matcher = EXAM_ID_PATTERN.matcher(path);
        assertThat(matcher.find())
                .as("Expected wizard edit path /teacher/exams/{id}/edit, got: " + path)
                .isTrue();
        return matcher.group(1);
    }
}
