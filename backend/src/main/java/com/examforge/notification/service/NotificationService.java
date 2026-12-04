package com.examforge.notification.service;

import com.examforge.common.exception.NotFoundException;
import com.examforge.common.web.PageResponse;
import com.examforge.common.web.Pageables;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamAccessPolicy;
import com.examforge.notification.Notification;
import com.examforge.notification.NotificationRepository;
import com.examforge.notification.dto.NotificationDtos.AnnouncementRequest;
import com.examforge.notification.dto.NotificationDtos.AnnouncementResponse;
import com.examforge.notification.dto.NotificationDtos.NotificationResponse;
import com.examforge.notification.dto.NotificationDtos.UnreadCountResponse;
import com.examforge.notification.factory.NotificationFactory;
import com.examforge.security.AuthenticatedUser;
import com.examforge.user.Role;
import com.examforge.user.UserStatus;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Service for querying, reading, and dispatching in-app notifications. */
@Service
@Transactional(readOnly = true)
public class NotificationService {

    private static final Set<String> SORT_FIELDS = Set.of("createdAt", "id");
    private static final Sort DEFAULT_SORT = Sort.by("createdAt").descending();

    private final NotificationRepository notificationRepository;
    private final NotificationFactory notificationFactory;
    private final ExamAccessPolicy examAccessPolicy;
    private final Clock clock;

    public NotificationService(
            NotificationRepository notificationRepository,
            NotificationFactory notificationFactory,
            ExamAccessPolicy examAccessPolicy,
            Clock clock) {
        this.notificationRepository = notificationRepository;
        this.notificationFactory = notificationFactory;
        this.examAccessPolicy = examAccessPolicy;
        this.clock = clock;
    }

    public PageResponse<NotificationResponse> listForUser(Long userId, boolean unreadOnly, Pageable pageable) {
        Pageable safePageable = Pageables.sanitize(pageable, SORT_FIELDS, DEFAULT_SORT);
        Page<Notification> page = unreadOnly
                ? notificationRepository.findByRecipientIdAndReadAtIsNullOrderByCreatedAtDesc(userId, safePageable)
                : notificationRepository.findByRecipientIdOrderByCreatedAtDesc(userId, safePageable);
        return PageResponse.from(page, NotificationService::toResponse);
    }

    public UnreadCountResponse unreadCount(Long userId) {
        return new UnreadCountResponse(notificationRepository.countByRecipientIdAndReadAtIsNull(userId));
    }

    @Transactional
    public void markRead(Long notificationId, Long userId) {
        Notification notification = notificationRepository
                .findByIdAndRecipientId(notificationId, userId)
                .orElseThrow(() -> NotFoundException.of("Notification", notificationId));
        if (notification.getReadAt() == null) {
            notification.setReadAt(clock.instant());
            notificationRepository.save(notification);
        }
    }

    @Transactional
    public void markAllRead(Long userId) {
        notificationRepository.markAllReadForRecipient(userId, clock.instant());
    }

    @Transactional
    public AnnouncementResponse sendExamAnnouncement(
            Long examId, AnnouncementRequest request, AuthenticatedUser currentUser) {
        Exam exam = examAccessPolicy.loadManageable(examId, currentUser);
        List<Long> studentIds = notificationRepository.findUserIdsByRoleAndStatus(Role.STUDENT, UserStatus.ACTIVE);
        if (studentIds.isEmpty()) {
            return new AnnouncementResponse(0);
        }
        String title = request.title().trim();
        String message = request.message().trim();
        List<Notification> batch = studentIds.stream()
                .map(id -> notificationFactory.forAnnouncement(id, exam.getId(), exam.getTitle(), title, message))
                .toList();
        notificationRepository.saveAll(batch);
        return new AnnouncementResponse(batch.size());
    }

    private static NotificationResponse toResponse(Notification n) {
        boolean read = n.getReadAt() != null;
        return new NotificationResponse(
                n.getId(), n.getType(), n.getTitle(), n.getMessage(), n.getLink(), n.getCreatedAt(), read);
    }
}
