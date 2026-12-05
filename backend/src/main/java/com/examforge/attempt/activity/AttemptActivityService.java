package com.examforge.attempt.activity;

import com.examforge.attempt.AttemptErrorCodes;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.activity.AttemptActivityDtos.ActivityEventItem;
import com.examforge.attempt.activity.AttemptActivityDtos.ActivityEventRequest;
import com.examforge.attempt.activity.AttemptActivityDtos.ActivityEventsResponse;
import com.examforge.common.exception.ConflictException;
import com.examforge.common.exception.ForbiddenException;
import com.examforge.common.exception.NotFoundException;
import com.examforge.exam.ExamAccessPolicy;
import com.examforge.security.AuthenticatedUser;
import java.time.Clock;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Service enforcing ownership, active-attempt state, and 200-event cap for attempt signals. */
@Service
public class AttemptActivityService {

    public static final int MAX_EVENTS_PER_ATTEMPT = 200;

    private final AttemptActivityEventRepository activityEventRepository;
    private final ExamAttemptRepository examAttemptRepository;
    private final ExamAccessPolicy examAccessPolicy;
    private final Clock clock;

    public AttemptActivityService(
            AttemptActivityEventRepository activityEventRepository,
            ExamAttemptRepository examAttemptRepository,
            ExamAccessPolicy examAccessPolicy,
            Clock clock) {
        this.activityEventRepository = activityEventRepository;
        this.examAttemptRepository = examAttemptRepository;
        this.examAccessPolicy = examAccessPolicy;
        this.clock = clock;
    }

    @Transactional
    public void recordEvent(Long attemptId, ActivityEventRequest request, Long studentId) {
        ExamAttempt attempt = loadAttempt(attemptId);
        if (!attempt.getStudentId().equals(studentId)) {
            throw new ForbiddenException("You do not have permission to log activity events for this attempt.");
        }
        if (attempt.getStatus() != AttemptStatus.IN_PROGRESS) {
            throw new ConflictException(
                    AttemptErrorCodes.ATTEMPT_CLOSED,
                    "Activity events can only be recorded while the attempt is in progress.");
        }
        if (activityEventRepository.countByAttemptId(attemptId) >= MAX_EVENTS_PER_ATTEMPT) {
            return;
        }
        AttemptActivityEvent event = new AttemptActivityEvent(
                attemptId, request.eventType(), request.clientTimestamp(), clock.instant(), request.metadata());
        activityEventRepository.save(event);
    }

    @Transactional(readOnly = true)
    public ActivityEventsResponse getEvents(Long attemptId, AuthenticatedUser caller) {
        ExamAttempt attempt = loadAttempt(attemptId);
        examAccessPolicy.loadManageable(attempt.getExamId(), caller);

        List<AttemptActivityEvent> rows =
                activityEventRepository.findByAttemptIdOrderByServerReceivedAtAscIdAsc(attemptId);
        long tabHiddenCount = 0;
        long windowBlurCount = 0;
        long copyPasteCount = 0;
        for (AttemptActivityEvent row : rows) {
            switch (row.getEventType()) {
                case TAB_HIDDEN -> tabHiddenCount++;
                case WINDOW_BLUR -> windowBlurCount++;
                case COPY_ATTEMPT, PASTE_ATTEMPT -> copyPasteCount++;
            }
        }
        List<ActivityEventItem> items = rows.stream()
                .map(row -> new ActivityEventItem(
                        row.getId(),
                        row.getEventType(),
                        row.getClientTimestamp(),
                        row.getServerReceivedAt(),
                        row.getMetadataJson()))
                .toList();
        return new ActivityEventsResponse(attemptId, tabHiddenCount, windowBlurCount, copyPasteCount, items);
    }

    @Transactional(readOnly = true)
    public Map<Long, Long> countTabHiddenByAttemptIds(Collection<Long> attemptIds) {
        if (attemptIds == null || attemptIds.isEmpty()) {
            return Map.of();
        }
        List<Object[]> rows =
                activityEventRepository.countByAttemptIdsAndEventType(attemptIds, AttemptActivityEventType.TAB_HIDDEN);
        Map<Long, Long> counts = new LinkedHashMap<>();
        for (Object[] row : rows) {
            counts.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        return counts;
    }

    private ExamAttempt loadAttempt(Long attemptId) {
        return examAttemptRepository.findById(attemptId).orElseThrow(() -> NotFoundException.of("Attempt", attemptId));
    }
}
