package com.examforge.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.exam.dto.ExamDtos.ExamDetail;
import com.examforge.exam.dto.ExamDtos.ExamRequest;
import com.examforge.exam.service.ExamService;
import com.examforge.notification.Notification;
import com.examforge.notification.NotificationRepository;
import com.examforge.notification.dto.NotificationDtos.AnnouncementRequest;
import com.examforge.notification.service.NotificationService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CookieOrHeaderBearerTokenResolver;
import com.examforge.subject.Subject;
import com.examforge.subject.SubjectRepository;
import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.web.servlet.MvcResult;

class NotificationWebControllerIT extends AbstractIntegrationTest {

    @Autowired
    UserRepository userRepository;

    @Autowired
    SubjectRepository subjectRepository;

    @Autowired
    ExamService examService;

    @Autowired
    NotificationService notificationService;

    @Autowired
    NotificationRepository notificationRepository;

    @Test
    void ui13_bellCentreMarkReadOwnershipAndTeacherAnnouncement() throws Exception {
        User teacher = saveUser(Role.TEACHER);
        User student = saveUser(Role.STUDENT);
        User otherStudent = saveUser(Role.STUDENT);

        String subCode = "NTF" + UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Subject subject = new Subject(subCode, "Databases", null, teacher.getId());
        subject.touchCreated(clock.instant());
        Long subjectId = subjectRepository.save(subject).getId();

        AuthenticatedUser teacherAuth =
                new AuthenticatedUser(teacher.getId(), teacher.getEmail(), Role.TEACHER);
        Instant start = clock.instant().plus(Duration.ofHours(3));
        Instant end = start.plus(Duration.ofHours(2));
        ExamDetail exam = examService.create(
                new ExamRequest(
                        "DB Quiz " + UUID.randomUUID(),
                        null,
                        null,
                        subjectId,
                        start,
                        end,
                        45,
                        BigDecimal.ZERO,
                        false,
                        false,
                        false,
                        BigDecimal.ZERO,
                        null,
                        1,
                        null,
                        null,
                        null),
                teacherAuth);

        AnnouncementRequest firstReq = new AnnouncementRequest("Initial Notice", "Bring pen.");
        AnnouncementRequest secondReq = new AnnouncementRequest("Second Notice", "Room 302.");
        notificationService.sendExamAnnouncement(exam.id(), firstReq, teacherAuth);
        notificationService.sendExamAnnouncement(exam.id(), secondReq, teacherAuth);

        List<Notification> studentNotes = notificationRepository
                .findByRecipientIdOrderByCreatedAtDesc(student.getId(), PageRequest.of(0, 10))
                .getContent();
        assertThat(studentNotes).hasSizeGreaterThanOrEqualTo(2);
        Long firstNoteId = studentNotes.get(0).getId();
        Long secondNoteId = studentNotes.get(1).getId();

        Cookie teacherCookie = accessCookie(teacher);
        Cookie studentCookie = accessCookie(student);
        Cookie otherCookie = accessCookie(otherStudent);

        // Bell HTMX fragment shows unread count & titles
        MvcResult bellRes = mvc.perform(get("/notifications/bell").cookie(studentCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Initial Notice")))
                .andExpect(content().string(containsString("Second Notice")))
                .andReturn();
        assertThat(bellRes.getResponse().getContentAsString()).contains("ef-bell-widget");

        // Full notifications page grouped by Today
        mvc.perform(get("/notifications").cookie(studentCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Today")))
                .andExpect(content().string(containsString("Second Notice")));

        // Ownership guard: otherStudent cannot mark student's notification read (404)
        mvc.perform(post("/notifications/" + firstNoteId + "/read")
                        .with(csrf())
                        .cookie(otherCookie))
                .andExpect(status().isNotFound());

        // HTMX mark-single read returns updated bell fragment; normal POST redirects
        mvc.perform(post("/notifications/" + firstNoteId + "/read")
                        .header("HX-Request", "true")
                        .with(csrf())
                        .cookie(studentCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("ef-bell-widget")));

        mvc.perform(post("/notifications/" + secondNoteId + "/read")
                        .with(csrf())
                        .cookie(studentCookie))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/notifications"));

        assertThat(notificationService.unreadCount(student.getId()).count()).isZero();

        // Student cannot send teacher announcement (403)
        mvc.perform(post("/teacher/exams/" + exam.id() + "/announcements")
                        .param("title", "Blocked")
                        .param("message", "Denied")
                        .with(csrf())
                        .cookie(studentCookie))
                .andExpect(status().isForbidden());

        // Teacher sends new announcement -> student sees it and read-all clears unread count
        mvc.perform(post("/teacher/exams/" + exam.id() + "/announcements")
                        .param("title", "Hall Update")
                        .param("message", "Moved to Main Hall")
                        .with(csrf())
                        .cookie(teacherCookie))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/exams/" + exam.id()));

        mvc.perform(get("/notifications").param("filter", "unread").cookie(studentCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Hall Update")))
                .andExpect(content().string(not(containsString("Second Notice"))));

        mvc.perform(post("/notifications/read-all").with(csrf()).cookie(studentCookie))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/notifications"));
        assertThat(notificationService.unreadCount(student.getId()).count()).isZero();
    }

    private Cookie accessCookie(User user) {
        String token = tokens.rawFor(user.getId(), user.getEmail(), user.getFullName(), user.getRole());
        return new Cookie(CookieOrHeaderBearerTokenResolver.ACCESS_COOKIE_NAME, token);
    }

    private User saveUser(Role role) {
        String email = role.name().toLowerCase() + "-" + UUID.randomUUID() + "@examforge.local";
        User user = new User(email, "hashed", role.name() + " User", role, UserStatus.ACTIVE, null, null);
        user.touchCreated(clock.instant());
        return userRepository.save(user);
    }
}
