package com.examforge.attempt;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("examforge.attempt")
public record AttemptProperties(int graceSeconds, Duration sweepInterval, int autosaveMaxBatch) {}
