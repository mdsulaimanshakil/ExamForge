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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.htmlunit.Page;
import org.htmlunit.WebClient;
import org.htmlunit.html.HtmlCheckBoxInput;
import org.htmlunit.html.HtmlForm;
import org.htmlunit.html.HtmlPage;
import org.htmlunit.html.HtmlTextArea;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pure-Java E2E tests covering student attempt lifecycle, page-reload persistence, short-duration
 * deadline expiry auto-submit, and stale {@code clientSeq} replay recovery.
 */
@Tag("e2e")
class AttemptFlowE2EIT extends AbstractE2ETest {

    private static final Pattern TAKE_ATTEMPT_PATH = Pattern.compile("/student/attempts/(\\d+)/take");

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final HttpClient httpClient =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    @Test
    void studentStartsExamAnswersReloadsPreservingDataAndSubmits() throws Exception {
        String runId = uniqueSuffix();
        String teacherToken = loginViaApi(teacherEmail(), teacherPassword());
        long subjectId = findFirstSubjectId(teacherToken);

        String mcqStem = "E2E-03 MCQ " + runId + ": Which HTTP method is idempotent?";
        String multiStem = "E2E-03 Multi " + runId + ": Select JVM languages.";
        String tfStem = "E2E-03 True/False " + runId + ": PostgreSQL supports ACID transactions.";
        String shortStem = "E2E-03 Short " + runId + ": Explain optimistic locking.";
        String secretExplanation = "SECRET_EXPLANATION_" + runId;
        String secretReference = "SECRET_REFERENCE_" + runId;

        long mcqQId = createChoiceQuestion(
                teacherToken,
                subjectId,
                "MCQ",
                mcqStem,
                secretExplanation,
                List.of(Map.of("content", "POST", "correct", false), Map.of("content", "PUT", "correct", true)));
        long multiQId = createChoiceQuestion(
                teacherToken,
                subjectId,
                "MULTI_SELECT",
                multiStem,
                secretExplanation,
                List.of(
                        Map.of("content", "Java", "correct", true),
                        Map.of("content", "HTML", "correct", false),
                        Map.of("content", "Kotlin", "correct", true)));
        long tfQId = createChoiceQuestion(
                teacherToken,
                subjectId,
                "MCQ",
                tfStem,
                secretExplanation,
                List.of(Map.of("content", "True", "correct", true), Map.of("content", "False", "correct", false)));
        long shortQId = createShortAnswerQuestion(teacherToken, subjectId, shortStem, secretReference);

        String examTitle = "E2E-03 Reload Persistence " + runId;
        Instant windowStart = Instant.now().plusSeconds(4);
        Instant windowEnd = windowStart.plus(Duration.ofHours(2));
        long examId = createAssignAndPublishExam(
                teacherToken,
                subjectId,
                examTitle,
                windowStart,
                windowEnd,
                30,
                List.of(mcqQId, multiQId, tfQId, shortQId));

        String studentToken = loginViaApi(studentEmail(), studentPassword());
        awaitExamLive(examId, studentToken);

        long attemptId;
        try (WebClient studentClient = createWebClient()) {
            HtmlPage studentHome = loginViaUi(studentClient, studentEmail(), studentPassword());
            assertThat(statusCode(studentHome)).isEqualTo(200);

            HtmlPage catalogPage = getHtmlPage(studentClient, "/student/exams");
            assertThat(statusCode(catalogPage)).isEqualTo(200);
            assertThat(catalogPage.asNormalizedText()).contains(examTitle);

            HtmlPage instructionsPage = getHtmlPage(studentClient, "/student/exams/" + examId);
            assertThat(statusCode(instructionsPage)).isEqualTo(200);
            assertThat(instructionsPage.asNormalizedText()).contains(examTitle, "Start Exam");

            HtmlForm startForm = findFormByActionContaining(instructionsPage, "/student/exams/" + examId + "/start");
            HtmlCheckBoxInput ackCheckbox = instructionsPage.getHtmlElementById("ef-rules-ack");
            ackCheckbox.setChecked(true);
            HtmlPage takePage = (HtmlPage) clickSubmit(startForm);
            assertThat(statusCode(takePage)).isEqualTo(200);

            attemptId = extractAttemptId(takePage.getUrl().getPath());
            String takeText = takePage.asNormalizedText();
            assertThat(takeText).contains(mcqStem, multiStem, tfStem, shortStem);

            String rawTakeHtml = takePage.getWebResponse().getContentAsString();
            assertNoAnswerKeyLeakage(rawTakeHtml, secretExplanation, secretReference);

            JsonNode initialBootstrap = readBootstrapJson(takePage);
            assertThat(initialBootstrap.get("attemptId").asLong()).isEqualTo(attemptId);
            assertThat(initialBootstrap.get("questions")).hasSize(4);

            HttpResponse<String> sessionResp = apiGet("/api/v1/attempts/" + attemptId, studentToken);
            assertThat(sessionResp.statusCode()).isEqualTo(200);
            assertNoAnswerKeyLeakage(sessionResp.body(), secretExplanation, secretReference);

            JsonNode questions = jsonMapper.readTree(sessionResp.body()).get("questions");
            long mcqEqId = questions.get(0).get("examQuestionId").asLong();
            long mcqPickedOptId =
                    questions.get(0).get("options").get(1).get("id").asLong();
            long multiEqId = questions.get(1).get("examQuestionId").asLong();
            long multiOpt1 = questions.get(1).get("options").get(0).get("id").asLong();
            long multiOpt3 = questions.get(1).get("options").get(2).get("id").asLong();
            long tfEqId = questions.get(2).get("examQuestionId").asLong();
            long tfTrueOptId = questions.get(2).get("options").get(0).get("id").asLong();
            long shortEqId = questions.get(3).get("examQuestionId").asLong();
            String writtenShortAnswer = "Optimistic locking prevents lost updates using a version column " + runId;

            Map<String, Object> savePayload = Map.of(
                    "answers",
                    List.of(
                            Map.of(
                                    "examQuestionId",
                                    mcqEqId,
                                    "answer",
                                    Map.of("type", "MCQ", "selectedOptionId", mcqPickedOptId),
                                    "bookmarked",
                                    true,
                                    "clientSeq",
                                    1),
                            Map.of(
                                    "examQuestionId",
                                    multiEqId,
                                    "answer",
                                    Map.of("type", "MULTI_SELECT", "selectedOptionIds", List.of(multiOpt1, multiOpt3)),
                                    "bookmarked",
                                    false,
                                    "clientSeq",
                                    1),
                            Map.of(
                                    "examQuestionId",
                                    tfEqId,
                                    "answer",
                                    Map.of("type", "MCQ", "selectedOptionId", tfTrueOptId),
                                    "bookmarked",
                                    false,
                                    "clientSeq",
                                    1),
                            Map.of(
                                    "examQuestionId",
                                    shortEqId,
                                    "answer",
                                    Map.of("type", "SHORT_ANSWER", "text", writtenShortAnswer),
                                    "bookmarked",
                                    false,
                                    "clientSeq",
                                    1)));

            HttpResponse<String> saveResp =
                    apiPutJson("/api/v1/attempts/" + attemptId + "/answers", savePayload, studentToken);
            assertThat(saveResp.statusCode()).isEqualTo(200);
            JsonNode saveAck = jsonMapper.readTree(saveResp.body());
            assertThat(saveAck.get("accepted")).hasSize(4);
            assertThat(saveAck.get("ignoredStale")).isEmpty();

            // Simulate full browser reload on /take and verify bootstrap + SSR inputs preserve all 4 answers
            HtmlPage reloadedPage = getHtmlPage(studentClient, "/student/attempts/" + attemptId + "/take");
            assertThat(statusCode(reloadedPage)).isEqualTo(200);
            assertThat(reloadedPage.getUrl().getPath()).isEqualTo("/student/attempts/" + attemptId + "/take");

            JsonNode reloadedBootstrap = readBootstrapJson(reloadedPage);
            JsonNode restoredAnswers = reloadedBootstrap.get("initialAnswers");
            assertThat(restoredAnswers).hasSize(4);
            assertThat(findAnswerByEqId(restoredAnswers, mcqEqId)
                            .get("answer")
                            .get("selectedOptionId")
                            .asLong())
                    .isEqualTo(mcqPickedOptId);
            assertThat(findAnswerByEqId(restoredAnswers, mcqEqId)
                            .get("bookmarked")
                            .asBoolean())
                    .isTrue();
            JsonNode multiIdsNode =
                    findAnswerByEqId(restoredAnswers, multiEqId).get("answer").get("selectedOptionIds");
            assertThat(multiIdsNode).hasSize(2);
            assertThat(List.of(multiIdsNode.get(0).asLong(), multiIdsNode.get(1).asLong()))
                    .containsExactlyInAnyOrder(multiOpt1, multiOpt3);
            assertThat(findAnswerByEqId(restoredAnswers, tfEqId)
                            .get("answer")
                            .get("selectedOptionId")
                            .asLong())
                    .isEqualTo(tfTrueOptId);
            assertThat(findAnswerByEqId(restoredAnswers, shortEqId)
                            .get("answer")
                            .get("text")
                            .asText())
                    .isEqualTo(writtenShortAnswer);

            HtmlTextArea shortTextArea = reloadedPage.getHtmlElementById("sa-" + shortEqId);
            assertThat(shortTextArea.getText()).isEqualTo(writtenShortAnswer);

            HttpResponse<String> submitResp =
                    apiPostJson("/api/v1/attempts/" + attemptId + "/submit", Map.of(), studentToken);
            assertThat(submitResp.statusCode()).isEqualTo(200);
            JsonNode submittedJson = jsonMapper.readTree(submitResp.body());
            assertThat(submittedJson.get("status").asText()).isEqualTo("SUBMITTED");
            assertThat(submittedJson.get("answeredCount").asInt()).isEqualTo(4);
            assertThat(submittedJson.get("totalQuestions").asInt()).isEqualTo(4);

            Page nonRedirectTake = getWithoutRedirect(studentClient, "/student/attempts/" + attemptId + "/take");
            assertThat(statusCode(nonRedirectTake)).isEqualTo(302);
            assertThat(nonRedirectTake.getWebResponse().getResponseHeaderValue("Location"))
                    .endsWith("/student/attempts/" + attemptId + "/submitted");

            HtmlPage receiptPage = getHtmlPage(studentClient, "/student/attempts/" + attemptId + "/take");
            assertThat(statusCode(receiptPage)).isEqualTo(200);
            assertThat(receiptPage.getUrl().getPath()).isEqualTo("/student/attempts/" + attemptId + "/submitted");
            assertThat(receiptPage.asNormalizedText()).contains(examTitle, "Submitted manually", "4 / 4");
        }
    }

    @Test
    void shortDurationAttemptExpiresAndAutoSubmits() throws Exception {
        String runId = uniqueSuffix();
        String teacherToken = loginViaApi(teacherEmail(), teacherPassword());
        long subjectId = findFirstSubjectId(teacherToken);

        long mcqQId = createChoiceQuestion(
                teacherToken,
                subjectId,
                "MCQ",
                "E2E-05 Timer Expiry " + runId,
                null,
                List.of(Map.of("content", "Alpha", "correct", true), Map.of("content", "Beta", "correct", false)));

        String examTitle = "E2E-05 Short Window " + runId;
        Instant windowStart = Instant.now().plusSeconds(4);
        Instant windowEnd = windowStart.plusSeconds(61);
        long examId = createAssignAndPublishExam(
                teacherToken, subjectId, examTitle, windowStart, windowEnd, 1, List.of(mcqQId));

        String studentToken = loginViaApi(studentEmail(), studentPassword());
        awaitExamLive(examId, studentToken);

        HttpResponse<String> startResp =
                apiPostJson("/api/v1/student/exams/" + examId + "/attempts", Map.of(), studentToken);
        assertThat(startResp.statusCode()).isEqualTo(201);
        JsonNode session = jsonMapper.readTree(startResp.body());
        long attemptId = session.get("attemptId").asLong();
        Instant deadlineAt = Instant.parse(session.get("deadlineAt").asText());
        long eqId = session.get("questions").get(0).get("examQuestionId").asLong();
        long optId =
                session.get("questions").get(0).get("options").get(0).get("id").asLong();

        HttpResponse<String> initialSave = apiPutJson(
                "/api/v1/attempts/" + attemptId + "/answers",
                Map.of(
                        "answers",
                        List.of(Map.of(
                                "examQuestionId",
                                eqId,
                                "answer",
                                Map.of("type", "MCQ", "selectedOptionId", optId),
                                "bookmarked",
                                false,
                                "clientSeq",
                                1))),
                studentToken);
        assertThat(initialSave.statusCode()).isEqualTo(200);

        // Wait until deadline + 5s grace passes, then wait for AttemptDeadlineSweeper (15s interval)
        sleepUntil(deadlineAt.plusSeconds(6));
        JsonNode finalSession = awaitAttemptStatus(attemptId, studentToken, "AUTO_SUBMITTED", Duration.ofSeconds(30));
        assertThat(finalSession.get("status").asText()).isEqualTo("AUTO_SUBMITTED");

        HttpResponse<String> lateSave = apiPutJson(
                "/api/v1/attempts/" + attemptId + "/answers",
                Map.of(
                        "answers",
                        List.of(Map.of(
                                "examQuestionId",
                                eqId,
                                "answer",
                                Map.of("type", "MCQ", "selectedOptionId", optId),
                                "bookmarked",
                                false,
                                "clientSeq",
                                2))),
                studentToken);
        assertThat(lateSave.statusCode()).isEqualTo(409);
        assertThat(jsonMapper.readTree(lateSave.body()).get("code").asText()).isEqualTo("ATTEMPT_CLOSED");

        try (WebClient studentClient = createWebClient()) {
            loginViaUi(studentClient, studentEmail(), studentPassword());
            Page nonRedirectTake = getWithoutRedirect(studentClient, "/student/attempts/" + attemptId + "/take");
            assertThat(statusCode(nonRedirectTake)).isEqualTo(302);
            assertThat(nonRedirectTake.getWebResponse().getResponseHeaderValue("Location"))
                    .endsWith("/student/attempts/" + attemptId + "/submitted");

            HtmlPage receiptPage = getHtmlPage(studentClient, "/student/attempts/" + attemptId + "/submitted");
            assertThat(statusCode(receiptPage)).isEqualTo(200);
            assertThat(receiptPage.asNormalizedText()).containsIgnoringCase("Auto-Submitted");
            assertThat(receiptPage.asNormalizedText()).contains(examTitle, "1 / 1");
        }
    }

    @Test
    void staleClientSeqDoesNotOverwriteNewerAnswerBeforeReconnectBatch() throws Exception {
        String runId = uniqueSuffix();
        String teacherToken = loginViaApi(teacherEmail(), teacherPassword());
        long subjectId = findFirstSubjectId(teacherToken);

        long q1Id = createChoiceQuestion(
                teacherToken,
                subjectId,
                "MCQ",
                "E2E-06 Q1 " + runId,
                null,
                List.of(
                        Map.of("content", "Option A", "correct", false),
                        Map.of("content", "Option B", "correct", true)));
        long q2Id = createChoiceQuestion(
                teacherToken,
                subjectId,
                "MCQ",
                "E2E-06 Q2 " + runId,
                null,
                List.of(
                        Map.of("content", "Choice 1", "correct", true),
                        Map.of("content", "Choice 2", "correct", false)));
        long q3Id = createShortAnswerQuestion(teacherToken, subjectId, "E2E-06 Q3 " + runId, "Monotonic seq");

        Instant windowStart = Instant.now().plusSeconds(4);
        Instant windowEnd = windowStart.plus(Duration.ofHours(1));
        long examId = createAssignAndPublishExam(
                teacherToken,
                subjectId,
                "E2E-06 Stale Seq Replay " + runId,
                windowStart,
                windowEnd,
                30,
                List.of(q1Id, q2Id, q3Id));

        String studentToken = loginViaApi(studentEmail(), studentPassword());
        awaitExamLive(examId, studentToken);

        HttpResponse<String> startResp =
                apiPostJson("/api/v1/student/exams/" + examId + "/attempts", Map.of(), studentToken);
        assertThat(startResp.statusCode()).isEqualTo(201);
        JsonNode session = jsonMapper.readTree(startResp.body());
        long attemptId = session.get("attemptId").asLong();

        JsonNode q1 = session.get("questions").get(0);
        long q1EqId = q1.get("examQuestionId").asLong();
        long optionAId = q1.get("options").get(0).get("id").asLong();
        long optionBId = q1.get("options").get(1).get("id").asLong();

        JsonNode q2 = session.get("questions").get(1);
        long q2EqId = q2.get("examQuestionId").asLong();
        long q2Choice1Id = q2.get("options").get(0).get("id").asLong();

        long q3EqId = session.get("questions").get(2).get("examQuestionId").asLong();

        // Step 1: Newer packet (clientSeq = 5, Option B) succeeds with 1 accepted
        HttpResponse<String> newerSave = apiPutJson(
                "/api/v1/attempts/" + attemptId + "/answers",
                Map.of(
                        "answers",
                        List.of(Map.of(
                                "examQuestionId",
                                q1EqId,
                                "answer",
                                Map.of("type", "MCQ", "selectedOptionId", optionBId),
                                "bookmarked",
                                false,
                                "clientSeq",
                                5))),
                studentToken);
        assertThat(newerSave.statusCode()).isEqualTo(200);
        JsonNode newerAck = jsonMapper.readTree(newerSave.body());
        assertThat(newerAck.get("accepted")).hasSize(1);
        assertThat(newerAck.get("ignoredStale")).isEmpty();

        // Step 2: Delayed/stale packet (clientSeq = 2, Option A) returns 200 with 1 ignoredStale and preserves Option B
        HttpResponse<String> staleReplay = apiPutJson(
                "/api/v1/attempts/" + attemptId + "/answers",
                Map.of(
                        "answers",
                        List.of(Map.of(
                                "examQuestionId",
                                q1EqId,
                                "answer",
                                Map.of("type", "MCQ", "selectedOptionId", optionAId),
                                "bookmarked",
                                true,
                                "clientSeq",
                                2))),
                studentToken);
        assertThat(staleReplay.statusCode()).isEqualTo(200);
        JsonNode staleAck = jsonMapper.readTree(staleReplay.body());
        assertThat(staleAck.get("accepted")).isEmpty();
        assertThat(staleAck.get("ignoredStale")).hasSize(1);
        assertThat(staleAck.get("ignoredStale").get(0).get("clientSeq").asInt()).isEqualTo(2);

        // Step 3: Reconnect batch (clientSeq = 6) across remaining questions + submit -> verify final saved answers
        String q3ReconnectedText = "Recovered reconnect batch " + runId;
        HttpResponse<String> reconnectBatch = apiPutJson(
                "/api/v1/attempts/" + attemptId + "/answers",
                Map.of(
                        "answers",
                        List.of(
                                Map.of(
                                        "examQuestionId",
                                        q2EqId,
                                        "answer",
                                        Map.of("type", "MCQ", "selectedOptionId", q2Choice1Id),
                                        "bookmarked",
                                        false,
                                        "clientSeq",
                                        6),
                                Map.of(
                                        "examQuestionId",
                                        q3EqId,
                                        "answer",
                                        Map.of("type", "SHORT_ANSWER", "text", q3ReconnectedText),
                                        "bookmarked",
                                        true,
                                        "clientSeq",
                                        6))),
                studentToken);
        assertThat(reconnectBatch.statusCode()).isEqualTo(200);
        JsonNode reconnectAck = jsonMapper.readTree(reconnectBatch.body());
        assertThat(reconnectAck.get("accepted")).hasSizeGreaterThanOrEqualTo(2);
        assertThat(reconnectAck.get("ignoredStale")).isEmpty();

        HttpResponse<String> submitResp =
                apiPostJson("/api/v1/attempts/" + attemptId + "/submit", Map.of(), studentToken);
        assertThat(submitResp.statusCode()).isEqualTo(200);
        JsonNode submission = jsonMapper.readTree(submitResp.body());
        assertThat(submission.get("status").asText()).isEqualTo("SUBMITTED");
        assertThat(submission.get("answeredCount").asInt()).isEqualTo(3);

        HttpResponse<String> finalSessionResp = apiGet("/api/v1/attempts/" + attemptId, studentToken);
        assertThat(finalSessionResp.statusCode()).isEqualTo(200);
        JsonNode finalAnswers = jsonMapper.readTree(finalSessionResp.body()).get("answers");

        JsonNode savedQ1 = findAnswerByEqId(finalAnswers, q1EqId);
        assertThat(savedQ1.get("answer").get("selectedOptionId").asLong()).isEqualTo(optionBId);
        assertThat(savedQ1.get("clientSeq").asInt()).isEqualTo(5);

        JsonNode savedQ2 = findAnswerByEqId(finalAnswers, q2EqId);
        assertThat(savedQ2.get("answer").get("selectedOptionId").asLong()).isEqualTo(q2Choice1Id);

        JsonNode savedQ3 = findAnswerByEqId(finalAnswers, q3EqId);
        assertThat(savedQ3.get("answer").get("text").asText()).isEqualTo(q3ReconnectedText);
        assertThat(savedQ3.get("bookmarked").asBoolean()).isTrue();
    }

    private long findFirstSubjectId(String teacherToken) throws IOException, InterruptedException {
        HttpResponse<String> resp = apiGet("/api/v1/subjects?size=1", teacherToken);
        assertThat(resp.statusCode()).isEqualTo(200);
        JsonNode content = jsonMapper.readTree(resp.body()).get("content");
        assertThat(content).isNotEmpty();
        return content.get(0).get("id").asLong();
    }

    private long createChoiceQuestion(
            String teacherToken,
            long subjectId,
            String type,
            String stem,
            String explanation,
            List<Map<String, Object>> options)
            throws IOException, InterruptedException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", type);
        body.put("subjectId", subjectId);
        body.put("difficulty", "MEDIUM");
        body.put("stem", stem);
        if (explanation != null) {
            body.put("explanation", explanation);
        }
        body.put("defaultMarks", new BigDecimal("2.00"));
        body.put("options", options);
        HttpResponse<String> resp = apiPostJson("/api/v1/questions", body, teacherToken);
        assertThat(resp.statusCode()).isEqualTo(201);
        return jsonMapper.readTree(resp.body()).get("id").asLong();
    }

    private long createShortAnswerQuestion(String teacherToken, long subjectId, String stem, String referenceAnswer)
            throws IOException, InterruptedException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "SHORT_ANSWER");
        body.put("subjectId", subjectId);
        body.put("difficulty", "MEDIUM");
        body.put("stem", stem);
        body.put("defaultMarks", new BigDecimal("2.00"));
        body.put("referenceAnswer", referenceAnswer);
        HttpResponse<String> resp = apiPostJson("/api/v1/questions", body, teacherToken);
        assertThat(resp.statusCode()).isEqualTo(201);
        return jsonMapper.readTree(resp.body()).get("id").asLong();
    }

    private long createAssignAndPublishExam(
            String teacherToken,
            long subjectId,
            String title,
            Instant windowStart,
            Instant windowEnd,
            int durationMinutes,
            List<Long> questionIds)
            throws IOException, InterruptedException {
        Map<String, Object> examReq = new LinkedHashMap<>();
        examReq.put("title", title);
        examReq.put("description", "Automated E2E attempt test exam");
        examReq.put("instructions", "Answer every question carefully.");
        examReq.put("subjectId", subjectId);
        examReq.put("windowStart", windowStart.toString());
        examReq.put("windowEnd", windowEnd.toString());
        examReq.put("durationMinutes", durationMinutes);
        examReq.put("passingMarks", new BigDecimal("1.00"));
        examReq.put("shuffleQuestions", false);
        examReq.put("shuffleOptions", false);
        examReq.put("negativeMarkingEnabled", false);
        examReq.put("maxAttempts", 1);
        examReq.put("resultVisibility", "FULL_BREAKDOWN");

        HttpResponse<String> createResp = apiPostJson("/api/v1/exams", examReq, teacherToken);
        assertThat(createResp.statusCode()).isEqualTo(201);
        JsonNode created = jsonMapper.readTree(createResp.body());
        long examId = created.get("id").asLong();
        long version = created.get("version").asLong();

        List<Map<String, Object>> items = questionIds.stream()
                .<Map<String, Object>>map(qId -> Map.of("questionId", qId, "marks", new BigDecimal("2.00")))
                .toList();
        HttpResponse<String> assignResp = apiPutJson(
                "/api/v1/exams/" + examId + "/questions", Map.of("items", items, "version", version), teacherToken);
        assertThat(assignResp.statusCode()).isEqualTo(200);

        HttpResponse<String> publishResp = apiPostJson("/api/v1/exams/" + examId + "/publish", Map.of(), teacherToken);
        assertThat(publishResp.statusCode()).isEqualTo(200);
        return examId;
    }

    private void awaitExamLive(long examId, String studentToken) throws IOException, InterruptedException {
        Instant timeout = Instant.now().plusSeconds(15);
        while (Instant.now().isBefore(timeout)) {
            HttpResponse<String> resp = apiGet("/api/v1/student/exams/" + examId, studentToken);
            if (resp.statusCode() == 200
                    && "LIVE"
                            .equals(jsonMapper
                                    .readTree(resp.body())
                                    .get("availability")
                                    .asText())) {
                return;
            }
            Thread.sleep(500);
        }
        throw new AssertionError("Exam " + examId + " did not become LIVE within 15 seconds");
    }

    private JsonNode awaitAttemptStatus(long attemptId, String studentToken, String expectedStatus, Duration timeout)
            throws IOException, InterruptedException {
        Instant deadline = Instant.now().plus(timeout);
        JsonNode lastSession = null;
        while (Instant.now().isBefore(deadline)) {
            HttpResponse<String> resp = apiGet("/api/v1/attempts/" + attemptId, studentToken);
            assertThat(resp.statusCode()).isEqualTo(200);
            lastSession = jsonMapper.readTree(resp.body());
            if (expectedStatus.equals(lastSession.get("status").asText())) {
                return lastSession;
            }
            Thread.sleep(1_500);
        }
        throw new AssertionError("Attempt " + attemptId + " did not reach " + expectedStatus + "; last status="
                + (lastSession != null ? lastSession.get("status") : "null"));
    }

    private void sleepUntil(Instant target) throws InterruptedException {
        long millis = Duration.between(Instant.now(), target).toMillis();
        if (millis > 0) {
            Thread.sleep(millis);
        }
    }

    private Page getWithoutRedirect(WebClient client, String path) throws IOException {
        boolean previous = client.getOptions().isRedirectEnabled();
        client.getOptions().setRedirectEnabled(false);
        try {
            return client.getPage(url(path));
        } finally {
            client.getOptions().setRedirectEnabled(previous);
        }
    }

    private JsonNode readBootstrapJson(HtmlPage takePage) {
        String raw = takePage.getHtmlElementById("attempt-bootstrap").getTextContent();
        return jsonMapper.readTree(raw);
    }

    private JsonNode findAnswerByEqId(JsonNode answersArray, long eqId) {
        for (JsonNode node : answersArray) {
            if (node.get("examQuestionId").asLong() == eqId) {
                return node;
            }
        }
        throw new AssertionError("Missing saved answer for examQuestionId=" + eqId);
    }

    private void assertNoAnswerKeyLeakage(String content, String secretExplanation, String secretReference) {
        assertThat(content)
                .doesNotContain("isCorrect", "correctOptionIds", "correctBoolean", "referenceAnswer")
                .doesNotContain(secretExplanation, secretReference);
    }

    private long extractAttemptId(String path) {
        Matcher matcher = TAKE_ATTEMPT_PATH.matcher(path);
        assertThat(matcher.find())
                .as("Expected /student/attempts/{id}/take path, got: " + path)
                .isTrue();
        return Long.parseLong(matcher.group(1));
    }

    private HttpResponse<String> apiPostJson(String path, Object payload, String bearerToken)
            throws IOException, InterruptedException {
        return sendJsonRequest("POST", path, payload, bearerToken);
    }

    private HttpResponse<String> apiPutJson(String path, Object payload, String bearerToken)
            throws IOException, InterruptedException {
        return sendJsonRequest("PUT", path, payload, bearerToken);
    }

    private HttpResponse<String> sendJsonRequest(String method, String path, Object payload, String bearerToken)
            throws IOException, InterruptedException {
        String json = jsonMapper.writeValueAsString(payload);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url(path)))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("Authorization", "Bearer " + bearerToken)
                .method(method, HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private String uniqueSuffix() {
        return UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }
}
