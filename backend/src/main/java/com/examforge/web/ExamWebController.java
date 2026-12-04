package com.examforge.web;

import com.examforge.common.exception.ApiException;
import com.examforge.common.web.MarkdownService;
import com.examforge.common.web.PageResponse;
import com.examforge.exam.ExamAvailability;
import com.examforge.exam.ExamStatus;
import com.examforge.exam.MultiSelectScoring;
import com.examforge.exam.ResultVisibility;
import com.examforge.exam.dto.ExamDtos.CancelExamRequest;
import com.examforge.exam.dto.ExamDtos.ExamDetail;
import com.examforge.exam.dto.ExamDtos.ExamQuestionItem;
import com.examforge.exam.dto.ExamDtos.ExamQuestionResponse;
import com.examforge.exam.dto.ExamDtos.ExamQuestionsRequest;
import com.examforge.exam.dto.ExamDtos.ExamRequest;
import com.examforge.exam.dto.ExamDtos.ExamSummary;
import com.examforge.exam.service.ExamService;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.question.dto.QuestionFilter;
import com.examforge.question.dto.QuestionSummary;
import com.examforge.question.service.QuestionService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import com.examforge.subject.dto.TaxonomyDtos.SubjectResponse;
import com.examforge.subject.service.TaxonomyService;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Thymeleaf controller for teacher exam management, admin exam oversight, and exam detail lifecycle. */
@Controller
public class ExamWebController {

    private final ExamService examService;
    private final TaxonomyService taxonomyService;
    private final MarkdownService markdownService;
    private final UserRepository userRepository;
    private final QuestionService questionService;
    private final Clock clock;

    public ExamWebController(
            ExamService examService,
            TaxonomyService taxonomyService,
            MarkdownService markdownService,
            UserRepository userRepository,
            QuestionService questionService,
            Clock clock) {
        this.examService = examService;
        this.taxonomyService = taxonomyService;
        this.markdownService = markdownService;
        this.userRepository = userRepository;
        this.questionService = questionService;
        this.clock = clock;
    }

    @GetMapping("/teacher/exams")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String teacherList(
            @RequestParam(defaultValue = "ALL") String tab,
            @RequestParam(required = false) Long subjectId,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20) Pageable pageable,
            @CurrentUser AuthenticatedUser user,
            Model model) {
        populateListModel(tab, subjectId, q, pageable, user, model, false);
        return "teacher/exams/list";
    }

    @GetMapping("/admin/exams")
    @PreAuthorize("hasRole('ADMIN')")
    public String adminList(
            @RequestParam(defaultValue = "ALL") String tab,
            @RequestParam(required = false) Long subjectId,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20) Pageable pageable,
            @CurrentUser AuthenticatedUser user,
            Model model) {
        PageResponse<ExamSummary> page = populateListModel(tab, subjectId, q, pageable, user, model, true);
        Set<Long> ownerIds = page.content().stream().map(ExamSummary::createdBy).collect(Collectors.toSet());
        Map<Long, String> ownerNames =
                userRepository.findAllById(ownerIds).stream().collect(Collectors.toMap(User::getId, User::getFullName));
        model.addAttribute("ownerNames", ownerNames);
        return "admin/exams/list";
    }

    @GetMapping("/teacher/exams/new")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String newWizard(Model model) {
        List<SubjectResponse> subjects = taxonomyService.listAllSubjects();
        model.addAttribute("step", 1);
        model.addAttribute("exam", null);
        model.addAttribute("subjects", subjects);
        Long defaultSubjectId = subjects.isEmpty() ? null : subjects.get(0).id();
        model.addAttribute("defaultSubjectId", defaultSubjectId);
        return "teacher/exams/wizard";
    }

    @PostMapping("/teacher/exams/wizard/step1")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String saveStep1(
            @RequestParam(required = false) Long examId,
            @RequestParam(required = false) Long version,
            @RequestParam String title,
            @RequestParam Long subjectId,
            @RequestParam(required = false) String description,
            @RequestParam(required = false) String instructions,
            @CurrentUser AuthenticatedUser user,
            RedirectAttributes redirect) {
        try {
            if (examId == null) {
                ExamRequest req = new ExamRequest(
                        title,
                        description,
                        instructions,
                        subjectId,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null);
                ExamDetail created = examService.create(req, user);
                return "redirect:/teacher/exams/" + created.id() + "/edit?step=2";
            }
            ExamDetail cur = examService.getDetail(examId, user);
            ExamRequest req = new ExamRequest(
                    title,
                    description,
                    instructions,
                    subjectId,
                    cur.windowStart(),
                    cur.windowEnd(),
                    cur.durationMinutes(),
                    cur.passingMarks(),
                    cur.shuffleQuestions(),
                    cur.shuffleOptions(),
                    cur.negativeMarkingEnabled(),
                    cur.negativeMarkRatio(),
                    cur.multiSelectScoring(),
                    cur.maxAttempts(),
                    cur.accessCode(),
                    cur.resultVisibility(),
                    version);
            examService.update(examId, req, user);
            return "redirect:/teacher/exams/" + examId + "/edit?step=2";
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
            return examId == null
                    ? "redirect:/teacher/exams/new"
                    : "redirect:/teacher/exams/" + examId + "/edit?step=1";
        }
    }

    @GetMapping("/teacher/exams/{id}/edit")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String editWizard(
            @PathVariable Long id,
            @RequestParam(defaultValue = "1") int step,
            @CurrentUser AuthenticatedUser user,
            Model model) {
        int clamped = Math.max(1, Math.min(4, step));
        ExamDetail exam = examService.getDetail(id, user);
        model.addAttribute("step", clamped);
        model.addAttribute("exam", exam);
        model.addAttribute("subjects", taxonomyService.listAllSubjects());
        model.addAttribute("multiSelectOptions", MultiSelectScoring.values());
        model.addAttribute("visibilityOptions", ResultVisibility.values());
        if (clamped == 2) {
            model.addAttribute("windowStartInput", toDateTimeLocal(exam.windowStart()));
            model.addAttribute("windowEndInput", toDateTimeLocal(exam.windowEnd()));
        } else if (clamped == 3) {
            populatePickerModel(exam, null, exam.subjectId(), null, null, user, model);
        } else if (clamped == 4) {
            populateReadinessModel(exam, model);
        }
        return "teacher/exams/wizard";
    }

    @PostMapping("/teacher/exams/{id}/wizard/step2")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String saveStep2(
            @PathVariable Long id,
            @RequestParam(required = false) String windowStart,
            @RequestParam(required = false) String windowEnd,
            @RequestParam(required = false) Integer durationMinutes,
            @RequestParam(required = false) BigDecimal passingMarks,
            @RequestParam(required = false) Integer maxAttempts,
            @RequestParam(defaultValue = "false") boolean shuffleQuestions,
            @RequestParam(defaultValue = "false") boolean shuffleOptions,
            @RequestParam(defaultValue = "false") boolean negativeMarkingEnabled,
            @RequestParam(required = false) BigDecimal negativeMarkRatio,
            @RequestParam(required = false) MultiSelectScoring multiSelectScoring,
            @RequestParam(required = false) ResultVisibility resultVisibility,
            @RequestParam(required = false) String accessCode,
            @RequestParam Long version,
            @CurrentUser AuthenticatedUser user,
            RedirectAttributes redirect) {
        try {
            ExamDetail cur = examService.getDetail(id, user);
            ExamRequest req = new ExamRequest(
                    cur.title(),
                    cur.description(),
                    cur.instructions(),
                    cur.subjectId(),
                    parseInstant(windowStart),
                    parseInstant(windowEnd),
                    durationMinutes,
                    passingMarks,
                    shuffleQuestions,
                    shuffleOptions,
                    negativeMarkingEnabled,
                    negativeMarkRatio,
                    multiSelectScoring,
                    maxAttempts,
                    accessCode,
                    resultVisibility,
                    version);
            examService.update(id, req, user);
            return "redirect:/teacher/exams/" + id + "/edit?step=3";
        } catch (ApiException | DateTimeParseException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/teacher/exams/" + id + "/edit?step=2";
        }
    }

    @GetMapping("/teacher/exams/{id}/wizard/question-picker")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String questionPicker(
            @PathVariable Long id,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Long subjectId,
            @RequestParam(required = false) QuestionType type,
            @RequestParam(required = false) Difficulty difficulty,
            @CurrentUser AuthenticatedUser user,
            Model model) {
        ExamDetail exam = examService.getDetail(id, user);
        populatePickerModel(exam, q, subjectId, type, difficulty, user, model);
        return "teacher/exams/question-picker-fragment :: pickerList";
    }

    @PostMapping("/teacher/exams/{id}/wizard/questions")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String updateWizardQuestions(
            @PathVariable Long id,
            @RequestParam(defaultValue = "save") String action,
            @RequestParam(required = false) Long addQuestionId,
            @RequestParam(required = false) Long removeQuestionId,
            @RequestParam(required = false) Long moveQuestionId,
            @RequestParam(required = false) List<Long> questionIds,
            @RequestParam(required = false) List<BigDecimal> marks,
            @CurrentUser AuthenticatedUser user,
            RedirectAttributes redirect) {
        try {
            ExamDetail exam = examService.getDetail(id, user);
            List<ExamQuestionItem> items = buildUpdatedQuestionItems(
                    exam.questions(), action, addQuestionId, removeQuestionId, moveQuestionId, questionIds, marks);
            examService.replaceQuestions(id, new ExamQuestionsRequest(items, exam.version()), user);
            redirect.addFlashAttribute("successMessage", "Exam questions updated.");
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/teacher/exams/" + id + "/edit?step=3";
    }

    @PostMapping("/teacher/exams/{id}/wizard/publish")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String wizardPublish(
            @PathVariable Long id, @CurrentUser AuthenticatedUser user, RedirectAttributes redirect) {
        try {
            examService.publish(id, user);
            redirect.addFlashAttribute("successMessage", "Exam published and questions frozen.");
            return "redirect:/teacher/exams/" + id;
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/teacher/exams/" + id + "/edit?step=4";
        }
    }

    @GetMapping("/teacher/exams/{id}")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String teacherDetail(
            @PathVariable Long id,
            @RequestParam(defaultValue = "overview") String tab,
            @CurrentUser AuthenticatedUser user,
            Model model) {
        populateDetailModel(id, tab, user, model, false);
        return "teacher/exams/detail";
    }

    @GetMapping("/admin/exams/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public String adminDetail(
            @PathVariable Long id,
            @RequestParam(defaultValue = "overview") String tab,
            @CurrentUser AuthenticatedUser user,
            Model model) {
        populateDetailModel(id, tab, user, model, true);
        return "teacher/exams/detail";
    }

    @PostMapping("/teacher/exams/{id}/publish")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String publish(@PathVariable Long id, @CurrentUser AuthenticatedUser user, RedirectAttributes redirect) {
        return runAction(
                () -> examService.publish(id, user),
                "Exam published and question snapshots frozen.",
                "/teacher/exams/" + id,
                redirect);
    }

    @PostMapping({"/teacher/exams/{id}/cancel", "/admin/exams/{id}/cancel"})
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String cancel(
            @PathVariable Long id,
            @RequestParam(required = false) String reason,
            @RequestParam(defaultValue = "/teacher/exams") String returnTo,
            @CurrentUser AuthenticatedUser user,
            RedirectAttributes redirect) {
        String safeReturn = safeReturnTarget(returnTo, "/teacher/exams/" + id);
        return runAction(
                () -> examService.cancel(id, new CancelExamRequest(reason), user),
                "Exam cancelled.",
                safeReturn,
                redirect);
    }

    @PostMapping({"/teacher/exams/{id}/archive", "/admin/exams/{id}/archive"})
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String archive(
            @PathVariable Long id,
            @RequestParam(defaultValue = "/teacher/exams") String returnTo,
            @CurrentUser AuthenticatedUser user,
            RedirectAttributes redirect) {
        String safeReturn = safeReturnTarget(returnTo, "/teacher/exams/" + id);
        return runAction(() -> examService.archive(id, user), "Exam archived.", safeReturn, redirect);
    }

    @PostMapping("/teacher/exams/{id}/duplicate")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String duplicate(@PathVariable Long id, @CurrentUser AuthenticatedUser user, RedirectAttributes redirect) {
        try {
            ExamDetail copy = examService.duplicate(id, user);
            redirect.addFlashAttribute("successMessage", "Created draft copy '" + copy.title() + "'.");
            return "redirect:/teacher/exams/" + copy.id();
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/teacher/exams/" + id;
        }
    }

    @PostMapping("/teacher/exams/{id}/delete")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String delete(@PathVariable Long id, @CurrentUser AuthenticatedUser user, RedirectAttributes redirect) {
        try {
            examService.softDelete(id, user);
            redirect.addFlashAttribute("successMessage", "Exam deleted.");
            return "redirect:/teacher/exams";
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/teacher/exams/" + id;
        }
    }

    private PageResponse<ExamSummary> populateListModel(
            String tab,
            Long subjectId,
            String q,
            Pageable pageable,
            AuthenticatedUser user,
            Model model,
            boolean adminMode) {
        ExamStatus status = null;
        ExamAvailability availability = null;
        String normalizedTab = tab == null ? "ALL" : tab.toUpperCase();
        switch (normalizedTab) {
            case "DRAFT" -> status = ExamStatus.DRAFT;
            case "UPCOMING" -> availability = ExamAvailability.UPCOMING;
            case "LIVE" -> availability = ExamAvailability.LIVE;
            case "ENDED" -> availability = ExamAvailability.ENDED;
            case "ARCHIVED" -> status = ExamStatus.ARCHIVED;
            case "CANCELLED" -> status = ExamStatus.CANCELLED;
            default -> normalizedTab = "ALL";
        }

        PageResponse<ExamSummary> page = examService.list(status, availability, subjectId, q, pageable, user);
        List<SubjectResponse> subjects = taxonomyService.listAllSubjects();
        Map<Long, String> subjectCodes =
                subjects.stream().collect(Collectors.toMap(SubjectResponse::id, SubjectResponse::code));

        model.addAttribute("page", page);
        model.addAttribute("tab", normalizedTab);
        model.addAttribute("subjectId", subjectId);
        model.addAttribute("q", q);
        model.addAttribute("subjects", subjects);
        model.addAttribute("subjectCodes", subjectCodes);
        model.addAttribute("adminMode", adminMode);
        return page;
    }

    private void populateDetailModel(Long id, String tab, AuthenticatedUser user, Model model, boolean adminMode) {
        ExamDetail detail = examService.getDetail(id, user);
        SubjectResponse subject = taxonomyService.getSubject(detail.subjectId());
        String ownerName = userRepository
                .findById(detail.createdBy())
                .map(User::getFullName)
                .orElse("User #" + detail.createdBy());

        model.addAttribute("exam", detail);
        model.addAttribute("subject", subject);
        model.addAttribute("ownerName", ownerName);
        model.addAttribute("activeTab", "questions".equals(tab) ? "questions" : "overview");
        model.addAttribute("adminMode", adminMode);
        model.addAttribute("baseExamPath", adminMode ? "/admin/exams" : "/teacher/exams");
        model.addAttribute("descriptionHtml", markdownService.render(detail.description()));
        model.addAttribute("instructionsHtml", markdownService.render(detail.instructions()));
    }

    private static String runAction(
            Runnable action, String okMessage, String redirectPath, RedirectAttributes redirect) {
        try {
            action.run();
            redirect.addFlashAttribute("successMessage", okMessage);
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:" + redirectPath;
    }

    private void populatePickerModel(
            ExamDetail exam,
            String q,
            Long subjectId,
            QuestionType type,
            Difficulty difficulty,
            AuthenticatedUser user,
            Model model) {
        Set<Long> assigned =
                exam.questions().stream().map(ExamQuestionResponse::questionId).collect(Collectors.toSet());
        QuestionFilter filter = new QuestionFilter(q, subjectId, null, type, difficulty, null, null, false);
        PageRequest firstPage = PageRequest.of(0, 20);
        List<QuestionSummary> found =
                questionService.search(filter, firstPage, user).content();
        List<QuestionSummary> available =
                found.stream().filter(qs -> !assigned.contains(qs.id())).toList();
        model.addAttribute("exam", exam);
        model.addAttribute("pickerQuestions", available);
        model.addAttribute("types", QuestionType.values());
        model.addAttribute("difficulties", Difficulty.values());
        model.addAttribute("pickerSubjectId", subjectId);
        model.addAttribute("pickerQ", q);
    }

    private void populateReadinessModel(ExamDetail exam, Model model) {
        Instant now = clock.instant();
        boolean hasQuestions = !exam.questions().isEmpty();
        boolean hasSchedule = exam.windowStart() != null && exam.windowEnd() != null && exam.durationMinutes() != null;
        boolean startAfterNow = hasSchedule && exam.windowStart().isAfter(now);
        boolean endAfterStart = hasSchedule && exam.windowEnd().isAfter(exam.windowStart());
        boolean windowFuture = startAfterNow && endAfterStart;
        boolean durationFits = false;
        if (hasSchedule) {
            long windowMinutes = ChronoUnit.MINUTES.between(exam.windowStart(), exam.windowEnd());
            durationFits = exam.durationMinutes() <= windowMinutes;
        }
        boolean passingValid = exam.passingMarks().compareTo(exam.totalMarks()) <= 0;
        boolean scheduleReady = hasSchedule && windowFuture && durationFits;
        boolean readyToPublish = hasQuestions && scheduleReady && passingValid;
        model.addAttribute("hasQuestions", hasQuestions);
        model.addAttribute("hasSchedule", hasSchedule);
        model.addAttribute("windowFuture", windowFuture);
        model.addAttribute("durationFits", durationFits);
        model.addAttribute("passingValid", passingValid);
        model.addAttribute("readyToPublish", readyToPublish);
    }

    private static List<ExamQuestionItem> buildUpdatedQuestionItems(
            List<ExamQuestionResponse> current,
            String action,
            Long addId,
            Long removeId,
            Long moveId,
            List<Long> submittedIds,
            List<BigDecimal> submittedMarks) {
        List<ExamQuestionItem> items = new ArrayList<>();
        if ("save".equals(action) && submittedIds != null) {
            for (int i = 0; i < submittedIds.size(); i++) {
                boolean hasMark = submittedMarks != null && i < submittedMarks.size();
                BigDecimal mark = hasMark ? submittedMarks.get(i) : null;
                items.add(new ExamQuestionItem(submittedIds.get(i), mark));
            }
            return items;
        }
        current.forEach(eq -> items.add(new ExamQuestionItem(eq.questionId(), eq.marks())));
        if ("add".equals(action) && addId != null) {
            if (items.stream().noneMatch(i -> i.questionId().equals(addId))) {
                items.add(new ExamQuestionItem(addId, null));
            }
        } else if ("remove".equals(action) && removeId != null) {
            items.removeIf(i -> i.questionId().equals(removeId));
        } else if (("moveUp".equals(action) || "moveDown".equals(action)) && moveId != null) {
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).questionId().equals(moveId)) {
                    int target = "moveUp".equals(action) ? i - 1 : i + 1;
                    if (target >= 0 && target < items.size()) {
                        Collections.swap(items, i, target);
                    }
                    break;
                }
            }
        }
        return items;
    }

    private static Instant parseInstant(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.trim();
        if (s.endsWith("Z") || s.contains("+")) {
            return Instant.parse(s);
        }
        return LocalDateTime.parse(s).toInstant(ZoneOffset.UTC);
    }

    private static String toDateTimeLocal(Instant instant) {
        if (instant == null) {
            return "";
        }
        String iso = LocalDateTime.ofInstant(instant, ZoneOffset.UTC).toString();
        return iso.substring(0, 16);
    }

    private static String safeReturnTarget(String candidate, String fallback) {
        if (candidate != null && candidate.startsWith("/") && !candidate.startsWith("//")) {
            return candidate;
        }
        return fallback;
    }
}
