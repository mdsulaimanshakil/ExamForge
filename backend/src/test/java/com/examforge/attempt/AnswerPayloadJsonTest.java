package com.examforge.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.exc.InvalidTypeIdException;
import tools.jackson.databind.json.JsonMapper;

class AnswerPayloadJsonTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void roundTripsMcqAnswer() {
        var payload = new AnswerPayload.McqAnswer(101L);
        String json = jsonMapper.writeValueAsString(payload);

        assertThat(json).contains("\"type\":\"MCQ\"").contains("\"selectedOptionId\":101");
        assertThat(jsonMapper.readValue(json, AnswerPayload.class)).isEqualTo(payload);
    }

    @Test
    void roundTripsMultiSelectAnswer() {
        var payload = new AnswerPayload.MultiSelectAnswer(List.of(101L, 102L));
        String json = jsonMapper.writeValueAsString(payload);

        assertThat(json).contains("\"type\":\"MULTI_SELECT\"").contains("[101,102]");
        assertThat(jsonMapper.readValue(json, AnswerPayload.class)).isEqualTo(payload);
    }

    @Test
    void roundTripsNumericAnswer() {
        var payload = new AnswerPayload.NumericAnswer("3.1416");
        String json = jsonMapper.writeValueAsString(payload);

        assertThat(json).contains("\"type\":\"NUMERIC\"").contains("\"value\":\"3.1416\"");
        assertThat(jsonMapper.readValue(json, AnswerPayload.class)).isEqualTo(payload);
    }

    @Test
    void roundTripsShortAnswer() {
        var payload = new AnswerPayload.ShortAnswer("Binary search is O(log n).");
        String json = jsonMapper.writeValueAsString(payload);

        assertThat(json).contains("\"type\":\"SHORT_ANSWER\"");
        assertThat(jsonMapper.readValue(json, AnswerPayload.class)).isEqualTo(payload);
    }

    @Test
    void rejectsUnknownAnswerType() {
        String invalidJson = "{\"type\":\"ESSAY\",\"text\":\"hello\"}";

        assertThatThrownBy(() -> jsonMapper.readValue(invalidJson, AnswerPayload.class))
                .isInstanceOf(InvalidTypeIdException.class);
    }
}
