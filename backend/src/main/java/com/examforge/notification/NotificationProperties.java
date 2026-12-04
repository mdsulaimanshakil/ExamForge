package com.examforge.notification;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("examforge.notification")
public record NotificationProperties(Duration reminderInterval, List<Duration> reminderLeadTimes) {}
