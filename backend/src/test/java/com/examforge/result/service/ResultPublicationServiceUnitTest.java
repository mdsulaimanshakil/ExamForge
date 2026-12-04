package com.examforge.result.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.GradingStatus;
import com.examforge.common.event.AuditEvent;
import com.examforge.common.event.ResultsPublishedEvent;
import com.examforge.common.exception.BadRequestException;
import com.examforge.common.exception.ConflictException;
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
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.result.ResultErrorCodes;
import com.examforge.result.dto.ResultPublicationDtos.AnswerKeyCorrectionRequest;
import com.examforge.result.dto.ResultPublicationDtos.PublishResultsResponse;
import com.examforge.result.dto.ResultPublicationDtos.RegradeResponse;
import com.examforge.result.dto.ResultPublicationDtos.ResultSummaryResponse;
import com.examforge.security.AuthenticatedUser;
import com.examforge.support.MutableClock;
import com.examforge.user.Role;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

class ResultPublicationServiceUnitTest {

    private ExamAccessPolicy examAccessPolicy;
    private ExamRepository examRepository;
    private ExamQuestionRepository examQuestionRepository;
    private ExamAttemptRepository examAttemptRepository;
    private GradingService gradingService;
    private EntityManager entityManager;
    private ApplicationEventPublisher eventPublisher;
    private MutableClock clock;
    private ResultPublicationService service;

    private AuthenticatedUser teacher;
    private Exam exam;

    @BeforeEach
    void setUp() {
        examAccessPolicy = mock(ExamAccessPolicy.class);
        examRepository = mock(ExamRepository.class);
        examQuestionRepository = mock(ExamQuestionRepository.class);
        examAttemptRepository = mock(ExamAttemptRepository.class);
        gradingService = mock(GradingService.class);
        entityManager = mock(EntityManager.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        clock = new MutableClock(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);

        service = new ResultPublicationService(
                examAccessPolicy,
                examRepository,
                examQuestionRepository,
                examAttemptRepository,
                gradingService,
                entityManager,
                eventPublisher,
                clock);

        teacher = new AuthenticatedUser(7L, "teacher@examforge.local", Role.TEACHER);
        exam = new Exam("Final Exam", "Desc", "Instr", 1L, 7L);
        ReflectionTestUtils.setField(exam, "id", 10L);
        exam.setStatus(ExamStatus.PUBLISHED);
        exam.setWindowStart(clock.instant().minus(Duration.ofHours(3)));
        exam.setWindowEnd(clock.instant().minus(Duration.ofMinutes(5)));
    }

    @Test
    void getSummaryAndPublishEnforceWindowAndPendingChecks() {
        when(examAccessPolicy.loadManageable(10L, teacher)).thenReturn(exam);
        when(entityManager.find(Exam.class, 10L, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(exam);

        // Before window end -> RESULTS_NOT_READY
        exam.setWindowEnd(clock.instant().plus(Duration.ofMinutes(30)));
        when(examAttemptRepository.findByExamIdAndGradingStatus(10L, GradingStatus.PENDING_REVIEW))
                .thenReturn(List.of());
        when(examAttemptRepository.findByExamIdAndGradingStatus(10L, GradingStatus.FINALIZED))
                .thenReturn(List.of());

        ResultSummaryResponse beforeSummary = service.getSummary(10L, teacher);
        assertThat(beforeSummary.windowEnded()).isFalse();
        assertThat(beforeSummary.published()).isFalse();

        assertThatThrownBy(() -> service.publishResults(10L, teacher))
                .isInstanceOf(ConflictException.class)
                .extracting("code")
                .isEqualTo(ResultErrorCodes.RESULTS_NOT_READY);

        // Window ended, but pending review exists -> PENDING_REVIEWS_EXIST
        exam.setWindowEnd(clock.instant().minus(Duration.ofMinutes(1)));
        ExamAttempt pending = buildAttempt(1L, 20L, GradingStatus.PENDING_REVIEW, null);
        when(examAttemptRepository.findByExamIdAndGradingStatus(10L, GradingStatus.PENDING_REVIEW))
                .thenReturn(List.of(pending));

        assertThatThrownBy(() -> service.publishResults(10L, teacher))
                .isInstanceOf(ConflictException.class)
                .extracting("code")
                .isEqualTo(ResultErrorCodes.PENDING_REVIEWS_EXIST);

        // Clear pending, add finalized attempts for distinct students -> publishes & emits events
        ExamAttempt f1 = buildAttempt(1L, 20L, GradingStatus.FINALIZED, new BigDecimal("8.00"));
        ExamAttempt f2 = buildAttempt(2L, 20L, GradingStatus.FINALIZED, new BigDecimal("9.00"));
        ExamAttempt f3 = buildAttempt(3L, 21L, GradingStatus.FINALIZED, new BigDecimal("7.00"));
        when(examAttemptRepository.findByExamIdAndGradingStatus(10L, GradingStatus.PENDING_REVIEW))
                .thenReturn(List.of());
        when(examAttemptRepository.findByExamIdAndGradingStatus(10L, GradingStatus.FINALIZED))
                .thenReturn(List.of(f1, f2, f3));

        PublishResultsResponse published = service.publishResults(10L, teacher);
        assertThat(published.publishedAt()).isEqualTo(clock.instant());
        assertThat(published.finalizedAttempts()).isEqualTo(3);

        ArgumentCaptor<Object> events = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher, org.mockito.Mockito.times(2)).publishEvent(events.capture());
        assertThat(events.getAllValues().get(0))
                .isInstanceOf(ResultsPublishedEvent.class)
                .satisfies(e ->
                        assertThat(((ResultsPublishedEvent) e).studentIds()).containsExactly(20L, 21L));
        assertThat(events.getAllValues().get(1))
                .isInstanceOf(AuditEvent.class)
                .satisfies(e -> assertThat(((AuditEvent) e).action()).isEqualTo("RESULTS_PUBLISHED"));
    }

    @Test
    void correctAnswerKeySupportsObjectiveTypesAndRejectsShortAnswer() {
        when(examAccessPolicy.loadManageable(10L, teacher)).thenReturn(exam);

        ExamQuestion multiQ = new ExamQuestion(
                exam,
                1L,
                1,
                new BigDecimal("4.00"),
                new QuestionSnapshot(
                        1L,
                        QuestionType.MULTI_SELECT,
                        Difficulty.MEDIUM,
                        "JVM?",
                        null,
                        List.of(
                                new OptionSnapshot(1L, "Java", true),
                                new OptionSnapshot(2L, "Kotlin", false),
                                new OptionSnapshot(3L, "Go", false)),
                        null,
                        null,
                        null));
        ReflectionTestUtils.setField(multiQ, "id", 101L);
        when(examQuestionRepository.findByExamIdAndId(10L, 101L)).thenReturn(Optional.of(multiQ));

        service.correctAnswerKey(
                10L,
                101L,
                new AnswerKeyCorrectionRequest(null, List.of(1L, 2L), null, null, "Updated explanation"),
                teacher);

        assertThat(multiQ.getSnapshot().options().get(1).correct()).isTrue();
        assertThat(multiQ.getSnapshot().explanation()).isEqualTo("Updated explanation");

        ExamQuestion numericQ = new ExamQuestion(
                exam,
                2L,
                2,
                new BigDecimal("3.00"),
                new QuestionSnapshot(
                        2L,
                        QuestionType.NUMERIC,
                        Difficulty.EASY,
                        "Value?",
                        null,
                        List.of(),
                        new BigDecimal("10"),
                        new BigDecimal("0.1"),
                        null));
        ReflectionTestUtils.setField(numericQ, "id", 102L);
        when(examQuestionRepository.findByExamIdAndId(10L, 102L)).thenReturn(Optional.of(numericQ));

        service.correctAnswerKey(
                10L, 102L, new AnswerKeyCorrectionRequest(null, null, new BigDecimal("12"), null, null), teacher);
        assertThat(numericQ.getSnapshot().numericAnswer()).isEqualByComparingTo("12");
        assertThat(numericQ.getSnapshot().numericTolerance()).isEqualByComparingTo("0.1");

        ExamQuestion shortQ = new ExamQuestion(
                exam,
                3L,
                3,
                new BigDecimal("5.00"),
                new QuestionSnapshot(
                        3L, QuestionType.SHORT_ANSWER, Difficulty.HARD, "Why?", null, List.of(), null, null, "Ref"));
        ReflectionTestUtils.setField(shortQ, "id", 103L);
        when(examQuestionRepository.findByExamIdAndId(10L, 103L)).thenReturn(Optional.of(shortQ));

        assertThatThrownBy(() -> service.correctAnswerKey(
                        10L, 103L, new AnswerKeyCorrectionRequest(1L, null, null, null, null), teacher))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void regradeExamCountsChangedAttemptsAndEmitsAudit() {
        when(examAccessPolicy.loadManageable(10L, teacher)).thenReturn(exam);
        ExamAttempt a1 = buildAttempt(1L, 20L, GradingStatus.FINALIZED, new BigDecimal("4.00"));
        ExamAttempt a2 = buildAttempt(2L, 21L, GradingStatus.FINALIZED, new BigDecimal("8.00"));
        when(examAttemptRepository.findByExamIdAndGradingStatus(10L, GradingStatus.FINALIZED))
                .thenReturn(List.of(a1, a2));

        when(gradingService.regradeAttempt(a1))
                .thenReturn(new AttemptGradeSummary(
                        1L, new BigDecimal("8.00"), new BigDecimal("80.00"), true, GradingStatus.FINALIZED, 0));
        when(gradingService.regradeAttempt(a2))
                .thenReturn(new AttemptGradeSummary(
                        2L, new BigDecimal("8.00"), new BigDecimal("80.00"), true, GradingStatus.FINALIZED, 0));

        RegradeResponse response = service.regradeExam(10L, teacher);
        assertThat(response.regraded()).isEqualTo(2);
        assertThat(response.changed()).isEqualTo(1);
        verify(eventPublisher).publishEvent(any(AuditEvent.class));
    }

    private ExamAttempt buildAttempt(Long id, Long studentId, GradingStatus gradingStatus, BigDecimal score) {
        ExamAttempt attempt = new ExamAttempt(
                10L,
                studentId,
                1,
                clock.instant().minus(Duration.ofHours(2)),
                clock.instant().minus(Duration.ofHours(1)),
                1L,
                List.of(1L),
                "127.0.0.1",
                "JUnit");
        ReflectionTestUtils.setField(attempt, "id", id);
        attempt.setStatus(AttemptStatus.SUBMITTED);
        attempt.setGradingStatus(gradingStatus);
        attempt.setScore(score);
        return attempt;
    }
}
