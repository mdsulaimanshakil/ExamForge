package com.examforge.auth;

import com.examforge.security.CookieOrHeaderBearerTokenResolver;
import com.examforge.security.SecurityProperties;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

/** Builds HttpOnly authentication cookies for both REST and Thymeleaf browser sessions. */
@Service
public class AuthCookieService {

    private final SecurityProperties properties;

    public AuthCookieService(SecurityProperties properties) {
        this.properties = properties;
    }

    public String refreshCookieName() {
        return properties.refreshCookie().name();
    }

    public ResponseCookie buildAccessCookie(String accessToken) {
        return ResponseCookie.from(CookieOrHeaderBearerTokenResolver.ACCESS_COOKIE_NAME, accessToken)
                .httpOnly(true)
                .secure(properties.refreshCookie().secure())
                .sameSite(properties.refreshCookie().sameSite())
                .path("/")
                .maxAge(properties.jwt().accessTokenTtl())
                .build();
    }

    public ResponseCookie buildRefreshCookie(String rawRefreshToken) {
        return ResponseCookie.from(refreshCookieName(), rawRefreshToken)
                .httpOnly(true)
                .secure(properties.refreshCookie().secure())
                .sameSite(properties.refreshCookie().sameSite())
                .path(properties.refreshCookie().path())
                .maxAge(properties.jwt().refreshTokenTtl())
                .build();
    }

    public ResponseCookie clearAccessCookie() {
        return ResponseCookie.from(CookieOrHeaderBearerTokenResolver.ACCESS_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(properties.refreshCookie().secure())
                .sameSite(properties.refreshCookie().sameSite())
                .path("/")
                .maxAge(Duration.ZERO)
                .build();
    }

    public ResponseCookie clearRefreshCookie() {
        return ResponseCookie.from(refreshCookieName(), "")
                .httpOnly(true)
                .secure(properties.refreshCookie().secure())
                .sameSite(properties.refreshCookie().sameSite())
                .path(properties.refreshCookie().path())
                .maxAge(Duration.ZERO)
                .build();
    }

    public void addAuthCookies(HttpServletResponse response, String accessToken, String rawRefreshToken) {
        response.addHeader(
                HttpHeaders.SET_COOKIE, buildAccessCookie(accessToken).toString());
        response.addHeader(
                HttpHeaders.SET_COOKIE, buildRefreshCookie(rawRefreshToken).toString());
    }

    public void clearAuthCookies(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, clearAccessCookie().toString());
        response.addHeader(HttpHeaders.SET_COOKIE, clearRefreshCookie().toString());
    }
}
