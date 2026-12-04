package com.examforge.subject.controller;

import com.examforge.common.web.PageResponse;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import com.examforge.subject.dto.TaxonomyDtos.SubjectRequest;
import com.examforge.subject.dto.TaxonomyDtos.SubjectResponse;
import com.examforge.subject.dto.TaxonomyDtos.SubjectUpdateRequest;
import com.examforge.subject.dto.TaxonomyDtos.TagRequest;
import com.examforge.subject.dto.TaxonomyDtos.TagResponse;
import com.examforge.subject.dto.TaxonomyDtos.TopicRequest;
import com.examforge.subject.dto.TaxonomyDtos.TopicResponse;
import com.examforge.subject.service.TaxonomyService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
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

/** REST API for subjects, topics, and tags under {@code /api/v1}. */
@RestController
@RequestMapping("/api/v1")
public class TaxonomyController {

    private final TaxonomyService taxonomyService;

    public TaxonomyController(TaxonomyService taxonomyService) {
        this.taxonomyService = taxonomyService;
    }

    @GetMapping("/subjects")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<PageResponse<SubjectResponse>> listSubjects(
            @RequestParam(value = "q", required = false) String q, Pageable pageable) {
        return ResponseEntity.ok(taxonomyService.listSubjects(q, pageable));
    }

    @PostMapping("/subjects")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ResponseEntity<SubjectResponse> createSubject(
            @Valid @RequestBody SubjectRequest request, @CurrentUser AuthenticatedUser user) {
        SubjectResponse created = taxonomyService.createSubject(request, user.id());
        return ResponseEntity.created(URI.create("/api/v1/subjects/" + created.id()))
                .body(created);
    }

    @PutMapping("/subjects/{id}")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ResponseEntity<SubjectResponse> updateSubject(
            @PathVariable Long id, @Valid @RequestBody SubjectUpdateRequest request) {
        return ResponseEntity.ok(taxonomyService.updateSubject(id, request));
    }

    @DeleteMapping("/subjects/{id}")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ResponseEntity<Void> deleteSubject(@PathVariable Long id) {
        taxonomyService.deleteSubject(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/subjects/{id}/topics")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<TopicResponse>> listTopics(@PathVariable Long id) {
        return ResponseEntity.ok(taxonomyService.listTopics(id));
    }

    @PostMapping("/subjects/{id}/topics")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ResponseEntity<TopicResponse> createTopic(
            @PathVariable Long id, @Valid @RequestBody TopicRequest request) {
        TopicResponse created = taxonomyService.createTopic(id, request);
        return ResponseEntity.created(URI.create("/api/v1/topics/" + created.id()))
                .body(created);
    }

    @PutMapping("/topics/{id}")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ResponseEntity<TopicResponse> updateTopic(
            @PathVariable Long id, @Valid @RequestBody TopicRequest request) {
        return ResponseEntity.ok(taxonomyService.updateTopic(id, request));
    }

    @DeleteMapping("/topics/{id}")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ResponseEntity<Void> deleteTopic(@PathVariable Long id) {
        taxonomyService.deleteTopic(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/tags")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ResponseEntity<List<TagResponse>> searchTags(@RequestParam(value = "q", required = false) String q) {
        return ResponseEntity.ok(taxonomyService.searchTags(q));
    }

    @PostMapping("/tags")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ResponseEntity<TagResponse> upsertTag(@Valid @RequestBody TagRequest request) {
        return ResponseEntity.ok(taxonomyService.upsertTag(request));
    }
}

