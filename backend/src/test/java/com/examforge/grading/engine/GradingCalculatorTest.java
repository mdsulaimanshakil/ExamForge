package com.examforge.grading.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class GradingCalculatorTest {

    private static final ScoringRules STANDARD = new ScoringRules(false, BigDecimal.ZERO, false);
    private static final ScoringRules NEGATIVE_QUARTER = new ScoringRules(true, new BigDecimal("0.25"), false);
    private static final ScoringRules PARTIAL_NO_NEG = new ScoringRules(false, BigDecimal.ZERO, true);
    private static final ScoringRules PARTIAL_WITH_NEG = new ScoringRules(true, new BigDecimal("0.25"), true);

    @Test
    void grd01_mcqCorrectAwardsFullMarks() {
        QuestionScore score = GradingCalculator.gradeMcq(101L, 101L, new BigDecimal("2"), STANDARD);

        assertThat(score.awardedMarks()).isEqualByComparingTo("2.00");
        assertThat(score.awardedMarks().scale()).isEqualTo(2);
        assertThat(score.outcome()).isEqualTo(ScoreOutcome.CORRECT);
        assertThat(score.manualRequired()).isFalse();
    }

    @Test
    void grd02_mcqIncorrectWithoutNegativeMarkingAwardsZero() {
        QuestionScore score = GradingCalculator.gradeMcq(101L, 102L, new BigDecimal("2"), STANDARD);

        assertThat(score.awardedMarks()).isEqualByComparingTo("0.00");
        assertThat(score.outcome()).isEqualTo(ScoreOutcome.INCORRECT);
        assertThat(score.manualRequired()).isFalse();
    }

    @Test
    void grd03_mcqIncorrectWithNegativeMarkingDeductsRatio() {
        QuestionScore score = GradingCalculator.gradeMcq(101L, 102L, new BigDecimal("5"), NEGATIVE_QUARTER);

        assertThat(score.awardedMarks()).isEqualByComparingTo("-1.25");
        assertThat(score.outcome()).isEqualTo(ScoreOutcome.INCORRECT);
        assertThat(score.manualRequired()).isFalse();

        // Negative marking enabled with ratio 0 should normalize to positive 0.00 (never -0.00)
        ScoringRules zeroRatioNeg = new ScoringRules(true, BigDecimal.ZERO, false);
        QuestionScore zeroPenalty = GradingCalculator.gradeMcq(101L, 102L, new BigDecimal("5"), zeroRatioNeg);
        assertThat(zeroPenalty.awardedMarks()).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    void grd04_mcqUnansweredAwardsZeroEvenWithNegativeMarking() {
        QuestionScore score = GradingCalculator.gradeMcq(101L, null, new BigDecimal("4"), NEGATIVE_QUARTER);

        assertThat(score.awardedMarks()).isEqualByComparingTo("0.00");
        assertThat(score.outcome()).isEqualTo(ScoreOutcome.UNANSWERED);
        assertThat(score.manualRequired()).isFalse();
    }

    @Test
    void grd05_multiSelectAllOrNothingExactMatchAwardsFullMarks() {
        QuestionScore score =
                GradingCalculator.gradeMultiSelect(Set.of(1L, 2L), Set.of(2L, 1L), new BigDecimal("4"), STANDARD);

        assertThat(score.awardedMarks()).isEqualByComparingTo("4.00");
        assertThat(score.outcome()).isEqualTo(ScoreOutcome.CORRECT);
        assertThat(score.manualRequired()).isFalse();
    }

    @Test
    void grd06_multiSelectAllOrNothingMismatchIsIncorrect() {
        QuestionScore partialSelection =
                GradingCalculator.gradeMultiSelect(Set.of(1L, 2L), Set.of(1L), new BigDecimal("4"), NEGATIVE_QUARTER);

        assertThat(partialSelection.awardedMarks()).isEqualByComparingTo("-1.00");
        assertThat(partialSelection.outcome()).isEqualTo(ScoreOutcome.INCORRECT);

        QuestionScore extraSelection =
                GradingCalculator.gradeMultiSelect(Set.of(1L, 2L), Set.of(1L, 2L, 3L), new BigDecimal("4"), STANDARD);

        assertThat(extraSelection.awardedMarks()).isEqualByComparingTo("0.00");
        assertThat(extraSelection.outcome()).isEqualTo(ScoreOutcome.INCORRECT);
    }

    @Test
    void grd07_multiSelectPartialPositiveNetAwardsProportionalMarks() {
        // 3 correct options, student picks 2 correct and 0 wrong -> 4 * (2 - 0) / 3 = 2.67
        QuestionScore score = GradingCalculator.gradeMultiSelect(
                Set.of(1L, 2L, 3L), Set.of(1L, 2L), new BigDecimal("4"), PARTIAL_NO_NEG);

        assertThat(score.awardedMarks()).isEqualByComparingTo("2.67");
        assertThat(score.outcome()).isEqualTo(ScoreOutcome.PARTIAL);
        assertThat(score.manualRequired()).isFalse();

        // 3 correct options, student picks 2 correct and 1 wrong -> 6 * (2 - 1) / 3 = 2.00
        QuestionScore netOne = GradingCalculator.gradeMultiSelect(
                Set.of(1L, 2L, 3L), Set.of(1L, 2L, 4L), new BigDecimal("6"), PARTIAL_WITH_NEG);

        assertThat(netOne.awardedMarks()).isEqualByComparingTo("2.00");
        assertThat(netOne.outcome()).isEqualTo(ScoreOutcome.PARTIAL);
    }

    @Test
    void grd08_multiSelectPartialZeroOrNegativeNetTreatedAsIncorrect() {
        // 1 correct and 1 wrong -> net 0 -> treated as wrong
        QuestionScore netZero = GradingCalculator.gradeMultiSelect(
                Set.of(1L, 2L), Set.of(1L, 3L), new BigDecimal("4"), PARTIAL_WITH_NEG);

        assertThat(netZero.awardedMarks()).isEqualByComparingTo("-1.00");
        assertThat(netZero.outcome()).isEqualTo(ScoreOutcome.INCORRECT);

        // 0 correct and 2 wrong -> net -2 -> treated as wrong
        QuestionScore netNegative =
                GradingCalculator.gradeMultiSelect(Set.of(1L, 2L), Set.of(3L, 4L), new BigDecimal("4"), PARTIAL_NO_NEG);

        assertThat(netNegative.awardedMarks()).isEqualByComparingTo("0.00");
        assertThat(netNegative.outcome()).isEqualTo(ScoreOutcome.INCORRECT);

        // Positive net but rounds down to 0.00 -> treated as wrong
        QuestionScore roundsToZero = GradingCalculator.gradeMultiSelect(
                Set.of(1L, 2L, 3L), Set.of(1L), new BigDecimal("0.01"), PARTIAL_NO_NEG);

        assertThat(roundsToZero.awardedMarks()).isEqualByComparingTo("0.00");
        assertThat(roundsToZero.outcome()).isEqualTo(ScoreOutcome.INCORRECT);
    }

    @Test
    void grd09_multiSelectUnansweredReturnsZeroUnanswered() {
        QuestionScore nullSel =
                GradingCalculator.gradeMultiSelect(Set.of(1L, 2L), null, new BigDecimal("4"), PARTIAL_WITH_NEG);
        QuestionScore emptySel =
                GradingCalculator.gradeMultiSelect(Set.of(1L, 2L), Set.of(), new BigDecimal("4"), PARTIAL_WITH_NEG);

        assertThat(nullSel.awardedMarks()).isEqualByComparingTo("0.00");
        assertThat(nullSel.outcome()).isEqualTo(ScoreOutcome.UNANSWERED);
        assertThat(emptySel.awardedMarks()).isEqualByComparingTo("0.00");
        assertThat(emptySel.outcome()).isEqualTo(ScoreOutcome.UNANSWERED);
    }

    @Test
    void grd10_numericExactMatchIgnoresTrailingZeros() {
        QuestionScore score = GradingCalculator.gradeNumeric(
                new BigDecimal("3.1"), null, new BigDecimal("3.10"), new BigDecimal("3"), STANDARD);

        assertThat(score.awardedMarks()).isEqualByComparingTo("3.00");
        assertThat(score.outcome()).isEqualTo(ScoreOutcome.CORRECT);
        assertThat(score.manualRequired()).isFalse();
    }

    @Test
    void grd11_numericToleranceIsInclusiveAndUnansweredIsZero() {
        QuestionScore onUpperBoundary = GradingCalculator.gradeNumeric(
                new BigDecimal("10.00"),
                new BigDecimal("0.05"),
                new BigDecimal("10.05"),
                new BigDecimal("2"),
                NEGATIVE_QUARTER);
        assertThat(onUpperBoundary.awardedMarks()).isEqualByComparingTo("2.00");
        assertThat(onUpperBoundary.outcome()).isEqualTo(ScoreOutcome.CORRECT);

        QuestionScore onLowerBoundary = GradingCalculator.gradeNumeric(
                new BigDecimal("10.00"),
                new BigDecimal("0.05"),
                new BigDecimal("9.95"),
                new BigDecimal("2"),
                NEGATIVE_QUARTER);
        assertThat(onLowerBoundary.awardedMarks()).isEqualByComparingTo("2.00");
        assertThat(onLowerBoundary.outcome()).isEqualTo(ScoreOutcome.CORRECT);

        QuestionScore outsideBoundary = GradingCalculator.gradeNumeric(
                new BigDecimal("10.00"),
                new BigDecimal("0.05"),
                new BigDecimal("10.051"),
                new BigDecimal("2"),
                NEGATIVE_QUARTER);
        assertThat(outsideBoundary.awardedMarks()).isEqualByComparingTo("-0.50");
        assertThat(outsideBoundary.outcome()).isEqualTo(ScoreOutcome.INCORRECT);

        QuestionScore unanswered = GradingCalculator.gradeNumeric(
                new BigDecimal("10.00"), new BigDecimal("0.05"), null, new BigDecimal("2"), NEGATIVE_QUARTER);
        assertThat(unanswered.awardedMarks()).isEqualByComparingTo("0.00");
        assertThat(unanswered.outcome()).isEqualTo(ScoreOutcome.UNANSWERED);
    }

    @Test
    void grd12_shortAnswerHandlesPendingAndUnanswered() {
        QuestionScore answered = GradingCalculator.gradeShortAnswer("Polymorphism allows...");
        assertThat(answered.awardedMarks()).isNull();
        assertThat(answered.outcome()).isEqualTo(ScoreOutcome.PENDING);
        assertThat(answered.manualRequired()).isTrue();

        QuestionScore blank = GradingCalculator.gradeShortAnswer("   \t\n ");
        assertThat(blank.awardedMarks()).isEqualByComparingTo("0.00");
        assertThat(blank.outcome()).isEqualTo(ScoreOutcome.UNANSWERED);
        assertThat(blank.manualRequired()).isFalse();

        QuestionScore nullText = GradingCalculator.gradeShortAnswer(null);
        assertThat(nullText.awardedMarks()).isEqualByComparingTo("0.00");
        assertThat(nullText.outcome()).isEqualTo(ScoreOutcome.UNANSWERED);
        assertThat(nullText.manualRequired()).isFalse();
    }

    @Test
    void grd13_computeTotalsFloorsAtZeroAndComputesPercentageAndPassStatus() {
        TotalScore floored = GradingCalculator.computeTotals(
                List.of(new BigDecimal("-1.25"), new BigDecimal("-0.50")), new BigDecimal("10"), new BigDecimal("4"));
        assertThat(floored.score()).isEqualByComparingTo("0.00");
        assertThat(floored.percentage()).isEqualByComparingTo("0.00");
        assertThat(floored.passed()).isFalse();

        // Null pending marks are skipped; exact passing boundary passes
        List<BigDecimal> withPending = new ArrayList<>();
        withPending.add(new BigDecimal("2.50"));
        withPending.add(null);
        withPending.add(new BigDecimal("1.50"));

        TotalScore boundaryPass =
                GradingCalculator.computeTotals(withPending, new BigDecimal("6"), new BigDecimal("4.00"));
        assertThat(boundaryPass.score()).isEqualByComparingTo("4.00");
        assertThat(boundaryPass.percentage()).isEqualByComparingTo("66.67");
        assertThat(boundaryPass.passed()).isTrue();

        // Null list and zero totalMarks are handled safely
        TotalScore zeroTotal = GradingCalculator.computeTotals(null, BigDecimal.ZERO, BigDecimal.ZERO);
        assertThat(zeroTotal.score()).isEqualByComparingTo("0.00");
        assertThat(zeroTotal.percentage()).isEqualByComparingTo("0.00");
        assertThat(zeroTotal.passed()).isTrue();
    }

    @Test
    void grd16_propertyInvariantScoreAlwaysBetweenZeroAndTotalMarksAcross1000RandomSets() {
        Random random = new Random(20260401L);

        for (int trial = 0; trial < 1_000; trial++) {
            boolean negEnabled = random.nextBoolean();
            BigDecimal negRatio = BigDecimal.valueOf(random.nextInt(101), 2);
            boolean partial = random.nextBoolean();
            ScoringRules rules = new ScoringRules(negEnabled, negRatio, partial);

            int questionCount = 1 + random.nextInt(25);
            List<BigDecimal> awarded = new ArrayList<>(questionCount);
            BigDecimal totalMarks = BigDecimal.ZERO;

            for (int q = 0; q < questionCount; q++) {
                BigDecimal maxMarks = BigDecimal.valueOf(50 + random.nextInt(951), 2); // 0.50 .. 10.00
                totalMarks = totalMarks.add(maxMarks);
                int type = random.nextInt(4);
                QuestionScore qs = switch (type) {
                    case 0 -> {
                        Long selected = random.nextInt(5) == 0 ? null : (long) (1 + random.nextInt(4));
                        yield GradingCalculator.gradeMcq(1L, selected, maxMarks, rules);
                    }
                    case 1 -> {
                        Set<Long> correct = Set.of(1L, 2L, 3L);
                        Set<Long> selected = new HashSet<>();
                        for (long opt = 1; opt <= 5; opt++) {
                            if (random.nextBoolean()) {
                                selected.add(opt);
                            }
                        }
                        yield GradingCalculator.gradeMultiSelect(correct, selected, maxMarks, rules);
                    }
                    case 2 -> {
                        BigDecimal expected = BigDecimal.valueOf(random.nextInt(1000) - 500, 2);
                        BigDecimal tol = BigDecimal.valueOf(random.nextInt(50), 2);
                        BigDecimal submitted = random.nextInt(5) == 0
                                ? null
                                : expected.add(BigDecimal.valueOf(random.nextInt(200) - 100, 2));
                        yield GradingCalculator.gradeNumeric(expected, tol, submitted, maxMarks, rules);
                    }
                    default -> {
                        String text = random.nextBoolean() ? "student answer" : "";
                        yield GradingCalculator.gradeShortAnswer(text);
                    }
                };

                if (qs.awardedMarks() != null) {
                    assertThat(qs.awardedMarks()).isLessThanOrEqualTo(maxMarks);
                }
                awarded.add(qs.awardedMarks());
            }

            BigDecimal passingMarks =
                    totalMarks.multiply(new BigDecimal("0.40")).setScale(2, java.math.RoundingMode.HALF_UP);
            TotalScore total = GradingCalculator.computeTotals(awarded, totalMarks, passingMarks);

            assertThat(total.score()).isGreaterThanOrEqualTo(BigDecimal.ZERO);
            assertThat(total.score()).isLessThanOrEqualTo(totalMarks);
            assertThat(total.percentage()).isGreaterThanOrEqualTo(BigDecimal.ZERO);
            assertThat(total.percentage()).isLessThanOrEqualTo(new BigDecimal("100.00"));
        }
    }

    @Test
    void validatesScoringRulesAndCalculatorArguments() {
        assertThatThrownBy(() -> new ScoringRules(true, null, false)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ScoringRules(true, new BigDecimal("-0.01"), false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ScoringRules(true, new BigDecimal("1.01"), false))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> GradingCalculator.gradeMcq(null, 1L, BigDecimal.ONE, STANDARD))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> GradingCalculator.gradeMcq(1L, 1L, BigDecimal.ZERO, STANDARD))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GradingCalculator.gradeMcq(1L, 1L, null, STANDARD))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GradingCalculator.gradeMcq(1L, 1L, BigDecimal.ONE, null))
                .isInstanceOf(NullPointerException.class);

        assertThatThrownBy(() -> GradingCalculator.gradeMultiSelect(
                        Collections.emptySet(), Set.of(1L), BigDecimal.ONE, STANDARD))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GradingCalculator.gradeMultiSelect(null, Set.of(1L), BigDecimal.ONE, STANDARD))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> GradingCalculator.gradeNumeric(
                        BigDecimal.ONE, new BigDecimal("-0.1"), BigDecimal.ONE, BigDecimal.ONE, STANDARD))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> GradingCalculator.computeTotals(List.of(), new BigDecimal("-1"), BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GradingCalculator.computeTotals(List.of(), BigDecimal.TEN, new BigDecimal("-1")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
