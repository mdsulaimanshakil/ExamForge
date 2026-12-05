package com.examforge.attempt.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.activity.AttemptActivityDtos.ActivityEventRequest;
import com.examforge.attempt.activity.AttemptActivityDtos.ActivityEventsResponse;
import com.examforge.common.exception.ConflictException;
import com.examforge.common.exception.ForbiddenException;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamAccessPolicy;
import com.examforge.security.AuthenticatedUser;
import com.examforge.support.MutableClock;
import com.examforge.user.Role;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class AttemptActivityServiceTest {

    private AttemptActivityEventRepository activityEventRepository;
    private ExamAttemptRepository examAttemptRepository;
    private ExamAccessPolicy examAccessPolicy;
    private MutableClock clock;
    private AttemptActivityService service;

    @BeforeEach
    void setUp() {
        activityEventRepository = mock(AttemptActivityEventRepository.class);
        examAttemptRepository = mock(ExamAttemptRepository.class);
        examAccessPolicy = mock(ExamAccessPolicy.class);
        clock = new MutableClock(Instant.parse("2026-12-05T10:00:00Z"), ZoneOffset.UTC);
        service = new AttemptActivityService(activityEventRepository, examAttemptRepository, examAccessPolicy, clock);
    }

    @Test
    void recordEventEnforcesOwnershipStateAnd200EventCap() {
        ExamAttempt attempt = buildAttempt(10L, 5L, 20L, AttemptStatus.IN_PROGRESS);
        when(examAttemptRepository.findById(10L)).thenReturn(Optional.of(attempt));

        ActivityEventRequest request = new ActivityEventRequest(
                AttemptActivityEventType.TAB_HIDDEN, clock.instant().minusSeconds(1), Map.of("source", "visibility"));

        // Non-owner student -> 403
        assertThatThrownBy(() -> service.recordEvent(10L, request, 99L)).isInstanceOf(ForbiddenException.class);

        // Under cap -> persists
        when(activityEventRepository.countByAttemptId(10L)).thenReturn(3L);
        service.recordEvent(10L, request, 20L);
        verify(activityEventRepository).save(any(AttemptActivityEvent.class));

        // At cap (200) -> accepted without persisting extra rows
        when(activityEventRepository.countByAttemptId(10L))
                .thenReturn((long) AttemptActivityService.MAX_EVENTS_PER_ATTEMPT);
        AttemptActivityEventRepository repoMock = mock(AttemptActivityEventRepository.class);
        AttemptActivityService cappedService =
                new AttemptActivityService(repoMock, examAttemptRepository, examAccessPolicy, clock);
        when(repoMock.countByAttemptId(10L)).thenReturn(200L);
        cappedService.recordEvent(10L, request, 20L);
        verify(repoMock, never()).save(any());

        // Submitted attempt -> 409
        attempt.setStatus(AttemptStatus.SUBMITTED);
        assertThatThrownBy(() -> service.recordEvent(10L, request, 20L)).isInstanceOf(ConflictException.class);
    }

    @Test
    void getEventsAggregatesCountsAndBatchCountHandlesEmptyInput() {
        ExamAttempt attempt = buildAttempt(10L, 5L, 20L, AttemptStatus.SUBMITTED);
        when(examAttemptRepository.findById(10L)).thenReturn(Optional.of(attempt));
        AuthenticatedUser teacher = new AuthenticatedUser(7L, "t@examforge.local", Role.TEACHER);
        Exam exam = new Exam("Midterm", "Desc", "Instr", 1L, 7L);
        when(examAccessPolicy.loadManageable(5L, teacher)).thenReturn(exam);

        AttemptActivityEvent e1 =
                new AttemptActivityEvent(10L, AttemptActivityEventType.TAB_HIDDEN, null, clock.instant(), Map.of());
        AttemptActivityEvent e2 = new AttemptActivityEvent(
                10L, AttemptActivityEventType.WINDOW_BLUR, null, clock.instant().plusSeconds(5), Map.of());
        AttemptActivityEvent e3 = new AttemptActivityEvent(
                10L,
                AttemptActivityEventType.COPY_ATTEMPT,
                null,
                clock.instant().plusSeconds(10),
                Map.of());
        AttemptActivityEvent e4 = new AttemptActivityEvent(
                10L,
                AttemptActivityEventType.PASTE_ATTEMPT,
                null,
                clock.instant().plusSeconds(12),
                Map.of());
        when(activityEventRepository.findByAttemptIdOrderByServerReceivedAtAscIdAsc(10L))
                .thenReturn(List.of(e1, e2, e3, e4));

        ActivityEventsResponse response = service.getEvents(10L, teacher);
        assertThat(response.tabHiddenCount()).isEqualTo(1L);
        assertThat(response.windowBlurCount()).isEqualTo(1L);
        assertThat(response.copyPasteCount()).isEqualTo(2L);
        assertThat(response.events()).hasSize(4);

        assertThat(service.countTabHiddenByAttemptIds(List.of())).isEmpty();
        when(activityEventRepository.countByAttemptIdsAndEventType(List.of(10L), AttemptActivityEventType.TAB_HIDDEN))
                .thenReturn(List.<Object[]>of(new Object[] {10L, 3L}));
        assertThat(service.countTabHiddenByAttemptIds(List.of(10L))).containsEntry(10L, 3L);
    }

    private static ExamAttempt buildAttempt(Long attemptId, Long examId, Long studentId, AttemptStatus status) {
        Instant now = Instant.parse("2026-12-05T09:00:00Z");
        ExamAttempt attempt = new ExamAttempt(
                examId, studentId, 1, now, now.plusSeconds(3600), 1L, List.of(1L), "127.0.0.1", "JUnit");
        ReflectionTestUtils.setField(attempt, "id", attemptId);
        attempt.setStatus(status);
        return attempt;
    }
}
