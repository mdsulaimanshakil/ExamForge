package com.examforge.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;

/**
 * Resolves a JWT from the standard {@code Authorization: Bearer <token>} header first, falling back
 * to the {@code ef_access} HttpOnly cookie so both REST API clients and Thymeleaf browser/HTMX
 * requests authenticate cleanly.
 */
public class CookieOrHeaderBearerTokenResolver implements BearerTokenResolver {

    public static final String ACCESS_COOKIE_NAME = "ef_access";

    private final DefaultBearerTokenResolver headerResolver = new DefaultBearerTokenResolver();

    @Override
    public String resolve(HttpServletRequest request) {
        String fromHeader = headerResolver.resolve(request);
        if (fromHeader != null && !fromHeader.isBlank()) {
            return fromHeader;
        }
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (ACCESS_COOKIE_NAME.equals(cookie.getName())
                    && cookie.getValue() != null
                    && !cookie.getValue().isBlank()) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
