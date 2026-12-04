package com.examforge.user.admin;

import com.examforge.auth.RefreshToken;
import com.examforge.auth.RefreshTokenRepository;
import com.examforge.common.event.AuditEvent;
import com.examforge.common.exception.BadRequestException;
import com.examforge.common.exception.CommonErrorCodes;
import com.examforge.common.exception.ConflictException;
import com.examforge.common.exception.NotFoundException;
import com.examforge.common.web.PageResponse;
import com.examforge.common.web.Pageables;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import com.examforge.user.admin.AdminUserDtos.AdminUserSummary;
import com.examforge.user.admin.AdminUserDtos.CreateUserRequest;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Service for admin user provisioning, search, role/status updates, and password resets. */
@Service
@Transactional(readOnly = true)
public class AdminUserService {

    private static final Set<String> SORT_FIELDS = Set.of("id", "fullName", "email", "createdAt", "lastLoginAt");
    private static final Sort DEFAULT_SORT = Sort.by("createdAt").descending();

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public AdminUserService(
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

    public PageResponse<AdminUserSummary> listUsers(Role role, UserStatus status, String q, Pageable pageable) {
        Pageable safe = Pageables.sanitize(pageable, SORT_FIELDS, DEFAULT_SORT);
        Specification<User> spec = buildSpec(role, status, q);
        Page<User> page = userRepository.findAll(spec, safe);
        return PageResponse.from(page, AdminUserSummary::from);
    }

    @Transactional
    public AdminUserSummary createUser(CreateUserRequest request, Long actorAdminId) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException(CommonErrorCodes.DUPLICATE_RESOURCE, "Email is already registered.");
        }
        String rawPassword = validatePassword(request.resolvedPassword());
        Instant now = clock.instant();
        User user = new User(
                email,
                passwordEncoder.encode(rawPassword),
                request.fullName().trim(),
                request.role(),
                UserStatus.ACTIVE,
                trimToNull(request.studentCode()),
                trimToNull(request.department()));
        user.touchCreated(now);
        User saved = userRepository.save(user);
        Map<String, Object> details = Map.of("role", saved.getRole().name());
        String entityId = String.valueOf(saved.getId());
        eventPublisher.publishEvent(new AuditEvent(actorAdminId, "USER_CREATED", "USER", entityId, details));
        return AdminUserSummary.from(saved);
    }

    @Transactional
    public AdminUserSummary updateUserRole(Long targetUserId, Role newRole, Long actorAdminId) {
        User target = findUser(targetUserId);
        if (target.getId().equals(actorAdminId) && newRole != target.getRole()) {
            throw new ConflictException("SELF_ROLE_CHANGE_FORBIDDEN", "Admins cannot change their own role.");
        }
        if (target.getRole() == Role.ADMIN
                && newRole != Role.ADMIN
                && target.getStatus() == UserStatus.ACTIVE
                && userRepository.countByRoleAndStatus(Role.ADMIN, UserStatus.ACTIVE) <= 1) {
            throw new ConflictException("LAST_ADMIN_GUARD", "Cannot demote the last active admin.");
        }
        Instant now = clock.instant();
        boolean changed = target.getRole() != newRole;
        target.setRole(newRole);
        target.touchUpdated(now);
        User saved = userRepository.save(target);
        if (changed) {
            revokeAllTokens(targetUserId, now);
            Map<String, Object> details = Map.of("role", newRole.name());
            String entityId = String.valueOf(targetUserId);
            eventPublisher.publishEvent(new AuditEvent(actorAdminId, "USER_ROLE_CHANGED", "USER", entityId, details));
        }
        return AdminUserSummary.from(saved);
    }

    @Transactional
    public AdminUserSummary updateUserStatus(Long targetUserId, UserStatus newStatus, Long actorAdminId) {
        User target = findUser(targetUserId);
        if (target.getId().equals(actorAdminId) && newStatus != UserStatus.ACTIVE) {
            throw new ConflictException("SELF_DISABLE_FORBIDDEN", "Admins cannot disable their own account.");
        }
        if (target.getRole() == Role.ADMIN
                && target.getStatus() == UserStatus.ACTIVE
                && newStatus != UserStatus.ACTIVE
                && userRepository.countByRoleAndStatus(Role.ADMIN, UserStatus.ACTIVE) <= 1) {
            throw new ConflictException("LAST_ADMIN_GUARD", "Cannot disable the last active admin.");
        }
        Instant now = clock.instant();
        target.setStatus(newStatus);
        target.touchUpdated(now);
        User saved = userRepository.save(target);
        if (newStatus != UserStatus.ACTIVE) {
            revokeAllTokens(targetUserId, now);
        }
        Map<String, Object> details = Map.of("status", newStatus.name());
        String entityId = String.valueOf(targetUserId);
        eventPublisher.publishEvent(new AuditEvent(actorAdminId, "USER_STATUS_CHANGED", "USER", entityId, details));
        return AdminUserSummary.from(saved);
    }

    @Transactional
    public void resetPassword(Long targetUserId, String newTempPassword, Long actorAdminId) {
        String rawPassword = validatePassword(newTempPassword);
        User target = findUser(targetUserId);
        Instant now = clock.instant();
        target.setPasswordHash(passwordEncoder.encode(rawPassword));
        target.setFailedLoginCount(0);
        target.setLockedUntil(null);
        target.touchUpdated(now);
        userRepository.save(target);
        revokeAllTokens(targetUserId, now);
        String entityId = String.valueOf(targetUserId);
        eventPublisher.publishEvent(new AuditEvent(actorAdminId, "USER_PASSWORD_RESET", "USER", entityId, Map.of()));
    }

    private User findUser(Long userId) {
        return userRepository.findById(userId).orElseThrow(() -> NotFoundException.of("User", userId));
    }

    private void revokeAllTokens(Long userId, Instant now) {
        List<RefreshToken> active = refreshTokenRepository.findByUserIdAndRevokedAtIsNull(userId);
        for (RefreshToken token : active) {
            token.setRevokedAt(now);
        }
        refreshTokenRepository.saveAll(active);
    }

    private static Specification<User> buildSpec(Role role, UserStatus status, String q) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (role != null) {
                predicates.add(cb.equal(root.get("role"), role));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("fullName")), pattern),
                        cb.like(cb.lower(root.get("email")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("studentCode"), "")), pattern)));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static String validatePassword(String raw) {
        if (raw == null || raw.isBlank() || raw.length() < 8 || raw.length() > 100) {
            throw new BadRequestException(
                    CommonErrorCodes.VALIDATION_FAILED, "Password must be between 8 and 100 characters.");
        }
        return raw;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
