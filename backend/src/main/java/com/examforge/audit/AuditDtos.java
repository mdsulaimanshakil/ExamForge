package com.examforge.audit;

import java.time.Instant;
import java.util.Map;
import java.util.StringJoiner;

/** Co-located DTO records for audit log queries and Thymeleaf inspection. */
public final class AuditDtos {

    private AuditDtos() {}

    public record AuditLogResponse(
            Long id,
            Long actorId,
            String actorEmail,
            String action,
            String entityType,
            String entityId,
            Map<String, Object> details,
            String metadataJson,
            String ipAddress,
            Instant createdAt) {

        public static AuditLogResponse from(AuditLog log) {
            return new AuditLogResponse(
                    log.getId(),
                    log.getActorId(),
                    log.getActorEmail(),
                    log.getAction(),
                    log.getEntityType(),
                    log.getEntityId(),
                    log.getDetails(),
                    toJson(log.getDetails()),
                    log.getIpAddress(),
                    log.getCreatedAt());
        }
    }

    static String toJson(Map<String, Object> details) {
        if (details == null || details.isEmpty()) {
            return "{}";
        }
        StringJoiner joiner = new StringJoiner(", ", "{", "}");
        for (Map.Entry<String, Object> entry : details.entrySet()) {
            String key = escapeJson(entry.getKey());
            Object val = entry.getValue();
            String valStr = val instanceof Number || val instanceof Boolean
                    ? String.valueOf(val)
                    : "\"" + escapeJson(String.valueOf(val)) + "\"";
            joiner.add("\"" + key + "\": " + valStr);
        }
        return joiner.toString();
    }

    private static String escapeJson(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }
}

