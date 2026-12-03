package com.examforge.analytics.math;

import java.math.BigDecimal;
import java.util.Objects;

/** Psychometric item-analysis metrics for a single exam question. */
public record ItemMetric(int attemptedCount, int correctCount, BigDecimal pValue, BigDecimal discrimination) {

    public ItemMetric {
        if (attemptedCount < 0) {
            throw new IllegalArgumentException("attemptedCount must not be negative");
        }
        if (correctCount < 0) {
            throw new IllegalArgumentException("correctCount must not be negative");
        }
        Objects.requireNonNull(pValue, "pValue must not be null");
        Objects.requireNonNull(discrimination, "discrimination must not be null");
    }
}
