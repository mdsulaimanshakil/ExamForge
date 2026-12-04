package com.examforge.exam;

import static org.assertj.core.api.Assertions.assertThat;

import com.examforge.exam.snapshot.QuestionSnapshotFactory;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.Difficulty;
import com.examforge.question.Question;
import com.examforge.question.QuestionOption;
import com.examforge.question.QuestionType;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class QuestionSnapshotFactoryTest {

    private final QuestionSnapshotFactory factory = new QuestionSnapshotFactory();

    @Test
    void createsOrderedChoiceSnapshotForMcqAndMultiSelect() {
        Question mcq = new Question(
                1L,
                null,
                QuestionType.MCQ,
                Difficulty.MEDIUM,
                "Binary search complexity?",
                "Halves search space",
                new BigDecimal("2.00"),
                null,
                null,
                null,
                10L);
        mcq.addOption(new QuestionOption(2, "O(log n)", true));
        mcq.addOption(new QuestionOption(1, "O(n)", false));

        QuestionSnapshot snap = factory.createFrom(mcq);
        assertThat(snap.type()).isEqualTo(QuestionType.MCQ);
        assertThat(snap.stem()).isEqualTo("Binary search complexity?");
        assertThat(snap.explanation()).isEqualTo("Halves search space");
        assertThat(snap.options()).hasSize(2);
        assertThat(snap.options().get(0).content()).isEqualTo("O(n)");
        assertThat(snap.options().get(0).correct()).isFalse();
        assertThat(snap.options().get(1).content()).isEqualTo("O(log n)");
        assertThat(snap.options().get(1).correct()).isTrue();
        assertThat(snap.numericAnswer()).isNull();
        assertThat(snap.referenceAnswer()).isNull();
    }

    @Test
    void createsNumericAndShortAnswerSnapshotsWithoutOptions() {
        Question numeric = new Question(
                1L,
                null,
                QuestionType.NUMERIC,
                Difficulty.EASY,
                "Pi approx?",
                null,
                new BigDecimal("1.00"),
                new BigDecimal("3.141600"),
                new BigDecimal("0.010000"),
                null,
                10L);
        QuestionSnapshot numSnap = factory.createFrom(numeric);
        assertThat(numSnap.options()).isEmpty();
        assertThat(numSnap.numericAnswer()).isEqualByComparingTo("3.1416");
        assertThat(numSnap.numericTolerance()).isEqualByComparingTo("0.01");
        assertThat(numSnap.referenceAnswer()).isNull();

        Question shortAns = new Question(
                1L,
                null,
                QuestionType.SHORT_ANSWER,
                Difficulty.HARD,
                "Define CAP theorem.",
                null,
                new BigDecimal("5.00"),
                null,
                null,
                "Consistency, Availability, Partition tolerance",
                10L);
        QuestionSnapshot saSnap = factory.createFrom(shortAns);
        assertThat(saSnap.options()).isEmpty();
        assertThat(saSnap.numericAnswer()).isNull();
        assertThat(saSnap.referenceAnswer()).isEqualTo("Consistency, Availability, Partition tolerance");
    }
}
