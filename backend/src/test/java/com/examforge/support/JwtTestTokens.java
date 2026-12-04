package com.examforge.support;

import com.examforge.security.JwtTokenService;
import com.examforge.security.SecurityProperties;
import com.examforge.user.Role;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** Mints real HS256 test JWTs (valid, expired, and forged) using the test clock and encoder. */
@TestComponent
public class JwtTestTokens {

    private static final String FORGED_SECRET = "completely-different-forged-secret-key-at-least-32-bytes-long";

    private final JwtEncoder jwtEncoder;
    private final JwtTokenService jwtTokenService;
    private final SecurityProperties properties;
    private final Clock clock;

    public JwtTestTokens(
            JwtEncoder jwtEncoder, JwtTokenService jwtTokenService, SecurityProperties properties, Clock clock) {
        this.jwtEncoder = jwtEncoder;
        this.jwtTokenService = jwtTokenService;
        this.properties = properties;
        this.clock = clock;
    }

    public String admin(Long id) {
        return bearerFor(id, "admin" + id + "@examforge.local", Role.ADMIN);
    }

    public String teacher(Long id) {
        return bearerFor(id, "teacher" + id + "@examforge.local", Role.TEACHER);
    }

    public String student(Long id) {
        return bearerFor(id, "student" + id + "@examforge.local", Role.STUDENT);
    }

    public String bearerFor(Long userId, String email, Role role) {
        return "Bearer " + rawFor(userId, email, role.name() + " " + userId, role);
    }

    public String rawFor(Long userId, String email, String fullName, Role role) {
        return jwtTokenService.mintAccessToken(userId, email, fullName, role);
    }

    public String expired() {
        Instant now = clock.instant();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.jwt().issuer())
                .issuedAt(now.minus(Duration.ofMinutes(20)))
                .expiresAt(now.minus(Duration.ofMinutes(5)))
                .subject("999")
                .claim(JwtTokenService.CLAIM_EMAIL, "expired@examforge.local")
                .claim(JwtTokenService.CLAIM_FULL_NAME, "Expired User")
                .claim(JwtTokenService.CLAIM_ROLE, Role.STUDENT.name())
                .build();
        return "Bearer "
                + jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public String forged() {
        Instant now = clock.instant();
        SecretKeySpec wrongKey = new SecretKeySpec(FORGED_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        JwtEncoder forgedEncoder = new NimbusJwtEncoder(new ImmutableSecret<>(wrongKey));
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.jwt().issuer())
                .issuedAt(now)
                .expiresAt(now.plus(Duration.ofMinutes(15)))
                .subject("1")
                .claim(JwtTokenService.CLAIM_EMAIL, "forged@examforge.local")
                .claim(JwtTokenService.CLAIM_FULL_NAME, "Forged Admin")
                .claim(JwtTokenService.CLAIM_ROLE, Role.ADMIN.name())
                .build();
        return "Bearer "
                + forgedEncoder
                        .encode(JwtEncoderParameters.from(header, claims))
                        .getTokenValue();
    }
}
