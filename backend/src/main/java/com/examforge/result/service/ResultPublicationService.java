package com.examforge.result.service;

import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.GradingStatus;
import com.examforge.common.event.AuditEvent;
import com.examforge.common.event.ResultsPublishedEvent;
import com.examforge.common.exception.BadRequestException;
import com.examforge.common.exception.ConflictException;
import com.examforge.common.exception.NotFoundException;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamAccessPolicy;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.exam.ExamRepository;
import com.examforge.exam.ExamStatus;
import com.examforge.grading.AttemptGradeSummary;
import com.examforge.grading.GradingService;
import com.examforge.grading.OptionSnapshot;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.result.ResultErrorCodes;
import com.examforge.result.dto.ResultPublicationDtos.AnswerKeyCorrectionRequest;
import com.examforge.result.dto.ResultPublicationDtos.PublishResultsResponse;
import com.examforge.result.dto.ResultPublicationDtos.RegradeResponse;
import com.examforge.result.dto.ResultPublicationDtos.ResultSummaryResponse;
import com.examforge.security.AuthenticatedUser;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Service handling result publication readiness, publication, answer-key correction, and regrading. */
@Service
public class ResultPublicationService {

    private static final String AUDIT_RESULTS_PUBLISHED = "RESULTS_PUBLISHED";
    private static final String AUDIT_ANSWER_KEY_CORRECTED = "ANSWER_KEY_CORRECTED";
    private static final String AUDIT_ATTEMPTS_REGRADED = "ATTEMPTS_REGRADED";

    private final ExamAccessPolicy examAccessPolicy;
    private final ExamRepository examRepository;
    private final ExamQuestionRepository examQuestionRepository;
    private final ExamAttemptRepository examAttemptRepository;
    private final GradingService gradingService;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public ResultPublicationService(
            ExamAccessPolicy examAccessPolicy,
            ExamRepository examRepository,
            ExamQuestionRepository examQuestionRepository,
            ExamAttemptRepository examAttemptRepository,
            GradingService gradingService,
            EntityManager entityManager,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.examAccessPolicy = examAccessPolicy;
        this.examRepository = examRepository;
        this.examQuestionRepository = examQuestionRepository;
        this.examAttemptRepository = examAttemptRepository;
        this.gradingService = gradingService;
        this.entityManager = entityManager;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ResultSummaryResponse getSummary(Long examId, AuthenticatedUser user) {
        Exam exam = examAccessPolicy.loadManageable(examId, user);
        boolean windowEnded = isWindowEnded(exam, clock.instant());
        long pendingReview = countPendingReview(examId);
        long finalized = countFinalized(examId);
        Instant publishedAt = exam.getResultsPublishedAt();
        return new ResultSummaryResponse(windowEnded, pendingReview, finalized, publishedAt != null, publishedAt);
    }

    @Transactional
    public PublishResultsResponse publishResults(Long examId, AuthenticatedUser user) {
        examAccessPolicy.loadManageable(examId, user);
        Exam exam = entityManager.find(Exam.class, examId, LockModeType.PESSIMISTIC_WRITE);
        if (exam == null || exam.getDeletedAt() != null) {
            throw NotFoundException.of("Exam", examId);
        }

        Instant now = clock.instant();
        if (!isWindowEnded(exam, now)) {
            throw new ConflictException(
                    ResultErrorCodes.RESULTS_NOT_READY, "Results cannot be published before the exam window ends.");
        }

        long pendingReview = countPendingReview(examId);
        if (pendingReview > 0) {
            throw new ConflictException(
                    ResultErrorCodes.PENDING_REVIEWS_EXIST,
                    "All pending short-answer reviews must be finalized before publishing results.");
        }

        List<ExamAttempt> finalizedAttempts =
                examAttemptRepository.findByExamIdAndGradingStatus(examId, GradingStatus.FINALIZED);

        if (exam.getResultsPublishedAt() == null) {
            exam.setResultsPublishedAt(now);
            examRepository.save(exam);

            List<Long> studentIds = finalizedAttempts.stream()
                    .map(ExamAttempt::getStudentId)
                    .distinct()
                    .toList();
            eventPublisher.publishEvent(new ResultsPublishedEvent(exam.getId(), exam.getTitle(), studentIds));

            Map<String, Object> details = new HashMap<>();
            details.put("finalizedAttempts", finalizedAttempts.size());
            details.put("publishedAt", now.toString());
            eventPublisher.publishEvent(
                    new AuditEvent(user.id(), AUDIT_RESULTS_PUBLISHED, "EXAM", String.valueOf(exam.getId()), details));
        }

        return new PublishResultsResponse(exam.getId(), exam.getResultsPublishedAt(), finalizedAttempts.size());
    }

    @Transactional
    public void correctAnswerKey(
            Long examId, Long examQuestionId, AnswerKeyCorrectionRequest request, AuthenticatedUser user) {
        Exam exam = examAccessPolicy.loadManageable(examId, user);
        entityManager.find(Exam.class, examId, LockModeType.PESSIMISTIC_WRITE);
        if (exam.getStatus() != ExamStatus.PUBLISHED) {
            throw ConflictException.invalidState("Answer keys can only be corrected on published exams.");
        }

        ExamQuestion examQuestion = examQuestionRepository
                .findByExamIdAndId(examId, examQuestionId)
                .orElseThrow(() -> NotFoundException.of("ExamQuestion", examQuestionId));

        QuestionSnapshot current = examQuestion.getSnapshot();
        if (current == null) {
            throw ConflictException.invalidState("Exam question has no frozen snapshot to update.");
        }

        QuestionSnapshot updated = buildCorrectedSnapshot(current, request);
        examQuestion.setSnapshot(updated);
        examQuestionRepository.save(examQuestion);

        Map<String, Object> details = new HashMap<>();
        details.put("examId", examId);
        details.put("questionType", current.type().name());
        eventPublisher.publishEvent(new AuditEvent(
                user.id(), AUDIT_ANSWER_KEY_CORRECTED, "EXAM_QUESTION", String.valueOf(examQuestionId), details));
    }

    @Transactional
    public RegradeResponse regradeExam(Long examId, AuthenticatedUser user) {
        examAccessPolicy.loadManageable(examId, user);
        entityManager.find(Exam.class, examId, LockModeType.PESSIMISTIC_WRITE);
        List<ExamAttempt> finalizedAttempts =
                examAttemptRepository.findByExamIdAndGradingStatus(examId, GradingStatus.FINALIZED);

        int changed = 0;
        for (ExamAttempt attempt : finalizedAttempts) {
            BigDecimal previousScore = attempt.getScore();
            AttemptGradeSummary summary = gradingService.regradeAttempt(attempt);
            if (scoresDiffer(previousScore, summary.score())) {
                changed++;
            }
        }

        Map<String, Object> details = new HashMap<>();
        details.put("regraded", finalizedAttempts.size());
        details.put("changed", changed);
        eventPublisher.publishEvent(
                new AuditEvent(user.id(), AUDIT_ATTEMPTS_REGRADED, "EXAM", String.valueOf(examId), details));

        return new RegradeResponse(finalizedAttempts.size(), changed);
    }

    private long countPendingReview(Long examId) {
        return examAttemptRepository.findByExamIdAndGradingStatus(examId, GradingStatus.PENDING_REVIEW).stream()
                .filter(attempt -> attempt.getStatus() != AttemptStatus.VOIDED)
                .count();
    }

    private long countFinalized(Long examId) {
        return examAttemptRepository.findByExamIdAndGradingStatus(examId, GradingStatus.FINALIZED).stream()
                .filter(attempt -> attempt.getStatus() != AttemptStatus.VOIDED)
                .count();
    }

    private static boolean isWindowEnded(Exam exam, Instant now) {
        return exam.getWindowEnd() != null && !now.isBefore(exam.getWindowEnd());
    }

    private static boolean scoresDiffer(BigDecimal previous, BigDecimal current) {
        if (previous == null && current == null) {
            return false;
        }
        if (previous == null || current == null) {
            return true;
        }
        return previous.compareTo(current) != 0;
    }

    private static QuestionSnapshot buildCorrectedSnapshot(
            QuestionSnapshot current, AnswerKeyCorrectionRequest request) {
        String explanation = request.explanation() != null ? request.explanation() : current.explanation();
        return switch (current.type()) {
            case MCQ -> {
                Long correctId = request.correctOptionId();
                if (correctId == null) {
                    throw BadRequestException.validation("correctOptionId", "correctOptionId is required for MCQ.");
                }
                List<OptionSnapshot> options = current.options();
                boolean found = options != null && options.stream().anyMatch(o -> Objects.equals(o.id(), correctId));
                if (!found) {
                    throw BadRequestException.validation(
                            "correctOptionId", "Option does not belong to this question snapshot.");
                }
                List<OptionSnapshot> updatedOptions = options.stream()
                        .map(o -> new OptionSnapshot(o.id(), o.content(), Objects.equals(o.id(), correctId)))
                        .toList();
                yield new QuestionSnapshot(
                        current.questionId(),
                        current.type(),
                        current.difficulty(),
                        current.stem(),
                        explanation,
                        updatedOptions,
                        null,
                        null,
                        null);
            }
            case MULTI_SELECT -> {
                List<Long> requestedIds = request.correctOptionIds();
                if (requestedIds == null || requestedIds.isEmpty()) {
                    throw BadRequestException.validation(
                            "correctOptionIds", "At least one correct option ID is required for MULTI_SELECT.");
                }
                List<OptionSnapshot> options = current.options();
                Set<Long> validIds = options == null
                        ? Set.of()
                        : options.stream().map(OptionSnapshot::id).collect(Collectors.toSet());
                Set<Long> correctSet = new HashSet<>(requestedIds);
                if (!validIds.containsAll(correctSet)) {
                    throw BadRequestException.validation(
                            "correctOptionIds", "All option IDs must belong to this question snapshot.");
                }
                List<OptionSnapshot> updatedOptions = options.stream()
                        .map(o -> new OptionSnapshot(o.id(), o.content(), correctSet.contains(o.id())))
                        .toList();
                yield new QuestionSnapshot(
                        current.questionId(),
                        current.type(),
                        current.difficulty(),
                        current.stem(),
                        explanation,
                        updatedOptions,
                        null,
                        null,
                        null);
            }
            case NUMERIC -> {
                if (request.numericAnswer() == null) {
                    throw BadRequestException.validation(
                            "numericAnswer", "numericAnswer is required for NUMERIC questions.");
                }
                if (request.numericTolerance() != null
                        && request.numericTolerance().compareTo(BigDecimal.ZERO) < 0) {
                    throw BadRequestException.validation("numericTolerance", "numericTolerance must not be negative.");
                }
                BigDecimal tolerance =
                        request.numericTolerance() != null ? request.numericTolerance() : current.numericTolerance();
                yield new QuestionSnapshot(
                        current.questionId(),
                        current.type(),
                        current.difficulty(),
                        current.stem(),
                        explanation,
                        current.options(),
                        request.numericAnswer(),
                        tolerance,
                        null);
            }
            case SHORT_ANSWER ->
                throw BadRequestException.validation(
                        "examQuestionId", "Answer key correction is only supported for objective question types.");
        };
    }
}
