package com.examforge.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.GradingStatus;
import com.examforge.common.event.AttemptSubmittedEvent;
import com.examforge.common.event.AttemptsPendingReviewEvent;
import com.examforge.common.event.ExamCancelledEvent;
import com.examforge.common.event.ExamPublishedEvent;
import com.examforge.common.event.ResultsPublishedEvent;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamRepository;
import com.examforge.exam.ExamStatus;
import com.examforge.notification.scheduler.ExamReminderScheduler;
import com.examforge.subject.Subject;
import com.examforge.subject.SubjectRepository;
import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionTemplate;

class NotificationModuleIT extends AbstractIntegrationTest {

    @Autowired
    NotificationRepository notificationRepository;

    @Autowired
    NotificationDispatchRepository dispatchRepository;

    @Autowired
    ExamReminderScheduler reminderScheduler;

    @Autowired
    ApplicationEventPublisher eventPublisher;

    @Autowired
    TransactionTemplate txTemplate;

    @Autowired
    UserRepository userRepository;

    @Autowired
    SubjectRepository subjectRepository;

    @Autowired
    ExamRepository examRepository;

    @Test
    void ntf01_ntf02_ntf05_ntf06_sec11_eventsListMarkReadAndOwnership() throws Exception {
        User teacher = saveUser(Role.TEACHER);
        User student = saveUser(Role.STUDENT);
        User otherStudent = saveUser(Role.STUDENT);

        Instant start = clock.instant().plusSeconds(3600);
        Instant end = start.plusSeconds(3600);
        txTemplate.executeWithoutResult(status -> {
            eventPublisher.publishEvent(new ExamPublishedEvent(10L, "Midterm", start, end, teacher.getId()));
            eventPublisher.publishEvent(new ExamCancelledEvent(10L, "Midterm", teacher.getId(), "Storm"));
            eventPublisher.publishEvent(new AttemptSubmittedEvent(
                    100L, 10L, student.getId(), AttemptStatus.SUBMITTED, GradingStatus.PENDING_REVIEW));
            eventPublisher.publishEvent(new AttemptsPendingReviewEvent(10L, teacher.getId(), 1));
            eventPublisher.publishEvent(new ResultsPublishedEvent(10L, "Midterm", List.of(student.getId())));
        });

        List<Notification> studentNotes = notificationRepository
                .findByRecipientIdOrderByCreatedAtDesc(student.getId(), PageRequest.of(0, 20))
                .getContent();
        assertThat(studentNotes)
                .extracting(Notification::getType)
                .contains(
                        NotificationType.EXAM_PUBLISHED,
                        NotificationType.EXAM_CANCELLED,
                        NotificationType.SUBMISSION_RECEIVED,
                        NotificationType.RESULTS_PUBLISHED);

        List<Notification> teacherNotes = notificationRepository
                .findByRecipientIdOrderByCreatedAtDesc(teacher.getId(), PageRequest.of(0, 10))
                .getContent();
        assertThat(teacherNotes).extracting(Notification::getType).contains(NotificationType.GRADING_REQUIRED);

        String studentBearer = tokens.bearerFor(student.getId(), student.getEmail(), Role.STUDENT);
        String otherBearer = tokens.bearerFor(otherStudent.getId(), otherStudent.getEmail(), Role.STUDENT);
        Long targetId = studentNotes.get(0).getId();

        mvc.perform(get("/api/v1/notifications").header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].read").value(false));

        mvc.perform(get("/api/v1/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(studentNotes.size()));

        // SEC-11: another user's notification -> 404 RESOURCE_NOT_FOUND
        mvc.perform(patch("/api/v1/notifications/" + targetId + "/read").header(HttpHeaders.AUTHORIZATION, otherBearer))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        // NTF-06: markRead is idempotent
        mvc.perform(patch("/api/v1/notifications/" + targetId + "/read")
                        .header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isNoContent());
        mvc.perform(patch("/api/v1/notifications/" + targetId + "/read")
                        .header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isNoContent());

        mvc.perform(post("/api/v1/notifications/read-all").header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(0));
    }

    @Test
    void ntf03_ntf04_schedulerIdempotencyAndExamAnnouncements() throws Exception {
        User owner = saveUser(Role.TEACHER);
        User otherTeacher = saveUser(Role.TEACHER);
        User student = saveUser(Role.STUDENT);

        String code = "NTF" + UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Subject subject = new Subject(code, "Networking", null, owner.getId());
        subject.touchCreated(clock.instant());
        subject = subjectRepository.save(subject);

        Exam exam = new Exam("Networks Quiz", null, null, subject.getId(), owner.getId());
        exam.setStatus(ExamStatus.PUBLISHED);
        exam.setWindowStart(clock.instant().plus(Duration.ofMinutes(45)));
        exam.setWindowEnd(clock.instant().plus(Duration.ofHours(2)));
        exam.setDurationMinutes(60);
        exam.touchCreated(clock.instant());
        exam = examRepository.save(exam);

        // First scheduler run dispatches REMINDER_24H and REMINDER_1H once
        reminderScheduler.dispatchUpcomingReminders();
        long afterFirst = notificationRepository.countByRecipientIdAndReadAtIsNull(student.getId());
        assertThat(afterFirst).isGreaterThanOrEqualTo(2);
        assertThat(dispatchRepository.existsByExamIdAndKind(exam.getId(), "REMINDER_24H"))
                .isTrue();
        assertThat(dispatchRepository.existsByExamIdAndKind(exam.getId(), "REMINDER_1H"))
                .isTrue();

        // Second scheduler run sends zero duplicate reminders
        reminderScheduler.dispatchUpcomingReminders();
        long afterSecond = notificationRepository.countByRecipientIdAndReadAtIsNull(student.getId());
        assertThat(afterSecond).isEqualTo(afterFirst);

        // NTF-04: Announcement 202 for owner, 403 for other teacher
        String ownerBearer = tokens.bearerFor(owner.getId(), owner.getEmail(), Role.TEACHER);
        String otherBearer = tokens.bearerFor(otherTeacher.getId(), otherTeacher.getEmail(), Role.TEACHER);

        mvc.perform(post("/api/v1/exams/" + exam.getId() + "/announcements")
                        .header(HttpHeaders.AUTHORIZATION, otherBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Note\",\"message\":\"Bring calculator\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mvc.perform(post("/api/v1/exams/" + exam.getId() + "/announcements")
                        .header(HttpHeaders.AUTHORIZATION, ownerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Note\",\"message\":\"Bring calculator\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.recipients").isNumber());
    }

    private User saveUser(Role role) {
        String email = role.name().toLowerCase() + "-" + UUID.randomUUID() + "@examforge.local";
        User user = new User(email, "hashed", role.name() + " User", role, UserStatus.ACTIVE, null, null);
        user.touchCreated(clock.instant());
        return userRepository.save(user);
    }
}
