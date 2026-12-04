package com.examforge.notification.controller;

import com.examforge.common.web.PageResponse;
import com.examforge.notification.dto.NotificationDtos.AnnouncementRequest;
import com.examforge.notification.dto.NotificationDtos.AnnouncementResponse;
import com.examforge.notification.dto.NotificationDtos.NotificationResponse;
import com.examforge.notification.dto.NotificationDtos.UnreadCountResponse;
import com.examforge.notification.service.NotificationService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST API for in-app notifications and teacher exam announcements. */
@RestController
@RequestMapping("/api/v1")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping("/notifications")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<PageResponse<NotificationResponse>> listNotifications(
            @RequestParam(value = "unreadOnly", defaultValue = "false") boolean unreadOnly,
            Pageable pageable,
            @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(notificationService.listForUser(user.id(), unreadOnly, pageable));
    }

    @GetMapping("/notifications/unread-count")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<UnreadCountResponse> unreadCount(@CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(notificationService.unreadCount(user.id()));
    }

    @PatchMapping("/notifications/{id}/read")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Void> markRead(@PathVariable Long id, @CurrentUser AuthenticatedUser user) {
        notificationService.markRead(id, user.id());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/notifications/read-all")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Void> markAllRead(@CurrentUser AuthenticatedUser user) {
        notificationService.markAllRead(user.id());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/exams/{examId}/announcements")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ResponseEntity<AnnouncementResponse> announce(
            @PathVariable Long examId,
            @Valid @RequestBody AnnouncementRequest request,
            @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.accepted().body(notificationService.sendExamAnnouncement(examId, request, user));
    }
}

