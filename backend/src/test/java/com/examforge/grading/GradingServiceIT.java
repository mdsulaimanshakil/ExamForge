package com.examforge.grading;

import static org.assertj.core.api.Assertions.assertThat;

import com.examforge.attempt.AnswerOutcome;
import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptAnswerRepository;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.GradingSource;
import com.examforge.attempt.GradingStatus;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.exam.MultiSelectScoring;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.subject.Subject;
import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.Role;
import com.examforge.user.User;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class GradingServiceIT extends AbstractIntegrationTest {

    @Autowired
    GradingService gradingService;

    @Autowired
    GradingFixtures fixtures;

    @Autowired
    ExamAttemptRepository attemptRepository;

    @Autowired
    AttemptAnswerRepository answerRepository;

    @Autowired
    ExamQuestionRepository examQuestionRepository;

    @Test
    void grd14_gradeAttemptIsIdempotentAndLeavesDbUntouchedOnSecondCall() {
        Instant t0 = clock.instant();
        User teacher = fixtures.createUser(Role.TEACHER, "teacher");
        User student = fixtures.createUser(Role.STUDENT, "student");
        Subject subject = fixtures.createSubject(teacher.getId());
        Exam exam = fixtures.createPublishedExam(
                subject.getId(),
                teacher.getId(),
                new BigDecimal("10.00"),
                new BigDecimal("5.00"),
                true,
                new BigDecimal("0.250"),
                MultiSelectScoring.PARTIAL,
                t0);

        ExamQuestion q1 = fixtures.createExamQuestion(
                exam,
                teacher.getId(),
                1,
                new BigDecimal("4.00"),
                new QuestionSnapshot(
                        101L,
                        QuestionType.MCQ,
                        Difficulty.EASY,
                        "Capital of France?",
                        null,
                        List.of(new OptionSnapshot(1L, "Paris", true), new OptionSnapshot(2L, "Rome", false)),
                        null,
                        null,
                        null));
        ExamQuestion q2 = fixtures.createExamQuestion(
                exam,
                teacher.getId(),
                2,
                new BigDecimal("6.00"),
                new QuestionSnapshot(
                        102L,
                        QuestionType.NUMERIC,
                        Difficulty.MEDIUM,
                        "6 * 7?",
                        null,
                        List.of(),
                        new BigDecimal("42"),
                        new BigDecimal("0.01"),
                        null));

        ExamAttempt attempt =
                fixtures.createSubmittedAttempt(exam, student.getId(), List.of(q1.getId(), q2.getId()), t0);
        fixtures.createAnswer(attempt, q1.getId(), new AnswerPayload.McqAnswer(1L));
        fixtures.createAnswer(attempt, q2.getId(), new AnswerPayload.NumericAnswer("42.00"));

        // First grading call
        AttemptGradeSummary first = gradingService.gradeAttempt(attempt);

        assertThat(first.score()).isEqualByComparingTo("10.00");
        assertThat(first.percentage()).isEqualByComparingTo("100.00");
        assertThat(first.passed()).isTrue();
        assertThat(first.gradingStatus()).isEqualTo(GradingStatus.FINALIZED);
        assertThat(first.pendingReviewCount()).isZero();

        ExamAttempt afterFirst = attemptRepository.findById(attempt.getId()).orElseThrow();
        List<AttemptAnswer> answersAfterFirst =
                answerRepository.findByAttemptIdOrderByExamQuestionIdAsc(attempt.getId());

        // Advance clock and call gradeAttempt again -> must be a complete no-op
        clock.advance(Duration.ofMinutes(15));

        AttemptGradeSummary second = gradingService.gradeAttempt(afterFirst);

        assertThat(second).isEqualTo(first);

        ExamAttempt afterSecond = attemptRepository.findById(attempt.getId()).orElseThrow();
        List<AttemptAnswer> answersAfterSecond =
                answerRepository.findByAttemptIdOrderByExamQuestionIdAsc(attempt.getId());

        assertThat(afterSecond.getVersion()).isEqualTo(afterFirst.getVersion());
        assertThat(afterSecond.getScore()).isEqualByComparingTo(afterFirst.getScore());
        assertThat(afterSecond.getPercentage()).isEqualByComparingTo(afterFirst.getPercentage());
        assertThat(afterSecond.getPassed()).isEqualTo(afterFirst.getPassed());
        assertThat(afterSecond.getGradedAt()).isEqualTo(afterFirst.getGradedAt());
        assertThat(afterSecond.getFinalizedAt()).isEqualTo(afterFirst.getFinalizedAt());

        for (int i = 0; i < answersAfterFirst.size(); i++) {
            assertThat(answersAfterSecond.get(i).getAwardedMarks())
                    .isEqualByComparingTo(answersAfterFirst.get(i).getAwardedMarks());
            assertThat(answersAfterSecond.get(i).getOutcome())
                    .isEqualTo(answersAfterFirst.get(i).getOutcome());
            assertThat(answersAfterSecond.get(i).getGradedAt())
                    .isEqualTo(answersAfterFirst.get(i).getGradedAt());
        }
    }

    @Test
    void grd15_regradeRecalculatesObjectiveScoresWhilePreservingManualShortAnswerMarks() {
        Instant t0 = clock.instant();
        User teacher = fixtures.createUser(Role.TEACHER, "teacher");
        User student = fixtures.createUser(Role.STUDENT, "student");
        Subject subject = fixtures.createSubject(teacher.getId());
        Exam exam = fixtures.createPublishedExam(
                subject.getId(),
                teacher.getId(),
                new BigDecimal("10.00"),
                new BigDecimal("6.00"),
                false,
                BigDecimal.ZERO,
                MultiSelectScoring.ALL_OR_NOTHING,
                t0);

        // Q1 MCQ initially marks option 1 as correct, student picked option 2
        ExamQuestion q1 = fixtures.createExamQuestion(
                exam,
                teacher.getId(),
                1,
                new BigDecimal("4.00"),
                new QuestionSnapshot(
                        201L,
                        QuestionType.MCQ,
                        Difficulty.EASY,
                        "Which option is right?",
                        null,
                        List.of(new OptionSnapshot(1L, "Option A", true), new OptionSnapshot(2L, "Option B", false)),
                        null,
                        null,
                        null));
        // Q2 SHORT_ANSWER worth 6 marks
        ExamQuestion q2 = fixtures.createExamQuestion(
                exam,
                teacher.getId(),
                2,
                new BigDecimal("6.00"),
                new QuestionSnapshot(
                        202L,
                        QuestionType.SHORT_ANSWER,
                        Difficulty.MEDIUM,
                        "Explain CAP theorem.",
                        null,
                        List.of(),
                        null,
                        null,
                        "Consistency, Availability, Partition tolerance"));

        ExamAttempt attempt =
                fixtures.createSubmittedAttempt(exam, student.getId(), List.of(q1.getId(), q2.getId()), t0);
        fixtures.createAnswer(attempt, q1.getId(), new AnswerPayload.McqAnswer(2L));
        AttemptAnswer shortAnswer = fixtures.createAnswer(
                attempt, q2.getId(), new AnswerPayload.ShortAnswer("Pick 2 of 3 under partition"));

        // Initial gradeAttempt -> PENDING_REVIEW because of answered short answer
        AttemptGradeSummary initial = gradingService.gradeAttempt(attempt);
        assertThat(initial.gradingStatus()).isEqualTo(GradingStatus.PENDING_REVIEW);
        assertThat(initial.pendingReviewCount()).isEqualTo(1);
        assertThat(initial.score()).isNull();

        // Simulate teacher manually grading the short answer (4.50 / 6.00) and finalizing
        Instant manualGradedAt = t0.plus(Duration.ofMinutes(10));
        AttemptAnswer reloadedShort =
                answerRepository.findById(shortAnswer.getId()).orElseThrow();
        reloadedShort.setAwardedMarks(new BigDecimal("4.50"));
        reloadedShort.setOutcome(AnswerOutcome.PARTIAL);
        reloadedShort.setGradingSource(GradingSource.MANUAL);
        reloadedShort.setFeedback("Good explanation");
        reloadedShort.setGradedBy(teacher.getId());
        reloadedShort.setGradedAt(manualGradedAt);
        answerRepository.saveAndFlush(reloadedShort);

        // Teacher corrects Q1 snapshot answer key: option 2 is actually the correct answer!
        ExamQuestion reloadedQ1 = examQuestionRepository.findById(q1.getId()).orElseThrow();
        reloadedQ1.setSnapshot(new QuestionSnapshot(
                201L,
                QuestionType.MCQ,
                Difficulty.EASY,
                "Which option is right?",
                null,
                List.of(new OptionSnapshot(1L, "Option A", false), new OptionSnapshot(2L, "Option B", true)),
                null,
                null,
                null));
        examQuestionRepository.saveAndFlush(reloadedQ1);

        // Advance clock and regrade
        clock.advance(Duration.ofMinutes(20));
        ExamAttempt reloadedAttempt =
                attemptRepository.findById(attempt.getId()).orElseThrow();

        AttemptGradeSummary regraded = gradingService.regradeAttempt(reloadedAttempt);

        // Q1 is now 4.00 (CORRECT) + Q2 preserved manual 4.50 = 8.50 / 10.00 (85.00%, passed)
        assertThat(regraded.score()).isEqualByComparingTo("8.50");
        assertThat(regraded.percentage()).isEqualByComparingTo("85.00");
        assertThat(regraded.passed()).isTrue();
        assertThat(regraded.gradingStatus()).isEqualTo(GradingStatus.FINALIZED);
        assertThat(regraded.pendingReviewCount()).isZero();

        AttemptAnswer finalQ1 = answerRepository
                .findByAttemptIdAndExamQuestionId(attempt.getId(), q1.getId())
                .orElseThrow();
        assertThat(finalQ1.getAwardedMarks()).isEqualByComparingTo("4.00");
        assertThat(finalQ1.getOutcome()).isEqualTo(AnswerOutcome.CORRECT);
        assertThat(finalQ1.getGradingSource()).isEqualTo(GradingSource.AUTO);
        assertThat(finalQ1.getGradedAt()).isEqualTo(clock.instant());

        AttemptAnswer finalQ2 = answerRepository
                .findByAttemptIdAndExamQuestionId(attempt.getId(), q2.getId())
                .orElseThrow();
        assertThat(finalQ2.getAwardedMarks()).isEqualByComparingTo("4.50");
        assertThat(finalQ2.getOutcome()).isEqualTo(AnswerOutcome.PARTIAL);
        assertThat(finalQ2.getGradingSource()).isEqualTo(GradingSource.MANUAL);
        assertThat(finalQ2.getFeedback()).isEqualTo("Good explanation");
        assertThat(finalQ2.getGradedBy()).isEqualTo(teacher.getId());
        assertThat(finalQ2.getGradedAt()).isEqualTo(manualGradedAt);
    }

    @Test
    void regradeClampsManualMarksExceedingQuestionMaxMarks() {
        Instant t0 = clock.instant();
        User teacher = fixtures.createUser(Role.TEACHER, "teacher");
        User student = fixtures.createUser(Role.STUDENT, "student");
        Subject subject = fixtures.createSubject(teacher.getId());
        Exam exam = fixtures.createPublishedExam(
                subject.getId(),
                teacher.getId(),
                new BigDecimal("5.00"),
                new BigDecimal("3.00"),
                false,
                BigDecimal.ZERO,
                MultiSelectScoring.ALL_OR_NOTHING,
                t0);

        ExamQuestion q1 = fixtures.createExamQuestion(
                exam,
                teacher.getId(),
                1,
                new BigDecimal("5.00"),
                new QuestionSnapshot(
                        301L,
                        QuestionType.SHORT_ANSWER,
                        Difficulty.EASY,
                        "Short question",
                        null,
                        List.of(),
                        null,
                        null,
                        "Ref"));

        ExamAttempt attempt = fixtures.createSubmittedAttempt(exam, student.getId(), List.of(q1.getId()), t0);
        AttemptAnswer ans = fixtures.createAnswer(attempt, q1.getId(), new AnswerPayload.ShortAnswer("My answer"));

        // Grade once -> PENDING_REVIEW; second gradeAttempt is idempotent
        AttemptGradeSummary pending1 = gradingService.gradeAttempt(attempt);
        assertThat(pending1.gradingStatus()).isEqualTo(GradingStatus.PENDING_REVIEW);
        assertThat(pending1.pendingReviewCount()).isEqualTo(1);

        ExamAttempt reloadedPending =
                attemptRepository.findById(attempt.getId()).orElseThrow();
        AttemptGradeSummary pending2 = gradingService.gradeAttempt(reloadedPending);
        assertThat(pending2).isEqualTo(pending1);

        // Manually award 7.00 (exceeding max 5.00) -> regrade must clamp to 5.00
        AttemptAnswer reloadedAns = answerRepository.findById(ans.getId()).orElseThrow();
        reloadedAns.setAwardedMarks(new BigDecimal("7.00"));
        reloadedAns.setOutcome(AnswerOutcome.CORRECT);
        reloadedAns.setGradingSource(GradingSource.MANUAL);
        reloadedAns.setGradedBy(teacher.getId());
        reloadedAns.setGradedAt(t0);
        answerRepository.saveAndFlush(reloadedAns);

        AttemptGradeSummary regraded = gradingService.regradeAttempt(
                attemptRepository.findById(attempt.getId()).orElseThrow());

        assertThat(regraded.score()).isEqualByComparingTo("5.00");
        assertThat(regraded.percentage()).isEqualByComparingTo("100.00");
        assertThat(regraded.passed()).isTrue();
        assertThat(regraded.gradingStatus()).isEqualTo(GradingStatus.FINALIZED);
    }
}
