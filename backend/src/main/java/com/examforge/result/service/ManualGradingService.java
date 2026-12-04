package com.examforge.result.service;

import com.examforge.attempt.AnswerOutcome;
import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptAnswerRepository;
import com.examforge.attempt.AttemptEvent;
import com.examforge.attempt.AttemptEventRepository;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.GradingSource;
import com.examforge.attempt.GradingStatus;
import com.examforge.common.event.AuditEvent;
import com.examforge.common.exception.BadRequestException;
import com.examforge.common.exception.ConflictException;
import com.examforge.common.exception.NotFoundException;
import com.examforge.common.web.PageResponse;
import com.examforge.common.web.Pageables;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamAccessPolicy;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.grading.engine.GradingCalculator;
import com.examforge.grading.engine.TotalScore;
import com.examforge.question.QuestionType;
import com.examforge.result.ResultErrorCodes;
import com.examforge.result.dto.ResultDtos;
import com.examforge.security.AuthenticatedUser;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Service handling teacher submission inspection, manual short-answer grading, and finalization. */
@Service
public class ManualGradingService {

    private static final int SCALE = 2;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;
    private static final String AUDIT_ATTEMPT_FINALIZED = "ATTEMPT_FINALIZED_MANUALLY";
    private static final Set<String> SUBMISSION_SORT_FIELDS =
            Set.of("submittedAt", "score", "attemptNumber", "gradingStatus", "startedAt");
    private static final Sort DEFAULT_SUBMISSION_SORT = Sort.by(Sort.Direction.DESC, "submittedAt");
    private static final List<AttemptStatus> SUBMITTED_STATUSES =
            List.of(AttemptStatus.SUBMITTED, AttemptStatus.AUTO_SUBMITTED);

    private final ExamAccessPolicy examAccessPolicy;
    private final ExamAttemptRepository examAttemptRepository;
    private final AttemptAnswerRepository attemptAnswerRepository;
    private final AttemptEventRepository attemptEventRepository;
    private final ExamQuestionRepository examQuestionRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public ManualGradingService(
            ExamAccessPolicy examAccessPolicy,
            ExamAttemptRepository examAttemptRepository,
            AttemptAnswerRepository attemptAnswerRepository,
            AttemptEventRepository attemptEventRepository,
            ExamQuestionRepository examQuestionRepository,
            UserRepository userRepository,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.examAccessPolicy = examAccessPolicy;
        this.examAttemptRepository = examAttemptRepository;
        this.attemptAnswerRepository = attemptAnswerRepository;
        this.attemptEventRepository = attemptEventRepository;
        this.examQuestionRepository = examQuestionRepository;
        this.userRepository = userRepository;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<ResultDtos.SubmissionRow> listSubmissions(
            Long examId, GradingStatus gradingStatus, String q, Pageable pageable, AuthenticatedUser user) {
        examAccessPolicy.loadManageable(examId, user);
        Pageable sanitized = Pageables.sanitize(pageable, SUBMISSION_SORT_FIELDS, DEFAULT_SUBMISSION_SORT);

        Set<Long> matchingStudentIds = null;
        if (q != null && !q.isBlank()) {
            matchingStudentIds = findMatchingStudentIds(q.trim());
            if (matchingStudentIds.isEmpty()) {
                return PageResponse.from(Page.empty(sanitized));
            }
        }

        Set<Long> filterIds = matchingStudentIds;
        Specification<ExamAttempt> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("examId"), examId));
            predicates.add(root.get("status").in(SUBMITTED_STATUSES));
            if (gradingStatus != null) {
                predicates.add(cb.equal(root.get("gradingStatus"), gradingStatus));
            }
            if (filterIds != null) {
                predicates.add(root.get("studentId").in(filterIds));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<ExamAttempt> page = examAttemptRepository.findAll(spec, sanitized);
        Map<Long, User> studentsById = loadUsersByIds(
                page.getContent().stream().map(ExamAttempt::getStudentId).collect(Collectors.toSet()));

        return PageResponse.from(page, attempt -> toSubmissionRow(attempt, studentsById.get(attempt.getStudentId())));
    }

    @Transactional(readOnly = true)
    public ResultDtos.AttemptReviewResponse getAttemptReview(Long attemptId, AuthenticatedUser user) {
        ExamAttempt attempt = loadAttempt(attemptId);
        Exam exam = examAccessPolicy.loadManageable(attempt.getExamId(), user);
        return buildReviewResponse(attempt, exam);
    }

    @Transactional
    public ResultDtos.AttemptReviewResponse saveManualGrades(
            Long attemptId, ResultDtos.ManualGradesRequest request, AuthenticatedUser user) {
        ExamAttempt attempt = loadAttempt(attemptId);
        Exam exam = examAccessPolicy.loadManageable(attempt.getExamId(), user);

        Map<Long, ExamQuestion> questionById =
                examQuestionRepository.findByExamIdOrderByPositionAsc(exam.getId()).stream()
                        .collect(Collectors.toMap(ExamQuestion::getId, Function.identity()));
        Map<Long, AttemptAnswer> answerByQuestionId =
                attemptAnswerRepository.findByAttemptIdOrderByExamQuestionIdAsc(attemptId).stream()
                        .collect(Collectors.toMap(AttemptAnswer::getExamQuestionId, Function.identity()));

        List<ValidatedGrade> validated = new ArrayList<>(request.grades().size());
        for (ResultDtos.ManualGradeItem item : request.grades()) {
            ExamQuestion eq = questionById.get(item.examQuestionId());
            if (eq == null) {
                throw NotFoundException.of("ExamQuestion", item.examQuestionId());
            }
            AttemptAnswer answer = answerByQuestionId.get(item.examQuestionId());
            if (answer == null) {
                throw NotFoundException.of("AttemptAnswer", item.examQuestionId());
            }
            QuestionSnapshot snapshot = eq.getSnapshot();
            if (snapshot == null || snapshot.type() != QuestionType.SHORT_ANSWER) {
                throw new BadRequestException(
                        ResultErrorCodes.NOT_SHORT_ANSWER,
                        "Manual grading is only permitted for SHORT_ANSWER questions.");
            }
            BigDecimal awarded = item.awardedMarks();
            if (awarded == null || awarded.compareTo(BigDecimal.ZERO) < 0 || awarded.compareTo(eq.getMarks()) > 0) {
                throw new BadRequestException(
                        ResultErrorCodes.INVALID_AWARDED_MARKS,
                        "Awarded marks must be between 0 and " + eq.getMarks() + ".");
            }
            validated.add(new ValidatedGrade(answer, eq, awarded.setScale(SCALE, ROUNDING), item.feedback()));
        }

        Instant now = clock.instant();
        for (ValidatedGrade vg : validated) {
            AttemptAnswer answer = vg.answer();
            BigDecimal marks = vg.awardedMarks();
            answer.setAwardedMarks(marks);
            answer.setFeedback(vg.feedback());
            answer.setGradedBy(user.id());
            answer.setGradedAt(now);
            answer.setGradingSource(GradingSource.MANUAL);
            answer.setOutcome(resolveManualOutcome(marks, vg.examQuestion().getMarks()));
        }

        attemptAnswerRepository.saveAll(
                validated.stream().map(ValidatedGrade::answer).toList());
        if (request.teacherComment() != null) {
            attempt.setTeacherComment(request.teacherComment());
            examAttemptRepository.save(attempt);
        }

        return buildReviewResponse(attempt, exam);
    }

    @Transactional
    public ResultDtos.FinalizeAttemptResponse finalizeAttempt(Long attemptId, AuthenticatedUser user) {
        ExamAttempt attempt = loadAttempt(attemptId);
        Exam exam = examAccessPolicy.loadManageable(attempt.getExamId(), user);

        List<AttemptAnswer> answers = attemptAnswerRepository.findByAttemptIdOrderByExamQuestionIdAsc(attemptId);
        boolean hasPending = answers.stream().anyMatch(a -> a.getOutcome() == AnswerOutcome.PENDING);
        if (hasPending) {
            throw new ConflictException(
                    ResultErrorCodes.PENDING_REVIEWS_EXIST,
                    "All short-answer questions must be graded before finalizing this attempt.");
        }

        List<BigDecimal> marksList =
                answers.stream().map(AttemptAnswer::getAwardedMarks).toList();
        TotalScore totals = GradingCalculator.computeTotals(marksList, exam.getTotalMarks(), exam.getPassingMarks());
        Instant now = clock.instant();

        attempt.setScore(totals.score());
        attempt.setPercentage(totals.percentage());
        attempt.setPassed(totals.passed());
        attempt.setGradingStatus(GradingStatus.FINALIZED);
        attempt.setGradedAt(now);
        attempt.setFinalizedAt(now);
        examAttemptRepository.save(attempt);

        Map<String, Object> details = new HashMap<>();
        details.put("examId", exam.getId());
        details.put("score", totals.score());
        details.put("percentage", totals.percentage());
        details.put("passed", totals.passed());
        eventPublisher.publishEvent(new AuditEvent(
                user.id(), AUDIT_ATTEMPT_FINALIZED, "EXAM_ATTEMPT", String.valueOf(attempt.getId()), details));

        return new ResultDtos.FinalizeAttemptResponse(
                attempt.getId(),
                totals.score(),
                exam.getTotalMarks(),
                totals.percentage(),
                totals.passed(),
                GradingStatus.FINALIZED,
                now);
    }

    private ExamAttempt loadAttempt(Long attemptId) {
        return examAttemptRepository.findById(attemptId).orElseThrow(() -> NotFoundException.of("Attempt", attemptId));
    }

    private Set<Long> findMatchingStudentIds(String queryText) {
        String pattern = "%" + queryText.toLowerCase(Locale.ROOT) + "%";
        Specification<User> userSpec = (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get("fullName")), pattern),
                cb.like(cb.lower(root.get("email")), pattern),
                cb.like(cb.lower(cb.coalesce(root.get("studentCode"), "")), pattern));
        return userRepository.findAll(userSpec).stream().map(User::getId).collect(Collectors.toSet());
    }

    private Map<Long, User> loadUsersByIds(Set<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(ids).stream().collect(Collectors.toMap(User::getId, Function.identity()));
    }

    private ResultDtos.AttemptReviewResponse buildReviewResponse(ExamAttempt attempt, Exam exam) {
        User student = userRepository.findById(attempt.getStudentId()).orElse(null);
        Map<Long, ExamQuestion> questionById =
                examQuestionRepository.findByExamIdOrderByPositionAsc(exam.getId()).stream()
                        .collect(Collectors.toMap(ExamQuestion::getId, Function.identity()));

        List<AttemptAnswer> answers = attemptAnswerRepository.findByAttemptIdOrderByExamQuestionIdAsc(attempt.getId());
        List<ResultDtos.ReviewAnswerItem> reviewAnswers = answers.stream()
                .map(answer -> toReviewAnswerItem(answer, questionById.get(answer.getExamQuestionId())))
                .sorted(Comparator.comparingInt(ResultDtos.ReviewAnswerItem::position)
                        .thenComparing(ResultDtos.ReviewAnswerItem::examQuestionId))
                .toList();

        List<ResultDtos.ReviewEventItem> events =
                attemptEventRepository.findByAttemptIdOrderByOccurredAtAsc(attempt.getId()).stream()
                        .map(ManualGradingService::toReviewEventItem)
                        .toList();

        return new ResultDtos.AttemptReviewResponse(
                attempt.getId(),
                exam.getId(),
                exam.getTitle(),
                attempt.getStudentId(),
                student != null ? student.getFullName() : null,
                student != null ? student.getStudentCode() : null,
                attempt.getAttemptNumber(),
                attempt.getStatus(),
                attempt.getGradingStatus(),
                attempt.getStartedAt(),
                attempt.getSubmittedAt(),
                attempt.getScore(),
                exam.getTotalMarks(),
                attempt.getPercentage(),
                attempt.getPassed(),
                attempt.getTeacherComment(),
                reviewAnswers,
                events);
    }

    private static ResultDtos.SubmissionRow toSubmissionRow(ExamAttempt attempt, User student) {
        String submissionType = attempt.getStatus() == AttemptStatus.AUTO_SUBMITTED ? "AUTO" : "MANUAL";
        return new ResultDtos.SubmissionRow(
                attempt.getId(),
                student != null ? student.getFullName() : null,
                student != null ? student.getStudentCode() : null,
                attempt.getAttemptNumber(),
                attempt.getSubmittedAt(),
                submissionType,
                attempt.getScore(),
                attempt.getGradingStatus());
    }

    private static ResultDtos.ReviewAnswerItem toReviewAnswerItem(AttemptAnswer answer, ExamQuestion eq) {
        QuestionSnapshot snapshot = eq != null ? eq.getSnapshot() : null;
        return new ResultDtos.ReviewAnswerItem(
                answer.getExamQuestionId(),
                eq != null ? eq.getPosition() : 0,
                snapshot != null ? snapshot.type() : null,
                eq != null ? eq.getMarks() : null,
                snapshot,
                answer.getAnswer(),
                answer.getAwardedMarks(),
                answer.getOutcome(),
                answer.getGradingSource(),
                answer.getFeedback(),
                answer.getGradedBy(),
                answer.getGradedAt());
    }

    private static ResultDtos.ReviewEventItem toReviewEventItem(AttemptEvent event) {
        return new ResultDtos.ReviewEventItem(
                event.getId(), event.getType(), event.getOccurredAt(), event.getDetails());
    }

    private static AnswerOutcome resolveManualOutcome(BigDecimal awardedMarks, BigDecimal maxMarks) {
        if (awardedMarks.compareTo(maxMarks) == 0) {
            return AnswerOutcome.CORRECT;
        }
        if (awardedMarks.compareTo(BigDecimal.ZERO) == 0) {
            return AnswerOutcome.INCORRECT;
        }
        return AnswerOutcome.PARTIAL;
    }

    private record ValidatedGrade(
            AttemptAnswer answer, ExamQuestion examQuestion, BigDecimal awardedMarks, String feedback) {}
}
