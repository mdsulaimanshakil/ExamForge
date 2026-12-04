package com.examforge.result.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.examforge.attempt.AnswerOutcome;
import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptAnswerRepository;
import com.examforge.attempt.AttemptEvent;
import com.examforge.attempt.AttemptEventRepository;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.GradingSource;
import com.examforge.attempt.GradingStatus;
import com.examforge.common.event.AuditEvent;
import com.examforge.common.exception.BadRequestException;
import com.examforge.common.exception.ConflictException;
import com.examforge.common.exception.ForbiddenException;
import com.examforge.common.exception.NotFoundException;
import com.examforge.common.web.PageResponse;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamAccessPolicy;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.grading.OptionSnapshot;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.result.ResultErrorCodes;
import com.examforge.result.dto.ResultDtos;
import com.examforge.security.AuthenticatedUser;
import com.examforge.support.MutableClock;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

class ManualGradingServiceUnitTest {

    private ExamAccessPolicy examAccessPolicy;
    private ExamAttemptRepository examAttemptRepository;
    private AttemptAnswerRepository attemptAnswerRepository;
    private AttemptEventRepository attemptEventRepository;
    private ExamQuestionRepository examQuestionRepository;
    private UserRepository userRepository;
    private ApplicationEventPublisher eventPublisher;
    private MutableClock clock;
    private ManualGradingService service;

    private AuthenticatedUser teacher;
    private Exam exam;

    @BeforeEach
    void setUp() {
        examAccessPolicy = mock(ExamAccessPolicy.class);
        examAttemptRepository = mock(ExamAttemptRepository.class);
        attemptAnswerRepository = mock(AttemptAnswerRepository.class);
        attemptEventRepository = mock(AttemptEventRepository.class);
        examQuestionRepository = mock(ExamQuestionRepository.class);
        userRepository = mock(UserRepository.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        clock = new MutableClock(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);

        service = new ManualGradingService(
                examAccessPolicy,
                examAttemptRepository,
                attemptAnswerRepository,
                attemptEventRepository,
                examQuestionRepository,
                userRepository,
                eventPublisher,
                clock);

        teacher = new AuthenticatedUser(7L, "teacher@examforge.local", Role.TEACHER);
        exam = new Exam("Midterm", "Desc", "Instr", 1L, 7L);
        ReflectionTestUtils.setField(exam, "id", 10L);
        exam.setTotalMarks(new BigDecimal("10.00"));
        exam.setPassingMarks(new BigDecimal("5.00"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void listSubmissionsReturnsMappedRowsAndHandlesEmptySearch() {
        when(examAccessPolicy.loadManageable(10L, teacher)).thenReturn(exam);

        ExamAttempt attempt = buildAttempt(100L, 20L, AttemptStatus.AUTO_SUBMITTED, GradingStatus.PENDING_REVIEW);
        User student =
                new User("stu@examforge.local", "hash", "Ada Lovelace", Role.STUDENT, UserStatus.ACTIVE, "S-01", "CS");
        ReflectionTestUtils.setField(student, "id", 20L);

        when(userRepository.findAll(any(Specification.class))).thenReturn(List.of(student));
        when(examAttemptRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(
                        List.of(attempt),
                        PageRequest.of(0, 20, Sort.by("submittedAt").descending()),
                        1));
        when(userRepository.findAllById(any())).thenReturn(List.of(student));

        PageResponse<ResultDtos.SubmissionRow> result =
                service.listSubmissions(10L, GradingStatus.PENDING_REVIEW, "Ada", PageRequest.of(0, 20), teacher);

        assertThat(result.content()).hasSize(1);
        ResultDtos.SubmissionRow row = result.content().get(0);
        assertThat(row.attemptId()).isEqualTo(100L);
        assertThat(row.studentName()).isEqualTo("Ada Lovelace");
        assertThat(row.studentCode()).isEqualTo("S-01");
        assertThat(row.submissionType()).isEqualTo("AUTO");
        assertThat(row.gradingStatus()).isEqualTo(GradingStatus.PENDING_REVIEW);

        // Search returning zero students short-circuits without querying attempts
        when(userRepository.findAll(any(Specification.class))).thenReturn(List.of());
        PageResponse<ResultDtos.SubmissionRow> empty =
                service.listSubmissions(10L, null, "NoSuchStudent", PageRequest.of(0, 20), teacher);
        assertThat(empty.content()).isEmpty();
    }

    @Test
    void listSubmissionsRejectsUnsupportedSortAndUnauthorizedTeacher() {
        when(examAccessPolicy.loadManageable(10L, teacher)).thenReturn(exam);
        Pageable badSort = PageRequest.of(0, 20, Sort.by("passwordHash"));

        assertThatThrownBy(() -> service.listSubmissions(10L, null, null, badSort, teacher))
                .isInstanceOf(BadRequestException.class)
                .extracting("code")
                .isEqualTo("INVALID_SORT");

        AuthenticatedUser otherTeacher = new AuthenticatedUser(99L, "other@examforge.local", Role.TEACHER);
        when(examAccessPolicy.loadManageable(10L, otherTeacher)).thenThrow(new ForbiddenException("Forbidden"));
        assertThatThrownBy(() -> service.listSubmissions(10L, null, null, PageRequest.of(0, 20), otherTeacher))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void saveManualGradesAssignsOutcomesAndFinalizeComputesTotalsAndEmitsAudit() {
        ExamAttempt attempt = buildAttempt(100L, 20L, AttemptStatus.SUBMITTED, GradingStatus.PENDING_REVIEW);
        ExamQuestion mcq = buildQuestion(1L, 1, new BigDecimal("4.00"), QuestionType.MCQ);
        ExamQuestion shortQ = buildQuestion(2L, 2, new BigDecimal("6.00"), QuestionType.SHORT_ANSWER);

        AttemptAnswer mcqAns = new AttemptAnswer(attempt, 1L);
        mcqAns.setAnswer(new AnswerPayload.McqAnswer(1L));
        mcqAns.setAwardedMarks(new BigDecimal("4.00"));
        mcqAns.setOutcome(AnswerOutcome.CORRECT);
        mcqAns.setGradingSource(GradingSource.AUTO);

        AttemptAnswer shortAns = new AttemptAnswer(attempt, 2L);
        shortAns.setAnswer(new AnswerPayload.ShortAnswer("My short answer"));
        shortAns.setOutcome(AnswerOutcome.PENDING);

        when(examAttemptRepository.findById(100L)).thenReturn(Optional.of(attempt));
        when(examAccessPolicy.loadManageable(10L, teacher)).thenReturn(exam);
        when(examQuestionRepository.findByExamIdOrderByPositionAsc(10L)).thenReturn(List.of(mcq, shortQ));
        when(attemptAnswerRepository.findByAttemptIdOrderByExamQuestionIdAsc(100L))
                .thenReturn(List.of(mcqAns, shortAns));
        when(attemptEventRepository.findByAttemptIdOrderByOccurredAtAsc(100L))
                .thenReturn(List.of(new AttemptEvent(100L, "RECONNECT", clock.instant(), Map.of())));

        // Cannot finalize while PENDING
        assertThatThrownBy(() -> service.finalizeAttempt(100L, teacher))
                .isInstanceOf(ConflictException.class)
                .extracting("code")
                .isEqualTo(ResultErrorCodes.PENDING_REVIEWS_EXIST);

        // Save 0.00 -> INCORRECT
        ResultDtos.ManualGradesRequest zeroReq = new ResultDtos.ManualGradesRequest(
                List.of(new ResultDtos.ManualGradeItem(2L, BigDecimal.ZERO, "Missing key points")), "Needs work");
        ResultDtos.AttemptReviewResponse review = service.saveManualGrades(100L, zeroReq, teacher);
        assertThat(shortAns.getOutcome()).isEqualTo(AnswerOutcome.INCORRECT);
        assertThat(shortAns.getAwardedMarks()).isEqualByComparingTo("0.00");
        assertThat(shortAns.getGradingSource()).isEqualTo(GradingSource.MANUAL);
        assertThat(shortAns.getGradedBy()).isEqualTo(7L);
        assertThat(shortAns.getGradedAt()).isEqualTo(clock.instant());
        assertThat(review.teacherComment()).isEqualTo("Needs work");

        // Finalize now succeeds with 4.00 / 10.00 (40%, failed since passing is 5.00)
        ResultDtos.FinalizeAttemptResponse finalized = service.finalizeAttempt(100L, teacher);
        assertThat(finalized.score()).isEqualByComparingTo("4.00");
        assertThat(finalized.percentage()).isEqualByComparingTo("40.00");
        assertThat(finalized.passed()).isFalse();
        assertThat(finalized.gradingStatus()).isEqualTo(GradingStatus.FINALIZED);

        ArgumentCaptor<AuditEvent> eventCaptor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().action()).isEqualTo("ATTEMPT_FINALIZED_MANUALLY");
        assertThat(eventCaptor.getValue().entityId()).isEqualTo("100");
    }

    @Test
    void saveManualGradesRejectsMissingAttemptMcqAndInvalidMarks() {
        when(examAttemptRepository.findById(999L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.getAttemptReview(999L, teacher)).isInstanceOf(NotFoundException.class);

        ExamAttempt attempt = buildAttempt(100L, 20L, AttemptStatus.SUBMITTED, GradingStatus.PENDING_REVIEW);
        ExamQuestion mcq = buildQuestion(1L, 1, new BigDecimal("4.00"), QuestionType.MCQ);
        ExamQuestion shortQ = buildQuestion(2L, 2, new BigDecimal("6.00"), QuestionType.SHORT_ANSWER);

        AttemptAnswer mcqAns = new AttemptAnswer(attempt, 1L);
        AttemptAnswer shortAns = new AttemptAnswer(attempt, 2L);

        when(examAttemptRepository.findById(100L)).thenReturn(Optional.of(attempt));
        when(examAccessPolicy.loadManageable(10L, teacher)).thenReturn(exam);
        when(examQuestionRepository.findByExamIdOrderByPositionAsc(10L)).thenReturn(List.of(mcq, shortQ));
        when(attemptAnswerRepository.findByAttemptIdOrderByExamQuestionIdAsc(100L))
                .thenReturn(List.of(mcqAns, shortAns));

        ResultDtos.ManualGradesRequest mcqReq = new ResultDtos.ManualGradesRequest(
                List.of(new ResultDtos.ManualGradeItem(1L, new BigDecimal("2.00"), null)), null);
        assertThatThrownBy(() -> service.saveManualGrades(100L, mcqReq, teacher))
                .isInstanceOf(BadRequestException.class)
                .extracting("code")
                .isEqualTo(ResultErrorCodes.NOT_SHORT_ANSWER);

        ResultDtos.ManualGradesRequest overReq = new ResultDtos.ManualGradesRequest(
                List.of(new ResultDtos.ManualGradeItem(2L, new BigDecimal("6.01"), null)), null);
        assertThatThrownBy(() -> service.saveManualGrades(100L, overReq, teacher))
                .isInstanceOf(BadRequestException.class)
                .extracting("code")
                .isEqualTo(ResultErrorCodes.INVALID_AWARDED_MARKS);

        ResultDtos.ManualGradesRequest negReq = new ResultDtos.ManualGradesRequest(
                List.of(new ResultDtos.ManualGradeItem(2L, new BigDecimal("-0.01"), null)), null);
        assertThatThrownBy(() -> service.saveManualGrades(100L, negReq, teacher))
                .isInstanceOf(BadRequestException.class)
                .extracting("code")
                .isEqualTo(ResultErrorCodes.INVALID_AWARDED_MARKS);
    }

    private ExamAttempt buildAttempt(Long id, Long studentId, AttemptStatus status, GradingStatus gradingStatus) {
        ExamAttempt attempt = new ExamAttempt(
                10L,
                studentId,
                1,
                clock.instant().minusSeconds(1800),
                clock.instant().plusSeconds(1800),
                1L,
                List.of(1L, 2L),
                "127.0.0.1",
                "JUnit");
        ReflectionTestUtils.setField(attempt, "id", id);
        attempt.setStatus(status);
        attempt.setGradingStatus(gradingStatus);
        attempt.setSubmittedAt(clock.instant().minusSeconds(60));
        return attempt;
    }

    private ExamQuestion buildQuestion(Long eqId, int pos, BigDecimal marks, QuestionType type) {
        QuestionSnapshot snapshot = type == QuestionType.MCQ
                ? new QuestionSnapshot(
                        50L + eqId,
                        QuestionType.MCQ,
                        Difficulty.EASY,
                        "MCQ?",
                        null,
                        List.of(new OptionSnapshot(1L, "A", true), new OptionSnapshot(2L, "B", false)),
                        null,
                        null,
                        null)
                : new QuestionSnapshot(
                        50L + eqId,
                        QuestionType.SHORT_ANSWER,
                        Difficulty.MEDIUM,
                        "Short?",
                        null,
                        List.of(),
                        null,
                        null,
                        "Ref");
        ExamQuestion eq = new ExamQuestion(exam, 50L + eqId, pos, marks, snapshot);
        ReflectionTestUtils.setField(eq, "id", eqId);
        return eq;
    }
}
