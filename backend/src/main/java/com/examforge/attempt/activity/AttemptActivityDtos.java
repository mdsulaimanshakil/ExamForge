package com.examforge.attempt.activity;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Co-located DTO records for attempt activity signal logging and teacher review timelines. */
public final class AttemptActivityDtos {

    private AttemptActivityDtos() {}

    public record ActivityEventRequest(
            @NotNull AttemptActivityEventType eventType,
            Instant clientTimestamp,
            @Size(max = 16) Map<String, Object> metadata) {}

    public record ActivityEventItem(
            Long id,
            AttemptActivityEventType eventType,
            Instant clientTimestamp,
            Instant serverReceivedAt,
            Map<String, Object> metadata) {}

    public record ActivityEventsResponse(
            Long attemptId,
            long tabHiddenCount,
            long windowBlurCount,
            long copyPasteCount,
            List<ActivityEventItem> events) {}
}
