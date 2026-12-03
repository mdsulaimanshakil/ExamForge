package com.examforge.common.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("examforge.cors")
public record CorsProperties(List<String> allowedOrigins) {}
