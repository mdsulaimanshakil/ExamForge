package com.examforge.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.GradingStatus;
import com.examforge.audit.service.AuditLogService;
import com.examforge.common.event.AttemptSubmittedEvent;
import com.examforge.common.event.AuditEvent;
import com.examforge.exam.dto.ExamDtos.ExamDetail;
import com.examforge.exam.dto.ExamDtos.ExamQuestionItem;
import com.examforge.exam.dto.ExamDtos.ExamQuestionsRequest;
import com.examforge.exam.dto.ExamDtos.ExamRequest;
import com.examforge.exam.service.ExamService;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.question.dto.QuestionOptionRequest;
import com.examforge.question.dto.QuestionRequest;
import com.examforge.question.dto.QuestionResponse;
import com.examforge.question.service.QuestionService;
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
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionTemplate;

class AuditLogIT extends AbstractIntegrationTest {

    @Autowired
    UserRepository userRepository;

    @Autowired
    SubjectRepository subjectRepository;

    @Autowired
    QuestionService questionService;

    @Autowired
    ExamService examService;

    @Autowired
    AuditLogService auditLogService;

    @Autowired
    AuditLogRepository auditLogRepository;

    @Autowired
    ApplicationEventPublisher eventPublisher;

    @Autowired
    TransactionTemplate txTemplate;

    @Test
    void aud01_03_listenerFiltersSanitizationAndSecurityGuards() throws Exception {
        User admin = saveUser(Role.ADMIN);
        User teacher = saveUser(Role.TEACHER);
        User student = saveUser(Role.STUDENT);

        String subCode = "AUD" + UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Subject subject = new Subject(subCode, "Security Systems", null, teacher.getId());
        subject.touchCreated(clock.instant());
        Long subjectId = subjectRepository.save(subject).getId();

        AuthenticatedUser teacherAuth = new AuthenticatedUser(teacher.getId(), teacher.getEmail(), Role.TEACHER);
        QuestionResponse q = questionService.create(
                new QuestionRequest(
                        QuestionType.MCQ,
                        subjectId,
                        null,
                        Difficulty.MEDIUM,
                        "Which protocol uses TLS?",
                        null,
                        new BigDecimal("2.00"),
                        List.of(),
                        List.of(
                                new QuestionOptionRequest("HTTPS", true),
                                new QuestionOptionRequest("Telnet", false)),
                        null,
                        null,
                        null,
                        null),
                teacherAuth);

        Instant start = clock.instant().plus(Duration.ofHours(2));
        Instant end = start.plus(Duration.ofHours(3));
        ExamDetail exam = examService.create(
                new ExamRequest(
                        "Security Quiz " + UUID.randomUUID(),
                        null,
                        null,
                        subjectId,
                        start,
                        end,
                        60,
                        BigDecimal.ONE,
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
        examService.replaceQuestions(
                exam.id(),
                new ExamQuestionsRequest(List.of(new ExamQuestionItem(q.id(), new BigDecimal("2.00"))), exam.version()),
                teacherAuth);

        // AUD-01: real exam publish triggers AuditEvent -> AuditLog row after commit
        examService.publish(exam.id(), teacherAuth);

        // Additional domain events: role change, results published, regrade, attempt submitted
        txTemplate.executeWithoutResult(status -> {
            eventPublisher.publishEvent(new AuditEvent(
                    admin.getId(), AuditActions.USER_ROLE_CHANGED, "USER", String.valueOf(student.getId()), Map.of()));
            eventPublisher.publishEvent(new AuditEvent(
                    teacher.getId(), AuditActions.RESULTS_PUBLISHED, "EXAM", String.valueOf(exam.id()), Map.of()));
            eventPublisher.publishEvent(new AuditEvent(
                    teacher.getId(), AuditActions.ANSWER_KEY_REGRADED, "EXAM", String.valueOf(exam.id()), Map.of()));
            eventPublisher.publishEvent(new AttemptSubmittedEvent(
                    501L, exam.id(), student.getId(), AttemptStatus.SUBMITTED, GradingStatus.FINALIZED));
        });

        // Secret sanitization check: passwords/tokens must be redacted
        auditLogService.record(
                admin.getId(),
                AuditActions.USER_PASSWORD_RESET,
                "USER",
                String.valueOf(student.getId()),
                Map.of("password", "PlainSecret99", "token", "raw-jwt-secret", "note", "reset"));

        List<AuditLog> allLogs = auditLogRepository.findAll();
        assertThat(allLogs)
                .extracting(AuditLog::getAction)
                .contains(
                        AuditActions.EXAM_PUBLISHED,
                        AuditActions.USER_ROLE_CHANGED,
                        AuditActions.RESULTS_PUBLISHED,
                        AuditActions.ANSWER_KEY_REGRADED,
                        AuditActions.ATTEMPT_SUBMITTED);

        AuditLog resetRow = allLogs.stream()
                .filter(l -> AuditActions.USER_PASSWORD_RESET.equals(l.getAction()))
                .findFirst()
                .orElseThrow();
        assertThat(resetRow.getDetails().get("password")).isEqualTo("[REDACTED]");
        assertThat(resetRow.getDetails().get("token")).isEqualTo("[REDACTED]");
        assertThat(resetRow.getDetails().get("note")).isEqualTo("reset");

        Cookie adminCookie = accessCookie(admin);
        Cookie teacherCookie = accessCookie(teacher);
        Cookie studentCookie = accessCookie(student);

        // AUD-02: REST API and Thymeleaf UI filtering by action, entityType, actor, and date range
        Instant from = clock.instant().minus(Duration.ofMinutes(10));
        Instant to = clock.instant().plus(Duration.ofMinutes(10));
        mvc.perform(get("/api/v1/admin/audit-logs")
                        .param("action", AuditActions.EXAM_PUBLISHED)
                        .param("entityType", "EXAM")
                        .param("actor", teacher.getEmail())
                        .param("from", from.toString())
                        .param("to", to.toString())
                        .cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].action").value(AuditActions.EXAM_PUBLISHED))
                .andExpect(jsonPath("$.content[0].actorEmail").value(teacher.getEmail()))
                .andExpect(jsonPath("$.content[0].entityId").value(String.valueOf(exam.id())));

        mvc.perform(get("/admin/audit-logs")
                        .param("action", AuditActions.EXAM_PUBLISHED)
                        .param("actor", teacher.getEmail())
                        .cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(AuditActions.EXAM_PUBLISHED)))
                .andExpect(content().string(containsString(teacher.getEmail())));

        mvc.perform(get("/admin/audit").cookie(adminCookie)).andExpect(status().isOk());

        // AUD-03: Teacher and Student forbidden on REST & HTML audit endpoints
        mvc.perform(get("/api/v1/admin/audit-logs").cookie(teacherCookie)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/audit-logs").cookie(studentCookie)).andExpect(status().isForbidden());
        String auditUrl = "/admin/audit-logs";
        mvc.perform(get(auditUrl).cookie(teacherCookie)).andExpect(status().isForbidden());
        mvc.perform(get(auditUrl).cookie(studentCookie).header(HttpHeaders.ACCEPT, MediaType.TEXT_HTML_VALUE))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/403"));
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
