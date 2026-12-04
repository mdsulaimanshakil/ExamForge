package com.examforge.web;

import com.examforge.common.exception.ApiException;
import com.examforge.common.web.MarkdownService;
import com.examforge.common.web.PageResponse;
import com.examforge.exam.ExamAvailability;
import com.examforge.exam.ExamStatus;
import com.examforge.exam.dto.ExamDtos.CancelExamRequest;
import com.examforge.exam.dto.ExamDtos.ExamDetail;
import com.examforge.exam.dto.ExamDtos.ExamSummary;
import com.examforge.exam.service.ExamService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import com.examforge.subject.dto.TaxonomyDtos.SubjectResponse;
import com.examforge.subject.service.TaxonomyService;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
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

    public ExamWebController(
            ExamService examService,
            TaxonomyService taxonomyService,
            MarkdownService markdownService,
            UserRepository userRepository) {
        this.examService = examService;
        this.taxonomyService = taxonomyService;
        this.markdownService = markdownService;
        this.userRepository = userRepository;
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
        Map<Long, String> ownerNames = userRepository.findAllById(ownerIds).stream()
                .collect(Collectors.toMap(User::getId, User::getFullName));
        model.addAttribute("ownerNames", ownerNames);
        return "admin/exams/list";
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

    private static String safeReturnTarget(String candidate, String fallback) {
        if (candidate != null && candidate.startsWith("/") && !candidate.startsWith("//")) {
            return candidate;
        }
        return fallback;
    }
}
