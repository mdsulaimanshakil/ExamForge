package com.examforge.grading.engine;

import java.math.BigDecimal;

/** Immutable per-exam scoring configuration passed into {@link GradingCalculator}. */
public record ScoringRules(boolean negativeMarkingEnabled, BigDecimal negativeMarkRatio, boolean partialMultiSelect) {

    public ScoringRules {
        if (negativeMarkRatio == null) {
            throw new IllegalArgumentException("negativeMarkRatio must not be null");
        }
        if (negativeMarkRatio.compareTo(BigDecimal.ZERO) < 0 || negativeMarkRatio.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("negativeMarkRatio must be between 0 and 1");
        }
    }
}
