package com.examforge.notification.factory;

import com.examforge.common.event.AttemptSubmittedEvent;
import com.examforge.common.event.AttemptsPendingReviewEvent;
import com.examforge.common.event.ExamCancelledEvent;
import com.examforge.common.event.ExamPublishedEvent;
import com.examforge.common.event.ResultsPublishedEvent;
import com.examforge.exam.Exam;
import com.examforge.notification.Notification;
import com.examforge.notification.NotificationType;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * GoF Factory Method: constructs typed {@link Notification} entities with consistent titles,
 * messages, links, metadata, and deterministic {@link Clock} timestamps.
 */
@Component
public class NotificationFactory {

    private final Clock clock;

    public NotificationFactory(Clock clock) {
        this.clock = clock;
    }

    public Notification forExamPublished(Long recipientId, ExamPublishedEvent event) {
        Map<String, Object> meta = Map.of("examId", event.examId());
        String msg = "Exam '" + event.title() + "' has been published and scheduled.";
        return create(
                recipientId,
                NotificationType.EXAM_PUBLISHED,
                "New exam published: " + event.title(),
                msg,
                "/student/exams/" + event.examId(),
                meta);
    }

    public Notification forExamCancelled(Long recipientId, ExamCancelledEvent event) {
        Map<String, Object> meta = new HashMap<>();
        meta.put("examId", event.examId());
        if (event.reason() != null && !event.reason().isBlank()) {
            meta.put("reason", event.reason());
        }
        String reasonPart = (event.reason() != null && !event.reason().isBlank()) ? " Reason: " + event.reason() : "";
        return create(
                recipientId,
                NotificationType.EXAM_CANCELLED,
                "Exam cancelled: " + event.title(),
                "Exam '" + event.title() + "' was cancelled." + reasonPart,
                "/student/exams",
                meta);
    }

    public Notification forSubmissionReceived(AttemptSubmittedEvent event) {
        Map<String, Object> meta = Map.of(
                "attemptId",
                event.attemptId(),
                "examId",
                event.examId(),
                "submissionType",
                event.submissionType().name(),
                "gradingStatus",
                event.gradingStatus().name());
        return create(
                event.studentId(),
                NotificationType.SUBMISSION_RECEIVED,
                "Exam submission received",
                "Your attempt #" + event.attemptId() + " was recorded (" + event.submissionType() + ").",
                "/student/results",
                meta);
    }

    public Notification forGradingRequired(AttemptsPendingReviewEvent event) {
        Map<String, Object> meta = Map.of("examId", event.examId(), "count", event.count());
        return create(
                event.teacherId(),
                NotificationType.GRADING_REQUIRED,
                "Manual grading required",
                event.count() + " attempt(s) require manual grading review.",
                "/teacher/exams/" + event.examId() + "/submissions",
                meta);
    }

    public Notification forResultsPublished(Long studentId, ResultsPublishedEvent event) {
        Map<String, Object> meta = Map.of("examId", event.examId());
        return create(
                studentId,
                NotificationType.RESULTS_PUBLISHED,
                "Results published: " + event.title(),
                "Results for '" + event.title() + "' are now available.",
                "/student/results",
                meta);
    }

    public Notification forReminder(Long recipientId, Exam exam, String kind, Duration leadTime) {
        Map<String, Object> meta = Map.of("examId", exam.getId(), "kind", kind);
        String windowLabel = formatLeadTime(leadTime);
        return create(
                recipientId,
                NotificationType.EXAM_REMINDER,
                "Reminder: " + exam.getTitle(),
                "Exam '" + exam.getTitle() + "' starts within " + windowLabel + ".",
                "/student/exams/" + exam.getId(),
                meta);
    }

    public Notification forAnnouncement(Long recipientId, Long examId, String examTitle, String title, String message) {
        Map<String, Object> meta = Map.of("examId", examId, "examTitle", examTitle);
        return create(
                recipientId, NotificationType.EXAM_ANNOUNCEMENT, title, message, "/student/exams/" + examId, meta);
    }

    private Notification create(
            Long recipientId,
            NotificationType type,
            String title,
            String message,
            String link,
            Map<String, Object> metadata) {
        return new Notification(recipientId, type, title, message, link, metadata, clock.instant());
    }

    private static String formatLeadTime(Duration leadTime) {
        long hours = leadTime.toHours();
        if (hours >= 1 && leadTime.toMinutesPart() == 0) {
            return hours == 1 ? "1 hour" : hours + " hours";
        }
        long minutes = Math.max(1, leadTime.toMinutes());
        return minutes == 1 ? "1 minute" : minutes + " minutes";
    }
}
