package com.examforge.attempt.service;

import com.examforge.attempt.AttemptProperties;
import com.examforge.attempt.ExamAttemptRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodically sweeps expired {@code IN_PROGRESS} attempts past their grace window and finalizes
 * each in an isolated {@code REQUIRES_NEW} transaction ({@code ATT-26}, {@code ATT-27}).
 */
@Component
public class AttemptDeadlineSweeper {

    private static final Logger log = LoggerFactory.getLogger(AttemptDeadlineSweeper.class);
    private static final int BATCH_SIZE = 50;

    private final ExamAttemptRepository examAttemptRepository;
    private final AttemptFinalizer attemptFinalizer;
    private final AttemptProperties attemptProperties;
    private final Clock clock;

    public AttemptDeadlineSweeper(
            ExamAttemptRepository examAttemptRepository,
            AttemptFinalizer attemptFinalizer,
            AttemptProperties attemptProperties,
            Clock clock) {
        this.examAttemptRepository = examAttemptRepository;
        this.attemptFinalizer = attemptFinalizer;
        this.attemptProperties = attemptProperties;
        this.clock = clock;
    }

    @Scheduled(
            fixedDelayString = "${examforge.attempt.sweep-interval:PT15S}",
            initialDelayString = "${examforge.attempt.sweep-initial-delay:PT5S}")
    public SweepResult sweepExpiredAttempts() {
        Instant cutoff = clock.instant().minusSeconds(attemptProperties.graceSeconds());
        List<Long> expiredIds = examAttemptRepository.findExpiredInProgressIds(cutoff, PageRequest.of(0, BATCH_SIZE));
        if (expiredIds.isEmpty()) {
            return new SweepResult(0, 0, 0);
        }

        int swept = 0;
        int alreadyFinalized = 0;
        int errors = 0;
        for (Long attemptId : expiredIds) {
            try {
                if (attemptFinalizer.finalizeExpiredInNewTx(attemptId)) {
                    swept++;
                } else {
                    alreadyFinalized++;
                }
            } catch (Exception ex) {
                errors++;
                log.error("Failed to sweep expired attemptId={}: {}", attemptId, ex.getMessage());
            }
        }
        log.info(
                "Attempt deadline sweep complete swept={} alreadyFinalized={} errors={}",
                swept,
                alreadyFinalized,
                errors);
        return new SweepResult(swept, alreadyFinalized, errors);
    }

    public record SweepResult(int swept, int alreadyFinalized, int errors) {}
}
