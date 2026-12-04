package com.examforge.result.service;

import com.examforge.common.web.PageResponse;
import com.examforge.result.dto.ResultPublicationDtos.StudentResultDetail;
import com.examforge.result.dto.ResultPublicationDtos.StudentResultRow;
import org.springframework.data.domain.Pageable;

/**
 * GoF Protection Proxy Subject interface for student-facing result queries.
 *
 * <p>Callers inject {@code StudentResultQuery}, which resolves to {@link
 * StudentResultProtectionProxy} ({@code @Primary}) so ownership, publication readiness, and
 * visibility redaction are always enforced before/around {@link RealStudentResultQuery}.
 */
public interface StudentResultQuery {

    PageResponse<StudentResultRow> listStudentResults(Long studentId, Pageable pageable);

    StudentResultDetail getStudentResultDetail(Long attemptId, Long studentId);
}

