package com.examforge.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Configures HS256 JWT encoding and decoding backed by {@code examforge.security.jwt.secret}.
 * Fails fast on startup if the configured secret is missing or shorter than 32 bytes.
 */
@Configuration(proxyBeanMethods = false)
public class JwtConfig {

    private static final int MIN_KEY_BYTES = 32;

    @Bean
    SecretKey jwtSecretKey(SecurityProperties properties) {
        String configured = properties.jwt() != null ? properties.jwt().secret() : null;
        if (configured == null || configured.isBlank()) {
            throw new IllegalStateException("examforge.security.jwt.secret must be configured with at least 32 bytes.");
        }
        byte[] keyBytes = decodeKeyBytes(configured.trim());
        if (keyBytes.length < MIN_KEY_BYTES) {
            throw new IllegalStateException(
                    "examforge.security.jwt.secret must be at least 32 bytes (256 bits) for HS256.");
        }
        return new SecretKeySpec(keyBytes, "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey jwtSecretKey, SecurityProperties properties, Clock clock) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtSecretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        JwtTimestampValidator timestampValidator = new JwtTimestampValidator(Duration.ZERO);
        timestampValidator.setClock(clock);
        OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(
                timestampValidator, new JwtIssuerValidator(properties.jwt().issuer()));
        decoder.setJwtValidator(validator);
        return decoder;
    }

    static byte[] decodeKeyBytes(String raw) {
        try {
            byte[] decoded = Base64.getDecoder().decode(raw);
            if (decoded.length >= MIN_KEY_BYTES) {
                return decoded;
            }
        } catch (IllegalArgumentException ignored) {
            // Fall through to UTF-8 bytes when a plain high-entropy string is provided.
        }
        return raw.getBytes(StandardCharsets.UTF_8);
    }
}
