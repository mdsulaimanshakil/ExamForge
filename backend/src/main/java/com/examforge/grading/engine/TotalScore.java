package com.examforge.grading.engine;

import java.math.BigDecimal;
import java.util.Objects;

/** Aggregate attempt score, percentage, and pass/fail determination. */
public record TotalScore(BigDecimal score, BigDecimal percentage, boolean passed) {

    public TotalScore {
        Objects.requireNonNull(score, "score must not be null");
        Objects.requireNonNull(percentage, "percentage must not be null");
    }
}
