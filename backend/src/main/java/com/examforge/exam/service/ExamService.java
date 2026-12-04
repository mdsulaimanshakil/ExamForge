package com.examforge.exam.service;

import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.common.exception.BadRequestException;
import com.examforge.common.exception.CommonErrorCodes;
import com.examforge.common.exception.ConflictException;
import com.examforge.common.exception.FieldViolation;
import com.examforge.common.web.PageResponse;
import com.examforge.common.web.Pageables;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamAccessPolicy;
import com.examforge.exam.ExamAvailability;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.exam.ExamRepository;
import com.examforge.exam.ExamRulesRegistry;
import com.examforge.exam.ExamStatus;
import com.examforge.exam.MultiSelectScoring;
import com.examforge.exam.ResultVisibility;
import com.examforge.exam.dto.ExamDtos.ExamDetail;
import com.examforge.exam.dto.ExamDtos.ExamQuestionItem;
import com.examforge.exam.dto.ExamDtos.ExamQuestionResponse;
import com.examforge.exam.dto.ExamDtos.ExamQuestionsRequest;
import com.examforge.exam.dto.ExamDtos.ExamRequest;
import com.examforge.exam.dto.ExamDtos.ExamSummary;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.Question;
import com.examforge.question.QuestionRepository;
import com.examforge.security.AuthenticatedUser;
import com.examforge.subject.SubjectRepository;
import com.examforge.user.Role;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ExamService {

    static final Set<String> ALLOWED_SORTS = Set.of("createdAt", "updatedAt", "windowStart", "title", "totalMarks");
    static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");

    private final ExamRepository examRepository;
    private final ExamQuestionRepository examQuestionRepository;
    private final ExamAttemptRepository examAttemptRepository;
    private final QuestionRepository questionRepository;
    private final SubjectRepository subjectRepository;
    private final ExamAccessPolicy accessPolicy;
    private final ExamAvailabilityCalculator availabilityCalculator;
    private final Clock clock;

    public ExamService(
            ExamRepository examRepository,
            ExamQuestionRepository examQuestionRepository,
            ExamAttemptRepository examAttemptRepository,
            QuestionRepository questionRepository,
            SubjectRepository subjectRepository,
            ExamAccessPolicy accessPolicy,
            ExamAvailabilityCalculator availabilityCalculator,
            Clock clock) {
        this.examRepository = examRepository;
        this.examQuestionRepository = examQuestionRepository;
        this.examAttemptRepository = examAttemptRepository;
        this.questionRepository = questionRepository;
        this.subjectRepository = subjectRepository;
        this.accessPolicy = accessPolicy;
        this.availabilityCalculator = availabilityCalculator;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<ExamSummary> list(
            ExamStatus status,
            ExamAvailability availability,
            Long subjectId,
            String q,
            Pageable pageable,
            AuthenticatedUser currentUser) {
        Pageable sanitized = Pageables.sanitize(pageable, ALLOWED_SORTS, DEFAULT_SORT);
        Instant now = clock.instant();
        Specification<Exam> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.isNull(root.get("deletedAt")));
            if (currentUser.role() != Role.ADMIN) {
                predicates.add(cb.equal(root.get("createdBy"), currentUser.id()));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (subjectId != null) {
                predicates.add(cb.equal(root.get("subjectId"), subjectId));
            }
            if (q != null && !q.isBlank()) {
                predicates.add(
                        cb.like(cb.lower(root.get("title")), "%" + q.trim().toLowerCase(Locale.ROOT) + "%"));
            }
            if (availability != null) {
                predicates.add(cb.equal(root.get("status"), ExamStatus.PUBLISHED));
                predicates.add(cb.isNotNull(root.get("windowStart")));
                predicates.add(cb.isNotNull(root.get("windowEnd")));
                switch (availability) {
                    case UPCOMING -> predicates.add(cb.greaterThan(root.get("windowStart"), now));
                    case LIVE -> {
                        predicates.add(cb.lessThanOrEqualTo(root.get("windowStart"), now));
                        predicates.add(cb.greaterThan(root.get("windowEnd"), now));
                    }
                    case ENDED -> predicates.add(cb.lessThanOrEqualTo(root.get("windowEnd"), now));
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<Exam> page = examRepository.findAll(spec, sanitized);
        return PageResponse.from(page, this::toSummary);
    }

    @Transactional
    public ExamDetail create(ExamRequest request, AuthenticatedUser currentUser) {
        validateRules(request);
        Exam exam = new Exam(
                request.title().trim(),
                trimToNull(request.description()),
                trimToNull(request.instructions()),
                request.subjectId(),
                currentUser.id());
        applyMutableSettings(exam, request);
        exam.touchCreated(clock.instant());
        Exam saved = examRepository.saveAndFlush(exam);
        return toDetail(saved);
    }

    @Transactional(readOnly = true)
    public ExamDetail getDetail(Long id, AuthenticatedUser currentUser) {
        Exam exam = accessPolicy.loadManageable(id, currentUser);
        return toDetail(exam);
    }

    @Transactional
    public ExamDetail update(Long id, ExamRequest request, AuthenticatedUser currentUser) {
        Exam exam = accessPolicy.loadManageable(id, currentUser);
        assertVersion(exam, request.version());
        if (exam.getStatus() != ExamStatus.DRAFT) {
            throw new ConflictException(CommonErrorCodes.INVALID_STATE, "Only DRAFT exams can be fully edited.");
        }
        validateRules(request);

        BigDecimal newPassing =
                request.passingMarks() != null ? scale2(request.passingMarks()) : exam.getPassingMarks();
        if (exam.getTotalMarks().compareTo(BigDecimal.ZERO) > 0 && newPassing.compareTo(exam.getTotalMarks()) > 0) {
            throw BadRequestException.validation("passingMarks", "passingMarks cannot exceed totalMarks");
        }

        exam.setTitle(request.title().trim());
        exam.setDescription(trimToNull(request.description()));
        exam.setInstructions(trimToNull(request.instructions()));
        exam.setSubjectId(request.subjectId());
        applyMutableSettings(exam, request);
        exam.touchUpdated(clock.instant());

        return toDetail(examRepository.saveAndFlush(exam));
    }

    @Transactional
    public ExamDetail replaceQuestions(Long id, ExamQuestionsRequest request, AuthenticatedUser currentUser) {
        Exam exam = accessPolicy.loadManageable(id, currentUser);
        if (exam.getStatus() != ExamStatus.DRAFT) {
            throw new ConflictException(
                    CommonErrorCodes.INVALID_STATE, "Questions can only be modified while the exam is in DRAFT.");
        }
        assertVersion(exam, request.version());

        List<ExamQuestionItem> items = request.items();
        Set<Long> seen = new HashSet<>();
        Map<Long, Question> loadedQuestions = new HashMap<>();
        List<FieldViolation> violations = new ArrayList<>();

        for (int i = 0; i < items.size(); i++) {
            ExamQuestionItem item = items.get(i);
            if (!seen.add(item.questionId())) {
                violations.add(new FieldViolation("items[" + i + "].questionId", "Duplicate question in exam"));
                continue;
            }
            Question q = questionRepository
                    .findByIdAndDeletedAtIsNull(item.questionId())
                    .orElse(null);
            if (q == null) {
                violations.add(
                        new FieldViolation("items[" + i + "].questionId", "Question does not exist or is deleted"));
            } else {
                loadedQuestions.put(item.questionId(), q);
            }
            if (item.marks() != null && item.marks().compareTo(BigDecimal.ZERO) <= 0) {
                violations.add(new FieldViolation("items[" + i + "].marks", "marks must be greater than 0"));
            }
        }
        if (!violations.isEmpty()) {
            throw BadRequestException.validation(violations);
        }

        BigDecimal totalMarks = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        List<ExamQuestion> newRows = new ArrayList<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            ExamQuestionItem item = items.get(i);
            Question q = loadedQuestions.get(item.questionId());
            BigDecimal marks = scale2(item.marks() != null ? item.marks() : q.getDefaultMarks());
            totalMarks = totalMarks.add(marks);
            newRows.add(new ExamQuestion(exam, q.getId(), i + 1, marks, null));
        }

        if (!items.isEmpty() && exam.getPassingMarks().compareTo(totalMarks) > 0) {
            throw BadRequestException.validation("passingMarks", "passingMarks cannot exceed totalMarks");
        }

        examQuestionRepository.deleteByExamId(exam.getId());
        examQuestionRepository.flush();
        examQuestionRepository.saveAll(newRows);

        exam.setTotalMarks(totalMarks);
        exam.touchUpdated(clock.instant());
        return toDetail(examRepository.saveAndFlush(exam));
    }

    private void validateRules(ExamRequest request) {
        List<FieldViolation> violations = new ArrayList<>();
        ExamRulesRegistry rules = ExamRulesRegistry.getInstance();

        if (subjectRepository.findByIdAndDeletedAtIsNull(request.subjectId()).isEmpty()) {
            violations.add(new FieldViolation("subjectId", "Subject does not exist or has been deleted"));
        }
        if (request.windowStart() != null
                && request.windowEnd() != null
                && !request.windowEnd().isAfter(request.windowStart())) {
            violations.add(new FieldViolation("windowEnd", "windowEnd must be strictly after windowStart"));
        }
        rules.validateDuration(request.durationMinutes(), violations);
        if (request.maxAttempts() != null) {
            rules.validateMaxAttempts(request.maxAttempts(), violations);
        }
        rules.validateNegativeRatio(request.negativeMarkRatio(), violations);
        if (request.passingMarks() != null && request.passingMarks().compareTo(BigDecimal.ZERO) < 0) {
            violations.add(new FieldViolation("passingMarks", "passingMarks must be >= 0"));
        }

        if (!violations.isEmpty()) {
            throw BadRequestException.validation(violations);
        }
    }

    private static void applyMutableSettings(Exam exam, ExamRequest request) {
        exam.setWindowStart(request.windowStart());
        exam.setWindowEnd(request.windowEnd());
        exam.setDurationMinutes(request.durationMinutes());
        exam.setPassingMarks(request.passingMarks() != null ? scale2(request.passingMarks()) : scale2(BigDecimal.ZERO));
        exam.setShuffleQuestions(Boolean.TRUE.equals(request.shuffleQuestions()));
        exam.setShuffleOptions(Boolean.TRUE.equals(request.shuffleOptions()));
        exam.setNegativeMarkingEnabled(Boolean.TRUE.equals(request.negativeMarkingEnabled()));
        exam.setNegativeMarkRatio(
                request.negativeMarkRatio() != null
                        ? request.negativeMarkRatio().setScale(3, RoundingMode.HALF_UP)
                        : BigDecimal.ZERO.setScale(3, RoundingMode.HALF_UP));
        exam.setMultiSelectScoring(
                request.multiSelectScoring() != null
                        ? request.multiSelectScoring()
                        : MultiSelectScoring.ALL_OR_NOTHING);
        exam.setMaxAttempts(request.maxAttempts() != null ? request.maxAttempts() : 1);
        exam.setAccessCode(trimToNull(request.accessCode()));
        exam.setResultVisibility(
                request.resultVisibility() != null ? request.resultVisibility() : ResultVisibility.SCORE_ONLY);
    }

    private static void assertVersion(Exam exam, Long version) {
        if (version == null) {
            throw BadRequestException.validation("version", "version is required for updates");
        }
        if (!version.equals(exam.getVersion())) {
            throw new ConflictException(
                    CommonErrorCodes.STALE_VERSION, "This exam was modified by someone else. Reload and try again.");
        }
    }

    private ExamSummary toSummary(Exam exam) {
        long questionCount = examQuestionRepository.countByExamId(exam.getId());
        long attemptCount = examAttemptRepository.count((root, q, cb) -> cb.equal(root.get("examId"), exam.getId()));
        return new ExamSummary(
                exam.getId(),
                exam.getTitle(),
                exam.getSubjectId(),
                exam.getStatus(),
                availabilityCalculator.calculate(exam),
                exam.getWindowStart(),
                exam.getWindowEnd(),
                exam.getDurationMinutes(),
                exam.getTotalMarks(),
                exam.getPassingMarks(),
                questionCount,
                attemptCount,
                exam.getCreatedBy(),
                exam.getCreatedAt(),
                exam.getUpdatedAt(),
                exam.getVersion());
    }

    private ExamDetail toDetail(Exam exam) {
        List<ExamQuestion> rows = examQuestionRepository.findByExamIdOrderByPositionAsc(exam.getId());
        List<ExamQuestionResponse> questions = new ArrayList<>(rows.size());
        for (ExamQuestion eq : rows) {
            QuestionSnapshot snap = eq.getSnapshot();
            if (snap != null) {
                questions.add(new ExamQuestionResponse(
                        eq.getId(),
                        eq.getQuestionId(),
                        eq.getPosition(),
                        eq.getMarks(),
                        snap.type(),
                        snap.difficulty(),
                        snap.stem()));
            } else {
                Question src = questionRepository.findById(eq.getQuestionId()).orElse(null);
                questions.add(new ExamQuestionResponse(
                        eq.getId(),
                        eq.getQuestionId(),
                        eq.getPosition(),
                        eq.getMarks(),
                        src != null ? src.getType() : null,
                        src != null ? src.getDifficulty() : null,
                        src != null ? src.getStem() : null));
            }
        }
        return new ExamDetail(
                exam.getId(),
                exam.getTitle(),
                exam.getDescription(),
                exam.getInstructions(),
                exam.getSubjectId(),
                exam.getCreatedBy(),
                exam.getStatus(),
                availabilityCalculator.calculate(exam),
                exam.getWindowStart(),
                exam.getWindowEnd(),
                exam.getDurationMinutes(),
                exam.getTotalMarks(),
                exam.getPassingMarks(),
                exam.isShuffleQuestions(),
                exam.isShuffleOptions(),
                exam.isNegativeMarkingEnabled(),
                exam.getNegativeMarkRatio(),
                exam.getMultiSelectScoring(),
                exam.getMaxAttempts(),
                exam.getAccessCode(),
                exam.getResultVisibility(),
                exam.getPublishedAt(),
                exam.getResultsPublishedAt(),
                exam.getCreatedAt(),
                exam.getUpdatedAt(),
                exam.getVersion(),
                questions);
    }

    private static BigDecimal scale2(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
