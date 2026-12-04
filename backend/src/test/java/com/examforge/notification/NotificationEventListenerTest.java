package com.examforge.notification;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.GradingStatus;
import com.examforge.common.event.AttemptSubmittedEvent;
import com.examforge.notification.factory.NotificationFactory;
import com.examforge.notification.listener.NotificationEventListener;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class NotificationEventListenerTest {

    @Test
    void ntf07_listenerSwallowsPersistenceFailuresWithoutPropagating() {
        NotificationRepository repo = mock(NotificationRepository.class);
        when(repo.save(any())).thenThrow(new RuntimeException("Simulated DB failure"));

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-01T08:00:00Z"), ZoneOffset.UTC);
        NotificationFactory factory = new NotificationFactory(fixedClock);
        NotificationEventListener listener = new NotificationEventListener(repo, factory);

        AttemptSubmittedEvent event =
                new AttemptSubmittedEvent(1L, 2L, 3L, AttemptStatus.SUBMITTED, GradingStatus.FINALIZED);
        assertThatCode(() -> listener.onAttemptSubmitted(event)).doesNotThrowAnyException();
    }
}
