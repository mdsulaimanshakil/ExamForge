package com.examforge.attempt.controller;

import com.examforge.attempt.StudentExamBucket;
import com.examforge.attempt.dto.AttemptDtos.StudentExamCard;
import com.examforge.attempt.dto.AttemptDtos.StudentExamInstructions;
import com.examforge.attempt.service.StudentExamService;
import com.examforge.common.web.PageResponse;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/student/exams")
@PreAuthorize("hasRole('STUDENT')")
public class StudentExamController {

    private final StudentExamService studentExamService;

    public StudentExamController(StudentExamService studentExamService) {
        this.studentExamService = studentExamService;
    }

    @GetMapping
    public ResponseEntity<PageResponse<StudentExamCard>> list(
            @RequestParam(required = false) StudentExamBucket bucket,
            Pageable pageable,
            @CurrentUser AuthenticatedUser currentUser) {
        return ResponseEntity.ok(studentExamService.listExams(currentUser.id(), bucket, pageable));
    }

    @GetMapping("/{examId}")
    public ResponseEntity<StudentExamInstructions> getInstructions(
            @PathVariable Long examId, @CurrentUser AuthenticatedUser currentUser) {
        return ResponseEntity.ok(studentExamService.getInstructions(examId, currentUser.id()));
    }
}
