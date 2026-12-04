package com.examforge.result.service;

import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.GradingStatus;
import com.examforge.common.exception.ConflictException;
import com.examforge.common.exception.NotFoundException;
import com.examforge.common.web.PageResponse;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamRepository;
import com.examforge.exam.ResultVisibility;
import com.examforge.result.ResultErrorCodes;
import com.examforge.result.dto.ResultPublicationDtos.QuestionResultItem;
import com.examforge.result.dto.ResultPublicationDtos.StudentResultDetail;
import com.examforge.result.dto.ResultPublicationDtos.StudentResultRow;
import java.util.List;
import org.springframework.context.annotation.Primary;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * GoF Protection Proxy ({@code @Primary}) around {@link RealStudentResultQuery}.
 *
 * <p>Enforces:
 *
 * <ul>
 *   <li>Ownership check returning {@code 404 RESOURCE_NOT_FOUND} (never {@code 403}) for missing or
 *       other students' attempts ({@code SEC-09}).
 *   <li>Publication and finalization checks returning {@code 409 RESULTS_NOT_READY} and masking
 *       unpublished rows in student history ({@code RES-07}).
 *   <li>Visibility redaction stripping {@code correctAnswer} and {@code explanation} when {@code
 *       ResultVisibility.SCORE_ONLY} is configured ({@code RES-08}).
 * </ul>
 */
@Service
@Primary
public class StudentResultProtectionProxy implements StudentResultQuery {

    private final RealStudentResultQuery realStudentResultQuery;
    private final ExamAttemptRepository examAttemptRepository;
    private final ExamRepository examRepository;

    public StudentResultProtectionProxy(
            RealStudentResultQuery realStudentResultQuery,
            ExamAttemptRepository examAttemptRepository,
            ExamRepository examRepository) {
        this.realStudentResultQuery = realStudentResultQuery;
        this.examAttemptRepository = examAttemptRepository;
        this.examRepository = examRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<StudentResultRow> listStudentResults(Long studentId, Pageable pageable) {
        PageResponse<StudentResultRow> raw = realStudentResultQuery.listStudentResults(studentId, pageable);
        List<StudentResultRow> maskedContent = raw.content().stream()
                .map(row -> row.resultsPublished()
                        ? row
                        : new StudentResultRow(
                                row.attemptId(),
                                row.examId(),
                                row.examTitle(),
                                row.subjectName(),
                                row.attemptNumber(),
                                row.submittedAt(),
                                row.totalMarks(),
                                null,
                                null,
                                null,
                                row.gradingStatus(),
                                false))
                .toList();
        return new PageResponse<>(
                maskedContent, raw.page(), raw.size(), raw.totalElements(), raw.totalPages(), raw.sort());
    }

    @Override
    @Transactional(readOnly = true)
    public StudentResultDetail getStudentResultDetail(Long attemptId, Long studentId) {
        ExamAttempt attempt = examAttemptRepository
                .findById(attemptId)
                .filter(a -> a.getStudentId().equals(studentId))
                .orElseThrow(() -> NotFoundException.of("Result", attemptId));

        Exam exam = examRepository
                .findByIdAndDeletedAtIsNull(attempt.getExamId())
                .orElseThrow(() -> NotFoundException.of("Exam", attempt.getExamId()));

        if (exam.getResultsPublishedAt() == null || attempt.getGradingStatus() != GradingStatus.FINALIZED) {
            throw new ConflictException(
                    ResultErrorCodes.RESULTS_NOT_READY, "Results for this exam have not been published yet.");
        }

        StudentResultDetail detail = realStudentResultQuery.getStudentResultDetail(attemptId, studentId);
        if (exam.getResultVisibility() == ResultVisibility.SCORE_ONLY) {
            List<QuestionResultItem> redactedQuestions = detail.questions().stream()
                    .map(q -> new QuestionResultItem(
                            q.position(),
                            q.type(),
                            q.difficulty(),
                            q.stem(),
                            q.yourAnswer(),
                            null,
                            q.awardedMarks(),
                            q.maxMarks(),
                            q.outcome(),
                            null,
                            q.feedback()))
                    .toList();
            return new StudentResultDetail(
                    detail.attemptId(),
                    detail.examId(),
                    detail.examTitle(),
                    detail.attemptNumber(),
                    detail.resultVisibility(),
                    detail.score(),
                    detail.totalMarks(),
                    detail.percentage(),
                    detail.passed(),
                    detail.rank(),
                    detail.rankOutOf(),
                    detail.percentile(),
                    detail.submittedAt(),
                    detail.timeTakenSeconds(),
                    detail.teacherComment(),
                    detail.breakdown(),
                    redactedQuestions);
        }
        return detail;
    }
}
