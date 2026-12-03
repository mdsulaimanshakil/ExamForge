package com.examforge.grading.engine;

import java.math.BigDecimal;
import java.util.Objects;

/** Deterministic grading result for a single question. */
public record QuestionScore(BigDecimal awardedMarks, ScoreOutcome outcome, boolean manualRequired) {

    public QuestionScore {
        Objects.requireNonNull(outcome, "outcome must not be null");
    }
}
