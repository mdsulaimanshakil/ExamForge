package com.examforge.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.examforge.common.exception.ApiException;
import com.examforge.security.JwtTokenService;
import com.examforge.security.SecurityProperties;
import com.examforge.support.MutableClock;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthServiceUnitTest {

    private UserRepository userRepository;
    private RefreshTokenRepository refreshTokenRepository;
    private PasswordEncoder passwordEncoder;
    private JwtTokenService jwtTokenService;
    private ApplicationEventPublisher eventPublisher;
    private MutableClock clock;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        refreshTokenRepository = mock(RefreshTokenRepository.class);
        passwordEncoder = new BCryptPasswordEncoder(4);
        jwtTokenService = mock(JwtTokenService.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        clock = new MutableClock(Instant.parse("2026-12-01T08:00:00Z"), ZoneOffset.UTC);
        SecurityProperties props = new SecurityProperties(
                new SecurityProperties.Jwt(
                        "unit-test-secret-key-at-least-32-bytes-long",
                        Duration.ofMinutes(15),
                        Duration.ofDays(7),
                        "examforge"),
                new SecurityProperties.RefreshCookie("ef_refresh", "/", false, "Strict"),
                new SecurityProperties.Login(5, Duration.ofMinutes(15)));
        authService = new AuthService(
                userRepository, refreshTokenRepository, passwordEncoder, jwtTokenService, props, eventPublisher, clock);
    }

    @Test
    void expiredRefreshTokenIsRejected401() {
        String rawToken = "sample-refresh-token";
        Instant issued = clock.instant();
        RefreshToken expired = new RefreshToken(
                10L,
                AuthService.sha256Hex(rawToken),
                UUID.randomUUID(),
                issued.plus(Duration.ofDays(7)),
                issued,
                "JUnit");
        when(refreshTokenRepository.findByTokenHashForUpdate(AuthService.sha256Hex(rawToken)))
                .thenReturn(Optional.of(expired));

        clock.advance(Duration.ofDays(8));

        assertThatThrownBy(() -> authService.refresh(rawToken, "JUnit"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException api = (ApiException) ex;
                    assertThat(api.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(api.getCode()).isEqualTo(AuthErrorCodes.REFRESH_TOKEN_INVALID);
                });
    }

    @Test
    void reusedRefreshTokenRevokesEntireFamily() {
        String rawToken = "reused-token";
        UUID familyId = UUID.randomUUID();
        Instant issued = clock.instant();
        RefreshToken alreadyUsed = new RefreshToken(
                10L, AuthService.sha256Hex(rawToken), familyId, issued.plus(Duration.ofDays(7)), issued, "JUnit");
        alreadyUsed.setUsedAt(issued.plusSeconds(60));
        RefreshToken newerSibling = new RefreshToken(
                10L,
                AuthService.sha256Hex("newer-token"),
                familyId,
                issued.plus(Duration.ofDays(7)),
                issued.plusSeconds(60),
                "JUnit");

        when(refreshTokenRepository.findByTokenHashForUpdate(AuthService.sha256Hex(rawToken)))
                .thenReturn(Optional.of(alreadyUsed));
        when(refreshTokenRepository.findByFamilyIdAndRevokedAtIsNull(familyId))
                .thenReturn(List.of(alreadyUsed, newerSibling));

        assertThatThrownBy(() -> authService.refresh(rawToken, "JUnit"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex ->
                        assertThat(((ApiException) ex).getCode()).isEqualTo(AuthErrorCodes.REFRESH_TOKEN_INVALID));

        assertThat(newerSibling.getRevokedAt()).isNotNull();
        verify(refreshTokenRepository).saveAll(any());
    }

    @Test
    void adminBootstrapRunnerIsIdempotent() {
        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                userRepository, passwordEncoder, clock, "admin@examforge.local", "AdminPass123!");
        when(userRepository.existsByEmailIgnoreCase("admin@examforge.local")).thenReturn(false, true);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        runner.run(null);
        runner.run(null);

        verify(userRepository).save(any(User.class));
    }

    @Test
    void adminBootstrapRunnerSkipsWhenEnvBlank() {
        AdminBootstrapRunner runner = new AdminBootstrapRunner(userRepository, passwordEncoder, clock, "", "");

        runner.run(null);

        verify(userRepository, never()).save(any());
    }

    @Test
    void cookieServiceProducesHttpOnlyStrictCookies() {
        SecurityProperties props = new SecurityProperties(
                new SecurityProperties.Jwt(
                        "unit-test-secret-key-at-least-32-bytes-long",
                        Duration.ofMinutes(15),
                        Duration.ofDays(7),
                        "examforge"),
                new SecurityProperties.RefreshCookie("ef_refresh", "/", true, "Strict"),
                new SecurityProperties.Login(5, Duration.ofMinutes(15)));
        AuthCookieService cookies = new AuthCookieService(props);

        String access = cookies.buildAccessCookie("jwt").toString();
        String refresh = cookies.buildRefreshCookie("raw").toString();
        assertThat(access)
                .contains("ef_access=jwt")
                .contains("HttpOnly")
                .contains("Secure")
                .contains("SameSite=Strict")
                .contains("Path=/");
        assertThat(refresh)
                .contains("ef_refresh=raw")
                .contains("HttpOnly")
                .contains("Secure")
                .contains("SameSite=Strict")
                .contains("Path=/");
        assertThat(cookies.clearAccessCookie().toString()).contains("Max-Age=0");
        assertThat(cookies.clearRefreshCookie().toString()).contains("Max-Age=0");
    }

    @Test
    void meReturnsUserResponseWithoutPasswordHash() {
        User user =
                new User("u@examforge.local", "$2a$10$secretHash", "U", Role.STUDENT, UserStatus.ACTIVE, "S1", "CS");
        when(userRepository.findById(5L)).thenReturn(Optional.of(user));

        var response = authService.me(5L);

        assertThat(response.email()).isEqualTo("u@examforge.local");
        assertThat(response.role()).isEqualTo(Role.STUDENT);
    }
}
