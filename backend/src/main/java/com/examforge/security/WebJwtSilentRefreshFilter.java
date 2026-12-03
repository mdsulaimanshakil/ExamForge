package com.examforge.security;

import com.examforge.auth.AuthCookieService;
import com.examforge.auth.AuthService;
import com.examforge.auth.dto.LoginResult;
import com.examforge.common.exception.ApiException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Populates the Spring SecurityContext for Thymeleaf web requests from {@code ef_access}. When the
 * access cookie is missing or expired but a valid {@code ef_refresh} cookie is present, rotates
 * tokens transparently via {@link AuthService#refresh(String, String)} and writes fresh cookies.
 */
public class WebJwtSilentRefreshFilter extends OncePerRequestFilter {

    private final JwtDecoder jwtDecoder;
    private final JwtTokenService jwtTokenService;
    private final AuthService authService;
    private final AuthCookieService authCookieService;

    public WebJwtSilentRefreshFilter(
            JwtDecoder jwtDecoder,
            JwtTokenService jwtTokenService,
            AuthService authService,
            AuthCookieService authCookieService) {
        this.jwtDecoder = jwtDecoder;
        this.jwtTokenService = jwtTokenService;
        this.authService = authService;
        this.authCookieService = authCookieService;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri.startsWith("/api/")
                || uri.startsWith("/css/")
                || uri.startsWith("/js/")
                || uri.startsWith("/vendor/")
                || "/favicon.ico".equals(uri);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() == null) {
            String accessToken = extractCookie(request, CookieOrHeaderBearerTokenResolver.ACCESS_COOKIE_NAME);
            if (accessToken != null && tryAuthenticate(accessToken)) {
                filterChain.doFilter(request, response);
                return;
            }
            String refreshToken = extractCookie(request, authCookieService.refreshCookieName());
            if (refreshToken != null) {
                try {
                    LoginResult rotated = authService.refresh(refreshToken, request.getHeader(HttpHeaders.USER_AGENT));
                    authCookieService.addAuthCookies(response, rotated.accessToken(), rotated.rawRefreshToken());
                    tryAuthenticate(rotated.accessToken());
                } catch (ApiException ignored) {
                    authCookieService.clearAuthCookies(response);
                }
            }
        }
        filterChain.doFilter(request, response);
    }

    private boolean tryAuthenticate(String rawJwt) {
        try {
            Jwt jwt = jwtDecoder.decode(rawJwt);
            Authentication auth = jwtTokenService.jwtAuthenticationConverter().convert(jwt);
            if (auth != null) {
                SecurityContextHolder.getContext().setAuthentication(auth);
                return true;
            }
        } catch (JwtException ignored) {
            return false;
        }
        return false;
    }

    private static String extractCookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())
                    && cookie.getValue() != null
                    && !cookie.getValue().isBlank()) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
