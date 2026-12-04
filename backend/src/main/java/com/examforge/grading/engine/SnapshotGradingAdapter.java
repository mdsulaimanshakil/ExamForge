package com.examforge.grading.engine;

import com.examforge.attempt.AnswerOutcome;
import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.GradingSource;
import com.examforge.exam.Exam;
import com.examforge.exam.MultiSelectScoring;
import com.examforge.grading.OptionSnapshot;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.QuestionType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Adapts persisted {@link QuestionSnapshot} and sealed {@link AnswerPayload} contracts to the pure
 * {@link GradingCalculator}.
 */
@Component
public class SnapshotGradingAdapter {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    /** Adapted per-answer grading outcome ready for persistence on {@code attempt_answers}. */
    public record AdaptedGrade(
            BigDecimal awardedMarks, AnswerOutcome outcome, GradingSource gradingSource, boolean manualRequired) {}

    public ScoringRules toScoringRules(Exam exam) {
        Objects.requireNonNull(exam, "exam must not be null");
        return new ScoringRules(
                exam.isNegativeMarkingEnabled(),
                exam.getNegativeMarkRatio(),
                exam.getMultiSelectScoring() == MultiSelectScoring.PARTIAL);
    }

    public AdaptedGrade grade(
            QuestionSnapshot snapshot, AnswerPayload payload, BigDecimal maxMarks, ScoringRules rules) {
        Objects.requireNonNull(snapshot, "snapshot must not be null");
        Objects.requireNonNull(rules, "rules must not be null");
        if (maxMarks == null || maxMarks.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("maxMarks must be positive");
        }

        QuestionScore questionScore = switch (payload) {
            case null -> new QuestionScore(ZERO, ScoreOutcome.UNANSWERED, false);
            case AnswerPayload.McqAnswer mcq -> {
                assertType(snapshot, QuestionType.MCQ);
                Long correctOptionId = extractSingleCorrectOptionId(snapshot);
                yield GradingCalculator.gradeMcq(correctOptionId, mcq.selectedOptionId(), maxMarks, rules);
            }
            case AnswerPayload.MultiSelectAnswer multi -> {
                assertType(snapshot, QuestionType.MULTI_SELECT);
                Set<Long> correctIds = extractCorrectOptionIds(snapshot);
                Set<Long> selectedIds =
                        multi.selectedOptionIds() == null ? null : new HashSet<>(multi.selectedOptionIds());
                yield GradingCalculator.gradeMultiSelect(correctIds, selectedIds, maxMarks, rules);
            }
            case AnswerPayload.NumericAnswer numeric -> {
                assertType(snapshot, QuestionType.NUMERIC);
                BigDecimal submitted = parseNumeric(numeric.value());
                yield GradingCalculator.gradeNumeric(
                        snapshot.numericAnswer(), snapshot.numericTolerance(), submitted, maxMarks, rules);
            }
            case AnswerPayload.ShortAnswer shortAnswer -> {
                assertType(snapshot, QuestionType.SHORT_ANSWER);
                yield GradingCalculator.gradeShortAnswer(shortAnswer.text());
            }
        };

        return toAdaptedGrade(questionScore);
    }

    private static AdaptedGrade toAdaptedGrade(QuestionScore questionScore) {
        AnswerOutcome outcome = switch (questionScore.outcome()) {
            case CORRECT -> AnswerOutcome.CORRECT;
            case PARTIAL -> AnswerOutcome.PARTIAL;
            case INCORRECT -> AnswerOutcome.INCORRECT;
            case UNANSWERED -> AnswerOutcome.UNANSWERED;
            case PENDING -> AnswerOutcome.PENDING;
        };
        GradingSource source = questionScore.manualRequired() ? GradingSource.MANUAL : GradingSource.AUTO;
        return new AdaptedGrade(questionScore.awardedMarks(), outcome, source, questionScore.manualRequired());
    }

    private static void assertType(QuestionSnapshot snapshot, QuestionType expected) {
        if (snapshot.type() != expected) {
            throw new IllegalArgumentException(
                    "Answer payload type " + expected + " does not match snapshot type " + snapshot.type());
        }
    }

    private static Long extractSingleCorrectOptionId(QuestionSnapshot snapshot) {
        List<Long> correctIds =
                extractCorrectOptionIds(snapshot).stream().sorted().toList();
        if (correctIds.size() != 1) {
            throw new IllegalStateException(
                    "MCQ snapshot " + snapshot.questionId() + " must have exactly 1 correct option");
        }
        return correctIds.get(0);
    }

    private static Set<Long> extractCorrectOptionIds(QuestionSnapshot snapshot) {
        List<OptionSnapshot> options = snapshot.options();
        if (options == null || options.isEmpty()) {
            throw new IllegalStateException("Question snapshot " + snapshot.questionId() + " has no options");
        }
        Set<Long> correctIds = options.stream()
                .filter(OptionSnapshot::correct)
                .map(OptionSnapshot::id)
                .collect(Collectors.toSet());
        if (correctIds.isEmpty()) {
            throw new IllegalStateException("Question snapshot " + snapshot.questionId() + " has no correct options");
        }
        return correctIds;
    }

    private static BigDecimal parseNumeric(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid numeric answer value: " + value, ex);
        }
    }
}
