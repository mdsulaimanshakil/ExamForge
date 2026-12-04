package com.examforge.analytics.math;

import java.math.BigDecimal;
import java.util.Objects;

/** Single histogram bucket for percentage score distribution. */
public record ScoreBin(BigDecimal lowerBound, BigDecimal upperBound, boolean upperInclusive, int count) {

    public ScoreBin {
        Objects.requireNonNull(lowerBound, "lowerBound must not be null");
        Objects.requireNonNull(upperBound, "upperBound must not be null");
        if (count < 0) {
            throw new IllegalArgumentException("count must not be negative");
        }
    }
}
