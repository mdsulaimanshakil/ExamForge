package com.examforge.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.examforge.attempt.service.AttemptDeadlineSweeper;
import com.examforge.attempt.service.AttemptDeadlineSweeper.SweepResult;
import com.examforge.attempt.service.AttemptFinalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

class AttemptDeadlineSweeperTest {

    @Test
    void isolatesPerAttemptFailuresAndCountsSweptAlreadyFinalizedAndErrors() {
        ExamAttemptRepository repo = mock(ExamAttemptRepository.class);
        AttemptFinalizer finalizer = mock(AttemptFinalizer.class);
        AttemptProperties props = new AttemptProperties(5, Duration.ofSeconds(15), 50);
        Clock fixed = Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);

        when(repo.findExpiredInProgressIds(eq(Instant.parse("2026-12-01T11:59:55Z")), any(Pageable.class)))
                .thenReturn(List.of(101L, 102L, 103L, 104L));
        when(finalizer.finalizeExpiredInNewTx(101L)).thenReturn(true);
        when(finalizer.finalizeExpiredInNewTx(102L)).thenThrow(new IllegalStateException("locked row"));
        when(finalizer.finalizeExpiredInNewTx(103L)).thenReturn(false);
        when(finalizer.finalizeExpiredInNewTx(104L)).thenReturn(true);

        AttemptDeadlineSweeper sweeper = new AttemptDeadlineSweeper(repo, finalizer, props, fixed);
        SweepResult result = sweeper.sweepExpiredAttempts();

        assertThat(result.swept()).isEqualTo(2);
        assertThat(result.alreadyFinalized()).isEqualTo(1);
        assertThat(result.errors()).isEqualTo(1);
    }
}
