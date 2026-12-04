package com.examforge.exam.service;

import com.examforge.exam.Exam;
import com.examforge.exam.ExamAvailability;
import com.examforge.exam.ExamStatus;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** Derives UPCOMING / LIVE / ENDED availability for published exams using the injected {@link Clock}. */
@Component
public class ExamAvailabilityCalculator {

    private final Clock clock;

    public ExamAvailabilityCalculator(Clock clock) {
        this.clock = clock;
    }

    public ExamAvailability calculate(Exam exam) {
        return compute(exam.getStatus(), exam.getWindowStart(), exam.getWindowEnd(), clock.instant());
    }

    public static ExamAvailability compute(ExamStatus status, Instant windowStart, Instant windowEnd, Instant now) {
        if (status != ExamStatus.PUBLISHED || windowStart == null || windowEnd == null) {
            return null;
        }
        if (now.isBefore(windowStart)) {
            return ExamAvailability.UPCOMING;
        }
        if (now.isBefore(windowEnd)) {
            return ExamAvailability.LIVE;
        }
        return ExamAvailability.ENDED;
    }
}
