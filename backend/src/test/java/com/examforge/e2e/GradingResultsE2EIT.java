package com.examforge.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.htmlunit.WebClient;
import org.htmlunit.html.DomElement;
import org.htmlunit.html.HtmlForm;
import org.htmlunit.html.HtmlPage;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pure-Java E2E verification for Work Package A08-E2E ({@code E2E-04}):
 * manual grading, result publication, analytics, CSV/PDF export, notifications,
 * and {@code FULL_BREAKDOWN} vs {@code SCORE_ONLY} student result visibility.
 */
@Tag("e2e")
class GradingResultsE2EIT extends AbstractE2ETest {

    private static final Duration POLL_INTERVAL = Duration.ofMillis(750);
    private static final Duration LIVE_POLL_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration WINDOW_END_POLL_TIMEOUT = Duration.ofSeconds(95);

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final HttpClient httpClient =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    @Test
    void e2e04_manualGradingPublishExportNotificationAndPolicyGating() throws IOException, InterruptedException {
        String runId = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String teacherToken = loginViaApi(teacherEmail(), teacherPassword());
        String studentToken = loginViaApi(studentEmail(), studentPassword());

        Long subjectId = createSubject(teacherToken, "R" + runId.substring(0, 7), "E2E Results " + runId);

        String fullMcqCorrectText = "Paris";
        String fullMcqExplanation = "E2E full explanation " + runId;
        Long fullMcqQId = createMcqQuestion(
                teacherToken,
                subjectId,
                "E2E Full MCQ " + runId + ": Capital of France?",
                fullMcqExplanation,
                new BigDecimal("5.00"),
                "Berlin",
                fullMcqCorrectText);

        Long fullShortQId = createShortAnswerQuestion(
                teacherToken,
                subjectId,
                "E2E Full Short " + runId + ": Why use row-level locking?",
                new BigDecimal("5.00"),
                "Row-level locking prevents lost updates under concurrency.");

        String sentinelCorrectOption = "SENTINEL_E2E_CORRECT_" + runId;
        String sentinelExplanation = "SENTINEL_E2E_EXPLANATION_" + runId;
        Long scoreOnlyMcqQId = createMcqQuestion(
                teacherToken,
                subjectId,
                "E2E ScoreOnly MCQ " + runId + ": Pick the valid invariant.",
                sentinelExplanation,
                new BigDecimal("5.00"),
                "Distractor Option",
                sentinelCorrectOption);

        // Publish both short-window exams up front so their ~70s windows run concurrently.
        String fullExamTitle = "E2E Grading Flow " + runId;
        PublishedExam fullExam = createAndPublishShortWindowExam(
                teacherToken,
                subjectId,
                fullExamTitle,
                new BigDecimal("4.00"),
                "FULL_BREAKDOWN",
                List.of(
                        questionItem(fullMcqQId, new BigDecimal("5.00")),
                        questionItem(fullShortQId, new BigDecimal("5.00"))));

        String scoreOnlyExamTitle = "E2E ScoreOnly Flow " + runId;
        PublishedExam scoreOnlyExam = createAndPublishShortWindowExam(
                teacherToken,
                subjectId,
                scoreOnlyExamTitle,
                new BigDecimal("2.00"),
                "SCORE_ONLY",
                List.of(questionItem(scoreOnlyMcqQId, new BigDecimal("5.00"))));

        waitUntilExamLive(studentToken, fullExam.examId());
        waitUntilExamLive(studentToken, scoreOnlyExam.examId());

        Long fullAttemptId = startAnswerAndSubmitFullExam(
                studentToken, fullExam, fullMcqCorrectText, "FOR UPDATE serializes concurrent writers cleanly.");
        Long scoreOnlyAttemptId = startAnswerAndSubmitScoreOnlyExam(studentToken, scoreOnlyExam, sentinelCorrectOption);

        try (WebClient studentClient = createWebClient();
                WebClient teacherClient = createWebClient()) {
            HtmlPage studentHome = loginViaUi(studentClient, studentEmail(), studentPassword());
            assertThat(statusCode(studentHome)).isEqualTo(200);

            // Pending publication view hides scores and shows waiting banner
            HtmlPage pendingResultPage = getHtmlPage(studentClient, "/student/results/" + fullAttemptId);
            assertThat(statusCode(pendingResultPage)).isEqualTo(200);
            String pendingText = pendingResultPage.asNormalizedText();
            assertThat(pendingText).contains("Results Pending Publication").contains(fullExamTitle);
            assertThat(pendingText).doesNotContain("9.50").doesNotContain("10.00");

            // Teacher grades short answer manually (4.50 + feedback + comment) and finalizes attempt
            HtmlPage teacherHome = loginViaUi(teacherClient, teacherEmail(), teacherPassword());
            assertThat(statusCode(teacherHome)).isEqualTo(200);

            HtmlPage submissionsPage =
                    getHtmlPage(teacherClient, "/teacher/exams/" + fullExam.examId() + "/submissions");
            assertThat(statusCode(submissionsPage)).isEqualTo(200);
            assertThat(submissionsPage.asNormalizedText()).contains("PENDING_REVIEW");

            HtmlPage gradePage = getHtmlPage(teacherClient, "/teacher/attempts/" + fullAttemptId + "/grade");
            assertThat(statusCode(gradePage)).isEqualTo(200);
            HtmlForm gradeForm = findFormByActionContaining(gradePage, "/teacher/attempts/" + fullAttemptId + "/grade");
            gradeForm.getInputByName("grades[0].awardedMarks").setValue("4.50");
            gradeForm.getTextAreaByName("grades[0].feedback").setText("Clear reasoning");
            gradeForm.getTextAreaByName("teacherComment").setText("Solid understanding");

            HtmlPage savedGradePage = (HtmlPage)
                    gradePage.getHtmlElementById("ef-save-grades-btn").click();
            assertThat(statusCode(savedGradePage)).isEqualTo(200);
            assertThat(savedGradePage.asNormalizedText())
                    .contains("Manual grades saved.")
                    .contains("All short answers reviewed");

            HtmlPage finalizedSubmissionsPage = submitPostWithCsrf(
                    teacherClient, savedGradePage, "/teacher/attempts/" + fullAttemptId + "/finalize", Map.of());
            assertThat(statusCode(finalizedSubmissionsPage)).isEqualTo(200);
            assertThat(finalizedSubmissionsPage.getUrl().getPath())
                    .isEqualTo("/teacher/exams/" + fullExam.examId() + "/submissions");
            assertThat(finalizedSubmissionsPage.asNormalizedText())
                    .contains("FINALIZED")
                    .contains("9.50 / 10.00");

            // Wait until short window expires before publishing Exam A results
            waitUntilWindowEnded(teacherToken, fullExam.examId());

            HtmlPage resultsAdminPage = getHtmlPage(teacherClient, "/teacher/exams/" + fullExam.examId() + "/results");
            assertThat(statusCode(resultsAdminPage)).isEqualTo(200);
            assertThat(resultsAdminPage.asNormalizedText())
                    .contains("0 pending review")
                    .contains("1 finalized")
                    .contains("Export CSV")
                    .contains("Export PDF");
            DomElement publishBtn = resultsAdminPage.getHtmlElementById("publish-results-btn");
            assertThat(publishBtn.hasAttribute("disabled")).isFalse();

            HtmlPage publishedResultsPage = submitPostWithCsrf(
                    teacherClient,
                    resultsAdminPage,
                    "/teacher/exams/" + fullExam.examId() + "/results/publish",
                    Map.of());
            assertThat(statusCode(publishedResultsPage)).isEqualTo(200);
            assertThat(publishedResultsPage.asNormalizedText())
                    .contains("Results published")
                    .contains("Visible to students");

            // Analytics SSR page + #exam-analytics-data JSON + CSV/PDF export downloads
            HtmlPage analyticsPage = getHtmlPage(teacherClient, "/teacher/exams/" + fullExam.examId() + "/analytics");
            assertThat(statusCode(analyticsPage)).isEqualTo(200);
            assertThat(analyticsPage.asNormalizedText())
                    .contains(fullExamTitle)
                    .contains("9.50")
                    .contains("100.00%");
            DomElement analyticsDataNode = analyticsPage.getHtmlElementById("exam-analytics-data");
            JsonNode analyticsJson = jsonMapper.readTree(analyticsDataNode.getTextContent());
            assertThat(analyticsJson.get("examId").asLong()).isEqualTo(fullExam.examId());
            assertThat(analyticsJson.get("finalized").asLong()).isEqualTo(1L);

            verifyExports(teacherToken, fullExam.examId());

            // Student notification bell & Mark read drop unread count
            long unreadBefore = fetchUnreadCount(studentToken);
            String expectedNotifTitle = "Results published: " + fullExamTitle;
            HtmlPage bellPage = getHtmlPage(studentClient, "/notifications/bell");
            assertThat(statusCode(bellPage)).isEqualTo(200);
            assertThat(bellPage.asNormalizedText()).contains(expectedNotifTitle);

            Long notifId = findUnreadNotificationIdByTitle(studentToken, expectedNotifTitle);
            HtmlPage notificationsPage = getHtmlPage(studentClient, "/notifications?filter=unread");
            assertThat(statusCode(notificationsPage)).isEqualTo(200);
            assertThat(notificationsPage.asNormalizedText()).contains(expectedNotifTitle);

            HtmlForm markReadForm =
                    findFormByActionContaining(notificationsPage, "/notifications/" + notifId + "/read");
            HtmlPage afterMarkRead = (HtmlPage) clickSubmit(markReadForm);
            assertThat(statusCode(afterMarkRead)).isEqualTo(200);

            long unreadAfter = fetchUnreadCount(studentToken);
            assertThat(unreadAfter).isLessThan(unreadBefore);

            // Student published FULL_BREAKDOWN result detail page
            HtmlPage fullDetailPage = getHtmlPage(studentClient, "/student/results/" + fullAttemptId);
            assertThat(statusCode(fullDetailPage)).isEqualTo(200);
            String fullDetailText = fullDetailPage.asNormalizedText();
            assertThat(fullDetailText)
                    .contains(fullExamTitle)
                    .contains("9.50 / 10.00")
                    .contains("#1 of 1")
                    .contains("Clear reasoning")
                    .contains("Solid understanding")
                    .contains("Question-by-question review")
                    .contains("Correct answer")
                    .contains("Explanation")
                    .contains(fullMcqExplanation);

            // Publish second SCORE_ONLY exam and verify DOM redaction of correct answers & explanations
            waitUntilWindowEnded(teacherToken, scoreOnlyExam.examId());
            HtmlPage scoreOnlyAdminPage =
                    getHtmlPage(teacherClient, "/teacher/exams/" + scoreOnlyExam.examId() + "/results");
            assertThat(statusCode(scoreOnlyAdminPage)).isEqualTo(200);
            HtmlPage scoreOnlyPublishedAdmin = submitPostWithCsrf(
                    teacherClient,
                    scoreOnlyAdminPage,
                    "/teacher/exams/" + scoreOnlyExam.examId() + "/results/publish",
                    Map.of());
            assertThat(statusCode(scoreOnlyPublishedAdmin)).isEqualTo(200);
            assertThat(scoreOnlyPublishedAdmin.asNormalizedText()).contains("Visible to students");

            HtmlPage scoreOnlyDetailPage = getHtmlPage(studentClient, "/student/results/" + scoreOnlyAttemptId);
            assertThat(statusCode(scoreOnlyDetailPage)).isEqualTo(200);
            String scoreOnlyText = scoreOnlyDetailPage.asNormalizedText();
            assertThat(scoreOnlyText)
                    .contains(scoreOnlyExamTitle)
                    .contains("5.00 / 5.00")
                    .contains("#1 of 1")
                    .contains("Score-only result policy");

            String scoreOnlyHtml = scoreOnlyDetailPage.getWebResponse().getContentAsString();
            assertThat(scoreOnlyHtml)
                    .doesNotContain(sentinelCorrectOption)
                    .doesNotContain(sentinelExplanation)
                    .doesNotContain("Question-by-question review")
                    .doesNotContain("Correct answer");
        }
    }

    private void verifyExports(String teacherToken, Long examId) throws IOException, InterruptedException {
        HttpResponse<byte[]> csvResponse =
                apiDownload("/api/v1/exams/" + examId + "/results/export?format=csv", teacherToken);
        assertThat(csvResponse.statusCode()).isEqualTo(200);
        assertThat(csvResponse.headers().firstValue("Content-Type").orElse("")).contains("text/csv");
        String csvBody = new String(csvResponse.body(), StandardCharsets.UTF_8);
        assertThat(csvBody).contains("9.50").contains("Nadia Islam");

        HttpResponse<byte[]> pdfResponse =
                apiDownload("/api/v1/exams/" + examId + "/results/export?format=pdf", teacherToken);
        assertThat(pdfResponse.statusCode()).isEqualTo(200);
        assertThat(pdfResponse.headers().firstValue("Content-Type").orElse("")).contains("application/pdf");
        byte[] pdfBytes = pdfResponse.body();
        assertThat(pdfBytes.length).isGreaterThan(100);
        String pdfHeader = new String(pdfBytes, 0, 5, StandardCharsets.US_ASCII);
        assertThat(pdfHeader).isEqualTo("%PDF-");
    }

    private Long startAnswerAndSubmitFullExam(
            String studentToken, PublishedExam exam, String mcqCorrectText, String shortAnswerText)
            throws IOException, InterruptedException {
        JsonNode session = startAttempt(studentToken, exam.examId());
        long attemptId = session.get("attemptId").asLong();

        QuestionSnapshotRef mcq = findQuestionByType(session, "MCQ");
        long optionId = findOptionIdByContent(mcq, mcqCorrectText);
        QuestionSnapshotRef shortQ = findQuestionByType(session, "SHORT_ANSWER");

        Map<String, Object> savePayload = Map.of(
                "answers",
                List.of(
                        Map.of(
                                "examQuestionId",
                                mcq.examQuestionId(),
                                "answer",
                                Map.of("type", "MCQ", "selectedOptionId", optionId),
                                "bookmarked",
                                false,
                                "clientSeq",
                                1),
                        Map.of(
                                "examQuestionId",
                                shortQ.examQuestionId(),
                                "answer",
                                Map.of("type", "SHORT_ANSWER", "text", shortAnswerText),
                                "bookmarked",
                                false,
                                "clientSeq",
                                1)));

        JsonNode saveAck = apiSendJson("PUT", "/api/v1/attempts/" + attemptId + "/answers", studentToken, savePayload);
        assertThat(saveAck.get("savedCount").asInt()).isEqualTo(2);

        JsonNode submitRes = apiSendJson("POST", "/api/v1/attempts/" + attemptId + "/submit", studentToken, Map.of());
        assertThat(submitRes.get("gradingStatus").asString()).isEqualTo("PENDING_REVIEW");
        return attemptId;
    }

    private Long startAnswerAndSubmitScoreOnlyExam(String studentToken, PublishedExam exam, String mcqCorrectText)
            throws IOException, InterruptedException {
        JsonNode session = startAttempt(studentToken, exam.examId());
        long attemptId = session.get("attemptId").asLong();

        QuestionSnapshotRef mcq = findQuestionByType(session, "MCQ");
        long optionId = findOptionIdByContent(mcq, mcqCorrectText);

        Map<String, Object> savePayload = Map.of(
                "answers",
                List.of(Map.of(
                        "examQuestionId",
                        mcq.examQuestionId(),
                        "answer",
                        Map.of("type", "MCQ", "selectedOptionId", optionId),
                        "bookmarked",
                        false,
                        "clientSeq",
                        1)));

        JsonNode saveAck = apiSendJson("PUT", "/api/v1/attempts/" + attemptId + "/answers", studentToken, savePayload);
        assertThat(saveAck.get("savedCount").asInt()).isEqualTo(1);

        JsonNode submitRes = apiSendJson("POST", "/api/v1/attempts/" + attemptId + "/submit", studentToken, Map.of());
        assertThat(submitRes.get("gradingStatus").asString()).isEqualTo("FINALIZED");
        return attemptId;
    }

    private JsonNode startAttempt(String studentToken, Long examId) throws IOException, InterruptedException {
        return apiSendJson("POST", "/api/v1/student/exams/" + examId + "/attempts", studentToken, Map.of());
    }

    private Long createSubject(String teacherToken, String code, String name) throws IOException, InterruptedException {
        JsonNode created = apiSendJson(
                "POST",
                "/api/v1/subjects",
                teacherToken,
                Map.of("code", code, "name", name, "description", "E2E results suite"));
        return created.get("id").asLong();
    }

    private Long createMcqQuestion(
            String teacherToken,
            Long subjectId,
            String stem,
            String explanation,
            BigDecimal marks,
            String wrongOption,
            String rightOption)
            throws IOException, InterruptedException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "MCQ");
        body.put("subjectId", subjectId);
        body.put("difficulty", "MEDIUM");
        body.put("stem", stem);
        body.put("explanation", explanation);
        body.put("defaultMarks", marks);
        body.put(
                "options",
                List.of(
                        Map.of("content", wrongOption, "correct", false),
                        Map.of("content", rightOption, "correct", true)));
        return apiSendJson("POST", "/api/v1/questions", teacherToken, body)
                .get("id")
                .asLong();
    }

    private Long createShortAnswerQuestion(
            String teacherToken, Long subjectId, String stem, BigDecimal marks, String referenceAnswer)
            throws IOException, InterruptedException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "SHORT_ANSWER");
        body.put("subjectId", subjectId);
        body.put("difficulty", "MEDIUM");
        body.put("stem", stem);
        body.put("defaultMarks", marks);
        body.put("referenceAnswer", referenceAnswer);
        return apiSendJson("POST", "/api/v1/questions", teacherToken, body)
                .get("id")
                .asLong();
    }

    private PublishedExam createAndPublishShortWindowExam(
            String teacherToken,
            Long subjectId,
            String title,
            BigDecimal passingMarks,
            String visibility,
            List<Map<String, Object>> items)
            throws IOException, InterruptedException {
        Instant windowStart = Instant.now().plusSeconds(8);
        Instant windowEnd = windowStart.plusSeconds(65);

        Map<String, Object> examReq = new LinkedHashMap<>();
        examReq.put("title", title);
        examReq.put("description", "Automated E2E grading and publication exam");
        examReq.put("instructions", "Answer all questions carefully.");
        examReq.put("subjectId", subjectId);
        examReq.put("windowStart", windowStart.toString());
        examReq.put("windowEnd", windowEnd.toString());
        examReq.put("durationMinutes", 1);
        examReq.put("passingMarks", passingMarks);
        examReq.put("shuffleQuestions", false);
        examReq.put("shuffleOptions", false);
        examReq.put("negativeMarkingEnabled", false);
        examReq.put("maxAttempts", 1);
        examReq.put("resultVisibility", visibility);

        JsonNode created = apiSendJson("POST", "/api/v1/exams", teacherToken, examReq);
        long examId = created.get("id").asLong();
        long version = created.get("version").asLong();

        apiSendJson(
                "PUT",
                "/api/v1/exams/" + examId + "/questions",
                teacherToken,
                Map.of("items", items, "version", version));

        JsonNode published = apiSendJson("POST", "/api/v1/exams/" + examId + "/publish", teacherToken, null);
        assertThat(published.get("status").asString()).isEqualTo("PUBLISHED");
        return new PublishedExam(examId);
    }

    private Map<String, Object> questionItem(Long questionId, BigDecimal marks) {
        return Map.of("questionId", questionId, "marks", marks);
    }

    private void waitUntilExamLive(String studentToken, Long examId) throws IOException, InterruptedException {
        Instant deadline = Instant.now().plus(LIVE_POLL_TIMEOUT);
        while (Instant.now().isBefore(deadline)) {
            HttpResponse<String> response = apiGet("/api/v1/student/exams/" + examId, studentToken);
            if (response.statusCode() == 200) {
                JsonNode node = jsonMapper.readTree(response.body());
                if ("LIVE".equals(node.get("availability").asString())) {
                    return;
                }
            }
            Thread.sleep(POLL_INTERVAL.toMillis());
        }
        throw new AssertionError("Timed out waiting for exam " + examId + " to become LIVE");
    }

    private void waitUntilWindowEnded(String teacherToken, Long examId) throws IOException, InterruptedException {
        Instant deadline = Instant.now().plus(WINDOW_END_POLL_TIMEOUT);
        while (Instant.now().isBefore(deadline)) {
            HttpResponse<String> response = apiGet("/api/v1/exams/" + examId + "/results/summary", teacherToken);
            assertThat(response.statusCode()).isEqualTo(200);
            JsonNode summary = jsonMapper.readTree(response.body());
            if (summary.get("windowEnded").asBoolean()) {
                return;
            }
            Thread.sleep(POLL_INTERVAL.toMillis());
        }
        throw new AssertionError("Timed out waiting for exam " + examId + " windowEnded=true");
    }

    private long fetchUnreadCount(String token) throws IOException, InterruptedException {
        HttpResponse<String> response = apiGet("/api/v1/notifications/unread-count", token);
        assertThat(response.statusCode()).isEqualTo(200);
        return jsonMapper.readTree(response.body()).get("count").asLong();
    }

    private Long findUnreadNotificationIdByTitle(String token, String expectedTitle)
            throws IOException, InterruptedException {
        HttpResponse<String> response = apiGet("/api/v1/notifications?unreadOnly=true&size=20", token);
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode content = jsonMapper.readTree(response.body()).get("content");
        for (JsonNode item : content) {
            if (expectedTitle.equals(item.get("title").asString())) {
                return item.get("id").asLong();
            }
        }
        throw new AssertionError("Expected unread notification not found: " + expectedTitle);
    }

    private QuestionSnapshotRef findQuestionByType(JsonNode session, String type) {
        for (JsonNode q : session.get("questions")) {
            if (type.equals(q.get("type").asString())) {
                return new QuestionSnapshotRef(q.get("examQuestionId").asLong(), q.get("options"));
            }
        }
        throw new AssertionError("Missing question of type " + type + " in attempt session");
    }

    private long findOptionIdByContent(QuestionSnapshotRef question, String content) {
        for (JsonNode opt : question.options()) {
            if (content.equals(opt.get("content").asString())) {
                return opt.get("id").asLong();
            }
        }
        throw new AssertionError("Missing option content '" + content + "' for question " + question.examQuestionId());
    }

    private JsonNode apiSendJson(String method, String path, String bearerToken, Object payload)
            throws IOException, InterruptedException {
        HttpRequest.BodyPublisher bodyPublisher = payload != null
                ? HttpRequest.BodyPublishers.ofString(jsonMapper.writeValueAsString(payload), StandardCharsets.UTF_8)
                : HttpRequest.BodyPublishers.noBody();
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url(path)))
                .timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json")
                .header("Authorization", "Bearer " + bearerToken)
                .method(method, bodyPublisher);
        if (payload != null) {
            builder.header("Content-Type", "application/json");
        }
        HttpResponse<String> response =
                httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(response.statusCode())
                .as("%s %s failed with status %d: %s", method, path, response.statusCode(), response.body())
                .isBetween(200, 299);
        return response.body().isBlank() ? jsonMapper.createObjectNode() : jsonMapper.readTree(response.body());
    }

    private HttpResponse<byte[]> apiDownload(String path, String bearerToken) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url(path)))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + bearerToken)
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
    }

    private record PublishedExam(Long examId) {}

    private record QuestionSnapshotRef(Long examQuestionId, JsonNode options) {}
}
