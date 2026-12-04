package com.examforge.question.controller;

import com.examforge.common.web.PageResponse;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.question.dto.QuestionFilter;
import com.examforge.question.dto.QuestionRequest;
import com.examforge.question.dto.QuestionResponse;
import com.examforge.question.dto.QuestionSummary;
import com.examforge.question.service.QuestionService;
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
@RequestMapping("/api/v1/questions")
@PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
public class QuestionController {

    private final QuestionService questionService;

    public QuestionController(QuestionService questionService) {
        this.questionService = questionService;
    }

    @GetMapping
    public ResponseEntity<PageResponse<QuestionSummary>> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Long subjectId,
            @RequestParam(required = false) Long topicId,
            @RequestParam(required = false) QuestionType type,
            @RequestParam(required = false) Difficulty difficulty,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) Boolean mine,
            @RequestParam(required = false) Boolean deleted,
            Pageable pageable,
            @CurrentUser AuthenticatedUser currentUser) {
        QuestionFilter filter = new QuestionFilter(q, subjectId, topicId, type, difficulty, tag, mine, deleted);
        return ResponseEntity.ok(questionService.search(filter, pageable, currentUser));
    }

    @GetMapping("/{id}")
    public ResponseEntity<QuestionResponse> getById(@PathVariable Long id, @CurrentUser AuthenticatedUser currentUser) {
        return ResponseEntity.ok(questionService.getById(id, currentUser));
    }

    @PostMapping
    public ResponseEntity<QuestionResponse> create(
            @Valid @RequestBody QuestionRequest request, @CurrentUser AuthenticatedUser currentUser) {
        QuestionResponse created = questionService.create(request, currentUser);
        return ResponseEntity.created(URI.create("/api/v1/questions/" + created.id()))
                .body(created);
    }

    @PutMapping("/{id}")
    public ResponseEntity<QuestionResponse> update(
            @PathVariable Long id,
            @Valid @RequestBody QuestionRequest request,
            @CurrentUser AuthenticatedUser currentUser) {
        return ResponseEntity.ok(questionService.update(id, request, currentUser));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> softDelete(@PathVariable Long id, @CurrentUser AuthenticatedUser currentUser) {
        questionService.softDelete(id, currentUser);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/restore")
    public ResponseEntity<QuestionResponse> restore(@PathVariable Long id, @CurrentUser AuthenticatedUser currentUser) {
        return ResponseEntity.ok(questionService.restore(id, currentUser));
    }

    @PostMapping("/{id}/duplicate")
    public ResponseEntity<QuestionResponse> duplicate(
            @PathVariable Long id, @CurrentUser AuthenticatedUser currentUser) {
        QuestionResponse copy = questionService.duplicate(id, currentUser);
        return ResponseEntity.created(URI.create("/api/v1/questions/" + copy.id()))
                .body(copy);
    }
}
