package com.examforge.result.controller;

import com.examforge.common.web.PageResponse;
import com.examforge.result.dto.ResultPublicationDtos.StudentResultDetail;
import com.examforge.result.dto.ResultPublicationDtos.StudentResultRow;
import com.examforge.result.service.StudentResultQuery;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API for student-facing result history and detailed breakdowns.
 *
 * <p>Injects {@link StudentResultQuery} so every call passes through {@code
 * StudentResultProtectionProxy}.
 */
@RestController
@RequestMapping("/api/v1/student/results")
@PreAuthorize("hasRole('STUDENT')")
public class StudentResultController {

    private final StudentResultQuery studentResultQuery;

    public StudentResultController(StudentResultQuery studentResultQuery) {
        this.studentResultQuery = studentResultQuery;
    }

    @GetMapping
    public ResponseEntity<PageResponse<StudentResultRow>> listStudentResults(
            Pageable pageable, @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(studentResultQuery.listStudentResults(user.id(), pageable));
    }

    @GetMapping("/{attemptId}")
    public ResponseEntity<StudentResultDetail> getStudentResultDetail(
            @PathVariable Long attemptId, @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(studentResultQuery.getStudentResultDetail(attemptId, user.id()));
    }
}

