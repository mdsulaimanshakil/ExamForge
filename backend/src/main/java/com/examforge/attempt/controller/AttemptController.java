package com.examforge.attempt.controller;

import com.examforge.attempt.dto.AttemptDtos.AttemptSessionResponse;
import com.examforge.attempt.dto.AttemptDtos.SaveAck;
import com.examforge.attempt.dto.AttemptDtos.SaveAnswersRequest;
import com.examforge.attempt.dto.AttemptDtos.StartAttemptRequest;
import com.examforge.attempt.dto.AttemptDtos.StartAttemptResult;
import com.examforge.attempt.dto.AttemptDtos.SubmissionResponse;
import com.examforge.attempt.dto.AttemptDtos.SubmitAttemptRequest;
import com.examforge.attempt.service.AttemptAnswerService;
import com.examforge.attempt.service.AttemptFinalizer;
import com.examforge.attempt.service.AttemptStartService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@PreAuthorize("hasRole('STUDENT')")
public class AttemptController {

    private final AttemptStartService attemptStartService;
    private final AttemptAnswerService attemptAnswerService;
    private final AttemptFinalizer attemptFinalizer;

    public AttemptController(
            AttemptStartService attemptStartService,
            AttemptAnswerService attemptAnswerService,
            AttemptFinalizer attemptFinalizer) {
        this.attemptStartService = attemptStartService;
        this.attemptAnswerService = attemptAnswerService;
        this.attemptFinalizer = attemptFinalizer;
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

    @PutMapping("/api/v1/attempts/{attemptId}/answers")
    public ResponseEntity<SaveAck> saveAnswers(
            @PathVariable Long attemptId,
            @Valid @RequestBody SaveAnswersRequest request,
            @CurrentUser AuthenticatedUser currentUser) {
        return ResponseEntity.ok(attemptAnswerService.saveAnswers(attemptId, request, currentUser.id()));
    }

    @PostMapping("/api/v1/attempts/{attemptId}/submit")
    public ResponseEntity<SubmissionResponse> submit(
            @PathVariable Long attemptId,
            @Valid @RequestBody(required = false) SubmitAttemptRequest request,
            @CurrentUser AuthenticatedUser currentUser) {
        var finalAnswers = request != null ? request.answers() : null;
        return ResponseEntity.ok(attemptFinalizer.submitByStudent(attemptId, finalAnswers, currentUser.id()));
    }
}
