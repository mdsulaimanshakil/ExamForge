package com.examforge.exam.snapshot;

import com.examforge.grading.OptionSnapshot;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.Question;
import com.examforge.question.QuestionOption;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * GoF Factory Method constructing immutable {@link QuestionSnapshot} records from live
 * {@link Question} entities at exam publish time, isolating published exams from subsequent
 * question bank edits.
 */
@Component
public class QuestionSnapshotFactory {

    public QuestionSnapshot createFrom(Question source) {
        Objects.requireNonNull(source, "source question must not be null");
        Objects.requireNonNull(source.getType(), "question type must not be null");

        return switch (source.getType()) {
            case MCQ, MULTI_SELECT ->
                new QuestionSnapshot(
                        source.getId(),
                        source.getType(),
                        source.getDifficulty(),
                        source.getStem(),
                        source.getExplanation(),
                        snapshotOptions(source.getOptions()),
                        null,
                        null,
                        null);
            case NUMERIC ->
                new QuestionSnapshot(
                        source.getId(),
                        source.getType(),
                        source.getDifficulty(),
                        source.getStem(),
                        source.getExplanation(),
                        List.of(),
                        source.getNumericAnswer(),
                        source.getNumericTolerance(),
                        null);
            case SHORT_ANSWER ->
                new QuestionSnapshot(
                        source.getId(),
                        source.getType(),
                        source.getDifficulty(),
                        source.getStem(),
                        source.getExplanation(),
                        List.of(),
                        null,
                        null,
                        source.getReferenceAnswer());
        };
    }

    private static List<OptionSnapshot> snapshotOptions(List<QuestionOption> options) {
        if (options == null || options.isEmpty()) {
            return List.of();
        }
        return options.stream()
                .sorted(Comparator.comparingInt(QuestionOption::getPosition))
                .map(o -> new OptionSnapshot(o.getId(), o.getContent(), o.isCorrect()))
                .toList();
    }
}
