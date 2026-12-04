package com.examforge.result.controller;

import com.examforge.result.dto.ResultPublicationDtos.AnswerKeyCorrectionRequest;
import com.examforge.result.dto.ResultPublicationDtos.PublishResultsResponse;
import com.examforge.result.dto.ResultPublicationDtos.RegradeResponse;
import com.examforge.result.dto.ResultPublicationDtos.ResultSummaryResponse;
import com.examforge.result.service.ResultPublicationService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** REST API for teacher/admin result publication readiness, publishing, key correction, and regrading. */
@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
public class ResultPublicationController {

    private final ResultPublicationService resultPublicationService;

    public ResultPublicationController(ResultPublicationService resultPublicationService) {
        this.resultPublicationService = resultPublicationService;
    }

    @GetMapping("/exams/{examId}/results/summary")
    public ResponseEntity<ResultSummaryResponse> getSummary(
            @PathVariable Long examId, @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(resultPublicationService.getSummary(examId, user));
    }

    @PostMapping("/exams/{examId}/results/publish")
    public ResponseEntity<PublishResultsResponse> publishResults(
            @PathVariable Long examId, @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(resultPublicationService.publishResults(examId, user));
    }

    @PutMapping("/exams/{examId}/questions/{examQuestionId}/answer-key")
    public ResponseEntity<Void> correctAnswerKey(
            @PathVariable Long examId,
            @PathVariable Long examQuestionId,
            @Valid @RequestBody AnswerKeyCorrectionRequest request,
            @CurrentUser AuthenticatedUser user) {
        resultPublicationService.correctAnswerKey(examId, examQuestionId, request, user);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/exams/{examId}/regrade")
    public ResponseEntity<RegradeResponse> regradeExam(@PathVariable Long examId, @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(resultPublicationService.regradeExam(examId, user));
    }
}
