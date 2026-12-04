package com.examforge.attempt.service;

import com.examforge.attempt.AttemptErrorCodes;
import com.examforge.attempt.AttemptProperties;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.dto.AttemptDtos.SaveAck;
import com.examforge.attempt.dto.AttemptDtos.SaveAnswerItem;
import com.examforge.attempt.dto.AttemptDtos.SaveAnswersRequest;
import com.examforge.attempt.service.AttemptAnswerBatchApplier.BatchResult;
import com.examforge.common.exception.BadRequestException;
import com.examforge.common.exception.ConflictException;
import com.examforge.common.exception.NotFoundException;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AttemptAnswerService {

    private final ExamAttemptRepository examAttemptRepository;
    private final ExamRepository examRepository;
    private final AttemptAnswerBatchApplier batchApplier;
    private final AttemptFinalizer attemptFinalizer;
    private final AttemptProperties attemptProperties;
    private final TransactionTemplate shareTx;
    private final Clock clock;

    public AttemptAnswerService(
            ExamAttemptRepository examAttemptRepository,
            ExamRepository examRepository,
            AttemptAnswerBatchApplier batchApplier,
            AttemptFinalizer attemptFinalizer,
            AttemptProperties attemptProperties,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.examAttemptRepository = examAttemptRepository;
        this.examRepository = examRepository;
        this.batchApplier = batchApplier;
        this.attemptFinalizer = attemptFinalizer;
        this.attemptProperties = attemptProperties;
        this.shareTx = new TransactionTemplate(transactionManager);
        this.shareTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    /**
     * Persists a batch of student answers under a {@code FOR SHARE} row lock on {@code exam_attempts}
     * with monotonic {@code clientSeq} ordering ({@code ATT-11..18}, {@code ATT-29}, {@code SEC-10}).
     *
     * <p>If the attempt has expired past the grace window, the {@code FOR SHARE} transaction closes
     * first (avoiding lock-upgrade deadlock) before lazily finalizing the attempt via
     * {@link AttemptFinalizer#finalizeExpiredInNewTx(Long)}.
     */
    public SaveAck saveAnswers(Long attemptId, SaveAnswersRequest request, Long studentId) {
        List<SaveAnswerItem> items = request.answers();
        if (items.size() > attemptProperties.autosaveMaxBatch()) {
            throw BadRequestException.validation(
                    "answers", "Batch size cannot exceed " + attemptProperties.autosaveMaxBatch());
        }

        SaveOutcome outcome = shareTx.execute(status -> doSaveUnderShareLock(attemptId, items, studentId));
        if (outcome == null) {
            throw new IllegalStateException("Autosave transaction returned null outcome.");
        }
        if (outcome.expired()) {
            attemptFinalizer.finalizeExpiredInNewTx(attemptId);
            throw new ConflictException(
                    AttemptErrorCodes.ATTEMPT_CLOSED, "Attempt deadline has passed and it has been auto-submitted.");
        }
        return outcome.ack();
    }

    private SaveOutcome doSaveUnderShareLock(Long attemptId, List<SaveAnswerItem> items, Long studentId) {
        ExamAttempt attempt = examAttemptRepository
                .findByIdForShare(attemptId)
                .filter(a -> a.getStudentId().equals(studentId))
                .orElseThrow(() -> NotFoundException.of("Attempt", attemptId));

        if (attempt.getStatus() != AttemptStatus.IN_PROGRESS) {
            throw new ConflictException(
                    AttemptErrorCodes.ATTEMPT_CLOSED, "Attempt is already closed (" + attempt.getStatus() + ").");
        }

        Instant now = clock.instant();
        Instant graceDeadline = attempt.getDeadlineAt().plusSeconds(attemptProperties.graceSeconds());
        if (now.isAfter(graceDeadline)) {
            return SaveOutcome.expiredOutcome();
        }

        Exam exam = examRepository
                .findByIdAndDeletedAtIsNull(attempt.getExamId())
                .orElseThrow(() -> NotFoundException.of("Exam", attempt.getExamId()));

        BatchResult batch = batchApplier.applyInCurrentTx(attempt, exam, items, now);
        return SaveOutcome.saved(
                new SaveAck(now, now, attempt.getDeadlineAt(), batch.accepted(), batch.ignoredStale()));
    }

    private record SaveOutcome(SaveAck ack, boolean expired) {
        static SaveOutcome saved(SaveAck ack) {
            return new SaveOutcome(ack, false);
        }

        static SaveOutcome expiredOutcome() {
            return new SaveOutcome(null, true);
        }
    }
}
