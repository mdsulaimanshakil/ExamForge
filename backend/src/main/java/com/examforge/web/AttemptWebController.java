package com.examforge.web;

import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptAnswerRepository;
import com.examforge.attempt.AttemptProperties;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.dto.AttemptDtos.AttemptAnswerDto;
import com.examforge.attempt.dto.AttemptDtos.AttemptSessionResponse;
import com.examforge.attempt.dto.AttemptDtos.StudentQuestionDto;
import com.examforge.attempt.service.AttemptStartService;
import com.examforge.common.exception.ForbiddenException;
import com.examforge.common.exception.NotFoundException;
import com.examforge.common.web.MarkdownService;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamRepository;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import tools.jackson.databind.json.JsonMapper;

/** Thymeleaf SSR controller for the distraction-free exam-taking screen and submission receipt. */
@Controller
@RequestMapping("/student/attempts")
@PreAuthorize("hasRole('STUDENT')")
public class AttemptWebController {

    private static final int MAX_SHORT_ANSWER_LENGTH = 5_000;

    private final AttemptStartService attemptStartService;
    private final ExamAttemptRepository examAttemptRepository;
    private final ExamRepository examRepository;
    private final AttemptAnswerRepository attemptAnswerRepository;
    private final AttemptProperties attemptProperties;
    private final MarkdownService markdownService;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public AttemptWebController(
            AttemptStartService attemptStartService,
            ExamAttemptRepository examAttemptRepository,
            ExamRepository examRepository,
            AttemptAnswerRepository attemptAnswerRepository,
            AttemptProperties attemptProperties,
            MarkdownService markdownService) {
        this.attemptStartService = attemptStartService;
        this.examAttemptRepository = examAttemptRepository;
        this.examRepository = examRepository;
        this.attemptAnswerRepository = attemptAnswerRepository;
        this.attemptProperties = attemptProperties;
        this.markdownService = markdownService;
    }

    @GetMapping("/{attemptId}/take")
    public String takeAttempt(
            @PathVariable Long attemptId,
            @CurrentUser AuthenticatedUser currentUser,
            HttpServletRequest request,
            Model model) {
        ExamAttempt attempt = loadOwnedAttempt(attemptId, currentUser.id());
        if (attempt.getStatus() != AttemptStatus.IN_PROGRESS) {
            return "redirect:/student/attempts/" + attemptId + "/submitted";
        }

        AttemptSessionResponse session = attemptStartService.getAttemptSession(attemptId, currentUser.id());

        Map<Long, String> renderedStems = new LinkedHashMap<>();
        for (StudentQuestionDto q : session.questions()) {
            renderedStems.put(q.examQuestionId(), markdownService.render(q.stem()));
        }

        Map<Long, AttemptAnswerDto> answerMap = new LinkedHashMap<>();
        Map<Long, Long> selectedMcqIds = new HashMap<>();
        Map<Long, Set<Long>> selectedMultiIds = new HashMap<>();
        Map<Long, String> numericValues = new HashMap<>();
        Map<Long, String> shortAnswerTexts = new HashMap<>();
        Map<Long, Boolean> flaggedMap = new HashMap<>();
        for (AttemptAnswerDto a : session.answers()) {
            answerMap.put(a.examQuestionId(), a);
            flaggedMap.put(a.examQuestionId(), a.bookmarked());
            switch (a.answer()) {
                case AnswerPayload.McqAnswer mcq -> selectedMcqIds.put(a.examQuestionId(), mcq.selectedOptionId());
                case AnswerPayload.MultiSelectAnswer multi ->
                    selectedMultiIds.put(
                            a.examQuestionId(),
                            multi.selectedOptionIds() != null ? Set.copyOf(multi.selectedOptionIds()) : Set.of());
                case AnswerPayload.NumericAnswer num -> numericValues.put(a.examQuestionId(), num.value());
                case AnswerPayload.ShortAnswer sa -> shortAnswerTexts.put(a.examQuestionId(), sa.text());
                case null -> {}
            }
        }

        String bootstrapJson = buildBootstrapJson(session, request);

        model.addAttribute("attemptSession", session);
        model.addAttribute("renderedStems", renderedStems);
        model.addAttribute("answerMap", answerMap);
        model.addAttribute("selectedMcqIds", selectedMcqIds);
        model.addAttribute("selectedMultiIds", selectedMultiIds);
        model.addAttribute("numericValues", numericValues);
        model.addAttribute("shortAnswerTexts", shortAnswerTexts);
        model.addAttribute("flaggedMap", flaggedMap);
        model.addAttribute("bootstrapJson", bootstrapJson);
        model.addAttribute("maxShortAnswerLength", MAX_SHORT_ANSWER_LENGTH);
        return "student/attempt/take";
    }

    @GetMapping("/{attemptId}/submitted")
    public String submittedReceipt(
            @PathVariable Long attemptId, @CurrentUser AuthenticatedUser currentUser, Model model) {
        ExamAttempt attempt = loadOwnedAttempt(attemptId, currentUser.id());
        if (attempt.getStatus() == AttemptStatus.IN_PROGRESS) {
            return "redirect:/student/attempts/" + attemptId + "/take";
        }

        String examTitle = examRepository
                .findById(attempt.getExamId())
                .map(Exam::getTitle)
                .orElse("Examination #" + attempt.getExamId());

        var answers = attemptAnswerRepository.findByAttemptIdOrderByExamQuestionIdAsc(attemptId);
        long answeredCount = answers.stream().filter(a -> a.getAnswer() != null).count();
        int totalQuestions =
                attempt.getQuestionOrder() != null ? attempt.getQuestionOrder().size() : answers.size();

        model.addAttribute("attempt", attempt);
        model.addAttribute("examTitle", examTitle);
        model.addAttribute("answeredCount", answeredCount);
        model.addAttribute("totalQuestions", totalQuestions);
        model.addAttribute("autoSubmitted", attempt.getStatus() == AttemptStatus.AUTO_SUBMITTED);
        return "student/attempt/submitted";
    }

    private ExamAttempt loadOwnedAttempt(Long attemptId, Long studentId) {
        ExamAttempt attempt =
                examAttemptRepository.findById(attemptId).orElseThrow(() -> NotFoundException.of("Attempt", attemptId));
        if (!attempt.getStudentId().equals(studentId)) {
            throw new ForbiddenException("You do not have permission to access this attempt.");
        }
        return attempt;
    }

    private String buildBootstrapJson(AttemptSessionResponse session, HttpServletRequest request) {
        CsrfToken csrfToken = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        List<Map<String, Object>> clientQuestions = session.questions().stream()
                .map(q -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("examQuestionId", q.examQuestionId());
                    item.put("position", q.position());
                    item.put("type", q.type().name());
                    item.put("marks", q.marks());
                    return item;
                })
                .toList();

        Map<String, Object> bootstrap = new LinkedHashMap<>();
        bootstrap.put("attemptId", session.attemptId());
        bootstrap.put("examId", session.examId());
        bootstrap.put("examTitle", session.examTitle());
        bootstrap.put("serverNow", session.serverTime().toString());
        bootstrap.put("deadlineAt", session.deadlineAt().toString());
        bootstrap.put("expiresAt", session.deadlineAt().toString());
        bootstrap.put("autosaveMaxBatch", attemptProperties.autosaveMaxBatch());
        bootstrap.put("maxShortAnswerLength", MAX_SHORT_ANSWER_LENGTH);
        bootstrap.put("apiBase", "/api/v1/attempts/" + session.attemptId());
        bootstrap.put("submittedUrl", "/student/attempts/" + session.attemptId() + "/submitted");
        bootstrap.put("csrfHeader", csrfToken != null ? csrfToken.getHeaderName() : "X-XSRF-TOKEN");
        bootstrap.put("csrfToken", csrfToken != null ? csrfToken.getToken() : "");
        bootstrap.put("questions", clientQuestions);
        bootstrap.put("initialAnswers", session.answers());

        return jsonMapper.writeValueAsString(bootstrap).replace("</", "<\\/");
    }
}
