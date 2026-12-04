package com.examforge.exam;

import static org.assertj.core.api.Assertions.assertThat;

import com.examforge.common.exception.FieldViolation;
import com.examforge.exam.service.ExamAvailabilityCalculator;
import com.examforge.support.MutableClock;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExamRulesAndAvailabilityTest {

    @Test
    void examRulesRegistryIsASingletonAndEnforcesBounds() {
        ExamRulesRegistry first = ExamRulesRegistry.getInstance();
        ExamRulesRegistry second = ExamRulesRegistry.getInstance();
        assertThat(first).isSameAs(second);

        List<FieldViolation> violations = new ArrayList<>();
        first.validateDuration(0, violations);
        first.validateDuration(601, violations);
        first.validateMaxAttempts(0, violations);
        first.validateMaxAttempts(11, violations);
        first.validateNegativeRatio(new BigDecimal("-0.1"), violations);
        first.validateNegativeRatio(new BigDecimal("1.5"), violations);
        assertThat(violations).hasSize(6);

        List<FieldViolation> valid = new ArrayList<>();
        first.validateDuration(60, valid);
        first.validateMaxAttempts(3, valid);
        first.validateNegativeRatio(new BigDecimal("0.25"), valid);
        assertThat(valid).isEmpty();
    }

    @Test
    void availabilityCalculatorTracksUpcomingLiveAndEndedWithClock() {
        Instant start = Instant.parse("2026-12-01T10:00:00Z");
        Instant end = Instant.parse("2026-12-01T12:00:00Z");
        MutableClock clock = new MutableClock(Instant.parse("2026-12-01T09:00:00Z"), ZoneOffset.UTC);
        ExamAvailabilityCalculator calculator = new ExamAvailabilityCalculator(clock);

        Exam exam = new Exam("Midterm", null, null, 1L, 1L);
        exam.setWindowStart(start);
        exam.setWindowEnd(end);

        // DRAFT has null availability
        assertThat(calculator.calculate(exam)).isNull();

        exam.setStatus(ExamStatus.PUBLISHED);
        assertThat(calculator.calculate(exam)).isEqualTo(ExamAvailability.UPCOMING);

        clock.advance(Duration.ofHours(1));
        assertThat(calculator.calculate(exam)).isEqualTo(ExamAvailability.LIVE);

        clock.advance(Duration.ofHours(2));
        assertThat(calculator.calculate(exam)).isEqualTo(ExamAvailability.ENDED);
    }
}
