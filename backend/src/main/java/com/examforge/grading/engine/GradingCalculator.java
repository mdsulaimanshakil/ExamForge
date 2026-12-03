package com.examforge.grading.engine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Pure, stateless, deterministic scoring engine for all ExamForge question types.
 *
 * <p>All arithmetic uses {@link BigDecimal} with scale {@code 2} and {@link RoundingMode#HALF_UP}.
 */
public final class GradingCalculator {

    private static final int SCALE = 2;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE, ROUNDING);
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    private GradingCalculator() {}

    public static QuestionScore gradeMcq(
            Long correctOptionId, Long selectedOptionId, BigDecimal maxMarks, ScoringRules rules) {
        Objects.requireNonNull(correctOptionId, "correctOptionId must not be null");
        validateMarksAndRules(maxMarks, rules);

        if (selectedOptionId == null) {
            return new QuestionScore(ZERO, ScoreOutcome.UNANSWERED, false);
        }
        if (correctOptionId.equals(selectedOptionId)) {
            return new QuestionScore(scale(maxMarks), ScoreOutcome.CORRECT, false);
        }
        return wrongScore(maxMarks, rules);
    }

    public static QuestionScore gradeMultiSelect(
            Set<Long> correctIds, Set<Long> selectedIds, BigDecimal maxMarks, ScoringRules rules) {
        if (correctIds == null || correctIds.isEmpty()) {
            throw new IllegalArgumentException("correctIds must not be null or empty");
        }
        validateMarksAndRules(maxMarks, rules);

        if (selectedIds == null || selectedIds.isEmpty()) {
            return new QuestionScore(ZERO, ScoreOutcome.UNANSWERED, false);
        }
        if (selectedIds.equals(correctIds)) {
            return new QuestionScore(scale(maxMarks), ScoreOutcome.CORRECT, false);
        }
        if (!rules.partialMultiSelect()) {
            return wrongScore(maxMarks, rules);
        }

        int correctSelected = 0;
        for (Long id : selectedIds) {
            if (correctIds.contains(id)) {
                correctSelected++;
            }
        }
        int wrongSelected = selectedIds.size() - correctSelected;
        int netCorrect = correctSelected - wrongSelected;

        if (netCorrect <= 0) {
            return wrongScore(maxMarks, rules);
        }

        BigDecimal raw = maxMarks.multiply(BigDecimal.valueOf(netCorrect))
                .divide(BigDecimal.valueOf(correctIds.size()), SCALE, ROUNDING);

        if (raw.compareTo(BigDecimal.ZERO) <= 0) {
            return wrongScore(maxMarks, rules);
        }
        return new QuestionScore(raw, ScoreOutcome.PARTIAL, false);
    }

    public static QuestionScore gradeNumeric(
            BigDecimal expected, BigDecimal tolerance, BigDecimal submitted, BigDecimal maxMarks, ScoringRules rules) {
        Objects.requireNonNull(expected, "expected must not be null");
        if (tolerance != null && tolerance.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("tolerance must not be negative");
        }
        validateMarksAndRules(maxMarks, rules);

        if (submitted == null) {
            return new QuestionScore(ZERO, ScoreOutcome.UNANSWERED, false);
        }

        BigDecimal effectiveTolerance = tolerance != null ? tolerance : BigDecimal.ZERO;
        BigDecimal difference = submitted.subtract(expected).abs();
        if (difference.compareTo(effectiveTolerance) <= 0) {
            return new QuestionScore(scale(maxMarks), ScoreOutcome.CORRECT, false);
        }
        return wrongScore(maxMarks, rules);
    }

    public static QuestionScore gradeShortAnswer(String text) {
        if (text == null || text.isBlank()) {
            return new QuestionScore(ZERO, ScoreOutcome.UNANSWERED, false);
        }
        return new QuestionScore(null, ScoreOutcome.PENDING, true);
    }

    public static TotalScore computeTotals(
            List<BigDecimal> awardedMarksList, BigDecimal totalMarks, BigDecimal passingMarks) {
        if (totalMarks == null || totalMarks.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("totalMarks must not be null or negative");
        }
        if (passingMarks == null || passingMarks.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("passingMarks must not be null or negative");
        }

        BigDecimal sum = BigDecimal.ZERO;
        if (awardedMarksList != null) {
            for (BigDecimal marks : awardedMarksList) {
                if (marks != null) {
                    sum = sum.add(marks);
                }
            }
        }

        BigDecimal score = sum.compareTo(BigDecimal.ZERO) < 0 ? ZERO : scale(sum);
        BigDecimal percentage = totalMarks.compareTo(BigDecimal.ZERO) > 0
                ? score.multiply(ONE_HUNDRED).divide(totalMarks, SCALE, ROUNDING)
                : ZERO;
        boolean passed = score.compareTo(passingMarks) >= 0;

        return new TotalScore(score, percentage, passed);
    }

    private static QuestionScore wrongScore(BigDecimal maxMarks, ScoringRules rules) {
        if (!rules.negativeMarkingEnabled()) {
            return new QuestionScore(ZERO, ScoreOutcome.INCORRECT, false);
        }
        BigDecimal penalty = scale(maxMarks.multiply(rules.negativeMarkRatio()).negate());
        if (penalty.compareTo(BigDecimal.ZERO) == 0) {
            penalty = ZERO;
        }
        return new QuestionScore(penalty, ScoreOutcome.INCORRECT, false);
    }

    private static void validateMarksAndRules(BigDecimal maxMarks, ScoringRules rules) {
        if (maxMarks == null || maxMarks.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("maxMarks must be positive");
        }
        Objects.requireNonNull(rules, "rules must not be null");
    }

    private static BigDecimal scale(BigDecimal value) {
        return value.setScale(SCALE, ROUNDING);
    }
}
