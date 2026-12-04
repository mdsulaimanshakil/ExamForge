package com.examforge.question.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.examforge.common.exception.BadRequestException;
import com.examforge.common.exception.CommonErrorCodes;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.question.dto.QuestionOptionRequest;
import com.examforge.question.dto.QuestionRequest;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class QuestionValidatorTest {

    private final QuestionValidator validator = new QuestionValidator();

    @Test
    void mcqRequiresExactlyOneCorrectOption() {
        var zeroCorrect = new QuestionRequest(
                QuestionType.MCQ,
                1L,
                null,
                Difficulty.EASY,
                "Stem",
                null,
                BigDecimal.ONE,
                List.of(),
                List.of(new QuestionOptionRequest("A", false), new QuestionOptionRequest("B", false)),
                null,
                null,
                null,
                null);
        var twoCorrect = new QuestionRequest(
                QuestionType.MCQ,
                1L,
                null,
                Difficulty.EASY,
                "Stem",
                null,
                BigDecimal.ONE,
                List.of(),
                List.of(new QuestionOptionRequest("A", true), new QuestionOptionRequest("B", true)),
                null,
                null,
                null,
                null);

        assertThatThrownBy(() -> validator.validate(zeroCorrect))
                .isInstanceOf(BadRequestException.class)
                .satisfies(ex -> {
                    BadRequestException bad = (BadRequestException) ex;
                    assertThat(bad.getCode()).isEqualTo(CommonErrorCodes.VALIDATION_FAILED);
                    assertThat(bad.getViolations()).anyMatch(v -> "options".equals(v.field()));
                });

        assertThatThrownBy(() -> validator.validate(twoCorrect))
                .isInstanceOf(BadRequestException.class)
                .satisfies(ex -> assertThat(((BadRequestException) ex).getViolations())
                        .anyMatch(v -> "options".equals(v.field())));
    }

    @Test
    void multiSelectRequiresAtLeastOneCorrectOption() {
        var valid = new QuestionRequest(
                QuestionType.MULTI_SELECT,
                1L,
                null,
                Difficulty.MEDIUM,
                "JVM languages?",
                null,
                BigDecimal.valueOf(2),
                List.of("jvm"),
                List.of(
                        new QuestionOptionRequest("Kotlin", true),
                        new QuestionOptionRequest("Scala", true),
                        new QuestionOptionRequest("C#", false)),
                null,
                null,
                null,
                null);
        var zeroCorrect = new QuestionRequest(
                QuestionType.MULTI_SELECT,
                1L,
                null,
                Difficulty.MEDIUM,
                "JVM languages?",
                null,
                BigDecimal.valueOf(2),
                List.of(),
                List.of(new QuestionOptionRequest("A", false), new QuestionOptionRequest("B", false)),
                null,
                null,
                null,
                null);

        assertThatCode(() -> validator.validate(valid)).doesNotThrowAnyException();
        assertThatThrownBy(() -> validator.validate(zeroCorrect))
                .isInstanceOf(BadRequestException.class)
                .satisfies(ex -> assertThat(((BadRequestException) ex).getViolations())
                        .anyMatch(v -> "options".equals(v.field())));
    }

    @Test
    void numericRequiresAnswerAndNonNegativeTolerance() {
        var missingAnswer = new QuestionRequest(
                QuestionType.NUMERIC,
                1L,
                null,
                Difficulty.HARD,
                "Pi?",
                null,
                BigDecimal.ONE,
                List.of(),
                List.of(),
                null,
                BigDecimal.ZERO,
                null,
                null);
        var negativeTolerance = new QuestionRequest(
                QuestionType.NUMERIC,
                1L,
                null,
                Difficulty.HARD,
                "Pi?",
                null,
                BigDecimal.ONE,
                List.of(),
                List.of(),
                new BigDecimal("3.14"),
                new BigDecimal("-0.01"),
                null,
                null);
        var valid = new QuestionRequest(
                QuestionType.NUMERIC,
                1L,
                null,
                Difficulty.HARD,
                "Pi?",
                null,
                BigDecimal.ONE,
                List.of(),
                List.of(),
                new BigDecimal("3.14"),
                new BigDecimal("0.01"),
                null,
                null);

        assertThatThrownBy(() -> validator.validate(missingAnswer))
                .isInstanceOf(BadRequestException.class)
                .satisfies(ex -> assertThat(((BadRequestException) ex).getViolations())
                        .anyMatch(v -> "numericAnswer".equals(v.field())));
        assertThatThrownBy(() -> validator.validate(negativeTolerance))
                .isInstanceOf(BadRequestException.class)
                .satisfies(ex -> assertThat(((BadRequestException) ex).getViolations())
                        .anyMatch(v -> "numericTolerance".equals(v.field())));
        assertThatCode(() -> validator.validate(valid)).doesNotThrowAnyException();
    }

    @Test
    void shortAnswerForbidsOptions() {
        var withOptions = new QuestionRequest(
                QuestionType.SHORT_ANSWER,
                1L,
                null,
                Difficulty.EASY,
                "Explain ACID.",
                null,
                BigDecimal.valueOf(5),
                List.of(),
                List.of(new QuestionOptionRequest("A", true)),
                null,
                null,
                "Atomicity, Consistency, Isolation, Durability",
                null);
        var valid = new QuestionRequest(
                QuestionType.SHORT_ANSWER,
                1L,
                null,
                Difficulty.EASY,
                "Explain ACID.",
                null,
                BigDecimal.valueOf(5),
                List.of(),
                List.of(),
                null,
                null,
                "Atomicity, Consistency, Isolation, Durability",
                null);

        assertThatThrownBy(() -> validator.validate(withOptions))
                .isInstanceOf(BadRequestException.class)
                .satisfies(ex -> assertThat(((BadRequestException) ex).getViolations())
                        .anyMatch(v -> "options".equals(v.field())));
        assertThatCode(() -> validator.validate(valid)).doesNotThrowAnyException();
    }
}
