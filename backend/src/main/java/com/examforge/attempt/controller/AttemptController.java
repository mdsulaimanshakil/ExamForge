package com.examforge.attempt.controller;

import com.examforge.attempt.dto.AttemptDtos.AttemptSessionResponse;
import com.examforge.attempt.dto.AttemptDtos.StartAttemptRequest;
import com.examforge.attempt.dto.AttemptDtos.StartAttemptResult;
import com.examforge.attempt.service.AttemptStartService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@PreAuthorize("hasRole('STUDENT')")
public class AttemptController {

    private final AttemptStartService attemptStartService;

    public AttemptController(AttemptStartService attemptStartService) {
        this.attemptStartService = attemptStartService;
    }

    @PostMapping("/api/v1/student/exams/{examId}/attempts")
    public ResponseEntity<AttemptSessionResponse> startOrResume(
            @PathVariable Long examId,
            @RequestBody(required = false) StartAttemptRequest request,
            @CurrentUser AuthenticatedUser currentUser,
            HttpServletRequest httpRequest) {
        String accessCode = request != null ? request.accessCode() : null;
        StartAttemptResult result = attemptStartService.startOrResume(
                examId,
                accessCode,
                currentUser.id(),
                httpRequest.getRemoteAddr(),
                httpRequest.getHeader(HttpHeaders.USER_AGENT));
        if (result.created()) {
            return ResponseEntity.created(
                            URI.create("/api/v1/attempts/" + result.session().attemptId()))
                    .body(result.session());
        }
        return ResponseEntity.ok(result.session());
    }

    @GetMapping("/api/v1/attempts/{attemptId}")
    public ResponseEntity<AttemptSessionResponse> getSession(
            @PathVariable Long attemptId, @CurrentUser AuthenticatedUser currentUser) {
        return ResponseEntity.ok(attemptStartService.getAttemptSession(attemptId, currentUser.id()));
    }
}
