package com.examforge.attempt;

import static org.assertj.core.api.Assertions.assertThat;

import com.examforge.attempt.service.AttemptStartService;
import com.examforge.attempt.shuffle.DeterministicSeedShuffleStrategy;
import com.examforge.attempt.shuffle.NoOpShuffleStrategy;
import com.examforge.attempt.shuffle.ShuffleStrategy;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class ShuffleAndDeadlineTest {

    @Test
    void deadlineClampedToWindowEndWhenRemainingTimeShorterThanDuration() {
        // ATT-02: 10 min before window end, 60 min duration -> deadlineAt = windowEnd
        Instant startedAt = Instant.parse("2026-12-01T10:50:00Z");
        Instant windowEnd = Instant.parse("2026-12-01T11:00:00Z");
        assertThat(AttemptStartService.computeDeadline(startedAt, 60, windowEnd))
                .isEqualTo(windowEnd);

        // ATT-01: plenty of window left -> deadlineAt = startedAt + duration
        Instant plentyWindowEnd = Instant.parse("2026-12-01T13:00:00Z");
        assertThat(AttemptStartService.computeDeadline(startedAt, 60, plentyWindowEnd))
                .isEqualTo(Instant.parse("2026-12-01T11:50:00Z"));
    }

    @Test
    void deterministicShuffleRepeatsIdenticallyAndNoOpPreservesOrder() {
        List<Long> original = List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L);

        // ATT-09: same seed -> identical order
        ShuffleStrategy deterministic = new DeterministicSeedShuffleStrategy();
        List<Long> run1 = deterministic.order(original, 123456789L);
        List<Long> run2 = deterministic.order(original, 123456789L);
        assertThat(run1).isEqualTo(run2);
        assertThat(run1).containsExactlyInAnyOrderElementsOf(original);
        assertThat(run1).isNotEqualTo(original);

        // ATT-10: shuffle disabled -> exact original order
        ShuffleStrategy noOp = new NoOpShuffleStrategy();
        assertThat(noOp.order(original, 123456789L)).containsExactlyElementsOf(original);
    }
}
