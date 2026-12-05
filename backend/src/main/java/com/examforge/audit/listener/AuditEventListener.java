package com.examforge.audit.listener;

import com.examforge.attempt.AttemptStatus;
import com.examforge.audit.AuditActions;
import com.examforge.audit.service.AuditLogService;
import com.examforge.common.event.AttemptSubmittedEvent;
import com.examforge.common.event.AuditEvent;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * GoF Observer: persists {@link AuditEvent} and {@link AttemptSubmittedEvent} after commit in
 * isolated {@code REQUIRES_NEW} transactions.
 */
@Component
public class AuditEventListener {

    private static final Logger log = LoggerFactory.getLogger(AuditEventListener.class);

    private final AuditLogService auditLogService;

    public AuditEventListener(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onAuditEvent(AuditEvent event) {
        try {
            auditLogService.record(
                    event.actorId(), event.action(), event.entityType(), event.entityId(), event.details());
        } catch (Exception ex) {
            log.warn("Failed recording AuditEvent action={}: {}", event.action(), ex.getMessage(), ex);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onAttemptSubmitted(AttemptSubmittedEvent event) {
        try {
            String action = event.submissionType() == AttemptStatus.AUTO_SUBMITTED
                    ? AuditActions.ATTEMPT_AUTO_SUBMITTED
                    : AuditActions.ATTEMPT_SUBMITTED;
            Map<String, Object> details = Map.of(
                    "examId",
                    event.examId(),
                    "gradingStatus",
                    event.gradingStatus().name());
            auditLogService.record(event.studentId(), action, "ATTEMPT", String.valueOf(event.attemptId()), details);
        } catch (Exception ex) {
            log.warn("Failed recording AttemptSubmittedEvent attemptId={}: {}", event.attemptId(), ex.getMessage(), ex);
        }
    }
}
