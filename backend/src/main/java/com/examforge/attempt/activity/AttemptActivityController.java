package com.examforge.attempt.activity;

import com.examforge.attempt.activity.AttemptActivityDtos.ActivityEventRequest;
import com.examforge.attempt.activity.AttemptActivityDtos.ActivityEventsResponse;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for recording student attempt focus/clipboard signals and teacher review. */
@RestController
@RequestMapping("/api/v1/attempts")
public class AttemptActivityController {

    private final AttemptActivityService attemptActivityService;

    public AttemptActivityController(AttemptActivityService attemptActivityService) {
        this.attemptActivityService = attemptActivityService;
    }

    @PostMapping("/{attemptId}/events")
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<Void> recordEvent(
            @PathVariable Long attemptId,
            @Valid @RequestBody ActivityEventRequest request,
            @CurrentUser AuthenticatedUser currentUser) {
        attemptActivityService.recordEvent(attemptId, request, currentUser.id());
        return ResponseEntity.accepted().build();
    }

    @GetMapping("/{attemptId}/events")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ResponseEntity<ActivityEventsResponse> getEvents(
            @PathVariable Long attemptId, @CurrentUser AuthenticatedUser currentUser) {
        return ResponseEntity.ok(attemptActivityService.getEvents(attemptId, currentUser));
    }
}

