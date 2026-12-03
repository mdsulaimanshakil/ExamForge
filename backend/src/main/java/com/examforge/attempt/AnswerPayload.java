package com.examforge.attempt;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonTypeName;
import java.util.List;

/** Polymorphic answer payload persisted in {@code attempt_answers.answer} (JSONB). */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = AnswerPayload.McqAnswer.class, name = "MCQ"),
    @JsonSubTypes.Type(value = AnswerPayload.MultiSelectAnswer.class, name = "MULTI_SELECT"),
    @JsonSubTypes.Type(value = AnswerPayload.NumericAnswer.class, name = "NUMERIC"),
    @JsonSubTypes.Type(value = AnswerPayload.ShortAnswer.class, name = "SHORT_ANSWER")
})
public sealed interface AnswerPayload
        permits AnswerPayload.McqAnswer,
                AnswerPayload.MultiSelectAnswer,
                AnswerPayload.NumericAnswer,
                AnswerPayload.ShortAnswer {

    @JsonTypeName("MCQ")
    record McqAnswer(Long selectedOptionId) implements AnswerPayload {}

    @JsonTypeName("MULTI_SELECT")
    record MultiSelectAnswer(List<Long> selectedOptionIds) implements AnswerPayload {}

    @JsonTypeName("NUMERIC")
    record NumericAnswer(String value) implements AnswerPayload {}

    @JsonTypeName("SHORT_ANSWER")
    record ShortAnswer(String text) implements AnswerPayload {}
}
