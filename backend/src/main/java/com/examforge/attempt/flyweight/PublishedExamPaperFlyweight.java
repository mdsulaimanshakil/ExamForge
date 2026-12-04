package com.examforge.attempt.flyweight;

import com.examforge.grading.QuestionSnapshot;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/**
 * GoF Flyweight holding immutable intrinsic state of a published exam paper shared across all
 * concurrent student attempts. Extrinsic per-student state ({@code attemptId}, {@code studentId},
 * {@code shuffleSeed}, {@code questionOrder}, answers) remains outside this flyweight.
 */
public record PublishedExamPaperFlyweight(
        Long examId,
        Instant publishedAt,
        Map<Long, QuestionSnapshot> snapshotsByExamQuestionId,
        Map<Long, BigDecimal> marksByExamQuestionId) {

    public PublishedExamPaperFlyweight {
        snapshotsByExamQuestionId = Map.copyOf(snapshotsByExamQuestionId);
        marksByExamQuestionId = Map.copyOf(marksByExamQuestionId);
    }
}
