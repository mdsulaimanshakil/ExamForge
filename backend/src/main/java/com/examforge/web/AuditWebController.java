package com.examforge.web;

import com.examforge.audit.AuditActions;
import com.examforge.audit.AuditDtos.AuditLogResponse;
import com.examforge.audit.service.AuditLogService;
import com.examforge.common.web.PageResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Admin Thymeleaf controller for exploring append-only system audit logs. */
@Controller
@PreAuthorize("hasRole('ADMIN')")
public class AuditWebController {

    private static final List<String> ENTITY_TYPES =
            List.of("USER", "EXAM", "EXAM_QUESTION", "ATTEMPT", "QUESTION");

    private final AuditLogService auditLogService;

    public AuditWebController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    @GetMapping({"/admin/audit-logs", "/admin/audit"})
    public String list(
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @PageableDefault(size = 20) Pageable pageable,
            Model model) {
        Instant fromInstant = parseBound(from, false);
        Instant toInstant = parseBound(to, true);
        PageResponse<AuditLogResponse> page =
                auditLogService.search(null, actor, action, entityType, fromInstant, toInstant, pageable);
        model.addAttribute("page", page);
        model.addAttribute("actions", AuditActions.ALL);
        model.addAttribute("entityTypes", ENTITY_TYPES);
        model.addAttribute("actor", actor);
        model.addAttribute("action", action);
        model.addAttribute("entityType", entityType);
        model.addAttribute("from", from);
        model.addAttribute("to", to);
        return "admin/audit/list";
    }

    private static Instant parseBound(String raw, boolean endOfDay) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        try {
            if (trimmed.length() == 10) {
                LocalDate date = LocalDate.parse(trimmed);
                LocalTime time = endOfDay ? LocalTime.MAX : LocalTime.MIN;
                return date.atTime(time).toInstant(ZoneOffset.UTC);
            }
            return Instant.parse(trimmed);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }
}

