package com.examforge.notification.dto;

import com.examforge.notification.NotificationType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** Co-located request and response records for notifications and exam announcements. */
public final class NotificationDtos {

    private NotificationDtos() {}

    public record NotificationResponse(
            Long id,
            NotificationType type,
            String title,
            String message,
            String link,
            Instant createdAt,
            boolean read) {}

    public record UnreadCountResponse(long count) {}

    public record AnnouncementRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 2000) String message) {}

    public record AnnouncementResponse(int recipients) {}
}

