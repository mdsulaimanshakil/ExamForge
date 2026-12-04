package com.examforge.web;

import com.examforge.attempt.StudentExamBucket;
import com.examforge.attempt.dto.AttemptDtos.StartAttemptResult;
import com.examforge.attempt.dto.AttemptDtos.StudentExamCard;
import com.examforge.attempt.dto.AttemptDtos.StudentExamInstructions;
import com.examforge.attempt.service.AttemptStartService;
import com.examforge.attempt.service.StudentExamService;
import com.examforge.common.exception.ApiException;
import com.examforge.common.web.MarkdownService;
import com.examforge.common.web.PageResponse;
import com.examforge.exam.ExamAvailability;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Thymeleaf SSR controller for the student exam catalog, pre-exam instructions, and attempt launch. */
@Controller
@RequestMapping("/student/exams")
@PreAuthorize("hasRole('STUDENT')")
public class StudentExamWebController {

    private static final int CATALOG_GROUP_LIMIT = 50;

    private final StudentExamService studentExamService;
    private final AttemptStartService attemptStartService;
    private final MarkdownService markdownService;

    public StudentExamWebController(
            StudentExamService studentExamService,
            AttemptStartService attemptStartService,
            MarkdownService markdownService) {
        this.studentExamService = studentExamService;
        this.attemptStartService = attemptStartService;
        this.markdownService = markdownService;
    }

    @GetMapping
    public String catalog(
            @RequestParam(defaultValue = "ALL") String tab,
            @PageableDefault(size = 20) Pageable pageable,
            @CurrentUser AuthenticatedUser currentUser,
            Model model) {
        String normalizedTab = tab == null ? "ALL" : tab.toUpperCase(Locale.ROOT);
        StudentExamBucket selectedBucket = parseBucketOrNull(normalizedTab);
        if (selectedBucket == null) {
            normalizedTab = "ALL";
        }

        PageResponse<StudentExamCard> ongoing = studentExamService.listExams(
                currentUser.id(), StudentExamBucket.ONGOING, PageRequest.of(0, CATALOG_GROUP_LIMIT));
        PageResponse<StudentExamCard> available = studentExamService.listExams(
                currentUser.id(), StudentExamBucket.AVAILABLE, PageRequest.of(0, CATALOG_GROUP_LIMIT));
        PageResponse<StudentExamCard> upcoming = studentExamService.listExams(
                currentUser.id(), StudentExamBucket.UPCOMING, PageRequest.of(0, CATALOG_GROUP_LIMIT));
        PageResponse<StudentExamCard> completed = studentExamService.listExams(
                currentUser.id(), StudentExamBucket.COMPLETED, PageRequest.of(0, CATALOG_GROUP_LIMIT));

        PageResponse<StudentExamCard> filteredPage = selectedBucket != null
                ? studentExamService.listExams(currentUser.id(), selectedBucket, pageable)
                : PageResponse.from(org.springframework.data.domain.Page.empty(pageable));

        model.addAttribute("tab", normalizedTab);
        model.addAttribute("ongoingExams", ongoing.content());
        model.addAttribute("availableExams", available.content());
        model.addAttribute("upcomingExams", upcoming.content());
        model.addAttribute("completedExams", completed.content());
        model.addAttribute("filteredPage", filteredPage);
        model.addAttribute(
                "totalCatalogCount",
                ongoing.totalElements()
                        + available.totalElements()
                        + upcoming.totalElements()
                        + completed.totalElements());
        return "student/exams/list";
    }

    @GetMapping("/{examId}")
    public String instructions(@PathVariable Long examId, @CurrentUser AuthenticatedUser currentUser, Model model) {
        StudentExamInstructions details = studentExamService.getInstructions(examId, currentUser.id());
        boolean isResume = details.inProgressAttemptId() != null;
        boolean exhausted = details.attemptsUsed() >= details.maxAttempts() && !isResume;
        boolean canStart = details.availability() == ExamAvailability.LIVE && !exhausted;

        model.addAttribute("exam", details);
        model.addAttribute("descriptionHtml", markdownService.render(details.description()));
        model.addAttribute("instructionsHtml", markdownService.render(details.instructions()));
        model.addAttribute("isResume", isResume);
        model.addAttribute("attemptsExhausted", exhausted);
        model.addAttribute("canStart", canStart);
        return "student/exams/instructions";
    }

    @PostMapping("/{examId}/start")
    public String startExam(
            @PathVariable Long examId,
            @RequestParam(required = false) String accessCode,
            @CurrentUser AuthenticatedUser currentUser,
            HttpServletRequest httpRequest,
            RedirectAttributes redirect) {
        try {
            StartAttemptResult result = attemptStartService.startOrResume(
                    examId,
                    accessCode,
                    currentUser.id(),
                    httpRequest.getRemoteAddr(),
                    httpRequest.getHeader(HttpHeaders.USER_AGENT));
            return "redirect:/student/attempts/" + result.session().attemptId() + "/take";
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/student/exams/" + examId;
        }
    }

    private static StudentExamBucket parseBucketOrNull(String tab) {
        return switch (tab) {
            case "AVAILABLE" -> StudentExamBucket.AVAILABLE;
            case "ONGOING" -> StudentExamBucket.ONGOING;
            case "UPCOMING" -> StudentExamBucket.UPCOMING;
            case "COMPLETED" -> StudentExamBucket.COMPLETED;
            default -> null;
        };
    }
}
