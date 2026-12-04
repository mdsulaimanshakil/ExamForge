package com.examforge.notification.listener;

import com.examforge.common.event.AttemptSubmittedEvent;
import com.examforge.common.event.AttemptsPendingReviewEvent;
import com.examforge.common.event.ExamCancelledEvent;
import com.examforge.common.event.ExamPublishedEvent;
import com.examforge.common.event.ResultsPublishedEvent;
import com.examforge.notification.Notification;
import com.examforge.notification.NotificationRepository;
import com.examforge.notification.factory.NotificationFactory;
import com.examforge.user.Role;
import com.examforge.user.UserStatus;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * GoF Observer: listens to domain events after commit in isolated {@code REQUIRES_NEW}
 * transactions so notification failures never roll back caller business transactions.
 */
@Component
public class NotificationEventListener {

    private static final Logger log = LoggerFactory.getLogger(NotificationEventListener.class);

    private final NotificationRepository notificationRepository;
    private final NotificationFactory notificationFactory;

    public NotificationEventListener(
            NotificationRepository notificationRepository, NotificationFactory notificationFactory) {
        this.notificationRepository = notificationRepository;
        this.notificationFactory = notificationFactory;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onExamPublished(ExamPublishedEvent event) {
        try {
            List<Long> studentIds = notificationRepository.findUserIdsByRoleAndStatus(Role.STUDENT, UserStatus.ACTIVE);
            List<Notification> batch = studentIds.stream()
                    .map(id -> notificationFactory.forExamPublished(id, event))
                    .toList();
            notificationRepository.saveAll(batch);
        } catch (Exception ex) {
            log.warn("Failed EXAM_PUBLISHED notifications examId={}: {}", event.examId(), ex.getMessage(), ex);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onExamCancelled(ExamCancelledEvent event) {
        try {
            List<Long> studentIds = notificationRepository.findUserIdsByRoleAndStatus(Role.STUDENT, UserStatus.ACTIVE);
            List<Notification> batch = studentIds.stream()
                    .map(id -> notificationFactory.forExamCancelled(id, event))
                    .toList();
            notificationRepository.saveAll(batch);
        } catch (Exception ex) {
            log.warn("Failed EXAM_CANCELLED notifications examId={}: {}", event.examId(), ex.getMessage(), ex);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onAttemptSubmitted(AttemptSubmittedEvent event) {
        try {
            notificationRepository.save(notificationFactory.forSubmissionReceived(event));
        } catch (Exception ex) {
            log.warn("Failed SUBMISSION_RECEIVED attemptId={}: {}", event.attemptId(), ex.getMessage(), ex);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onAttemptsPendingReview(AttemptsPendingReviewEvent event) {
        try {
            if (event.teacherId() != null) {
                notificationRepository.save(notificationFactory.forGradingRequired(event));
            }
        } catch (Exception ex) {
            log.warn("Failed GRADING_REQUIRED examId={}: {}", event.examId(), ex.getMessage(), ex);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onResultsPublished(ResultsPublishedEvent event) {
        try {
            if (event.studentIds() == null || event.studentIds().isEmpty()) {
                return;
            }
            List<Notification> batch = event.studentIds().stream()
                    .distinct()
                    .map(studentId -> notificationFactory.forResultsPublished(studentId, event))
                    .toList();
            notificationRepository.saveAll(batch);
        } catch (Exception ex) {
            log.warn("Failed RESULTS_PUBLISHED examId={}: {}", event.examId(), ex.getMessage(), ex);
        }
    }
}
