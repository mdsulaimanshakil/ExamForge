package com.examforge.web;

import com.examforge.common.exception.ApiException;
import com.examforge.common.web.MarkdownService;
import com.examforge.common.web.PageResponse;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.question.dto.QuestionFilter;
import com.examforge.question.dto.QuestionOptionRequest;
import com.examforge.question.dto.QuestionRequest;
import com.examforge.question.dto.QuestionResponse;
import com.examforge.question.dto.QuestionSummary;
import com.examforge.question.importexport.ImportExportDtos.CsvImportResult;
import com.examforge.question.importexport.QuestionCsvService;
import com.examforge.question.service.QuestionService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import com.examforge.subject.dto.TaxonomyDtos.SubjectResponse;
import com.examforge.subject.dto.TaxonomyDtos.TopicResponse;
import com.examforge.subject.service.TaxonomyService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Thymeleaf + HTMX controller for the teacher question bank and live-preview editor. */
@Controller
@RequestMapping("/teacher/questions")
@PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
public class QuestionWebController {

    private final QuestionService questionService;
    private final TaxonomyService taxonomyService;
    private final MarkdownService markdownService;
    private final QuestionCsvService questionCsvService;

    public QuestionWebController(
            QuestionService questionService,
            TaxonomyService taxonomyService,
            MarkdownService markdownService,
            QuestionCsvService questionCsvService) {
        this.questionService = questionService;
        this.taxonomyService = taxonomyService;
        this.markdownService = markdownService;
        this.questionCsvService = questionCsvService;
    }

    @GetMapping
    public String list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Long subjectId,
            @RequestParam(required = false) Long topicId,
            @RequestParam(required = false) QuestionType type,
            @RequestParam(required = false) Difficulty difficulty,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) Boolean mine,
            @RequestParam(required = false) Boolean deleted,
            @PageableDefault(size = 20) Pageable pageable,
            @RequestHeader(value = "HX-Request", required = false) String hx,
            @CurrentUser AuthenticatedUser user,
            Model model) {
        QuestionFilter filter = new QuestionFilter(q, subjectId, topicId, type, difficulty, tag, mine, deleted);
        PageResponse<QuestionSummary> page = questionService.search(filter, pageable, user);
        List<SubjectResponse> subjects = taxonomyService.listAllSubjects();
        Map<Long, String> subjectCodes =
                subjects.stream().collect(Collectors.toMap(SubjectResponse::id, SubjectResponse::code));

        model.addAttribute("page", page);
        model.addAttribute("filter", filter);
        model.addAttribute("subjects", subjects);
        model.addAttribute("subjectCodes", subjectCodes);
        model.addAttribute("topics", subjectId != null ? taxonomyService.listTopics(subjectId) : List.of());
        model.addAttribute("types", QuestionType.values());
        model.addAttribute("difficulties", Difficulty.values());
        return "true".equalsIgnoreCase(hx)
                ? "teacher/questions/table-fragment :: questionTable"
                : "teacher/questions/list";
    }

    @GetMapping("/topics-options")
    public String topicOptions(
            @RequestParam(required = false) Long subjectId,
            @RequestParam(required = false) Long selectedTopicId,
            Model model) {
        List<TopicResponse> topics = subjectId != null ? taxonomyService.listTopics(subjectId) : List.of();
        model.addAttribute("topics", topics);
        model.addAttribute("selectedTopicId", selectedTopicId);
        return "teacher/questions/table-fragment :: topicOptions";
    }

    @GetMapping("/new")
    public String createForm(Model model) {
        QuestionForm form = new QuestionForm();
        form.setType(QuestionType.MCQ);
        form.setDifficulty(Difficulty.MEDIUM);
        form.setDefaultMarks(new BigDecimal("1.00"));
        form.getOptions().add(new OptionRow("", true));
        form.getOptions().add(new OptionRow("", false));
        populateEditorModel(model, form, false);
        return "teacher/questions/editor";
    }

    @GetMapping("/{id}/edit")
    public String editForm(@PathVariable Long id, @CurrentUser AuthenticatedUser user, Model model) {
        QuestionResponse q = questionService.getById(id, user);
        QuestionForm form = QuestionForm.from(q);
        populateEditorModel(model, form, true);
        return "teacher/questions/editor";
    }

    @GetMapping("/{id}/preview")
    public String preview(@PathVariable Long id, @CurrentUser AuthenticatedUser user, Model model) {
        QuestionResponse q = questionService.getById(id, user);
        model.addAttribute("question", q);
        model.addAttribute("stemHtml", markdownService.render(q.stem()));
        model.addAttribute("explanationHtml", markdownService.render(q.explanation()));
        return "teacher/questions/preview-fragment :: previewModal";
    }

    @PostMapping
    public String create(
            @ModelAttribute("questionForm") QuestionForm form,
            @RequestParam(defaultValue = "save") String action,
            @CurrentUser AuthenticatedUser user,
            Model model,
            RedirectAttributes redirect) {
        try {
            QuestionResponse created = questionService.create(toRequest(form, null), user);
            redirect.addFlashAttribute("successMessage", "Question #" + created.id() + " created.");
            return "another".equals(action) ? "redirect:/teacher/questions/new" : "redirect:/teacher/questions";
        } catch (ApiException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            model.addAttribute("violations", ex.getViolations());
            populateEditorModel(model, form, false);
            return "teacher/questions/editor";
        }
    }

    @PostMapping("/{id}")
    public String update(
            @PathVariable Long id,
            @ModelAttribute("questionForm") QuestionForm form,
            @CurrentUser AuthenticatedUser user,
            Model model,
            RedirectAttributes redirect) {
        form.setId(id);
        try {
            questionService.update(id, toRequest(form, form.getVersion()), user);
            redirect.addFlashAttribute("successMessage", "Question #" + id + " updated.");
            return "redirect:/teacher/questions";
        } catch (ApiException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            model.addAttribute("violations", ex.getViolations());
            populateEditorModel(model, form, true);
            return "teacher/questions/editor";
        }
    }

    @PostMapping("/{id}/delete")
    public String softDelete(@PathVariable Long id, @CurrentUser AuthenticatedUser user, RedirectAttributes redirect) {
        return runRowAction(() -> questionService.softDelete(id, user), "Question deleted.", redirect);
    }

    @PostMapping("/{id}/restore")
    public String restore(@PathVariable Long id, @CurrentUser AuthenticatedUser user, RedirectAttributes redirect) {
        return runRowAction(() -> questionService.restore(id, user), "Question restored.", redirect);
    }

    @PostMapping("/{id}/duplicate")
    public String duplicate(@PathVariable Long id, @CurrentUser AuthenticatedUser user, RedirectAttributes redirect) {
        return runRowAction(() -> questionService.duplicate(id, user), "Question duplicated.", redirect);
    }

    @GetMapping("/import")
    public String importPage() {
        return "redirect:/teacher/questions?import=1";
    }

    @PostMapping("/import")
    public String importCsv(
            @RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "false") boolean dryRun,
            @CurrentUser AuthenticatedUser user,
            RedirectAttributes redirect) {
        try {
            CsvImportResult res = questionCsvService.importCsv(file, dryRun, user);
            if (!dryRun && res.errorCount() == 0) {
                redirect.addFlashAttribute("successMessage", "Imported " + res.importedCount() + " questions.");
            } else {
                redirect.addFlashAttribute("importResult", res);
                if (res.errorCount() > 0) {
                    redirect.addFlashAttribute(
                            "errorMessage", res.errorCount() + " row error(s) found; zero rows committed.");
                }
            }
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/teacher/questions";
    }

    private String runRowAction(Runnable action, String okMessage, RedirectAttributes redirect) {
        try {
            action.run();
            redirect.addFlashAttribute("successMessage", okMessage);
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/teacher/questions";
    }

    private void populateEditorModel(Model model, QuestionForm form, boolean isEdit) {
        List<SubjectResponse> subjects = taxonomyService.listAllSubjects();
        Long subjId = form.getSubjectId() != null
                ? form.getSubjectId()
                : (subjects.isEmpty() ? null : subjects.get(0).id());
        form.setSubjectId(subjId);
        List<TopicResponse> topics = subjId != null ? taxonomyService.listTopics(subjId) : List.of();

        model.addAttribute("questionForm", form);
        model.addAttribute("isEdit", isEdit);
        model.addAttribute("subjects", subjects);
        model.addAttribute("topics", topics);
        model.addAttribute("types", QuestionType.values());
        model.addAttribute("difficulties", Difficulty.values());
    }

    private static QuestionRequest toRequest(QuestionForm form, Long version) {
        List<QuestionOptionRequest> opts = List.of();
        if (form.getType() == QuestionType.MCQ || form.getType() == QuestionType.MULTI_SELECT) {
            opts = form.getOptions().stream()
                    .filter(o -> o.getContent() != null && !o.getContent().isBlank())
                    .map(o -> new QuestionOptionRequest(o.getContent().trim(), o.isCorrect()))
                    .toList();
        }
        List<String> tags = form.getTagsText() == null || form.getTagsText().isBlank()
                ? List.of()
                : Arrays.stream(form.getTagsText().split(","))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .toList();
        return new QuestionRequest(
                form.getType(),
                form.getSubjectId(),
                form.getTopicId(),
                form.getDifficulty(),
                form.getStem(),
                form.getExplanation(),
                form.getDefaultMarks(),
                tags,
                opts,
                form.getNumericAnswer(),
                form.getNumericTolerance(),
                form.getReferenceAnswer(),
                version);
    }

    public static class OptionRow {

        private String content = "";
        private boolean correct;

        public OptionRow() {}

        public OptionRow(String content, boolean correct) {
            this.content = content;
            this.correct = correct;
        }

        public String getContent() {
            return content;
        }

        public void setContent(String content) {
            this.content = content;
        }

        public boolean isCorrect() {
            return correct;
        }

        public void setCorrect(boolean correct) {
            this.correct = correct;
        }
    }

    public static class QuestionForm {

        private Long id;
        private Long subjectId;
        private Long topicId;
        private QuestionType type = QuestionType.MCQ;
        private Difficulty difficulty = Difficulty.MEDIUM;
        private String stem = "";
        private String explanation = "";
        private BigDecimal defaultMarks = new BigDecimal("1.00");
        private String tagsText = "";
        private List<OptionRow> options = new ArrayList<>();
        private BigDecimal numericAnswer;
        private BigDecimal numericTolerance;
        private String referenceAnswer = "";
        private Long version = 0L;

        public static QuestionForm from(QuestionResponse q) {
            QuestionForm f = new QuestionForm();
            f.setId(q.id());
            f.setSubjectId(q.subjectId());
            f.setTopicId(q.topicId());
            f.setType(q.type());
            f.setDifficulty(q.difficulty());
            f.setStem(q.stem());
            f.setExplanation(q.explanation());
            f.setDefaultMarks(q.defaultMarks());
            f.setTagsText(q.tags() == null ? "" : String.join(", ", q.tags()));
            if (q.options() != null) {
                q.options().forEach(o -> f.getOptions().add(new OptionRow(o.content(), o.correct())));
            }
            f.setNumericAnswer(q.numericAnswer());
            f.setNumericTolerance(q.numericTolerance());
            f.setReferenceAnswer(q.referenceAnswer());
            f.setVersion(q.version());
            return f;
        }

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }

        public Long getSubjectId() {
            return subjectId;
        }

        public void setSubjectId(Long subjectId) {
            this.subjectId = subjectId;
        }

        public Long getTopicId() {
            return topicId;
        }

        public void setTopicId(Long topicId) {
            this.topicId = topicId;
        }

        public QuestionType getType() {
            return type;
        }

        public void setType(QuestionType type) {
            this.type = type;
        }

        public Difficulty getDifficulty() {
            return difficulty;
        }

        public void setDifficulty(Difficulty difficulty) {
            this.difficulty = difficulty;
        }

        public String getStem() {
            return stem;
        }

        public void setStem(String stem) {
            this.stem = stem;
        }

        public String getExplanation() {
            return explanation;
        }

        public void setExplanation(String explanation) {
            this.explanation = explanation;
        }

        public BigDecimal getDefaultMarks() {
            return defaultMarks;
        }

        public void setDefaultMarks(BigDecimal defaultMarks) {
            this.defaultMarks = defaultMarks;
        }

        public String getTagsText() {
            return tagsText;
        }

        public void setTagsText(String tagsText) {
            this.tagsText = tagsText;
        }

        public List<OptionRow> getOptions() {
            return options;
        }

        public void setOptions(List<OptionRow> options) {
            this.options = options == null ? new ArrayList<>() : options;
        }

        public BigDecimal getNumericAnswer() {
            return numericAnswer;
        }

        public void setNumericAnswer(BigDecimal numericAnswer) {
            this.numericAnswer = numericAnswer;
        }

        public BigDecimal getNumericTolerance() {
            return numericTolerance;
        }

        public void setNumericTolerance(BigDecimal numericTolerance) {
            this.numericTolerance = numericTolerance;
        }

        public String getReferenceAnswer() {
            return referenceAnswer;
        }

        public void setReferenceAnswer(String referenceAnswer) {
            this.referenceAnswer = referenceAnswer;
        }

        public Long getVersion() {
            return version;
        }

        public void setVersion(Long version) {
            this.version = version;
        }
    }
}
