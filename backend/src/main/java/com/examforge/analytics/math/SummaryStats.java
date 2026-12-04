package com.examforge.analytics.math;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/** Aggregate descriptive statistics for a collection of scores. */
public record SummaryStats(
        BigDecimal average, BigDecimal median, BigDecimal highest, BigDecimal lowest, BigDecimal stdDev) {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    public SummaryStats {
        Objects.requireNonNull(average, "average must not be null");
        Objects.requireNonNull(median, "median must not be null");
        Objects.requireNonNull(highest, "highest must not be null");
        Objects.requireNonNull(lowest, "lowest must not be null");
        Objects.requireNonNull(stdDev, "stdDev must not be null");
    }

    public static SummaryStats empty() {
        return new SummaryStats(ZERO, ZERO, ZERO, ZERO, ZERO);
    }
}
