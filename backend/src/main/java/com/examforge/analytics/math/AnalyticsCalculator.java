package com.examforge.analytics.math;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Pure, stateless {@link BigDecimal} statistical, histogram, and item-analysis calculations.
 *
 * <p>All returned {@link BigDecimal} values use scale {@code 2} and {@link RoundingMode#HALF_UP}.
 */
public final class AnalyticsCalculator {

    private static final int SCALE = 2;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;
    private static final MathContext HIGH_PRECISION = MathContext.DECIMAL128;
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE, ROUNDING);
    private static final BigDecimal TWO = new BigDecimal("2");
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final int MIN_STUDENTS_FOR_DISCRIMINATION = 4;

    private AnalyticsCalculator() {}

    public static SummaryStats summarize(List<BigDecimal> scores) {
        if (scores == null || scores.isEmpty()) {
            return SummaryStats.empty();
        }

        List<BigDecimal> sorted =
                scores.stream().filter(Objects::nonNull).sorted().toList();
        if (sorted.isEmpty()) {
            return SummaryStats.empty();
        }

        int n = sorted.size();
        BigDecimal count = BigDecimal.valueOf(n);

        BigDecimal sum = BigDecimal.ZERO;
        for (BigDecimal score : sorted) {
            sum = sum.add(score);
        }

        BigDecimal exactMean = sum.divide(count, HIGH_PRECISION);
        BigDecimal average = scale(exactMean);
        BigDecimal lowest = scale(sorted.get(0));
        BigDecimal highest = scale(sorted.get(n - 1));

        BigDecimal median;
        if (n % 2 == 1) {
            median = scale(sorted.get(n / 2));
        } else {
            median = sorted.get(n / 2 - 1).add(sorted.get(n / 2)).divide(TWO, SCALE, ROUNDING);
        }

        BigDecimal sumSquaredDiffs = BigDecimal.ZERO;
        for (BigDecimal score : sorted) {
            BigDecimal diff = score.subtract(exactMean, HIGH_PRECISION);
            sumSquaredDiffs = sumSquaredDiffs.add(diff.multiply(diff, HIGH_PRECISION), HIGH_PRECISION);
        }
        BigDecimal variance = sumSquaredDiffs.divide(count, HIGH_PRECISION);
        BigDecimal stdDev = scale(variance.sqrt(HIGH_PRECISION));

        return new SummaryStats(average, median, highest, lowest, stdDev);
    }

    public static List<ScoreBin> scoreDistribution(List<BigDecimal> percentages, int bins) {
        if (bins < 1) {
            throw new IllegalArgumentException("bins must be at least 1");
        }

        int[] counts = new int[bins];
        BigDecimal binCount = BigDecimal.valueOf(bins);

        if (percentages != null) {
            for (BigDecimal percentage : percentages) {
                if (percentage == null) {
                    continue;
                }
                int index;
                if (percentage.compareTo(BigDecimal.ZERO) <= 0) {
                    index = 0;
                } else if (percentage.compareTo(ONE_HUNDRED) >= 0) {
                    index = bins - 1;
                } else {
                    index = percentage
                            .multiply(binCount)
                            .divide(ONE_HUNDRED, 0, RoundingMode.FLOOR)
                            .intValue();
                    if (index >= bins) {
                        index = bins - 1;
                    }
                }
                counts[index]++;
            }
        }

        List<ScoreBin> result = new ArrayList<>(bins);
        for (int i = 0; i < bins; i++) {
            BigDecimal lower = ONE_HUNDRED.multiply(BigDecimal.valueOf(i)).divide(binCount, SCALE, ROUNDING);
            BigDecimal upper = ONE_HUNDRED.multiply(BigDecimal.valueOf(i + 1)).divide(binCount, SCALE, ROUNDING);
            boolean upperInclusive = (i == bins - 1);
            result.add(new ScoreBin(lower, upper, upperInclusive, counts[i]));
        }
        return List.copyOf(result);
    }

    public static ItemMetric itemAnalysis(List<StudentItemPoint> points) {
        if (points == null || points.isEmpty()) {
            return new ItemMetric(0, 0, ZERO, ZERO);
        }

        List<StudentItemPoint> validPoints =
                points.stream().filter(Objects::nonNull).toList();
        if (validPoints.isEmpty()) {
            return new ItemMetric(0, 0, ZERO, ZERO);
        }

        int attemptedCount = 0;
        int correctCount = 0;
        for (StudentItemPoint point : validPoints) {
            if (point.attempted()) {
                attemptedCount++;
                if (point.correct()) {
                    correctCount++;
                }
            }
        }

        BigDecimal pValue = attemptedCount == 0
                ? ZERO
                : BigDecimal.valueOf(correctCount).divide(BigDecimal.valueOf(attemptedCount), SCALE, ROUNDING);

        int n = validPoints.size();
        if (n < MIN_STUDENTS_FOR_DISCRIMINATION) {
            return new ItemMetric(attemptedCount, correctCount, pValue, ZERO);
        }

        List<StudentItemPoint> sortedDesc = validPoints.stream()
                .sorted(Comparator.comparing(StudentItemPoint::studentTotalScore)
                        .reversed())
                .toList();

        int groupSize = Math.max(1, (int) Math.round(n * 0.27));
        BigDecimal groupSizeBd = BigDecimal.valueOf(groupSize);

        int topCorrect = 0;
        for (int i = 0; i < groupSize; i++) {
            StudentItemPoint point = sortedDesc.get(i);
            if (point.attempted() && point.correct()) {
                topCorrect++;
            }
        }

        int bottomCorrect = 0;
        for (int i = n - groupSize; i < n; i++) {
            StudentItemPoint point = sortedDesc.get(i);
            if (point.attempted() && point.correct()) {
                bottomCorrect++;
            }
        }

        BigDecimal pTop = BigDecimal.valueOf(topCorrect).divide(groupSizeBd, HIGH_PRECISION);
        BigDecimal pBottom = BigDecimal.valueOf(bottomCorrect).divide(groupSizeBd, HIGH_PRECISION);
        BigDecimal discrimination = scale(pTop.subtract(pBottom, HIGH_PRECISION));
        if (discrimination.compareTo(BigDecimal.ZERO) == 0) {
            discrimination = ZERO;
        }

        return new ItemMetric(attemptedCount, correctCount, pValue, discrimination);
    }

    private static BigDecimal scale(BigDecimal value) {
        return value.setScale(SCALE, ROUNDING);
    }
}
