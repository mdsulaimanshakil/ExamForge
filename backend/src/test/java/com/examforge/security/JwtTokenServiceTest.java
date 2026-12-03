package com.examforge.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.examforge.support.MutableClock;
import com.examforge.user.Role;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtException;

class JwtTokenServiceTest {

    private static final String SECRET = "examforge-unit-test-secret-key-at-least-32-bytes-long";

    private MutableClock clock;
    private JwtTokenService tokenService;
    private JwtDecoder decoder;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-01T08:00:00Z"), ZoneOffset.UTC);
        SecurityProperties props = new SecurityProperties(
                new SecurityProperties.Jwt(SECRET, Duration.ofMinutes(15), Duration.ofDays(7), "examforge"),
                new SecurityProperties.RefreshCookie("ef_refresh", "/", false, "Strict"),
                new SecurityProperties.Login(5, Duration.ofMinutes(15)));
        JwtConfig config = new JwtConfig();
        SecretKey key = config.jwtSecretKey(props);
        JwtEncoder encoder = config.jwtEncoder(key);
        decoder = config.jwtDecoder(key, props, clock);
        tokenService = new JwtTokenService(encoder, props, clock);
    }

    @Test
    void mintsExpectedClaimsAndMapsRoleAuthority() {
        String raw = tokenService.mintAccessToken(42L, "alice@examforge.local", "Alice", Role.TEACHER);
        Jwt decoded = decoder.decode(raw);

        assertThat(decoded.getSubject()).isEqualTo("42");
        assertThat(decoded.getClaimAsString(JwtTokenService.CLAIM_EMAIL)).isEqualTo("alice@examforge.local");
        assertThat(decoded.getClaimAsString(JwtTokenService.CLAIM_FULL_NAME)).isEqualTo("Alice");
        assertThat(decoded.getClaimAsString(JwtTokenService.CLAIM_ROLE)).isEqualTo("TEACHER");
        assertThat(decoded.getClaimAsString("iss")).isEqualTo("examforge");
        assertThat(decoded.getIssuedAt()).isEqualTo(Instant.parse("2026-12-01T08:00:00Z"));
        assertThat(decoded.getExpiresAt()).isEqualTo(Instant.parse("2026-12-01T08:15:00Z"));

        Authentication auth = tokenService.jwtAuthenticationConverter().convert(decoded);
        assertThat(auth).isNotNull();
        assertThat(auth.getAuthorities()).extracting(a -> a.getAuthority()).contains("ROLE_TEACHER");
        assertThat(JwtTokenService.toAuthenticatedUser(decoded))
                .isEqualTo(new AuthenticatedUser(42L, "alice@examforge.local", Role.TEACHER));
    }

    @Test
    void rejectsExpiredTokenAccordingToInjectedClock() {
        String raw = tokenService.mintAccessToken(7L, "stu@examforge.local", "Student", Role.STUDENT);
        clock.advance(Duration.ofMinutes(16));

        assertThatThrownBy(() -> decoder.decode(raw)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsMalformedToken() {
        assertThatThrownBy(() -> decoder.decode("not.a.valid.jwt")).isInstanceOf(JwtException.class);
    }

    @Test
    void jwtConfigFailsFastWhenSecretIsMissingOrShort() {
        JwtConfig config = new JwtConfig();
        SecurityProperties missing = new SecurityProperties(
                new SecurityProperties.Jwt("", Duration.ofMinutes(15), Duration.ofDays(7), "examforge"), null, null);
        SecurityProperties tooShort = new SecurityProperties(
                new SecurityProperties.Jwt("short-secret", Duration.ofMinutes(15), Duration.ofDays(7), "examforge"),
                null,
                null);

        assertThatThrownBy(() -> config.jwtSecretKey(missing)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> config.jwtSecretKey(tooShort)).isInstanceOf(IllegalStateException.class);
    }
}
