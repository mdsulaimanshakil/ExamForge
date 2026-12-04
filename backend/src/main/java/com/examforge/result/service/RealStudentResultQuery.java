package com.examforge.result.service;

import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptAnswerRepository;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.common.exception.NotFoundException;
import com.examforge.common.web.PageResponse;
import com.examforge.common.web.Pageables;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.exam.ExamRepository;
import com.examforge.grading.OptionSnapshot;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.result.dto.ResultPublicationDtos.CorrectAnswerInfo;
import com.examforge.result.dto.ResultPublicationDtos.DifficultyScoreBreakdown;
import com.examforge.result.dto.ResultPublicationDtos.QuestionResultItem;
import com.examforge.result.dto.ResultPublicationDtos.ResultBreakdown;
import com.examforge.result.dto.ResultPublicationDtos.StudentResultDetail;
import com.examforge.result.dto.ResultPublicationDtos.StudentResultRow;
import com.examforge.result.dto.ResultPublicationDtos.TypeScoreBreakdown;
import com.examforge.subject.Subject;
import com.examforge.subject.SubjectRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * GoF Real Subject: builds student result lists, dense ranks across best finalized attempts, and
 * full question-by-question breakdowns without redaction.
 */
@Service
public class RealStudentResultQuery implements StudentResultQuery {

    private static final int SCALE = 2;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE, ROUNDING);
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final Set<String> ALLOWED_SORTS = Set.of("submittedAt", "score", "percentage", "attemptNumber");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "submittedAt");
    private static final List<AttemptStatus> SUBMITTED_STATUSES =
            List.of(AttemptStatus.SUBMITTED, AttemptStatus.AUTO_SUBMITTED);

    private static final String DENSE_RANK_SQL = """
            SELECT student_id, best_score, DENSE_RANK() OVER (ORDER BY best_score DESC) AS dense_rank
            FROM (
                SELECT student_id, MAX(score) AS best_score
                FROM exam_attempts
                WHERE exam_id = :examId
                  AND grading_status = 'FINALIZED'
                  AND status IN ('SUBMITTED', 'AUTO_SUBMITTED')
                  AND score IS NOT NULL
                GROUP BY student_id
            ) ranked
            """;

    private final ExamAttemptRepository examAttemptRepository;
    private final AttemptAnswerRepository attemptAnswerRepository;
    private final ExamRepository examRepository;
    private final ExamQuestionRepository examQuestionRepository;
    private final SubjectRepository subjectRepository;
    private final EntityManager entityManager;

    public RealStudentResultQuery(
            ExamAttemptRepository examAttemptRepository,
            AttemptAnswerRepository attemptAnswerRepository,
            ExamRepository examRepository,
            ExamQuestionRepository examQuestionRepository,
            SubjectRepository subjectRepository,
            EntityManager entityManager) {
        this.examAttemptRepository = examAttemptRepository;
        this.attemptAnswerRepository = attemptAnswerRepository;
        this.examRepository = examRepository;
        this.examQuestionRepository = examQuestionRepository;
        this.subjectRepository = subjectRepository;
        this.entityManager = entityManager;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<StudentResultRow> listStudentResults(Long studentId, Pageable pageable) {
        Pageable sanitized = Pageables.sanitize(pageable, ALLOWED_SORTS, DEFAULT_SORT);
        Specification<ExamAttempt> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("studentId"), studentId));
            predicates.add(root.get("status").in(SUBMITTED_STATUSES));
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<ExamAttempt> page = examAttemptRepository.findAll(spec, sanitized);
        Set<Long> examIds =
                page.getContent().stream().map(ExamAttempt::getExamId).collect(Collectors.toSet());
        Map<Long, Exam> examsById = examIds.isEmpty()
                ? Map.of()
                : examRepository.findAllById(examIds).stream()
                        .collect(Collectors.toMap(Exam::getId, Function.identity()));

        Set<Long> subjectIds =
                examsById.values().stream().map(Exam::getSubjectId).collect(Collectors.toSet());
        Map<Long, Subject> subjectsById = subjectIds.isEmpty()
                ? Map.of()
                : subjectRepository.findAllById(subjectIds).stream()
                        .collect(Collectors.toMap(Subject::getId, Function.identity()));

        return PageResponse.from(page, attempt -> {
            Exam exam = examsById.get(attempt.getExamId());
            Subject subject = exam != null ? subjectsById.get(exam.getSubjectId()) : null;
            boolean published = exam != null && exam.getResultsPublishedAt() != null;
            return new StudentResultRow(
                    attempt.getId(),
                    attempt.getExamId(),
                    exam != null ? exam.getTitle() : null,
                    subject != null ? subject.getName() : null,
                    attempt.getAttemptNumber(),
                    attempt.getSubmittedAt(),
                    exam != null ? exam.getTotalMarks() : null,
                    attempt.getScore(),
                    attempt.getPercentage(),
                    attempt.getPassed(),
                    attempt.getGradingStatus(),
                    published);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public StudentResultDetail getStudentResultDetail(Long attemptId, Long studentId) {
        ExamAttempt attempt =
                examAttemptRepository.findById(attemptId).orElseThrow(() -> NotFoundException.of("Result", attemptId));
        Exam exam = examRepository
                .findByIdAndDeletedAtIsNull(attempt.getExamId())
                .orElseThrow(() -> NotFoundException.of("Exam", attempt.getExamId()));

        List<ExamQuestion> examQuestions = examQuestionRepository.findByExamIdOrderByPositionAsc(exam.getId());
        Map<Long, AttemptAnswer> answerByQuestionId =
                attemptAnswerRepository.findByAttemptIdOrderByExamQuestionIdAsc(attemptId).stream()
                        .collect(Collectors.toMap(AttemptAnswer::getExamQuestionId, Function.identity()));

        RankStats rankStats = computeDenseRank(exam.getId(), studentId);
        long timeTakenSeconds = computeTimeTakenSeconds(attempt);

        Map<QuestionType, BigDecimal[]> byTypeAcc = new EnumMap<>(QuestionType.class);
        Map<Difficulty, BigDecimal[]> byDiffAcc = new EnumMap<>(Difficulty.class);
        List<QuestionResultItem> questionItems = new ArrayList<>(examQuestions.size());

        for (ExamQuestion eq : examQuestions) {
            QuestionSnapshot snapshot = eq.getSnapshot();
            AttemptAnswer answer = answerByQuestionId.get(eq.getId());
            BigDecimal maxMarks = eq.getMarks();
            BigDecimal awarded = answer != null && answer.getAwardedMarks() != null ? answer.getAwardedMarks() : ZERO;

            if (snapshot != null) {
                accumulate(byTypeAcc, snapshot.type(), awarded, maxMarks);
                accumulate(byDiffAcc, snapshot.difficulty(), awarded, maxMarks);
            }

            questionItems.add(new QuestionResultItem(
                    eq.getPosition(),
                    snapshot != null ? snapshot.type() : null,
                    snapshot != null ? snapshot.difficulty() : null,
                    snapshot != null ? snapshot.stem() : null,
                    answer != null ? answer.getAnswer() : null,
                    snapshot != null ? buildCorrectAnswerInfo(snapshot) : null,
                    answer != null ? answer.getAwardedMarks() : ZERO,
                    maxMarks,
                    answer != null ? answer.getOutcome() : null,
                    snapshot != null ? snapshot.explanation() : null,
                    answer != null ? answer.getFeedback() : null));
        }

        List<TypeScoreBreakdown> byType = byTypeAcc.entrySet().stream()
                .map(e -> new TypeScoreBreakdown(
                        e.getKey(),
                        e.getValue()[0].setScale(SCALE, ROUNDING),
                        e.getValue()[1].setScale(SCALE, ROUNDING)))
                .toList();
        List<DifficultyScoreBreakdown> byDifficulty = byDiffAcc.entrySet().stream()
                .map(e -> new DifficultyScoreBreakdown(
                        e.getKey(),
                        e.getValue()[0].setScale(SCALE, ROUNDING),
                        e.getValue()[1].setScale(SCALE, ROUNDING)))
                .toList();

        return new StudentResultDetail(
                attempt.getId(),
                exam.getId(),
                exam.getTitle(),
                attempt.getAttemptNumber(),
                exam.getResultVisibility(),
                attempt.getScore(),
                exam.getTotalMarks(),
                attempt.getPercentage(),
                attempt.getPassed(),
                rankStats.rank(),
                rankStats.rankOutOf(),
                rankStats.percentile(),
                attempt.getSubmittedAt(),
                timeTakenSeconds,
                attempt.getTeacherComment(),
                new ResultBreakdown(byType, byDifficulty),
                questionItems);
    }

    @SuppressWarnings("unchecked")
    private RankStats computeDenseRank(Long examId, Long studentId) {
        List<Object[]> rows = entityManager
                .createNativeQuery(DENSE_RANK_SQL)
                .setParameter("examId", examId)
                .getResultList();

        if (rows.isEmpty()) {
            return new RankStats(0, 0, ZERO);
        }

        int rankOutOf = rows.size();
        int studentRank = 0;
        BigDecimal studentBestScore = null;

        for (Object[] row : rows) {
            long rowStudentId = ((Number) row[0]).longValue();
            BigDecimal rowBestScore = toBigDecimal(row[1]);
            int rowRank = ((Number) row[2]).intValue();
            if (rowStudentId == studentId) {
                studentRank = rowRank;
                studentBestScore = rowBestScore;
                break;
            }
        }

        if (studentBestScore == null) {
            return new RankStats(0, rankOutOf, ZERO);
        }

        long atOrBelow = 0;
        for (Object[] row : rows) {
            BigDecimal rowBestScore = toBigDecimal(row[1]);
            if (rowBestScore.compareTo(studentBestScore) <= 0) {
                atOrBelow++;
            }
        }

        BigDecimal percentile = BigDecimal.valueOf(atOrBelow)
                .multiply(ONE_HUNDRED)
                .divide(BigDecimal.valueOf(rankOutOf), SCALE, ROUNDING);
        return new RankStats(studentRank, rankOutOf, percentile);
    }

    private static BigDecimal toBigDecimal(Object value) {
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        return new BigDecimal(String.valueOf(value));
    }

    private static long computeTimeTakenSeconds(ExamAttempt attempt) {
        if (attempt.getStartedAt() == null || attempt.getSubmittedAt() == null) {
            return 0L;
        }
        return Math.max(
                0L,
                Duration.between(attempt.getStartedAt(), attempt.getSubmittedAt())
                        .getSeconds());
    }

    private static <K extends Enum<K>> void accumulate(
            Map<K, BigDecimal[]> map, K key, BigDecimal earned, BigDecimal max) {
        if (key == null) {
            return;
        }
        BigDecimal[] pair = map.computeIfAbsent(key, ignored -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
        pair[0] = pair[0].add(earned);
        pair[1] = pair[1].add(max);
    }

    private static CorrectAnswerInfo buildCorrectAnswerInfo(QuestionSnapshot snapshot) {
        return switch (snapshot.type()) {
            case MCQ -> {
                List<OptionSnapshot> correct = correctOptions(snapshot);
                Long optionId = correct.isEmpty() ? null : correct.get(0).id();
                List<Long> optionIds = correct.stream().map(OptionSnapshot::id).toList();
                List<String> optionTexts =
                        correct.stream().map(OptionSnapshot::content).toList();
                yield new CorrectAnswerInfo(optionId, optionIds, optionTexts, null, null, null);
            }
            case MULTI_SELECT -> {
                List<OptionSnapshot> correct = correctOptions(snapshot);
                List<Long> optionIds = correct.stream().map(OptionSnapshot::id).toList();
                List<String> optionTexts =
                        correct.stream().map(OptionSnapshot::content).toList();
                yield new CorrectAnswerInfo(null, optionIds, optionTexts, null, null, null);
            }
            case NUMERIC ->
                new CorrectAnswerInfo(null, null, null, snapshot.numericAnswer(), snapshot.numericTolerance(), null);
            case SHORT_ANSWER -> new CorrectAnswerInfo(null, null, null, null, null, snapshot.referenceAnswer());
        };
    }

    private static List<OptionSnapshot> correctOptions(QuestionSnapshot snapshot) {
        if (snapshot.options() == null) {
            return List.of();
        }
        return snapshot.options().stream().filter(OptionSnapshot::correct).toList();
    }

    private record RankStats(int rank, int rankOutOf, BigDecimal percentile) {}
}
