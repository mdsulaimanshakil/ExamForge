package com.examforge.result.controller;

import com.examforge.attempt.GradingStatus;
import com.examforge.common.web.PageResponse;
import com.examforge.result.dto.ResultDtos.AttemptReviewResponse;
import com.examforge.result.dto.ResultDtos.FinalizeAttemptResponse;
import com.examforge.result.dto.ResultDtos.ManualGradesRequest;
import com.examforge.result.dto.ResultDtos.SubmissionRow;
import com.examforge.result.service.ManualGradingService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST API for teacher submission inspection, manual short-answer grading, and finalization. */
@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
public class ManualGradingController {

    private final ManualGradingService manualGradingService;

    public ManualGradingController(ManualGradingService manualGradingService) {
        this.manualGradingService = manualGradingService;
    }

    @GetMapping("/exams/{examId}/submissions")
    public ResponseEntity<PageResponse<SubmissionRow>> listSubmissions(
            @PathVariable Long examId,
            @RequestParam(value = "gradingStatus", required = false) GradingStatus gradingStatus,
            @RequestParam(value = "q", required = false) String q,
            Pageable pageable,
            @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(manualGradingService.listSubmissions(examId, gradingStatus, q, pageable, user));
    }

    @GetMapping("/attempts/{attemptId}/review")
    public ResponseEntity<AttemptReviewResponse> getAttemptReview(
            @PathVariable Long attemptId, @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(manualGradingService.getAttemptReview(attemptId, user));
    }

    @PutMapping("/attempts/{attemptId}/manual-grades")
    public ResponseEntity<AttemptReviewResponse> saveManualGrades(
            @PathVariable Long attemptId,
            @Valid @RequestBody ManualGradesRequest request,
            @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(manualGradingService.saveManualGrades(attemptId, request, user));
    }

    @PostMapping("/attempts/{attemptId}/finalize")
    public ResponseEntity<FinalizeAttemptResponse> finalizeAttempt(
            @PathVariable Long attemptId, @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(manualGradingService.finalizeAttempt(attemptId, user));
    }
}
