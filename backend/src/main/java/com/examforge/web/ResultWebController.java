package com.examforge.web;

import com.examforge.analytics.dto.AnalyticsDtos.ExamAnalyticsSummary;
import com.examforge.analytics.service.AnalyticsService;
import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.GradingStatus;
import com.examforge.audit.AuditLog;
import com.examforge.audit.AuditLogRepository;
import com.examforge.common.exception.BadRequestException;
import com.examforge.common.exception.ConflictException;
import com.examforge.common.exception.NotFoundException;
import com.examforge.common.web.MarkdownService;
import com.examforge.common.web.PageResponse;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamAccessPolicy;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.exam.ResultVisibility;
import com.examforge.grading.OptionSnapshot;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.QuestionType;
import com.examforge.result.ResultErrorCodes;
import com.examforge.result.dto.ResultPublicationDtos.AnswerKeyCorrectionRequest;
import com.examforge.result.dto.ResultPublicationDtos.CorrectAnswerInfo;
import com.examforge.result.dto.ResultPublicationDtos.PublishResultsResponse;
import com.examforge.result.dto.ResultPublicationDtos.QuestionResultItem;
import com.examforge.result.dto.ResultPublicationDtos.RegradeResponse;
import com.examforge.result.dto.ResultPublicationDtos.ResultSummaryResponse;
import com.examforge.result.dto.ResultPublicationDtos.StudentResultDetail;
import com.examforge.result.dto.ResultPublicationDtos.StudentResultRow;
import com.examforge.result.service.ResultPublicationService;
import com.examforge.result.service.StudentResultQuery;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.jsoup.Jsoup;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Thymeleaf SSR controller for teacher result publication readiness / regrading and student result
 * history & visibility-enforced result details.
 */
@Controller
public class ResultWebController {

    private static final double SCORE_RING_CIRCUMFERENCE = 2.0 * Math.PI * 52.0;
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final String ACTION_REGRADE_REASON = "REGRADE_REASON";
    private static final DateTimeFormatter UTC_MINUTE_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'", Locale.ROOT).withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter UTC_SECOND_FMT = DateTimeFormatter.ofPattern(
                    "yyyy-MM-dd HH:mm:ss 'UTC'", Locale.ROOT)
            .withZone(ZoneOffset.UTC);

    private final ResultPublicationService resultPublicationService;
    private final StudentResultQuery studentResultQuery;
    private final AnalyticsService analyticsService;
    private final ExamAccessPolicy examAccessPolicy;
    private final ExamQuestionRepository examQuestionRepository;
    private final ExamAttemptRepository examAttemptRepository;
    private final UserRepository userRepository;
    private final AuditLogRepository auditLogRepository;
    private final MarkdownService markdownService;
    private final Clock clock;

    public ResultWebController(
            ResultPublicationService resultPublicationService,
            StudentResultQuery studentResultQuery,
            AnalyticsService analyticsService,
            ExamAccessPolicy examAccessPolicy,
            ExamQuestionRepository examQuestionRepository,
            ExamAttemptRepository examAttemptRepository,
            UserRepository userRepository,
            AuditLogRepository auditLogRepository,
            MarkdownService markdownService,
            Clock clock) {
        this.resultPublicationService = resultPublicationService;
        this.studentResultQuery = studentResultQuery;
        this.analyticsService = analyticsService;
        this.examAccessPolicy = examAccessPolicy;
        this.examQuestionRepository = examQuestionRepository;
        this.examAttemptRepository = examAttemptRepository;
        this.userRepository = userRepository;
        this.auditLogRepository = auditLogRepository;
        this.markdownService = markdownService;
        this.clock = clock;
    }

    @GetMapping("/teacher/exams/{examId}/results")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String teacherResults(@PathVariable Long examId, @CurrentUser AuthenticatedUser user, Model model) {
        Exam exam = examAccessPolicy.loadManageable(examId, user);
        ResultSummaryResponse summary = resultPublicationService.getSummary(examId, user);
        ExamAnalyticsSummary analytics = analyticsService.getExamSummary(examId, user);

        long inProgressCount = analytics != null && analytics.participation() != null
                ? analytics.participation().inProgress()
                : 0L;
        boolean canPublish = summary.windowEnded() && summary.pendingReview() == 0 && !summary.published();

        List<ExamQuestion> examQuestions = examQuestionRepository.findByExamIdOrderByPositionAsc(examId);
        List<ObjectiveQuestionView> objectiveQuestions = examQuestions.stream()
                .filter(eq -> eq.getSnapshot() != null && eq.getSnapshot().type() != QuestionType.SHORT_ANSWER)
                .map(this::toObjectiveQuestionView)
                .toList();

        List<LeaderboardEntry> leaderboard = buildLeaderboard(examId, exam.getTotalMarks());
        List<AuditHistoryView> auditLogs = loadAuditHistory(examId, examQuestions);

        model.addAttribute("exam", exam);
        model.addAttribute("summary", summary);
        model.addAttribute("publishedAtText", formatUtcMinute(summary.publishedAt()));
        model.addAttribute(
                "windowEndText", exam.getWindowEnd() != null ? formatUtcMinute(exam.getWindowEnd()) : "No end window");
        model.addAttribute("analytics", analytics);
        model.addAttribute("inProgressCount", inProgressCount);
        model.addAttribute("canPublish", canPublish);
        model.addAttribute("leaderboard", leaderboard);
        model.addAttribute("objectiveQuestions", objectiveQuestions);
        model.addAttribute("auditLogs", auditLogs);
        model.addAttribute("regradeForm", new RegradeForm());
        return "teacher/results/index";
    }

    @PostMapping("/teacher/exams/{examId}/results/publish")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String publishResults(
            @PathVariable Long examId, @CurrentUser AuthenticatedUser user, RedirectAttributes redirect) {
        try {
            PublishResultsResponse response = resultPublicationService.publishResults(examId, user);
            redirect.addFlashAttribute(
                    "successMessage", "Results published (" + response.finalizedAttempts() + " finalized attempts).");
        } catch (ConflictException | BadRequestException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/teacher/exams/" + examId + "/results";
    }

    @PostMapping("/teacher/exams/{examId}/results/regrade")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String regradeResults(
            @PathVariable Long examId,
            @ModelAttribute("regradeForm") RegradeForm form,
            @CurrentUser AuthenticatedUser user,
            RedirectAttributes redirect) {
        examAccessPolicy.loadManageable(examId, user);
        if (form.getReason() == null || form.getReason().isBlank()) {
            redirect.addFlashAttribute(
                    "errorMessage", "A reason is required when correcting an answer key or regrading.");
            return "redirect:/teacher/exams/" + examId + "/results";
        }

        try {
            if (form.getExamQuestionId() != null) {
                BigDecimal numericAnswer = parseOptionalBigDecimal(form.getNumericAnswer(), "Numeric answer");
                BigDecimal numericTolerance = parseOptionalBigDecimal(form.getNumericTolerance(), "Numeric tolerance");
                String explanation =
                        form.getExplanation() != null && !form.getExplanation().isBlank()
                                ? form.getExplanation().trim()
                                : null;
                AnswerKeyCorrectionRequest request = new AnswerKeyCorrectionRequest(
                        form.getCorrectOptionId(),
                        form.getCorrectOptionIds(),
                        numericAnswer,
                        numericTolerance,
                        explanation);
                resultPublicationService.correctAnswerKey(examId, form.getExamQuestionId(), request, user);
            }

            RegradeResponse response = resultPublicationService.regradeExam(examId, user);
            saveRegradeReasonAudit(examId, form, response, user);
            redirect.addFlashAttribute(
                    "successMessage", response.regraded() + " attempts updated (" + response.changed() + " changed).");
        } catch (BadRequestException | ConflictException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/teacher/exams/" + examId + "/results";
    }

    @GetMapping("/student/results")
    @PreAuthorize("hasRole('STUDENT')")
    public String studentResults(
            @PageableDefault(size = 10) Pageable pageable, @CurrentUser AuthenticatedUser user, Model model) {
        PageResponse<StudentResultRow> page = studentResultQuery.listStudentResults(user.id(), pageable);
        Map<Long, String> submittedAtTexts = new LinkedHashMap<>();
        if (page != null && page.content() != null) {
            for (StudentResultRow row : page.content()) {
                submittedAtTexts.put(row.attemptId(), formatUtcMinute(row.submittedAt()));
            }
        }
        model.addAttribute("page", page);
        model.addAttribute("submittedAtTexts", submittedAtTexts);
        return "student/results/list";
    }

    @GetMapping("/student/results/{attemptId}")
    @PreAuthorize("hasRole('STUDENT')")
    public String studentResultDetail(@PathVariable Long attemptId, @CurrentUser AuthenticatedUser user, Model model) {
        try {
            StudentResultDetail detail = studentResultQuery.getStudentResultDetail(attemptId, user.id());
            boolean scoreOnly = detail.resultVisibility() == ResultVisibility.SCORE_ONLY;

            model.addAttribute("pendingPublication", false);
            model.addAttribute("detail", detail);
            model.addAttribute("scoreOnly", scoreOnly);
            model.addAttribute("renderedTeacherComment", markdownService.render(detail.teacherComment()));
            model.addAttribute("formattedTimeTaken", formatDuration(detail.timeTakenSeconds()));
            model.addAttribute("submittedAtText", formatUtcMinute(detail.submittedAt()));

            double pct =
                    detail.percentage() != null ? Math.clamp(detail.percentage().doubleValue(), 0.0, 100.0) : 0.0;
            double offset = SCORE_RING_CIRCUMFERENCE * (1.0 - (pct / 100.0));
            model.addAttribute("ringCircumference", String.format(Locale.ROOT, "%.2f", SCORE_RING_CIRCUMFERENCE));
            model.addAttribute("ringOffset", String.format(Locale.ROOT, "%.2f", offset));

            Map<String, String> typeWidths = new LinkedHashMap<>();
            if (detail.breakdown() != null && detail.breakdown().byType() != null) {
                detail.breakdown()
                        .byType()
                        .forEach(t -> typeWidths.put(t.type().name(), percentWidth(t.earned(), t.max())));
            }
            Map<String, String> diffWidths = new LinkedHashMap<>();
            if (detail.breakdown() != null && detail.breakdown().byDifficulty() != null) {
                detail.breakdown()
                        .byDifficulty()
                        .forEach(d -> diffWidths.put(d.difficulty().name(), percentWidth(d.earned(), d.max())));
            }
            model.addAttribute("typeWidths", typeWidths);
            model.addAttribute("diffWidths", diffWidths);

            if (!scoreOnly) {
                Map<Integer, Map<Long, String>> optionTextsByPosition = loadOptionTextsByPosition(detail.examId());
                Map<Integer, String> renderedStems = new LinkedHashMap<>();
                Map<Integer, String> formattedAnswers = new LinkedHashMap<>();
                Map<Integer, String> formattedCorrectAnswers = new LinkedHashMap<>();
                Map<Integer, String> renderedExplanations = new LinkedHashMap<>();

                for (QuestionResultItem item : detail.questions()) {
                    renderedStems.put(item.position(), markdownService.render(item.stem()));
                    formattedAnswers.put(
                            item.position(),
                            formatStudentAnswer(
                                    item.yourAnswer(), optionTextsByPosition.getOrDefault(item.position(), Map.of())));
                    formattedCorrectAnswers.put(item.position(), formatCorrectAnswer(item.correctAnswer()));
                    renderedExplanations.put(item.position(), markdownService.render(item.explanation()));
                }

                model.addAttribute("renderedStems", renderedStems);
                model.addAttribute("formattedAnswers", formattedAnswers);
                model.addAttribute("formattedCorrectAnswers", formattedCorrectAnswers);
                model.addAttribute("renderedExplanations", renderedExplanations);
            } else {
                model.addAttribute("renderedStems", Map.of());
                model.addAttribute("formattedAnswers", Map.of());
                model.addAttribute("formattedCorrectAnswers", Map.of());
                model.addAttribute("renderedExplanations", Map.of());
            }

            return "student/results/detail";
        } catch (ConflictException ex) {
            if (!ResultErrorCodes.RESULTS_NOT_READY.equals(ex.getCode())) {
                throw ex;
            }
            PendingResultView pending = findPendingResultView(attemptId, user.id());
            model.addAttribute("pendingPublication", true);
            model.addAttribute("pending", pending);
            return "student/results/detail";
        }
    }

    private PendingResultView findPendingResultView(Long attemptId, Long studentId) {
        PageResponse<StudentResultRow> rows = studentResultQuery.listStudentResults(studentId, PageRequest.of(0, 100));
        if (rows != null && rows.content() != null) {
            for (StudentResultRow row : rows.content()) {
                if (Objects.equals(row.attemptId(), attemptId)) {
                    return new PendingResultView(
                            row.attemptId(),
                            row.examTitle(),
                            row.subjectName(),
                            row.attemptNumber(),
                            formatUtcSecond(row.submittedAt()),
                            row.gradingStatus());
                }
            }
        }
        ExamAttempt attempt = examAttemptRepository
                .findById(attemptId)
                .filter(a -> Objects.equals(a.getStudentId(), studentId))
                .orElseThrow(() -> NotFoundException.of("Result", attemptId));
        return new PendingResultView(
                attempt.getId(),
                "Exam #" + attempt.getExamId(),
                null,
                attempt.getAttemptNumber(),
                formatUtcSecond(attempt.getSubmittedAt()),
                attempt.getGradingStatus());
    }

    private List<LeaderboardEntry> buildLeaderboard(Long examId, BigDecimal totalMarks) {
        List<ExamAttempt> finalized =
                examAttemptRepository.findByExamIdAndGradingStatus(examId, GradingStatus.FINALIZED);
        if (finalized == null || finalized.isEmpty()) {
            return List.of();
        }

        Map<Long, ExamAttempt> bestByStudent = new LinkedHashMap<>();
        for (ExamAttempt attempt : finalized) {
            if (attempt.getStatus() == AttemptStatus.VOIDED || attempt.getScore() == null) {
                continue;
            }
            bestByStudent.merge(attempt.getStudentId(), attempt, (existing, candidate) -> {
                int cmp = candidate.getScore().compareTo(existing.getScore());
                if (cmp > 0) {
                    return candidate;
                }
                if (cmp == 0
                        && candidate.getSubmittedAt() != null
                        && existing.getSubmittedAt() != null
                        && candidate.getSubmittedAt().isBefore(existing.getSubmittedAt())) {
                    return candidate;
                }
                return existing;
            });
        }

        List<ExamAttempt> ordered = bestByStudent.values().stream()
                .sorted(Comparator.comparing(ExamAttempt::getScore, Comparator.reverseOrder())
                        .thenComparing(ExamAttempt::getSubmittedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();

        Set<Long> studentIds = ordered.stream().map(ExamAttempt::getStudentId).collect(Collectors.toSet());
        Map<Long, User> usersById = studentIds.isEmpty()
                ? Map.of()
                : userRepository.findAllById(studentIds).stream()
                        .collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));

        List<LeaderboardEntry> entries = new ArrayList<>(ordered.size());
        int currentRank = 0;
        BigDecimal previousScore = null;
        for (ExamAttempt attempt : ordered) {
            if (previousScore == null || attempt.getScore().compareTo(previousScore) != 0) {
                currentRank++;
                previousScore = attempt.getScore();
            }
            User student = usersById.get(attempt.getStudentId());
            entries.add(new LeaderboardEntry(
                    currentRank,
                    attempt.getId(),
                    attempt.getStudentId(),
                    student != null ? student.getFullName() : "Student #" + attempt.getStudentId(),
                    student != null ? student.getStudentCode() : null,
                    attempt.getAttemptNumber(),
                    attempt.getScore(),
                    totalMarks,
                    attempt.getPercentage(),
                    attempt.getPassed(),
                    formatUtcMinute(attempt.getSubmittedAt())));
        }
        return entries;
    }

    private ObjectiveQuestionView toObjectiveQuestionView(ExamQuestion eq) {
        QuestionSnapshot snapshot = eq.getSnapshot();
        List<OptionView> options = snapshot.options() != null
                ? snapshot.options().stream()
                        .map(o -> new OptionView(o.id(), stripHtml(markdownService.render(o.content())), o.correct()))
                        .toList()
                : List.of();
        String plainStem = stripHtml(markdownService.render(snapshot.stem()));
        String label = plainStem.length() > 70 ? plainStem.substring(0, 67) + "..." : plainStem;
        return new ObjectiveQuestionView(
                eq.getId(),
                eq.getPosition(),
                snapshot.type(),
                label,
                options,
                snapshot.numericAnswer(),
                snapshot.numericTolerance(),
                snapshot.explanation());
    }

    private List<AuditHistoryView> loadAuditHistory(Long examId, List<ExamQuestion> examQuestions) {
        String examIdStr = String.valueOf(examId);
        List<String> questionIdStrs =
                examQuestions.stream().map(eq -> String.valueOf(eq.getId())).toList();

        Specification<AuditLog> spec = (root, query, cb) -> {
            Predicate examMatch =
                    cb.and(cb.equal(root.get("entityType"), "EXAM"), cb.equal(root.get("entityId"), examIdStr));
            if (questionIdStrs.isEmpty()) {
                return examMatch;
            }
            Predicate questionMatch = cb.and(
                    cb.equal(root.get("entityType"), "EXAM_QUESTION"),
                    root.get("entityId").in(questionIdStrs));
            return cb.or(examMatch, questionMatch);
        };

        List<AuditLog> logs = auditLogRepository.findAll(spec, Sort.by(Sort.Direction.DESC, "createdAt"));
        if (logs == null) {
            return List.of();
        }

        Set<String> relevantActions =
                Set.of("RESULTS_PUBLISHED", "ANSWER_KEY_CORRECTED", "ATTEMPTS_REGRADED", ACTION_REGRADE_REASON);

        return logs.stream()
                .filter(log -> relevantActions.contains(log.getAction()))
                .limit(20)
                .map(log -> new AuditHistoryView(
                        formatUtcSecond(log.getCreatedAt()),
                        log.getAction(),
                        log.getActorEmail() != null ? log.getActorEmail() : "Teacher #" + log.getActorId(),
                        formatAuditDetails(log)))
                .toList();
    }

    private void saveRegradeReasonAudit(
            Long examId, RegradeForm form, RegradeResponse response, AuthenticatedUser user) {
        Map<String, Object> details = new HashMap<>();
        details.put("reason", form.getReason().trim());
        details.put("regraded", response.regraded());
        details.put("changed", response.changed());
        if (form.getExamQuestionId() != null) {
            details.put("examQuestionId", form.getExamQuestionId());
        }
        auditLogRepository.save(new AuditLog(
                user.id(),
                user.email(),
                ACTION_REGRADE_REASON,
                "EXAM",
                String.valueOf(examId),
                details,
                null,
                clock.instant()));
    }

    private Map<Integer, Map<Long, String>> loadOptionTextsByPosition(Long examId) {
        List<ExamQuestion> questions = examQuestionRepository.findByExamIdOrderByPositionAsc(examId);
        if (questions == null || questions.isEmpty()) {
            return Map.of();
        }
        Map<Integer, Map<Long, String>> result = new LinkedHashMap<>();
        for (ExamQuestion eq : questions) {
            QuestionSnapshot snapshot = eq.getSnapshot();
            if (snapshot != null && snapshot.options() != null) {
                Map<Long, String> byId = snapshot.options().stream()
                        .collect(Collectors.toMap(
                                OptionSnapshot::id,
                                o -> stripHtml(markdownService.render(o.content())),
                                (a, b) -> a,
                                LinkedHashMap::new));
                result.put(eq.getPosition(), byId);
            }
        }
        return result;
    }

    private static String formatStudentAnswer(AnswerPayload payload, Map<Long, String> optionTexts) {
        if (payload == null) {
            return "Unanswered";
        }
        return switch (payload) {
            case AnswerPayload.McqAnswer mcq ->
                mcq.selectedOptionId() != null
                        ? optionTexts.getOrDefault(mcq.selectedOptionId(), "Option #" + mcq.selectedOptionId())
                        : "Unanswered";
            case AnswerPayload.MultiSelectAnswer ms ->
                ms.selectedOptionIds() != null && !ms.selectedOptionIds().isEmpty()
                        ? ms.selectedOptionIds().stream()
                                .map(id -> optionTexts.getOrDefault(id, "Option #" + id))
                                .collect(Collectors.joining(", "))
                        : "Unanswered";
            case AnswerPayload.NumericAnswer num ->
                num.value() != null && !num.value().isBlank() ? num.value() : "Unanswered";
            case AnswerPayload.ShortAnswer sa -> sa.text() != null && !sa.text().isBlank() ? sa.text() : "Unanswered";
        };
    }

    private static String formatCorrectAnswer(CorrectAnswerInfo info) {
        if (info == null) {
            return "";
        }
        if (info.optionTexts() != null && !info.optionTexts().isEmpty()) {
            return String.join(", ", info.optionTexts());
        }
        if (info.numericAnswer() != null) {
            String base = info.numericAnswer().stripTrailingZeros().toPlainString();
            if (info.numericTolerance() != null && info.numericTolerance().compareTo(BigDecimal.ZERO) > 0) {
                return base + " (± "
                        + info.numericTolerance().stripTrailingZeros().toPlainString() + ")";
            }
            return base;
        }
        if (info.referenceAnswer() != null && !info.referenceAnswer().isBlank()) {
            return info.referenceAnswer();
        }
        return "";
    }

    private static String formatAuditDetails(AuditLog log) {
        Map<String, Object> details = log.getDetails();
        if (details == null || details.isEmpty()) {
            return "—";
        }
        List<String> parts = new ArrayList<>();
        if (details.containsKey("reason")) {
            parts.add("Reason: " + details.get("reason"));
        }
        if (details.containsKey("finalizedAttempts")) {
            parts.add("Finalized attempts: " + details.get("finalizedAttempts"));
        }
        if (details.containsKey("questionType")) {
            parts.add("Type: " + details.get("questionType"));
        }
        if (details.containsKey("regraded")) {
            parts.add("Updated: " + details.get("regraded") + " (" + details.getOrDefault("changed", 0) + " changed)");
        }
        return parts.isEmpty() ? details.toString() : String.join(" • ", parts);
    }

    private static BigDecimal parseOptionalBigDecimal(String raw, String fieldLabel) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException ex) {
            throw BadRequestException.validation(fieldLabel, fieldLabel + " must be a valid number.");
        }
    }

    private static String formatDuration(long seconds) {
        if (seconds <= 0) {
            return "0m 0s";
        }
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long secs = seconds % 60;
        if (hours > 0) {
            return hours + "h " + minutes + "m " + secs + "s";
        }
        return minutes + "m " + secs + "s";
    }

    private static String stripHtml(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        return Jsoup.parse(html).text();
    }

    public static String percentWidth(BigDecimal earned, BigDecimal max) {
        if (earned == null || max == null || max.compareTo(BigDecimal.ZERO) <= 0) {
            return "0%";
        }
        BigDecimal clamped = earned.max(BigDecimal.ZERO).min(max);
        BigDecimal pct = clamped.multiply(ONE_HUNDRED).divide(max, 0, RoundingMode.HALF_UP);
        return pct.intValue() + "%";
    }

    private static String formatUtcMinute(Instant instant) {
        return instant != null ? UTC_MINUTE_FMT.format(instant) : "—";
    }

    private static String formatUtcSecond(Instant instant) {
        return instant != null ? UTC_SECOND_FMT.format(instant) : "—";
    }

    public record LeaderboardEntry(
            int rank,
            Long attemptId,
            Long studentId,
            String studentName,
            String studentCode,
            int attemptNumber,
            BigDecimal score,
            BigDecimal totalMarks,
            BigDecimal percentage,
            Boolean passed,
            String submittedAtText) {}

    public record OptionView(Long id, String label, boolean correct) {}

    public record ObjectiveQuestionView(
            Long examQuestionId,
            int position,
            QuestionType type,
            String label,
            List<OptionView> options,
            BigDecimal numericAnswer,
            BigDecimal numericTolerance,
            String explanation) {}

    public record AuditHistoryView(String createdAtText, String action, String actorEmail, String summary) {}

    public record PendingResultView(
            Long attemptId,
            String examTitle,
            String subjectName,
            int attemptNumber,
            String submittedAtText,
            GradingStatus gradingStatus) {}

    public static class RegradeForm {
        private Long examQuestionId;
        private Long correctOptionId;
        private List<Long> correctOptionIds;
        private String numericAnswer;
        private String numericTolerance;
        private String explanation;
        private String reason;

        public Long getExamQuestionId() {
            return examQuestionId;
        }

        public void setExamQuestionId(Long examQuestionId) {
            this.examQuestionId = examQuestionId;
        }

        public Long getCorrectOptionId() {
            return correctOptionId;
        }

        public void setCorrectOptionId(Long correctOptionId) {
            this.correctOptionId = correctOptionId;
        }

        public List<Long> getCorrectOptionIds() {
            return correctOptionIds;
        }

        public void setCorrectOptionIds(List<Long> correctOptionIds) {
            this.correctOptionIds = correctOptionIds;
        }

        public String getNumericAnswer() {
            return numericAnswer;
        }

        public void setNumericAnswer(String numericAnswer) {
            this.numericAnswer = numericAnswer;
        }

        public String getNumericTolerance() {
            return numericTolerance;
        }

        public void setNumericTolerance(String numericTolerance) {
            this.numericTolerance = numericTolerance;
        }

        public String getExplanation() {
            return explanation;
        }

        public void setExplanation(String explanation) {
            this.explanation = explanation;
        }

        public String getReason() {
            return reason;
        }

        public void setReason(String reason) {
            this.reason = reason;
        }
    }
}
