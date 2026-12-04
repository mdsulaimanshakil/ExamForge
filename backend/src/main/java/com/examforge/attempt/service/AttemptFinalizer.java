package com.examforge.attempt.service;

import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptAnswerRepository;
import com.examforge.attempt.AttemptProperties;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.dto.AttemptDtos.SaveAnswerItem;
import com.examforge.attempt.dto.AttemptDtos.SubmissionResponse;
import com.examforge.common.event.AttemptSubmittedEvent;
import com.examforge.common.event.AttemptsPendingReviewEvent;
import com.examforge.common.exception.NotFoundException;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamRepository;
import com.examforge.grading.AttemptGradeSummary;
import com.examforge.grading.GradingService;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Critical concurrency unit responsible for atomic, idempotent attempt finalization.
 *
 * <p>All transitions acquire a PostgreSQL {@code FOR UPDATE} row lock on {@code exam_attempts},
 * grade the attempt inside the exact same transaction, and publish domain events exactly once.
 */
@Service
public class AttemptFinalizer {

    private final ExamAttemptRepository examAttemptRepository;
    private final AttemptAnswerRepository attemptAnswerRepository;
    private final ExamRepository examRepository;
    private final AttemptAnswerBatchApplier batchApplier;
    private final GradingService gradingService;
    private final ApplicationEventPublisher eventPublisher;
    private final AttemptProperties attemptProperties;
    private final Clock clock;

    public AttemptFinalizer(
            ExamAttemptRepository examAttemptRepository,
            AttemptAnswerRepository attemptAnswerRepository,
            ExamRepository examRepository,
            AttemptAnswerBatchApplier batchApplier,
            GradingService gradingService,
            ApplicationEventPublisher eventPublisher,
            AttemptProperties attemptProperties,
            Clock clock) {
        this.examAttemptRepository = examAttemptRepository;
        this.attemptAnswerRepository = attemptAnswerRepository;
        this.examRepository = examRepository;
        this.batchApplier = batchApplier;
        this.gradingService = gradingService;
        this.eventPublisher = eventPublisher;
        this.attemptProperties = attemptProperties;
        this.clock = clock;
    }

    /**
     * Submits a student attempt idempotently under a {@code FOR UPDATE} lock ({@code ATT-19..25},
     * {@code ATT-28}, {@code SEC-10}).
     */
    @Transactional
    public SubmissionResponse submitByStudent(Long attemptId, List<SaveAnswerItem> finalAnswers, Long studentId) {
        ExamAttempt attempt = examAttemptRepository
                .findByIdForUpdate(attemptId)
                .filter(a -> a.getStudentId().equals(studentId))
                .orElseThrow(() -> NotFoundException.of("Attempt", attemptId));

        if (attempt.getStatus() != AttemptStatus.IN_PROGRESS) {
            return buildSubmissionResponse(attempt, false);
        }

        Exam exam = examRepository
                .findByIdAndDeletedAtIsNull(attempt.getExamId())
                .orElseThrow(() -> NotFoundException.of("Exam", attempt.getExamId()));

        Instant now = clock.instant();
        Instant graceDeadline = attempt.getDeadlineAt().plusSeconds(attemptProperties.graceSeconds());
        boolean lateAnswersIgnored = false;

        if (!now.isAfter(graceDeadline)) {
            if (finalAnswers != null && !finalAnswers.isEmpty()) {
                batchApplier.applyInCurrentTx(attempt, exam, finalAnswers, now);
            }
            attempt.setStatus(AttemptStatus.SUBMITTED);
            attempt.setSubmittedAt(now);
        } else {
            lateAnswersIgnored = finalAnswers != null && !finalAnswers.isEmpty();
            attempt.setStatus(AttemptStatus.AUTO_SUBMITTED);
            attempt.setSubmittedAt(attempt.getDeadlineAt());
        }

        examAttemptRepository.saveAndFlush(attempt);
        gradeAndPublishEvents(attempt, exam);
        return buildSubmissionResponse(attempt, lateAnswersIgnored);
    }

    /**
     * Finalizes an expired {@code IN_PROGRESS} attempt in its own isolated {@code REQUIRES_NEW}
     * transaction so one locked or corrupted row never rolls back other attempts in a sweeper batch.
     *
     * @return {@code true} if this call performed the transition, {@code false} if already finalized
     *     or not yet expired.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean finalizeExpiredInNewTx(Long attemptId) {
        ExamAttempt attempt = examAttemptRepository.findByIdForUpdate(attemptId).orElse(null);
        if (attempt == null || attempt.getStatus() != AttemptStatus.IN_PROGRESS) {
            return false;
        }

        Instant now = clock.instant();
        Instant graceDeadline = attempt.getDeadlineAt().plusSeconds(attemptProperties.graceSeconds());
        if (!now.isAfter(graceDeadline)) {
            return false;
        }

        Exam exam =
                examRepository.findByIdAndDeletedAtIsNull(attempt.getExamId()).orElse(null);
        attempt.setStatus(AttemptStatus.AUTO_SUBMITTED);
        attempt.setSubmittedAt(attempt.getDeadlineAt());
        examAttemptRepository.saveAndFlush(attempt);
        gradeAndPublishEvents(attempt, exam);
        return true;
    }

    private void gradeAndPublishEvents(ExamAttempt attempt, Exam exam) {
        AttemptGradeSummary summary = gradingService.gradeAttempt(attempt);
        eventPublisher.publishEvent(new AttemptSubmittedEvent(
                attempt.getId(),
                attempt.getExamId(),
                attempt.getStudentId(),
                attempt.getStatus(),
                summary.gradingStatus()));
        if (exam != null && summary.pendingReviewCount() > 0) {
            eventPublisher.publishEvent(
                    new AttemptsPendingReviewEvent(exam.getId(), exam.getCreatedBy(), summary.pendingReviewCount()));
        }
    }

    private SubmissionResponse buildSubmissionResponse(ExamAttempt attempt, boolean lateAnswersIgnored) {
        List<AttemptAnswer> answers = attemptAnswerRepository.findByAttemptIdOrderByExamQuestionIdAsc(attempt.getId());
        int answeredCount =
                (int) answers.stream().filter(a -> a.getAnswer() != null).count();
        int totalQuestions =
                attempt.getQuestionOrder() != null ? attempt.getQuestionOrder().size() : answers.size();
        String submissionType = attempt.getStatus() == AttemptStatus.SUBMITTED ? "MANUAL" : "AUTO";
        return new SubmissionResponse(
                attempt.getId(),
                attempt.getStatus(),
                attempt.getSubmittedAt(),
                submissionType,
                answeredCount,
                totalQuestions,
                attempt.getGradingStatus(),
                lateAnswersIgnored);
    }
}
