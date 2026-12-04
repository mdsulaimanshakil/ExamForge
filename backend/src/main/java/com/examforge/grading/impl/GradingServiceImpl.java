package com.examforge.grading.impl;

import com.examforge.attempt.AnswerOutcome;
import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptAnswerRepository;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.GradingSource;
import com.examforge.attempt.GradingStatus;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.exam.ExamRepository;
import com.examforge.grading.AttemptGradeSummary;
import com.examforge.grading.GradingService;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.grading.engine.GradingCalculator;
import com.examforge.grading.engine.ScoringRules;
import com.examforge.grading.engine.SnapshotGradingAdapter;
import com.examforge.grading.engine.TotalScore;
import com.examforge.question.QuestionType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Transactional, idempotent implementation of {@link GradingService}. */
@Service
@Primary
public class GradingServiceImpl implements GradingService {

    private static final int SCALE = 2;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

    private final ExamRepository examRepository;
    private final ExamQuestionRepository examQuestionRepository;
    private final ExamAttemptRepository examAttemptRepository;
    private final AttemptAnswerRepository attemptAnswerRepository;
    private final SnapshotGradingAdapter snapshotGradingAdapter;
    private final Clock clock;

    public GradingServiceImpl(
            ExamRepository examRepository,
            ExamQuestionRepository examQuestionRepository,
            ExamAttemptRepository examAttemptRepository,
            AttemptAnswerRepository attemptAnswerRepository,
            SnapshotGradingAdapter snapshotGradingAdapter,
            Clock clock) {
        this.examRepository = examRepository;
        this.examQuestionRepository = examQuestionRepository;
        this.examAttemptRepository = examAttemptRepository;
        this.attemptAnswerRepository = attemptAnswerRepository;
        this.snapshotGradingAdapter = snapshotGradingAdapter;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public AttemptGradeSummary gradeAttempt(ExamAttempt attempt) {
        Objects.requireNonNull(attempt, "attempt must not be null");
        Objects.requireNonNull(attempt.getId(), "attempt.id must not be null");

        if (attempt.getGradingStatus() != GradingStatus.NOT_GRADED) {
            int pendingCount = attempt.getGradingStatus() == GradingStatus.PENDING_REVIEW
                    ? countPendingAnswers(attempt.getId())
                    : 0;
            return toSummary(attempt, pendingCount);
        }

        Exam exam = loadExam(attempt.getExamId());
        Map<Long, ExamQuestion> questionById = loadExamQuestions(exam.getId());
        List<AttemptAnswer> answers = attemptAnswerRepository.findByAttemptIdOrderByExamQuestionIdAsc(attempt.getId());
        ScoringRules rules = snapshotGradingAdapter.toScoringRules(exam);
        Instant now = clock.instant();

        int pendingCount = 0;
        List<BigDecimal> awardedMarksList = new ArrayList<>(answers.size());

        for (AttemptAnswer answer : answers) {
            ExamQuestion examQuestion = requireExamQuestion(questionById, answer.getExamQuestionId());
            QuestionSnapshot snapshot = requireSnapshot(examQuestion);
            SnapshotGradingAdapter.AdaptedGrade graded =
                    snapshotGradingAdapter.grade(snapshot, answer.getAnswer(), examQuestion.getMarks(), rules);

            answer.setAwardedMarks(graded.awardedMarks());
            answer.setOutcome(graded.outcome());
            answer.setGradingSource(graded.gradingSource());

            if (graded.outcome() == AnswerOutcome.PENDING) {
                answer.setGradedAt(null);
                pendingCount++;
            } else {
                answer.setGradedAt(now);
                awardedMarksList.add(graded.awardedMarks());
            }
        }

        attemptAnswerRepository.saveAll(answers);

        if (pendingCount > 0) {
            attempt.setGradingStatus(GradingStatus.PENDING_REVIEW);
            attempt.setScore(null);
            attempt.setPercentage(null);
            attempt.setPassed(null);
            attempt.setGradedAt(null);
            attempt.setFinalizedAt(null);
        } else {
            TotalScore total =
                    GradingCalculator.computeTotals(awardedMarksList, exam.getTotalMarks(), exam.getPassingMarks());
            attempt.setScore(total.score());
            attempt.setPercentage(total.percentage());
            attempt.setPassed(total.passed());
            attempt.setGradingStatus(GradingStatus.FINALIZED);
            attempt.setGradedAt(now);
            attempt.setFinalizedAt(now);
        }

        examAttemptRepository.save(attempt);
        return toSummary(attempt, pendingCount);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public AttemptGradeSummary regradeAttempt(ExamAttempt attempt) {
        Objects.requireNonNull(attempt, "attempt must not be null");
        Objects.requireNonNull(attempt.getId(), "attempt.id must not be null");

        Exam exam = loadExam(attempt.getExamId());
        Map<Long, ExamQuestion> questionById = loadExamQuestions(exam.getId());
        List<AttemptAnswer> answers = attemptAnswerRepository.findByAttemptIdOrderByExamQuestionIdAsc(attempt.getId());
        ScoringRules rules = snapshotGradingAdapter.toScoringRules(exam);
        Instant now = clock.instant();

        int pendingCount = 0;
        List<BigDecimal> awardedMarksList = new ArrayList<>(answers.size());

        for (AttemptAnswer answer : answers) {
            ExamQuestion examQuestion = requireExamQuestion(questionById, answer.getExamQuestionId());
            QuestionSnapshot snapshot = requireSnapshot(examQuestion);

            if (snapshot.type() == QuestionType.SHORT_ANSWER) {
                if (isPreservedManualGrade(answer)) {
                    BigDecimal clamped = clampMarks(answer.getAwardedMarks(), examQuestion.getMarks());
                    answer.setAwardedMarks(clamped);
                    awardedMarksList.add(clamped);
                } else {
                    SnapshotGradingAdapter.AdaptedGrade graded =
                            snapshotGradingAdapter.grade(snapshot, answer.getAnswer(), examQuestion.getMarks(), rules);
                    answer.setAwardedMarks(graded.awardedMarks());
                    answer.setOutcome(graded.outcome());
                    answer.setGradingSource(graded.gradingSource());
                    if (graded.outcome() == AnswerOutcome.PENDING) {
                        answer.setGradedAt(null);
                        pendingCount++;
                    } else {
                        answer.setGradedAt(now);
                        awardedMarksList.add(graded.awardedMarks());
                    }
                }
            } else {
                SnapshotGradingAdapter.AdaptedGrade graded =
                        snapshotGradingAdapter.grade(snapshot, answer.getAnswer(), examQuestion.getMarks(), rules);
                answer.setAwardedMarks(graded.awardedMarks());
                answer.setOutcome(graded.outcome());
                answer.setGradingSource(graded.gradingSource());
                answer.setGradedBy(null);
                answer.setGradedAt(now);
                awardedMarksList.add(graded.awardedMarks());
            }
        }

        attemptAnswerRepository.saveAll(answers);

        if (pendingCount > 0) {
            attempt.setGradingStatus(GradingStatus.PENDING_REVIEW);
            attempt.setScore(null);
            attempt.setPercentage(null);
            attempt.setPassed(null);
            attempt.setGradedAt(now);
            attempt.setFinalizedAt(null);
        } else {
            TotalScore total =
                    GradingCalculator.computeTotals(awardedMarksList, exam.getTotalMarks(), exam.getPassingMarks());
            attempt.setScore(total.score());
            attempt.setPercentage(total.percentage());
            attempt.setPassed(total.passed());
            attempt.setGradingStatus(GradingStatus.FINALIZED);
            attempt.setGradedAt(now);
            if (attempt.getFinalizedAt() == null) {
                attempt.setFinalizedAt(now);
            }
        }

        examAttemptRepository.save(attempt);
        return toSummary(attempt, pendingCount);
    }

    private Exam loadExam(Long examId) {
        return examRepository
                .findById(examId)
                .orElseThrow(() -> new IllegalStateException("Exam not found: " + examId));
    }

    private Map<Long, ExamQuestion> loadExamQuestions(Long examId) {
        return examQuestionRepository.findByExamIdOrderByPositionAsc(examId).stream()
                .collect(Collectors.toMap(ExamQuestion::getId, Function.identity()));
    }

    private int countPendingAnswers(Long attemptId) {
        return (int) attemptAnswerRepository.findByAttemptIdOrderByExamQuestionIdAsc(attemptId).stream()
                .filter(answer -> answer.getOutcome() == AnswerOutcome.PENDING)
                .count();
    }

    private static ExamQuestion requireExamQuestion(Map<Long, ExamQuestion> questionById, Long examQuestionId) {
        ExamQuestion examQuestion = questionById.get(examQuestionId);
        if (examQuestion == null) {
            throw new IllegalStateException("ExamQuestion not found: " + examQuestionId);
        }
        return examQuestion;
    }

    private static QuestionSnapshot requireSnapshot(ExamQuestion examQuestion) {
        QuestionSnapshot snapshot = examQuestion.getSnapshot();
        if (snapshot == null) {
            throw new IllegalStateException("ExamQuestion " + examQuestion.getId() + " has no frozen snapshot");
        }
        return snapshot;
    }

    private static boolean isPreservedManualGrade(AttemptAnswer answer) {
        return answer.getGradingSource() == GradingSource.MANUAL
                && answer.getOutcome() != AnswerOutcome.PENDING
                && answer.getAwardedMarks() != null;
    }

    private static BigDecimal clampMarks(BigDecimal awarded, BigDecimal maxMarks) {
        BigDecimal scaledMax = maxMarks.setScale(SCALE, ROUNDING);
        BigDecimal scaledAwarded = awarded.setScale(SCALE, ROUNDING);
        if (scaledAwarded.compareTo(scaledMax) > 0) {
            return scaledMax;
        }
        return scaledAwarded;
    }

    private static AttemptGradeSummary toSummary(ExamAttempt attempt, int pendingReviewCount) {
        return new AttemptGradeSummary(
                attempt.getId(),
                attempt.getScore(),
                attempt.getPercentage(),
                attempt.getPassed(),
                attempt.getGradingStatus(),
                pendingReviewCount);
    }
}
