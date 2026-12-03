package com.examforge.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("examforge.security")
public record SecurityProperties(Jwt jwt, RefreshCookie refreshCookie, Login login) {

    public record Jwt(String secret, Duration accessTokenTtl, Duration refreshTokenTtl, String issuer) {}

    public record RefreshCookie(String name, String path, boolean secure, String sameSite) {}

    public record Login(int maxFailedAttempts, Duration lockDuration) {}
}
