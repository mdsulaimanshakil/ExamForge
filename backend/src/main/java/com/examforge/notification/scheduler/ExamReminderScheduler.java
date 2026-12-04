package com.examforge.notification.scheduler;

import com.examforge.exam.Exam;
import com.examforge.notification.Notification;
import com.examforge.notification.NotificationDispatch;
import com.examforge.notification.NotificationDispatchRepository;
import com.examforge.notification.NotificationProperties;
import com.examforge.notification.NotificationRepository;
import com.examforge.notification.factory.NotificationFactory;
import com.examforge.user.Role;
import com.examforge.user.UserStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Scheduled job that dispatches idempotent 24h / 1h upcoming-exam reminders using {@code
 * notification_dispatches(exam_id, kind)}.
 */
@Component
public class ExamReminderScheduler {

    private static final Logger log = LoggerFactory.getLogger(ExamReminderScheduler.class);
    private static final List<Duration> DEFAULT_LEAD_TIMES = List.of(Duration.ofHours(24), Duration.ofHours(1));

    private final NotificationDispatchRepository dispatchRepository;
    private final NotificationRepository notificationRepository;
    private final NotificationFactory notificationFactory;
    private final NotificationProperties properties;
    private final Clock clock;

    public ExamReminderScheduler(
            NotificationDispatchRepository dispatchRepository,
            NotificationRepository notificationRepository,
            NotificationFactory notificationFactory,
            NotificationProperties properties,
            Clock clock) {
        this.dispatchRepository = dispatchRepository;
        this.notificationRepository = notificationRepository;
        this.notificationFactory = notificationFactory;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${examforge.notification.reminder-interval:PT5M}")
    @Transactional
    public void dispatchUpcomingReminders() {
        Instant now = clock.instant();
        List<Duration> leadTimes = properties.reminderLeadTimes();
        if (leadTimes == null || leadTimes.isEmpty()) {
            leadTimes = DEFAULT_LEAD_TIMES;
        }
        List<Long> studentIds = notificationRepository.findUserIdsByRoleAndStatus(Role.STUDENT, UserStatus.ACTIVE);

        for (Duration leadTime : leadTimes) {
            String kind = kindFor(leadTime);
            List<Exam> exams = dispatchRepository.findUpcomingPublishedExams(now, now.plus(leadTime));
            for (Exam exam : exams) {
                if (dispatchRepository.existsByExamIdAndKind(exam.getId(), kind)) {
                    continue;
                }
                try {
                    dispatchRepository.saveAndFlush(new NotificationDispatch(exam.getId(), kind, now));
                } catch (DataIntegrityViolationException ex) {
                    log.debug("Reminder {} already dispatched for examId={}", kind, exam.getId());
                    continue;
                }
                if (!studentIds.isEmpty()) {
                    List<Notification> batch = studentIds.stream()
                            .map(id -> notificationFactory.forReminder(id, exam, kind, leadTime))
                            .toList();
                    notificationRepository.saveAll(batch);
                }
            }
        }
    }

    static String kindFor(Duration leadTime) {
        long hours = leadTime.toHours();
        if (hours >= 1 && leadTime.toMinutesPart() == 0) {
            return "REMINDER_" + hours + "H";
        }
        return "REMINDER_" + Math.max(1, leadTime.toMinutes()) + "M";
    }
}
