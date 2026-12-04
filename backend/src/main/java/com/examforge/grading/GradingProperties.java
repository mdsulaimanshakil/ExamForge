package com.examforge.grading;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("examforge.grading")
public record GradingProperties(int scale) {}
