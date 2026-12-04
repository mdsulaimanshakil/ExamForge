package com.examforge.web;

import com.examforge.common.exception.ApiException;
import com.examforge.common.web.PageResponse;
import com.examforge.notification.NotificationType;
import com.examforge.notification.dto.NotificationDtos.AnnouncementRequest;
import com.examforge.notification.dto.NotificationDtos.AnnouncementResponse;
import com.examforge.notification.dto.NotificationDtos.NotificationResponse;
import com.examforge.notification.service.NotificationService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Thymeleaf & HTMX controller for notification bell, notification centre, and announcements. */
@Controller
@PreAuthorize("isAuthenticated()")
public class NotificationWebController {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH);

    private final NotificationService notificationService;
    private final Clock clock;

    public NotificationWebController(NotificationService notificationService, Clock clock) {
        this.notificationService = notificationService;
        this.clock = clock;
    }

    /** Display view model for bell popover and notification centre rows. */
    public record NotificationItem(
            Long id,
            NotificationType type,
            String title,
            String message,
            String link,
            Instant createdAt,
            boolean read,
            String relativeTime) {}

    @GetMapping("/notifications/bell")
    public String bellWidget(@CurrentUser AuthenticatedUser user, Model model) {
        populateBellModel(user.id(), model);
        return "notifications/bell-fragment :: bellWidget";
    }

    @GetMapping("/notifications")
    public String index(
            @RequestParam(defaultValue = "all") String filter,
            @PageableDefault(size = 20) Pageable pageable,
            @CurrentUser AuthenticatedUser user,
            Model model) {
        boolean unreadOnly = "unread".equalsIgnoreCase(filter);
        String activeFilter = unreadOnly ? "unread" : "all";
        PageResponse<NotificationResponse> page =
                notificationService.listForUser(user.id(), unreadOnly, pageable);
        long unreadCount = notificationService.unreadCount(user.id()).count();
        Instant now = clock.instant();
        Map<String, List<NotificationItem>> groups = groupByDay(page.content(), now);

        model.addAttribute("page", page);
        model.addAttribute("groups", groups);
        model.addAttribute("filter", activeFilter);
        model.addAttribute("unreadCount", unreadCount);
        return "notifications/index";
    }

    @PostMapping("/notifications/{id}/read")
    public String markRead(
            @PathVariable Long id,
            @RequestParam(defaultValue = "false") boolean redirect,
            @RequestParam(required = false) String target,
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            @CurrentUser AuthenticatedUser user,
            Model model) {
        notificationService.markRead(id, user.id());
        if (hxRequest != null) {
            populateBellModel(user.id(), model);
            return "notifications/bell-fragment :: bellWidget";
        }
        if (redirect && isSafeInternalPath(target)) {
            return "redirect:" + target;
        }
        return "redirect:/notifications";
    }

    @PostMapping("/notifications/read-all")
    public String markAllRead(
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            @CurrentUser AuthenticatedUser user,
            Model model,
            RedirectAttributes redirect) {
        notificationService.markAllRead(user.id());
        if (hxRequest != null) {
            populateBellModel(user.id(), model);
            return "notifications/bell-fragment :: bellWidget";
        }
        redirect.addFlashAttribute("successMessage", "All notifications marked as read.");
        return "redirect:/notifications";
    }

    @PostMapping("/teacher/exams/{examId}/announcements")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public String sendAnnouncement(
            @PathVariable Long examId,
            @RequestParam String title,
            @RequestParam String message,
            @CurrentUser AuthenticatedUser user,
            RedirectAttributes redirect) {
        String cleanTitle = title == null ? "" : title.trim();
        String cleanMsg = message == null ? "" : message.trim();
        boolean badLength = cleanTitle.length() > 200 || cleanMsg.length() > 2000;
        if (cleanTitle.isEmpty() || cleanMsg.isEmpty() || badLength) {
            redirect.addFlashAttribute(
                    "errorMessage", "Title (1-200 chars) and message (1-2000 chars) are required.");
            return "redirect:/teacher/exams/" + examId;
        }
        try {
            AnnouncementRequest request = new AnnouncementRequest(cleanTitle, cleanMsg);
            AnnouncementResponse res =
                    notificationService.sendExamAnnouncement(examId, request, user);
            String ok = "Announcement sent to " + res.recipients() + " students.";
            redirect.addFlashAttribute("successMessage", ok);
        } catch (ApiException ex) {
            redirect.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/teacher/exams/" + examId;
    }

    private void populateBellModel(Long userId, Model model) {
        long unreadCount = notificationService.unreadCount(userId).count();
        String badgeText = unreadCount > 99 ? "99+" : String.valueOf(unreadCount);
        PageRequest topFive = PageRequest.of(0, 5);
        List<NotificationResponse> raw =
                notificationService.listForUser(userId, false, topFive).content();
        Instant now = clock.instant();
        List<NotificationItem> bellItems =
                raw.stream().map(n -> toItem(n, now)).toList();

        model.addAttribute("unreadCount", unreadCount);
        model.addAttribute("badgeText", badgeText);
        model.addAttribute("bellItems", bellItems);
    }

    private static Map<String, List<NotificationItem>> groupByDay(
            List<NotificationResponse> items, Instant now) {
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        LocalDate yesterday = today.minusDays(1);
        Map<String, List<NotificationItem>> groups = new LinkedHashMap<>();
        for (NotificationResponse n : items) {
            LocalDate date = LocalDate.ofInstant(n.createdAt(), ZoneOffset.UTC);
            String label;
            if (date.equals(today)) {
                label = "Today";
            } else if (date.equals(yesterday)) {
                label = "Yesterday";
            } else {
                label = DATE_FORMAT.format(date);
            }
            groups.computeIfAbsent(label, k -> new ArrayList<>()).add(toItem(n, now));
        }
        return groups;
    }

    private static NotificationItem toItem(NotificationResponse n, Instant now) {
        return new NotificationItem(
                n.id(),
                n.type(),
                n.title(),
                n.message(),
                n.link(),
                n.createdAt(),
                n.read(),
                formatRelative(n.createdAt(), now));
    }

    private static String formatRelative(Instant createdAt, Instant now) {
        Duration elapsed = Duration.between(createdAt, now);
        long minutes = Math.max(0, elapsed.toMinutes());
        if (minutes < 1) {
            return "Just now";
        }
        if (minutes < 60) {
            return minutes + "m ago";
        }
        long hours = elapsed.toHours();
        if (hours < 24) {
            return hours + "h ago";
        }
        return elapsed.toDays() + "d ago";
    }

    private static boolean isSafeInternalPath(String candidate) {
        return candidate != null && candidate.startsWith("/") && !candidate.startsWith("//");
    }
}
