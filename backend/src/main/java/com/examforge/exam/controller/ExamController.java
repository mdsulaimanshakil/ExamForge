package com.examforge.exam.controller;

import com.examforge.common.web.PageResponse;
import com.examforge.exam.ExamAvailability;
import com.examforge.exam.ExamStatus;
import com.examforge.exam.dto.ExamDtos.CancelExamRequest;
import com.examforge.exam.dto.ExamDtos.ExamDetail;
import com.examforge.exam.dto.ExamDtos.ExamQuestionsRequest;
import com.examforge.exam.dto.ExamDtos.ExamRequest;
import com.examforge.exam.dto.ExamDtos.ExamSummary;
import com.examforge.exam.service.ExamService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/exams")
@PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
public class ExamController {

    private final ExamService examService;

    public ExamController(ExamService examService) {
        this.examService = examService;
    }

    @GetMapping
    public ResponseEntity<PageResponse<ExamSummary>> list(
            @RequestParam(required = false) ExamStatus status,
            @RequestParam(required = false) ExamAvailability availability,
            @RequestParam(required = false) Long subjectId,
            @RequestParam(required = false) String q,
            Pageable pageable,
            @CurrentUser AuthenticatedUser currentUser) {
        return ResponseEntity.ok(examService.list(status, availability, subjectId, q, pageable, currentUser));
    }

    @PostMapping
    public ResponseEntity<ExamDetail> create(
            @Valid @RequestBody ExamRequest request, @CurrentUser AuthenticatedUser currentUser) {
        ExamDetail created = examService.create(request, currentUser);
        return ResponseEntity.created(URI.create("/api/v1/exams/" + created.id()))
                .body(created);
    }

    @GetMapping("/{id}")
    public ResponseEntity<ExamDetail> getDetail(@PathVariable Long id, @CurrentUser AuthenticatedUser currentUser) {
        return ResponseEntity.ok(examService.getDetail(id, currentUser));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ExamDetail> update(
            @PathVariable Long id,
            @Valid @RequestBody ExamRequest request,
            @CurrentUser AuthenticatedUser currentUser) {
        return ResponseEntity.ok(examService.update(id, request, currentUser));
    }

    @PutMapping("/{id}/questions")
    public ResponseEntity<ExamDetail> replaceQuestions(
            @PathVariable Long id,
            @Valid @RequestBody ExamQuestionsRequest request,
            @CurrentUser AuthenticatedUser currentUser) {
        return ResponseEntity.ok(examService.replaceQuestions(id, request, currentUser));
    }

    @PostMapping("/{id}/publish")
    public ResponseEntity<ExamDetail> publish(@PathVariable Long id, @CurrentUser AuthenticatedUser currentUser) {
        return ResponseEntity.ok(examService.publish(id, currentUser));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<ExamDetail> cancel(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) CancelExamRequest request,
            @CurrentUser AuthenticatedUser currentUser) {
        return ResponseEntity.ok(examService.cancel(id, request, currentUser));
    }

    @PostMapping("/{id}/archive")
    public ResponseEntity<ExamDetail> archive(@PathVariable Long id, @CurrentUser AuthenticatedUser currentUser) {
        return ResponseEntity.ok(examService.archive(id, currentUser));
    }

    @PostMapping("/{id}/duplicate")
    public ResponseEntity<ExamDetail> duplicate(@PathVariable Long id, @CurrentUser AuthenticatedUser currentUser) {
        ExamDetail copy = examService.duplicate(id, currentUser);
        return ResponseEntity.created(URI.create("/api/v1/exams/" + copy.id())).body(copy);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> softDelete(@PathVariable Long id, @CurrentUser AuthenticatedUser currentUser) {
        examService.softDelete(id, currentUser);
        return ResponseEntity.noContent().build();
    }
}
