package com.examforge.exam;

import com.examforge.common.exception.FieldViolation;
import java.math.BigDecimal;
import java.util.List;

/**
 * GoF Singleton (Bill Pugh initialization-on-demand holder) centralizing platform-wide exam rule
 * invariants shared across exam and attempt validation.
 */
public final class ExamRulesRegistry {

    public static final int MIN_DURATION_MINUTES = 1;
    public static final int MAX_DURATION_MINUTES = 600;
    public static final int MIN_ATTEMPTS = 1;
    public static final int MAX_ATTEMPTS = 10;
    public static final BigDecimal MIN_NEGATIVE_RATIO = BigDecimal.ZERO;
    public static final BigDecimal MAX_NEGATIVE_RATIO = BigDecimal.ONE;
    public static final int MAX_AUTOSAVE_BATCH = 50;

    private ExamRulesRegistry() {}

    private static final class Holder {
        private static final ExamRulesRegistry INSTANCE = new ExamRulesRegistry();
    }

    public static ExamRulesRegistry getInstance() {
        return Holder.INSTANCE;
    }

    public void validateDuration(Integer durationMinutes, List<FieldViolation> violations) {
        if (durationMinutes != null
                && (durationMinutes < MIN_DURATION_MINUTES || durationMinutes > MAX_DURATION_MINUTES)) {
            violations.add(new FieldViolation(
                    "durationMinutes",
                    "durationMinutes must be between " + MIN_DURATION_MINUTES + " and " + MAX_DURATION_MINUTES));
        }
    }

    public void validateMaxAttempts(int maxAttempts, List<FieldViolation> violations) {
        if (maxAttempts < MIN_ATTEMPTS || maxAttempts > MAX_ATTEMPTS) {
            violations.add(new FieldViolation(
                    "maxAttempts", "maxAttempts must be between " + MIN_ATTEMPTS + " and " + MAX_ATTEMPTS));
        }
    }

    public void validateNegativeRatio(BigDecimal ratio, List<FieldViolation> violations) {
        if (ratio != null && (ratio.compareTo(MIN_NEGATIVE_RATIO) < 0 || ratio.compareTo(MAX_NEGATIVE_RATIO) > 0)) {
            violations.add(new FieldViolation("negativeMarkRatio", "negativeMarkRatio must be between 0 and 1"));
        }
    }
}
