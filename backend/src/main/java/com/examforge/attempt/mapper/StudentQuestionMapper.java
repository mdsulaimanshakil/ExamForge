package com.examforge.attempt.mapper;

import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.dto.AttemptDtos.StudentOptionDto;
import com.examforge.attempt.dto.AttemptDtos.StudentQuestionDto;
import com.examforge.attempt.flyweight.PublishedExamPaperFlyweight;
import com.examforge.attempt.flyweight.QuestionSnapshotFlyweightCache;
import com.examforge.attempt.shuffle.DeterministicSeedShuffleStrategy;
import com.examforge.attempt.shuffle.NoOpShuffleStrategy;
import com.examforge.attempt.shuffle.ShuffleStrategy;
import com.examforge.exam.Exam;
import com.examforge.grading.QuestionSnapshot;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Key-safe mapper that projects frozen snapshots from {@link QuestionSnapshotFlyweightCache} into
 * student-facing DTOs with zero answer-key fields exposed ({@code SEC-12}).
 */
@Component
public class StudentQuestionMapper {

    private final QuestionSnapshotFlyweightCache flyweightCache;
    private final ShuffleStrategy deterministicShuffle = new DeterministicSeedShuffleStrategy();
    private final ShuffleStrategy noOpShuffle = new NoOpShuffleStrategy();

    public StudentQuestionMapper(QuestionSnapshotFlyweightCache flyweightCache) {
        this.flyweightCache = flyweightCache;
    }

    public List<Long> computeQuestionOrder(Exam exam, List<Long> examQuestionIds, long shuffleSeed) {
        ShuffleStrategy strategy = exam.isShuffleQuestions() ? deterministicShuffle : noOpShuffle;
        return strategy.order(examQuestionIds, shuffleSeed);
    }

    public List<StudentQuestionDto> mapQuestions(Exam exam, ExamAttempt attempt) {
        PublishedExamPaperFlyweight paper = flyweightCache.getOrLoad(exam);
        ShuffleStrategy optionStrategy = exam.isShuffleOptions() ? deterministicShuffle : noOpShuffle;

        List<Long> order = attempt.getQuestionOrder();
        List<StudentQuestionDto> result = new ArrayList<>(order.size());
        for (int i = 0; i < order.size(); i++) {
            Long examQuestionId = order.get(i);
            QuestionSnapshot snap = paper.snapshotsByExamQuestionId().get(examQuestionId);
            BigDecimal marks = paper.marksByExamQuestionId().get(examQuestionId);
            if (snap == null) {
                continue;
            }
            List<StudentOptionDto> rawOptions = snap.options() == null
                    ? List.of()
                    : snap.options().stream()
                            .map(o -> new StudentOptionDto(o.id(), o.content()))
                            .toList();
            List<StudentOptionDto> orderedOptions =
                    optionStrategy.order(rawOptions, attempt.getShuffleSeed() ^ examQuestionId);
            result.add(new StudentQuestionDto(examQuestionId, i + 1, snap.type(), marks, snap.stem(), orderedOptions));
        }
        return result;
    }
}
