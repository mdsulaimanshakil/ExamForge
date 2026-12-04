package com.examforge.result.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.examforge.attempt.AnswerOutcome;
import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.GradingStatus;
import com.examforge.common.exception.ConflictException;
import com.examforge.common.exception.NotFoundException;
import com.examforge.common.web.PageResponse;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamRepository;
import com.examforge.exam.ResultVisibility;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.result.ResultErrorCodes;
import com.examforge.result.dto.ResultPublicationDtos.CorrectAnswerInfo;
import com.examforge.result.dto.ResultPublicationDtos.QuestionResultItem;
import com.examforge.result.dto.ResultPublicationDtos.ResultBreakdown;
import com.examforge.result.dto.ResultPublicationDtos.StudentResultDetail;
import com.examforge.result.dto.ResultPublicationDtos.StudentResultRow;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

class StudentResultProtectionProxyTest {

    private RealStudentResultQuery realQuery;
    private ExamAttemptRepository attemptRepository;
    private ExamRepository examRepository;
    private StudentResultProtectionProxy proxy;

    @BeforeEach
    void setUp() {
        realQuery = mock(RealStudentResultQuery.class);
        attemptRepository = mock(ExamAttemptRepository.class);
        examRepository = mock(ExamRepository.class);
        proxy = new StudentResultProtectionProxy(realQuery, attemptRepository, examRepository);
    }

    @Test
    void sec09_blocksMissingAndOtherStudentsAttemptsWith404AndNeverCallsRealSubject() {
        when(attemptRepository.findById(999L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> proxy.getStudentResultDetail(999L, 10L)).isInstanceOf(NotFoundException.class);

        ExamAttempt someoneElsesAttempt = buildAttempt(1L, 50L, 20L, GradingStatus.FINALIZED);
        when(attemptRepository.findById(1L)).thenReturn(Optional.of(someoneElsesAttempt));

        assertThatThrownBy(() -> proxy.getStudentResultDetail(1L, 10L)).isInstanceOf(NotFoundException.class);

        verifyNoInteractions(realQuery);
    }

    @Test
    void res07_blocksUnpublishedOrNonFinalizedDetailAndMasksUnpublishedListRows() {
        ExamAttempt attempt = buildAttempt(1L, 50L, 10L, GradingStatus.FINALIZED);
        Exam unpublishedExam = buildExam(50L, null, ResultVisibility.FULL_BREAKDOWN);
        when(attemptRepository.findById(1L)).thenReturn(Optional.of(attempt));
        when(examRepository.findByIdAndDeletedAtIsNull(50L)).thenReturn(Optional.of(unpublishedExam));

        assertThatThrownBy(() -> proxy.getStudentResultDetail(1L, 10L))
                .isInstanceOf(ConflictException.class)
                .extracting("code")
                .isEqualTo(ResultErrorCodes.RESULTS_NOT_READY);

        ExamAttempt pendingAttempt = buildAttempt(2L, 51L, 10L, GradingStatus.PENDING_REVIEW);
        Exam publishedExam = buildExam(51L, Instant.parse("2026-12-01T12:00:00Z"), ResultVisibility.FULL_BREAKDOWN);
        when(attemptRepository.findById(2L)).thenReturn(Optional.of(pendingAttempt));
        when(examRepository.findByIdAndDeletedAtIsNull(51L)).thenReturn(Optional.of(publishedExam));

        assertThatThrownBy(() -> proxy.getStudentResultDetail(2L, 10L))
                .isInstanceOf(ConflictException.class)
                .extracting("code")
                .isEqualTo(ResultErrorCodes.RESULTS_NOT_READY);

        verifyNoInteractions(realQuery);

        // List masks unpublished rows while keeping published rows
        Pageable pageable = PageRequest.of(0, 20);
        StudentResultRow unpubRow = new StudentResultRow(
                1L,
                50L,
                "Unpublished Exam",
                "CS",
                1,
                Instant.now(),
                new BigDecimal("10.00"),
                new BigDecimal("8.00"),
                new BigDecimal("80.00"),
                true,
                GradingStatus.FINALIZED,
                false);
        StudentResultRow pubRow = new StudentResultRow(
                2L,
                51L,
                "Published Exam",
                "CS",
                1,
                Instant.now(),
                new BigDecimal("10.00"),
                new BigDecimal("9.00"),
                new BigDecimal("90.00"),
                true,
                GradingStatus.FINALIZED,
                true);
        when(realQuery.listStudentResults(10L, pageable))
                .thenReturn(new PageResponse<>(List.of(unpubRow, pubRow), 0, 20, 2, 1, "submittedAt,desc"));

        PageResponse<StudentResultRow> masked = proxy.listStudentResults(10L, pageable);
        assertThat(masked.content().get(0).score()).isNull();
        assertThat(masked.content().get(0).percentage()).isNull();
        assertThat(masked.content().get(0).passed()).isNull();
        assertThat(masked.content().get(0).resultsPublished()).isFalse();

        assertThat(masked.content().get(1).score()).isEqualByComparingTo("9.00");
        assertThat(masked.content().get(1).percentage()).isEqualByComparingTo("90.00");
        assertThat(masked.content().get(1).passed()).isTrue();
    }

    @Test
    void res08_scoreOnlyRedactsCorrectAnswersAndExplanationsWhileFullBreakdownPreservesThem() {
        ExamAttempt attempt = buildAttempt(1L, 50L, 10L, GradingStatus.FINALIZED);
        Exam scoreOnlyExam = buildExam(50L, Instant.parse("2026-12-01T12:00:00Z"), ResultVisibility.SCORE_ONLY);
        when(attemptRepository.findById(1L)).thenReturn(Optional.of(attempt));
        when(examRepository.findByIdAndDeletedAtIsNull(50L)).thenReturn(Optional.of(scoreOnlyExam));

        QuestionResultItem item = new QuestionResultItem(
                1,
                QuestionType.MCQ,
                Difficulty.EASY,
                "2 + 2?",
                new AnswerPayload.McqAnswer(1L),
                new CorrectAnswerInfo(1L, List.of(1L), List.of("4"), null, null, null),
                new BigDecimal("2.00"),
                new BigDecimal("2.00"),
                AnswerOutcome.CORRECT,
                "Because 2 + 2 = 4",
                null);
        StudentResultDetail fullDetail = new StudentResultDetail(
                1L,
                50L,
                "Quiz",
                1,
                ResultVisibility.SCORE_ONLY,
                new BigDecimal("2.00"),
                new BigDecimal("2.00"),
                new BigDecimal("100.00"),
                true,
                1,
                1,
                new BigDecimal("100.00"),
                Instant.now(),
                120L,
                "Good",
                new ResultBreakdown(List.of(), List.of()),
                List.of(item));
        when(realQuery.getStudentResultDetail(1L, 10L)).thenReturn(fullDetail);

        StudentResultDetail redacted = proxy.getStudentResultDetail(1L, 10L);
        assertThat(redacted.questions()).hasSize(1);
        assertThat(redacted.questions().get(0).correctAnswer()).isNull();
        assertThat(redacted.questions().get(0).explanation()).isNull();
        assertThat(redacted.questions().get(0).awardedMarks()).isEqualByComparingTo("2.00");
        verify(realQuery).getStudentResultDetail(1L, 10L);

        // FULL_BREAKDOWN preserves keys and explanations
        Exam fullExam = buildExam(51L, Instant.parse("2026-12-01T12:00:00Z"), ResultVisibility.FULL_BREAKDOWN);
        ExamAttempt attempt2 = buildAttempt(2L, 51L, 10L, GradingStatus.FINALIZED);
        when(attemptRepository.findById(2L)).thenReturn(Optional.of(attempt2));
        when(examRepository.findByIdAndDeletedAtIsNull(51L)).thenReturn(Optional.of(fullExam));
        when(realQuery.getStudentResultDetail(2L, 10L)).thenReturn(fullDetail);

        StudentResultDetail visible = proxy.getStudentResultDetail(2L, 10L);
        assertThat(visible.questions().get(0).correctAnswer()).isNotNull();
        assertThat(visible.questions().get(0).explanation()).isEqualTo("Because 2 + 2 = 4");
    }

    private static ExamAttempt buildAttempt(Long id, Long examId, Long studentId, GradingStatus gradingStatus) {
        ExamAttempt attempt = new ExamAttempt(
                examId,
                studentId,
                1,
                Instant.parse("2026-12-01T08:00:00Z"),
                Instant.parse("2026-12-01T09:00:00Z"),
                1L,
                List.of(1L),
                "127.0.0.1",
                "JUnit");
        ReflectionTestUtils.setField(attempt, "id", id);
        attempt.setGradingStatus(gradingStatus);
        return attempt;
    }

    private static Exam buildExam(Long id, Instant publishedAt, ResultVisibility visibility) {
        Exam exam = new Exam("Quiz", null, null, 1L, 7L);
        ReflectionTestUtils.setField(exam, "id", id);
        exam.setResultsPublishedAt(publishedAt);
        exam.setResultVisibility(visibility);
        return exam;
    }
}
