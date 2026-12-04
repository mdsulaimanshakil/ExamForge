package com.examforge.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.examforge.attempt.flyweight.PublishedExamPaperFlyweight;
import com.examforge.attempt.flyweight.QuestionSnapshotFlyweightCache;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.grading.OptionSnapshot;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class QuestionSnapshotFlyweightCacheTest {

    @Test
    void sharesSingleImmutableFlyweightAcrossAttemptsAndEvictsCleanly() {
        ExamQuestionRepository repo = mock(ExamQuestionRepository.class);
        QuestionSnapshotFlyweightCache cache = new QuestionSnapshotFlyweightCache(repo);

        Exam exam = new Exam("Midterm", null, null, 1L, 10L);
        ReflectionTestUtils.setField(exam, "id", 77L);
        exam.setPublishedAt(Instant.parse("2026-12-01T08:00:00Z"));

        QuestionSnapshot snapshot = new QuestionSnapshot(
                501L,
                QuestionType.MCQ,
                Difficulty.MEDIUM,
                "2 + 2?",
                "Arithmetic",
                List.of(new OptionSnapshot(1L, "4", true), new OptionSnapshot(2L, "5", false)),
                null,
                null,
                null);
        ExamQuestion eq = new ExamQuestion(exam, 501L, 1, new BigDecimal("2.00"), snapshot);
        ReflectionTestUtils.setField(eq, "id", 9001L);

        when(repo.findByExamIdOrderByPositionAsc(77L)).thenReturn(List.of(eq));

        PublishedExamPaperFlyweight first = cache.getOrLoad(exam);
        PublishedExamPaperFlyweight second = cache.getOrLoad(exam);

        assertSame(first, second, "Two attempts on the same published exam must share one flyweight instance");
        assertThat(first.snapshotsByExamQuestionId()).containsKey(9001L);
        assertThat(first.marksByExamQuestionId().get(9001L)).isEqualByComparingTo("2.00");
        verify(repo, times(1)).findByExamIdOrderByPositionAsc(77L);

        cache.evict(77L);
        assertThat(cache.size()).isZero();

        PublishedExamPaperFlyweight reloaded = cache.getOrLoad(exam);
        assertThat(reloaded).isNotSameAs(first);
        verify(repo, times(2)).findByExamIdOrderByPositionAsc(77L);
    }
}
