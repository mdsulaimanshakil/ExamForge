package com.examforge.result.export;

import com.examforge.analytics.dto.AnalyticsDtos.ExamAnalyticsSummary;
import com.examforge.analytics.service.AnalyticsService;
import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.GradingSource;
import com.examforge.attempt.GradingStatus;
import com.examforge.common.event.AuditEvent;
import com.examforge.common.exception.BadRequestException;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamAccessPolicy;
import com.examforge.result.export.bridge.DetailedResultReport;
import com.examforge.result.export.bridge.ExamExportData;
import com.examforge.result.export.bridge.ExamExportData.ExportCandidateRow;
import com.examforge.result.export.bridge.ExamResultReport;
import com.examforge.result.export.bridge.ReportFormatRenderer;
import com.examforge.result.export.bridge.ReportRendererFactory;
import com.examforge.result.export.bridge.SummaryResultReport;
import com.examforge.security.AuthenticatedUser;
import com.examforge.subject.Subject;
import com.examforge.subject.SubjectRepository;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Service orchestrating ownership verification, export dataset assembly, and Bridge report rendering. */
@Service
@Transactional(readOnly = true)
public class ResultExportService {

    private static final String AUDIT_RESULTS_EXPORTED = "RESULTS_EXPORTED";
    private static final int SCALE = 2;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE, ROUNDING);

    private final ExamAccessPolicy examAccessPolicy;
    private final AnalyticsService analyticsService;
    private final ExamAttemptRepository examAttemptRepository;
    private final UserRepository userRepository;
    private final SubjectRepository subjectRepository;
    private final ReportRendererFactory rendererFactory;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public ResultExportService(
            ExamAccessPolicy examAccessPolicy,
            AnalyticsService analyticsService,
            ExamAttemptRepository examAttemptRepository,
            UserRepository userRepository,
            SubjectRepository subjectRepository,
            ReportRendererFactory rendererFactory,
            EntityManager entityManager,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.examAccessPolicy = examAccessPolicy;
        this.analyticsService = analyticsService;
        this.examAttemptRepository = examAttemptRepository;
        this.userRepository = userRepository;
        this.subjectRepository = subjectRepository;
        this.rendererFactory = rendererFactory;
        this.entityManager = entityManager;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    public ExportFile exportExamResults(Long examId, String format, String view, AuthenticatedUser user) {
        Exam exam = examAccessPolicy.loadManageable(examId, user);
        ReportFormatRenderer renderer = rendererFactory.forFormat(format);
        String normalizedView = normalizeView(view);

        ExamAnalyticsSummary summary = analyticsService.getExamSummary(examId, user);
        List<ExportCandidateRow> rows = buildRankedRows(exam);
        String subjectName = exam.getSubjectId() != null
                ? subjectRepository
                        .findById(exam.getSubjectId())
                        .map(Subject::getName)
                        .orElse(null)
                : null;

        ExamExportData exportData = new ExamExportData(
                exam.getId(),
                exam.getTitle(),
                subjectName,
                clock.instant(),
                exam.getResultsPublishedAt() != null,
                summary,
                rows);

        ExamResultReport report = "summary".equals(normalizedView)
                ? new SummaryResultReport(renderer)
                : new DetailedResultReport(renderer);
        byte[] bytes = report.generate(exportData);

        Map<String, Object> auditDetails = new HashMap<>();
        auditDetails.put("format", renderer.fileExtension());
        auditDetails.put("view", normalizedView);
        auditDetails.put("rowCount", rows.size());
        eventPublisher.publishEvent(
                new AuditEvent(user.id(), AUDIT_RESULTS_EXPORTED, "EXAM", String.valueOf(examId), auditDetails));

        String filename = "exam-" + toAsciiSlug(exam.getTitle()) + "-results." + renderer.fileExtension();
        return new ExportFile(bytes, renderer.contentType(), filename);
    }

    private List<ExportCandidateRow> buildRankedRows(Exam exam) {
        List<ExamAttempt> finalized =
                examAttemptRepository.findByExamIdAndGradingStatus(exam.getId(), GradingStatus.FINALIZED);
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

        if (ordered.isEmpty()) {
            return List.of();
        }

        Set<Long> studentIds = ordered.stream().map(ExamAttempt::getStudentId).collect(Collectors.toSet());
        Map<Long, User> usersById = userRepository.findAllById(studentIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));

        List<Long> attemptIds = ordered.stream().map(ExamAttempt::getId).toList();
        Map<Long, BigDecimal[]> splitScores = loadAutoManualSplit(attemptIds);

        List<ExportCandidateRow> rows = new ArrayList<>(ordered.size());
        int currentRank = 0;
        BigDecimal previousScore = null;
        for (ExamAttempt attempt : ordered) {
            if (previousScore == null || attempt.getScore().compareTo(previousScore) != 0) {
                currentRank++;
                previousScore = attempt.getScore();
            }
            User student = usersById.get(attempt.getStudentId());
            BigDecimal[] split = splitScores.getOrDefault(attempt.getId(), new BigDecimal[] {ZERO, ZERO});
            String submissionType = attempt.getStatus() == AttemptStatus.AUTO_SUBMITTED ? "AUTO" : "MANUAL";

            rows.add(new ExportCandidateRow(
                    currentRank,
                    attempt.getStudentId(),
                    student != null ? student.getFullName() : "Student #" + attempt.getStudentId(),
                    student != null ? student.getEmail() : null,
                    student != null ? student.getStudentCode() : null,
                    attempt.getAttemptNumber(),
                    submissionType,
                    attempt.getSubmittedAt(),
                    split[0].setScale(SCALE, ROUNDING),
                    split[1].setScale(SCALE, ROUNDING),
                    attempt.getScore().setScale(SCALE, ROUNDING),
                    exam.getTotalMarks(),
                    attempt.getPercentage(),
                    attempt.getGradingStatus(),
                    attempt.getPassed()));
        }
        return rows;
    }

    private Map<Long, BigDecimal[]> loadAutoManualSplit(List<Long> attemptIds) {
        if (attemptIds == null || attemptIds.isEmpty()) {
            return Map.of();
        }
        List<AttemptAnswer> answers = entityManager
                .createQuery("SELECT a FROM AttemptAnswer a WHERE a.attempt.id IN :ids", AttemptAnswer.class)
                .setParameter("ids", attemptIds)
                .getResultList();

        Map<Long, BigDecimal[]> totals = new HashMap<>();
        for (AttemptAnswer ans : answers) {
            if (ans.getAwardedMarks() == null) {
                continue;
            }
            Long attemptId = ans.getAttempt().getId();
            BigDecimal[] pair = totals.computeIfAbsent(attemptId, ignored -> new BigDecimal[] {ZERO, ZERO});
            if (ans.getGradingSource() == GradingSource.MANUAL) {
                pair[1] = pair[1].add(ans.getAwardedMarks());
            } else {
                pair[0] = pair[0].add(ans.getAwardedMarks());
            }
        }
        return totals;
    }

    private static String normalizeView(String view) {
        if (view == null || view.isBlank()) {
            return "detailed";
        }
        String normalized = view.trim().toLowerCase(Locale.ROOT);
        if (!"detailed".equals(normalized) && !"summary".equals(normalized)) {
            throw BadRequestException.validation(
                    "view", "Unsupported export view '" + view + "'. Use detailed or summary.");
        }
        return normalized;
    }

    private static String toAsciiSlug(String raw) {
        if (raw == null || raw.isBlank()) {
            return "report";
        }
        String slug = raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (slug.isEmpty()) {
            return "report";
        }
        return slug.length() > 48 ? slug.substring(0, 48).replaceAll("-+$", "") : slug;
    }

    public record ExportFile(byte[] bytes, String contentType, String filename) {}
}
