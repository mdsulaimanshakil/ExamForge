package com.examforge.analytics.math;

import java.math.BigDecimal;
import java.util.Objects;

/** Single student's exam total score paired with their performance on one question. */
public record StudentItemPoint(BigDecimal studentTotalScore, boolean attempted, boolean correct) {

    public StudentItemPoint {
        Objects.requireNonNull(studentTotalScore, "studentTotalScore must not be null");
    }
}
