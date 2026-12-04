package com.examforge.web;

import com.examforge.common.exception.ApiException;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import com.examforge.subject.dto.TaxonomyDtos.SubjectRequest;
import com.examforge.subject.dto.TaxonomyDtos.SubjectResponse;
import com.examforge.subject.dto.TaxonomyDtos.SubjectUpdateRequest;
import com.examforge.subject.dto.TaxonomyDtos.TopicRequest;
import com.examforge.subject.service.TaxonomyService;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Thin Thymeleaf/HTMX controller for teacher subjects and topics management. */
@Controller
@RequestMapping("/teacher/subjects")
@PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
public class SubjectWebController {

    private final TaxonomyService taxonomyService;

    public SubjectWebController(TaxonomyService taxonomyService) {
        this.taxonomyService = taxonomyService;
    }

    @GetMapping
    public String index(@RequestParam(value = "subjectId", required = false) Long subjectId, Model model) {
        List<SubjectResponse> subjects = taxonomyService.listAllSubjects();
        SubjectResponse selected = subjects.stream()
                .filter(s -> subjectId != null && s.id().equals(subjectId))
                .findFirst()
                .orElse(subjects.isEmpty() ? null : subjects.get(0));
        model.addAttribute("subjects", subjects);
        model.addAttribute("selectedSubject", selected);
        model.addAttribute("topics", selected != null ? taxonomyService.listTopics(selected.id()) : List.of());
        return "teacher/subjects/index";
    }

    @GetMapping("/{id}/topics-fragment")
    public String topicsFragment(@PathVariable Long id, Model model) {
        model.addAttribute("selectedSubject", taxonomyService.getSubject(id));
        model.addAttribute("topics", taxonomyService.listTopics(id));
        return "teacher/subjects/topics-fragment :: topicsPanel";
    }

    @PostMapping
    public String createSubject(
            @RequestParam String code,
            @RequestParam String name,
            @RequestParam(required = false) String description,
            @CurrentUser AuthenticatedUser user,
            RedirectAttributes redirect) {
        try {
            SubjectRequest req = new SubjectRequest(code, name, description);
            SubjectResponse created = taxonomyService.createSubject(req, user.id());
            redirect.addFlashAttribute("successMessage", "Subject " + created.code() + " created.");
            return "redirect:/teacher/subjects?subjectId=" + created.id();
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/teacher/subjects";
        }
    }

    @PostMapping("/{id}/update")
    public String updateSubject(
            @PathVariable Long id,
            @RequestParam String code,
            @RequestParam String name,
            @RequestParam(required = false) String description,
            @RequestParam long version,
            RedirectAttributes redirect) {
        try {
            taxonomyService.updateSubject(id, new SubjectUpdateRequest(code, name, description, version));
            redirect.addFlashAttribute("successMessage", "Subject updated.");
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/teacher/subjects?subjectId=" + id;
    }

    @PostMapping("/{id}/delete")
    public String deleteSubject(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            taxonomyService.deleteSubject(id);
            redirect.addFlashAttribute("successMessage", "Subject deleted.");
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/teacher/subjects?subjectId=" + id;
        }
        return "redirect:/teacher/subjects";
    }

    @PostMapping("/{id}/topics")
    public String createTopic(
            @PathVariable Long id,
            @RequestParam String name,
            @RequestHeader(value = "HX-Request", required = false) String hx,
            Model model,
            RedirectAttributes redirect) {
        return handleTopicMutation(
                id,
                hx,
                model,
                redirect,
                () -> taxonomyService.createTopic(id, new TopicRequest(name)),
                "Topic added.");
    }

    @PostMapping("/{subjectId}/topics/{topicId}/update")
    public String updateTopic(
            @PathVariable Long subjectId,
            @PathVariable Long topicId,
            @RequestParam String name,
            @RequestHeader(value = "HX-Request", required = false) String hx,
            Model model,
            RedirectAttributes redirect) {
        return handleTopicMutation(
                subjectId,
                hx,
                model,
                redirect,
                () -> taxonomyService.updateTopic(topicId, new TopicRequest(name)),
                "Topic renamed.");
    }

    @PostMapping("/{subjectId}/topics/{topicId}/delete")
    public String deleteTopic(
            @PathVariable Long subjectId,
            @PathVariable Long topicId,
            @RequestHeader(value = "HX-Request", required = false) String hx,
            Model model,
            RedirectAttributes redirect) {
        return handleTopicMutation(
                subjectId,
                hx,
                model,
                redirect,
                () -> taxonomyService.deleteTopic(topicId),
                "Topic deleted.");
    }

    private String handleTopicMutation(
            Long subjectId,
            String hx,
            Model model,
            RedirectAttributes redirect,
            Runnable action,
            String okMessage) {
        String error = null;
        try {
            action.run();
        } catch (ApiException ex) {
            error = ex.getMessage();
        }
        if ("true".equalsIgnoreCase(hx)) {
            model.addAttribute("selectedSubject", taxonomyService.getSubject(subjectId));
            model.addAttribute("topics", taxonomyService.listTopics(subjectId));
            String attr = error != null ? "topicError" : "topicSuccess";
            String msg = error != null ? error : okMessage;
            model.addAttribute(attr, msg);
            return "teacher/subjects/topics-fragment :: topicsPanel";
        }
        String flashKey = error != null ? "errorMessage" : "successMessage";
        String flashValue = error != null ? error : okMessage;
        redirect.addFlashAttribute(flashKey, flashValue);
        return "redirect:/teacher/subjects?subjectId=" + subjectId;
    }
}
