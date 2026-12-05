package com.examforge.web;

import com.examforge.attempt.AnswerOutcome;
import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.GradingStatus;
import com.examforge.attempt.activity.AttemptActivityDtos.ActivityEventsResponse;
import com.examforge.attempt.activity.AttemptActivityService;
import com.examforge.common.exception.BadRequestException;
import com.examforge.common.exception.ConflictException;
import com.examforge.common.web.MarkdownService;
import com.examforge.common.web.PageResponse;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamAccessPolicy;
import com.examforge.grading.OptionSnapshot;
import com.examforge.question.QuestionType;
import com.examforge.result.dto.ResultDtos.AttemptReviewResponse;
import com.examforge.result.dto.ResultDtos.FinalizeAttemptResponse;
import com.examforge.result.dto.ResultDtos.ManualGradeItem;
import com.examforge.result.dto.ResultDtos.ManualGradesRequest;
import com.examforge.result.dto.ResultDtos.ReviewAnswerItem;
import com.examforge.result.dto.ResultDtos.SubmissionRow;
import com.examforge.result.service.ManualGradingService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Thymeleaf controller for teacher submission queues and manual short-answer grading. */
@Controller
@PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
public class GradingWebController {

    private final ManualGradingService manualGradingService;
    private final ExamAccessPolicy examAccessPolicy;
    private final AttemptActivityService attemptActivityService;
    private final MarkdownService markdownService;

    public GradingWebController(
            ManualGradingService manualGradingService,
            ExamAccessPolicy examAccessPolicy,
            AttemptActivityService attemptActivityService,
            MarkdownService markdownService) {
        this.manualGradingService = manualGradingService;
        this.examAccessPolicy = examAccessPolicy;
        this.attemptActivityService = attemptActivityService;
        this.markdownService = markdownService;
    }

    @GetMapping("/teacher/exams/{examId}/submissions")
    public String listSubmissions(
            @PathVariable Long examId,
            @RequestParam(required = false) GradingStatus gradingStatus,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20) Pageable pageable,
            @CurrentUser AuthenticatedUser user,
            Model model) {
        Exam exam = examAccessPolicy.loadManageable(examId, user);
        PageResponse<SubmissionRow> page =
                manualGradingService.listSubmissions(examId, gradingStatus, q, pageable, user);
        List<Long> attemptIds =
                page.content().stream().map(SubmissionRow::attemptId).toList();
        Map<Long, Long> focusSwitchCounts = attemptActivityService.countTabHiddenByAttemptIds(attemptIds);

        model.addAttribute("exam", exam);
        model.addAttribute("page", page);
        model.addAttribute("focusSwitchCounts", focusSwitchCounts);
        model.addAttribute("gradingStatus", gradingStatus);
        model.addAttribute("q", q);
        model.addAttribute("pendingStatus", GradingStatus.PENDING_REVIEW);
        model.addAttribute("finalizedStatus", GradingStatus.FINALIZED);
        return "teacher/grading/submissions";
    }

    @GetMapping("/teacher/attempts/{attemptId}/grade")
    public String gradeView(@PathVariable Long attemptId, @CurrentUser AuthenticatedUser user, Model model) {
        AttemptReviewResponse review = manualGradingService.getAttemptReview(attemptId, user);
        populateGradeModel(model, review, null, user);
        return "teacher/grading/grade";
    }

    @PostMapping("/teacher/attempts/{attemptId}/grade")
    public String saveGrades(
            @PathVariable Long attemptId,
            @ModelAttribute("gradingForm") ManualGradingForm form,
            @CurrentUser AuthenticatedUser user,
            Model model,
            RedirectAttributes redirect) {
        List<ManualGradeItem> items = new ArrayList<>();
        if (form.getGrades() != null) {
            for (GradeEntryForm entry : form.getGrades()) {
                if (entry.getExamQuestionId() != null && entry.getAwardedMarks() != null) {
                    items.add(new ManualGradeItem(
                            entry.getExamQuestionId(), entry.getAwardedMarks(), entry.getFeedback()));
                }
            }
        }
        ManualGradesRequest request = new ManualGradesRequest(items, form.getTeacherComment());

        try {
            manualGradingService.saveManualGrades(attemptId, request, user);
            redirect.addFlashAttribute("successMessage", "Manual grades saved.");
            return "redirect:/teacher/attempts/" + attemptId + "/grade";
        } catch (BadRequestException | ConflictException ex) {
            AttemptReviewResponse review = manualGradingService.getAttemptReview(attemptId, user);
            model.addAttribute("errorMessage", ex.getMessage());
            populateGradeModel(model, review, form, user);
            return "teacher/grading/grade";
        }
    }

    @PostMapping("/teacher/attempts/{attemptId}/finalize")
    public String finalizeAttempt(
            @PathVariable Long attemptId, @CurrentUser AuthenticatedUser user, RedirectAttributes redirect) {
        try {
            AttemptReviewResponse review = manualGradingService.getAttemptReview(attemptId, user);
            FinalizeAttemptResponse finalized = manualGradingService.finalizeAttempt(attemptId, user);
            redirect.addFlashAttribute(
                    "successMessage",
                    "Attempt #"
                            + review.attemptNumber()
                            + " finalized ("
                            + finalized.score()
                            + " / "
                            + finalized.totalMarks()
                            + ").");
            return "redirect:/teacher/exams/" + review.examId() + "/submissions";
        } catch (BadRequestException | ConflictException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/teacher/attempts/" + attemptId + "/grade";
        }
    }

    private void populateGradeModel(
            Model model, AttemptReviewResponse review, ManualGradingForm submittedForm, AuthenticatedUser user) {
        List<ReviewAnswerItem> shortAnswerItems = review.answers().stream()
                .filter(a -> a.type() == QuestionType.SHORT_ANSWER)
                .toList();
        List<ReviewAnswerItem> autoGradedItems = review.answers().stream()
                .filter(a -> a.type() != QuestionType.SHORT_ANSWER)
                .toList();

        long pendingCount = shortAnswerItems.stream()
                .filter(a -> a.outcome() == AnswerOutcome.PENDING)
                .count();

        Map<Long, String> renderedStems = new LinkedHashMap<>();
        Map<Long, String> renderedRefAnswers = new LinkedHashMap<>();
        Map<Long, String> formattedAnswers = new LinkedHashMap<>();
        for (ReviewAnswerItem item : review.answers()) {
            String stem = item.snapshot() != null ? item.snapshot().stem() : "";
            renderedStems.put(item.examQuestionId(), markdownService.render(stem));
            String ref = item.snapshot() != null ? item.snapshot().referenceAnswer() : null;
            renderedRefAnswers.put(item.examQuestionId(), markdownService.render(ref));
            formattedAnswers.put(item.examQuestionId(), formatAnswerPayload(item));
        }

        Map<Long, GradeEntryForm> submittedByQuestion = submittedForm != null && submittedForm.getGrades() != null
                ? submittedForm.getGrades().stream()
                        .filter(g -> g.getExamQuestionId() != null)
                        .collect(Collectors.toMap(GradeEntryForm::getExamQuestionId, g -> g, (first, second) -> second))
                : Map.of();

        ManualGradingForm form = new ManualGradingForm();
        form.setTeacherComment(submittedForm != null ? submittedForm.getTeacherComment() : review.teacherComment());
        List<GradeEntryForm> entries = new ArrayList<>(shortAnswerItems.size());
        for (ReviewAnswerItem item : shortAnswerItems) {
            GradeEntryForm override = submittedByQuestion.get(item.examQuestionId());
            if (override != null) {
                entries.add(override);
            } else {
                entries.add(new GradeEntryForm(item.examQuestionId(), item.awardedMarks(), item.feedback()));
            }
        }
        form.setGrades(entries);

        ActivityEventsResponse activitySummary = attemptActivityService.getEvents(review.attemptId(), user);
        model.addAttribute("review", review);
        model.addAttribute("shortAnswerItems", shortAnswerItems);
        model.addAttribute("autoGradedItems", autoGradedItems);
        model.addAttribute("pendingCount", pendingCount);
        model.addAttribute("renderedStems", renderedStems);
        model.addAttribute("renderedRefAnswers", renderedRefAnswers);
        model.addAttribute("formattedAnswers", formattedAnswers);
        model.addAttribute("gradingForm", form);
        model.addAttribute("activitySummary", activitySummary);
    }

    private static String formatAnswerPayload(ReviewAnswerItem item) {
        AnswerPayload payload = item.answer();
        if (payload == null) {
            return "";
        }
        Map<Long, String> optionTextById =
                item.snapshot() != null && item.snapshot().options() != null
                        ? item.snapshot().options().stream()
                                .collect(Collectors.toMap(OptionSnapshot::id, OptionSnapshot::content, (a, b) -> a))
                        : Map.of();
        return switch (payload) {
            case AnswerPayload.ShortAnswer s -> s.text() != null ? s.text() : "";
            case AnswerPayload.NumericAnswer n -> n.value() != null ? n.value() : "";
            case AnswerPayload.McqAnswer m ->
                m.selectedOptionId() != null
                        ? optionTextById.getOrDefault(m.selectedOptionId(), "Option #" + m.selectedOptionId())
                        : "";
            case AnswerPayload.MultiSelectAnswer ms ->
                ms.selectedOptionIds() != null
                        ? ms.selectedOptionIds().stream()
                                .map(id -> optionTextById.getOrDefault(id, "#" + id))
                                .collect(Collectors.joining(", "))
                        : "";
        };
    }

    public static class ManualGradingForm {
        private List<GradeEntryForm> grades = new ArrayList<>();
        private String teacherComment;

        public List<GradeEntryForm> getGrades() {
            return grades;
        }

        public void setGrades(List<GradeEntryForm> grades) {
            this.grades = grades;
        }

        public String getTeacherComment() {
            return teacherComment;
        }

        public void setTeacherComment(String teacherComment) {
            this.teacherComment = teacherComment;
        }
    }

    public static class GradeEntryForm {
        private Long examQuestionId;
        private BigDecimal awardedMarks;
        private String feedback;

        public GradeEntryForm() {}

        public GradeEntryForm(Long examQuestionId, BigDecimal awardedMarks, String feedback) {
            this.examQuestionId = examQuestionId;
            this.awardedMarks = awardedMarks;
            this.feedback = feedback;
        }

        public Long getExamQuestionId() {
            return examQuestionId;
        }

        public void setExamQuestionId(Long examQuestionId) {
            this.examQuestionId = examQuestionId;
        }

        public BigDecimal getAwardedMarks() {
            return awardedMarks;
        }

        public void setAwardedMarks(BigDecimal awardedMarks) {
            this.awardedMarks = awardedMarks;
        }

        public String getFeedback() {
            return feedback;
        }

        public void setFeedback(String feedback) {
            this.feedback = feedback;
        }
    }
}
