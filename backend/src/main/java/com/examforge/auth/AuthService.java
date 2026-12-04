package com.examforge.auth;

import com.examforge.auth.dto.LoginRequest;
import com.examforge.auth.dto.LoginResult;
import com.examforge.auth.dto.RegisterRequest;
import com.examforge.auth.dto.UserResponse;
import com.examforge.common.event.AuditEvent;
import com.examforge.common.exception.ApiException;
import com.examforge.common.exception.CommonErrorCodes;
import com.examforge.common.exception.ConflictException;
import com.examforge.common.exception.NotFoundException;
import com.examforge.security.JwtTokenService;
import com.examforge.security.SecurityProperties;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Core authentication service shared by both {@link AuthController} (REST API) and Thymeleaf web
 * auth controllers. Never logs passwords, raw tokens, or cookies.
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String GENERIC_LOGIN_ERROR = "Invalid email or password.";

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final SecurityProperties properties;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public AuthService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenService jwtTokenService,
            SecurityProperties properties,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.properties = properties;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        String normalizedEmail = normalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException(
                    CommonErrorCodes.DUPLICATE_RESOURCE, "An account with this email already exists.");
        }
        User user = new User(
                normalizedEmail,
                passwordEncoder.encode(request.password()),
                request.fullName().trim(),
                Role.STUDENT,
                UserStatus.ACTIVE,
                trimToNull(request.studentCode()),
                trimToNull(request.department()));
        user.touchCreated(clock.instant());
        User saved = userRepository.save(user);
        log.info("Registered student userId={}", saved.getId());
        return UserResponse.from(saved);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public LoginResult login(LoginRequest request, String userAgent) {
        Instant now = clock.instant();
        String normalizedEmail = normalizeEmail(request.email());
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail).orElseThrow(() -> invalidCredentials());

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw invalidCredentials();
        }

        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
            throw accountLocked(user.getLockedUntil());
        }

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            int fails = user.getFailedLoginCount() + 1;
            int maxFails = properties.login().maxFailedAttempts();
            if (fails >= maxFails) {
                Instant lockedUntil = now.plus(properties.login().lockDuration());
                user.setFailedLoginCount(0);
                user.setLockedUntil(lockedUntil);
                user.touchUpdated(now);
                userRepository.save(user);
                log.warn("Login lockout triggered for userId={} until={}", user.getId(), lockedUntil);
                eventPublisher.publishEvent(new AuditEvent(
                        user.getId(),
                        "LOGIN_LOCKED",
                        "USER",
                        String.valueOf(user.getId()),
                        Map.of("lockedUntil", lockedUntil.toString())));
                throw accountLocked(lockedUntil);
            }
            user.setFailedLoginCount(fails);
            user.touchUpdated(now);
            userRepository.save(user);
            throw invalidCredentials();
        }

        user.setFailedLoginCount(0);
        user.setLockedUntil(null);
        user.setLastLoginAt(now);
        user.touchUpdated(now);
        userRepository.save(user);

        UUID familyId = UUID.randomUUID();
        String rawRefreshToken = generateOpaqueToken();
        persistRefreshToken(user.getId(), rawRefreshToken, familyId, now, userAgent);

        String accessToken = jwtTokenService.mintAccessToken(user);
        log.info("User logged in userId={} role={}", user.getId(), user.getRole());
        return new LoginResult(
                accessToken, rawRefreshToken, jwtTokenService.accessTokenTtlSeconds(), UserResponse.from(user));
    }

    @Transactional(noRollbackFor = ApiException.class)
    public LoginResult refresh(String rawRefreshToken, String userAgent) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw refreshTokenInvalid();
        }
        Instant now = clock.instant();
        String hash = sha256Hex(rawRefreshToken);
        RefreshToken existing =
                refreshTokenRepository.findByTokenHashForUpdate(hash).orElseThrow(AuthService::refreshTokenInvalid);

        if (existing.getUsedAt() != null || existing.getRevokedAt() != null) {
            revokeFamily(existing.getFamilyId(), now);
            log.warn(
                    "Refresh token reuse detected; revoked familyId={} userId={}",
                    existing.getFamilyId(),
                    existing.getUserId());
            throw refreshTokenInvalid();
        }

        if (!existing.getExpiresAt().isAfter(now)) {
            throw refreshTokenInvalid();
        }

        User user = userRepository.findById(existing.getUserId()).orElse(null);
        if (user == null || user.getStatus() != UserStatus.ACTIVE) {
            revokeFamily(existing.getFamilyId(), now);
            throw refreshTokenInvalid();
        }

        existing.setUsedAt(now);
        refreshTokenRepository.save(existing);

        String nextRawRefresh = generateOpaqueToken();
        persistRefreshToken(user.getId(), nextRawRefresh, existing.getFamilyId(), now, userAgent);

        String accessToken = jwtTokenService.mintAccessToken(user);
        return new LoginResult(
                accessToken, nextRawRefresh, jwtTokenService.accessTokenTtlSeconds(), UserResponse.from(user));
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        String hash = sha256Hex(rawRefreshToken);
        refreshTokenRepository
                .findByTokenHashForUpdate(hash)
                .ifPresent(token -> revokeFamily(token.getFamilyId(), clock.instant()));
    }

    @Transactional(readOnly = true)
    public UserResponse me(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> NotFoundException.of("User", userId));
        return UserResponse.from(user);
    }

    private void persistRefreshToken(Long userId, String rawToken, UUID familyId, Instant now, String userAgent) {
        RefreshToken entity = new RefreshToken(
                userId,
                sha256Hex(rawToken),
                familyId,
                now.plus(properties.jwt().refreshTokenTtl()),
                now,
                truncateUserAgent(userAgent));
        refreshTokenRepository.save(entity);
    }

    private void revokeFamily(UUID familyId, Instant now) {
        List<RefreshToken> active = refreshTokenRepository.findByFamilyIdAndRevokedAtIsNull(familyId);
        for (RefreshToken token : active) {
            token.setRevokedAt(now);
        }
        refreshTokenRepository.saveAll(active);
    }

    private static ApiException invalidCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, AuthErrorCodes.INVALID_CREDENTIALS, GENERIC_LOGIN_ERROR);
    }

    private static ApiException refreshTokenInvalid() {
        return new ApiException(
                HttpStatus.UNAUTHORIZED,
                AuthErrorCodes.REFRESH_TOKEN_INVALID,
                "Refresh token is missing, expired, or has been revoked.");
    }

    private static ApiException accountLocked(Instant lockedUntil) {
        return new ApiException(
                HttpStatus.LOCKED,
                AuthErrorCodes.ACCOUNT_LOCKED,
                "Account is temporarily locked due to too many failed login attempts.",
                Map.of("lockedUntil", lockedUntil));
    }

    static String sha256Hex(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static String generateOpaqueToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String truncateUserAgent(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return null;
        }
        return userAgent.length() <= 255 ? userAgent : userAgent.substring(0, 255);
    }
}
