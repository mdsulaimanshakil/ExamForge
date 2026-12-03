package com.examforge.common.event;

import java.util.Map;

public record AuditEvent(
        Long actorId, String action, String entityType, String entityId, Map<String, Object> details) {}
