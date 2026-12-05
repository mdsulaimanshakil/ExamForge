package com.examforge.audit.service;

import com.examforge.audit.AuditDtos.AuditLogResponse;
import com.examforge.audit.AuditLog;
import com.examforge.audit.AuditLogRepository;
import com.examforge.audit.spec.AuditLogSpecifications;
import com.examforge.common.web.PageResponse;
import com.examforge.common.web.Pageables;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Append-only audit log service: persists sanitized audit entries and supports filtered admin
 * queries. Exposes no update or delete operations.
 */
@Service
@Transactional(readOnly = true)
public class AuditLogService {

    private static final Set<String> SORT_FIELDS = Set.of("createdAt", "id", "action", "entityType");
    private static final Sort DEFAULT_SORT = Sort.by("createdAt").descending();
    private static final List<String> SENSITIVE_KEYS =
            List.of("password", "token", "secret", "cookie", "credential", "authorization", "hash");

    private final AuditLogRepository auditLogRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public AuditLogService(AuditLogRepository auditLogRepository, UserRepository userRepository, Clock clock) {
        this.auditLogRepository = auditLogRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Transactional
    public AuditLogResponse record(
            Long actorId, String action, String entityType, String entityId, Map<String, Object> details) {
        String actorEmail = resolveActorEmail(actorId);
        String ipAddress = resolveClientIp();
        Map<String, Object> sanitized = sanitizeDetails(details);
        Instant now = clock.instant();
        AuditLog entry =
                new AuditLog(actorId, actorEmail, action, entityType, entityId, sanitized, ipAddress, now);
        return AuditLogResponse.from(auditLogRepository.save(entry));
    }

    public PageResponse<AuditLogResponse> search(
            Long actorId,
            String actor,
            String action,
            String entityType,
            Instant from,
            Instant to,
            Pageable pageable) {
        Pageable safe = Pageables.sanitize(pageable, SORT_FIELDS, DEFAULT_SORT);
        Specification<AuditLog> spec = AuditLogSpecifications.filter(actorId, actor, action, entityType, from, to);
        Page<AuditLog> page = auditLogRepository.findAll(spec, safe);
        return PageResponse.from(page, AuditLogResponse::from);
    }

    private String resolveActorEmail(Long actorId) {
        if (actorId == null) {
            return null;
        }
        return userRepository.findById(actorId).map(User::getEmail).orElse(null);
    }

    private static String resolveClientIp() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (!(attrs instanceof ServletRequestAttributes servletAttrs)) {
            return null;
        }
        HttpServletRequest req = servletAttrs.getRequest();
        String forwarded = req.getHeader("X-Forwarded-For");
        String raw = forwarded != null && !forwarded.isBlank() ? forwarded.split(",")[0].trim() : req.getRemoteAddr();
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.length() > 64 ? raw.substring(0, 64) : raw;
    }

    private static Map<String, Object> sanitizeDetails(Map<String, Object> details) {
        if (details == null || details.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> clean = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : details.entrySet()) {
            String key = entry.getKey();
            if (isSensitiveKey(key)) {
                clean.put(key, "[REDACTED]");
            } else {
                clean.put(key, sanitizeValue(entry.getValue()));
            }
        }
        return clean;
    }

    @SuppressWarnings("unchecked")
    private static Object sanitizeValue(Object value) {
        if (value instanceof Map<?, ?> nested) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : nested.entrySet()) {
                out.put(String.valueOf(entry.getKey()), entry.getValue());
            }
            return sanitizeDetails(out);
        }
        return value;
    }

    private static boolean isSensitiveKey(String key) {
        if (key == null) {
            return false;
        }
        String lower = key.toLowerCase(Locale.ROOT);
        for (String bad : SENSITIVE_KEYS) {
            if (lower.contains(bad)) {
                return true;
            }
        }
        return false;
    }
}
