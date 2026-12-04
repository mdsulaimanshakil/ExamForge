package com.examforge.grading.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.examforge.attempt.AnswerOutcome;
import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.GradingSource;
import com.examforge.exam.Exam;
import com.examforge.exam.MultiSelectScoring;
import com.examforge.grading.OptionSnapshot;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class SnapshotGradingAdapterTest {

    private static final ScoringRules STANDARD = new ScoringRules(false, BigDecimal.ZERO, false);
    private static final ScoringRules PARTIAL_WITH_NEG = new ScoringRules(true, new BigDecimal("0.25"), true);

    private final SnapshotGradingAdapter adapter = new SnapshotGradingAdapter();

    @Test
    void mapsExamConfigurationToScoringRules() {
        Exam exam = new Exam("Midterm", null, null, 1L, 1L);
        exam.setNegativeMarkingEnabled(true);
        exam.setNegativeMarkRatio(new BigDecimal("0.250"));
        exam.setMultiSelectScoring(MultiSelectScoring.PARTIAL);

        ScoringRules rules = adapter.toScoringRules(exam);

        assertThat(rules.negativeMarkingEnabled()).isTrue();
        assertThat(rules.negativeMarkRatio()).isEqualByComparingTo("0.25");
        assertThat(rules.partialMultiSelect()).isTrue();
    }

    @Test
    void gradesNullPayloadAsUnansweredAuto() {
        QuestionSnapshot snapshot = mcqSnapshot();

        SnapshotGradingAdapter.AdaptedGrade result =
                adapter.grade(snapshot, null, new BigDecimal("2"), PARTIAL_WITH_NEG);

        assertThat(result.awardedMarks()).isEqualByComparingTo("0.00");
        assertThat(result.outcome()).isEqualTo(AnswerOutcome.UNANSWERED);
        assertThat(result.gradingSource()).isEqualTo(GradingSource.AUTO);
        assertThat(result.manualRequired()).isFalse();
    }

    @Test
    void gradesMcqAnswerCorrectAndIncorrect() {
        QuestionSnapshot snapshot = mcqSnapshot();

        SnapshotGradingAdapter.AdaptedGrade correct =
                adapter.grade(snapshot, new AnswerPayload.McqAnswer(11L), new BigDecimal("4"), STANDARD);
        assertThat(correct.awardedMarks()).isEqualByComparingTo("4.00");
        assertThat(correct.outcome()).isEqualTo(AnswerOutcome.CORRECT);
        assertThat(correct.gradingSource()).isEqualTo(GradingSource.AUTO);

        SnapshotGradingAdapter.AdaptedGrade wrong =
                adapter.grade(snapshot, new AnswerPayload.McqAnswer(12L), new BigDecimal("4"), PARTIAL_WITH_NEG);
        assertThat(wrong.awardedMarks()).isEqualByComparingTo("-1.00");
        assertThat(wrong.outcome()).isEqualTo(AnswerOutcome.INCORRECT);
        assertThat(wrong.gradingSource()).isEqualTo(GradingSource.AUTO);
    }

    @Test
    void gradesMultiSelectAnswerPartialAndNullSelections() {
        QuestionSnapshot snapshot = new QuestionSnapshot(
                2L,
                QuestionType.MULTI_SELECT,
                Difficulty.MEDIUM,
                "JVM languages?",
                null,
                List.of(
                        new OptionSnapshot(21L, "Kotlin", true),
                        new OptionSnapshot(22L, "Scala", true),
                        new OptionSnapshot(23L, "C#", false)),
                null,
                null,
                null);

        SnapshotGradingAdapter.AdaptedGrade partial = adapter.grade(
                snapshot, new AnswerPayload.MultiSelectAnswer(List.of(21L)), new BigDecimal("4"), PARTIAL_WITH_NEG);
        assertThat(partial.awardedMarks()).isEqualByComparingTo("2.00");
        assertThat(partial.outcome()).isEqualTo(AnswerOutcome.PARTIAL);
        assertThat(partial.gradingSource()).isEqualTo(GradingSource.AUTO);

        SnapshotGradingAdapter.AdaptedGrade unanswered = adapter.grade(
                snapshot, new AnswerPayload.MultiSelectAnswer(null), new BigDecimal("4"), PARTIAL_WITH_NEG);
        assertThat(unanswered.awardedMarks()).isEqualByComparingTo("0.00");
        assertThat(unanswered.outcome()).isEqualTo(AnswerOutcome.UNANSWERED);
    }

    @Test
    void gradesNumericAnswerWithinToleranceAndBlankAsUnanswered() {
        QuestionSnapshot snapshot = new QuestionSnapshot(
                3L,
                QuestionType.NUMERIC,
                Difficulty.HARD,
                "Pi?",
                null,
                List.of(),
                new BigDecimal("3.14"),
                new BigDecimal("0.01"),
                null);

        SnapshotGradingAdapter.AdaptedGrade correct =
                adapter.grade(snapshot, new AnswerPayload.NumericAnswer(" 3.15 "), new BigDecimal("3"), STANDARD);
        assertThat(correct.awardedMarks()).isEqualByComparingTo("3.00");
        assertThat(correct.outcome()).isEqualTo(AnswerOutcome.CORRECT);

        SnapshotGradingAdapter.AdaptedGrade blank =
                adapter.grade(snapshot, new AnswerPayload.NumericAnswer("   "), new BigDecimal("3"), PARTIAL_WITH_NEG);
        assertThat(blank.awardedMarks()).isEqualByComparingTo("0.00");
        assertThat(blank.outcome()).isEqualTo(AnswerOutcome.UNANSWERED);
    }

    @Test
    void gradesShortAnswerPendingManualOrUnansweredAuto() {
        QuestionSnapshot snapshot = new QuestionSnapshot(
                4L,
                QuestionType.SHORT_ANSWER,
                Difficulty.MEDIUM,
                "Explain ACID.",
                null,
                List.of(),
                null,
                null,
                "Atomicity, Consistency, Isolation, Durability");

        SnapshotGradingAdapter.AdaptedGrade pending = adapter.grade(
                snapshot, new AnswerPayload.ShortAnswer("Atomicity and Isolation"), new BigDecimal("5"), STANDARD);
        assertThat(pending.awardedMarks()).isNull();
        assertThat(pending.outcome()).isEqualTo(AnswerOutcome.PENDING);
        assertThat(pending.gradingSource()).isEqualTo(GradingSource.MANUAL);
        assertThat(pending.manualRequired()).isTrue();

        SnapshotGradingAdapter.AdaptedGrade unanswered =
                adapter.grade(snapshot, new AnswerPayload.ShortAnswer("  "), new BigDecimal("5"), STANDARD);
        assertThat(unanswered.awardedMarks()).isEqualByComparingTo("0.00");
        assertThat(unanswered.outcome()).isEqualTo(AnswerOutcome.UNANSWERED);
        assertThat(unanswered.gradingSource()).isEqualTo(GradingSource.AUTO);
        assertThat(unanswered.manualRequired()).isFalse();
    }

    @Test
    void rejectsTypeMismatchInvalidNumericAndMalformedSnapshots() {
        QuestionSnapshot mcq = mcqSnapshot();

        assertThatThrownBy(
                        () -> adapter.grade(mcq, new AnswerPayload.ShortAnswer("wrong type"), BigDecimal.ONE, STANDARD))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> adapter.grade(mcq, new AnswerPayload.McqAnswer(11L), BigDecimal.ZERO, STANDARD))
                .isInstanceOf(IllegalArgumentException.class);

        QuestionSnapshot numeric = new QuestionSnapshot(
                3L,
                QuestionType.NUMERIC,
                Difficulty.EASY,
                "2+2?",
                null,
                List.of(),
                new BigDecimal("4"),
                BigDecimal.ZERO,
                null);
        assertThatThrownBy(() -> adapter.grade(
                        numeric, new AnswerPayload.NumericAnswer("not-a-number"), BigDecimal.ONE, STANDARD))
                .isInstanceOf(IllegalArgumentException.class);

        QuestionSnapshot noOptions = new QuestionSnapshot(
                5L, QuestionType.MCQ, Difficulty.EASY, "Broken", null, List.of(), null, null, null);
        assertThatThrownBy(() -> adapter.grade(noOptions, new AnswerPayload.McqAnswer(1L), BigDecimal.ONE, STANDARD))
                .isInstanceOf(IllegalStateException.class);

        QuestionSnapshot twoCorrectMcq = new QuestionSnapshot(
                6L,
                QuestionType.MCQ,
                Difficulty.EASY,
                "Broken MCQ",
                null,
                List.of(new OptionSnapshot(1L, "A", true), new OptionSnapshot(2L, "B", true)),
                null,
                null,
                null);
        assertThatThrownBy(
                        () -> adapter.grade(twoCorrectMcq, new AnswerPayload.McqAnswer(1L), BigDecimal.ONE, STANDARD))
                .isInstanceOf(IllegalStateException.class);

        QuestionSnapshot zeroCorrectMcq = new QuestionSnapshot(
                7L,
                QuestionType.MCQ,
                Difficulty.EASY,
                "Broken MCQ",
                null,
                List.of(new OptionSnapshot(1L, "A", false)),
                null,
                null,
                null);
        assertThatThrownBy(
                        () -> adapter.grade(zeroCorrectMcq, new AnswerPayload.McqAnswer(1L), BigDecimal.ONE, STANDARD))
                .isInstanceOf(IllegalStateException.class);
    }

    private static QuestionSnapshot mcqSnapshot() {
        return new QuestionSnapshot(
                1L,
                QuestionType.MCQ,
                Difficulty.EASY,
                "2 + 2?",
                null,
                List.of(new OptionSnapshot(11L, "4", true), new OptionSnapshot(12L, "5", false)),
                null,
                null,
                null);
    }
}
