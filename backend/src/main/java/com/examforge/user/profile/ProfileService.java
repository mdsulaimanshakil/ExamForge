package com.examforge.user.profile;

import com.examforge.auth.RefreshToken;
import com.examforge.auth.RefreshTokenRepository;
import com.examforge.common.event.AuditEvent;
import com.examforge.common.exception.BadRequestException;
import com.examforge.common.exception.CommonErrorCodes;
import com.examforge.common.exception.NotFoundException;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.profile.ProfileDtos.ProfileResponse;
import com.examforge.user.profile.ProfileDtos.UpdateProfileRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Service for authenticated users viewing/updating their own profile and password. */
@Service
@Transactional(readOnly = true)
public class ProfileService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public ProfileService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    public ProfileResponse getProfile(Long currentUserId) {
        return ProfileResponse.from(findUser(currentUserId));
    }

    @Transactional
    public ProfileResponse updateProfile(Long currentUserId, UpdateProfileRequest request) {
        User user = findUser(currentUserId);
        user.setFullName(request.fullName().trim());
        user.setStudentCode(trimToNull(request.studentCode()));
        user.setDepartment(trimToNull(request.department()));
        user.touchUpdated(clock.instant());
        return ProfileResponse.from(userRepository.save(user));
    }

    @Transactional
    public void changePassword(Long currentUserId, String currentPassword, String newPassword, String rawRefreshToken) {
        User user = findUser(currentUserId);
        if (currentPassword == null || !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new BadRequestException("INVALID_CURRENT_PASSWORD", "Current password is incorrect.");
        }
        if (newPassword == null || newPassword.isBlank() || newPassword.length() < 8 || newPassword.length() > 100) {
            throw new BadRequestException(
                    CommonErrorCodes.VALIDATION_FAILED, "New password must be between 8 and 100 characters.");
        }
        Instant now = clock.instant();
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.touchUpdated(now);
        userRepository.save(user);
        revokeOtherTokens(currentUserId, rawRefreshToken, now);
        String entityId = String.valueOf(currentUserId);
        eventPublisher.publishEvent(new AuditEvent(currentUserId, "PASSWORD_CHANGED", "USER", entityId, Map.of()));
    }

    private User findUser(Long userId) {
        return userRepository.findById(userId).orElseThrow(() -> NotFoundException.of("User", userId));
    }

    private void revokeOtherTokens(Long userId, String rawRefreshToken, Instant now) {
        UUID keepFamilyId = resolveFamilyId(rawRefreshToken);
        List<RefreshToken> active = refreshTokenRepository.findByUserIdAndRevokedAtIsNull(userId);
        List<RefreshToken> toRevoke = new ArrayList<>();
        for (RefreshToken token : active) {
            if (keepFamilyId == null || !keepFamilyId.equals(token.getFamilyId())) {
                token.setRevokedAt(now);
                toRevoke.add(token);
            }
        }
        if (!toRevoke.isEmpty()) {
            refreshTokenRepository.saveAll(toRevoke);
        }
    }

    private UUID resolveFamilyId(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return null;
        }
        String hash = sha256Hex(rawRefreshToken);
        return refreshTokenRepository
                .findByTokenHash(hash)
                .map(RefreshToken::getFamilyId)
                .orElse(null);
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
