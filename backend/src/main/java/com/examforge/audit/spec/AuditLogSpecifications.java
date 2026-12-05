package com.examforge.audit.spec;

import com.examforge.audit.AuditLog;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/** Dynamic JPA {@link Specification} builder for admin audit log filtering. */
public final class AuditLogSpecifications {

    private AuditLogSpecifications() {}

    public static Specification<AuditLog> filter(
            Long actorId, String actor, String action, String entityType, Instant from, Instant to) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (actorId != null) {
                predicates.add(cb.equal(root.get("actorId"), actorId));
            }
            if (actor != null && !actor.isBlank()) {
                String pattern = "%" + actor.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.like(cb.lower(cb.coalesce(root.get("actorEmail"), "")), pattern));
            }
            if (action != null && !action.isBlank()) {
                String normalized = action.trim().toUpperCase(Locale.ROOT);
                predicates.add(cb.equal(cb.upper(root.get("action")), normalized));
            }
            if (entityType != null && !entityType.isBlank()) {
                String normalized = entityType.trim().toUpperCase(Locale.ROOT);
                predicates.add(cb.equal(cb.upper(root.get("entityType")), normalized));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
