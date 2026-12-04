package com.examforge.question.mapper;

import com.examforge.question.Question;
import com.examforge.question.QuestionOption;
import com.examforge.question.dto.QuestionOptionResponse;
import com.examforge.question.dto.QuestionResponse;
import com.examforge.question.dto.QuestionSummary;
import com.examforge.subject.Tag;
import java.util.Comparator;
import java.util.List;

public final class QuestionMapper {

    private QuestionMapper() {}

    public static QuestionSummary toSummary(Question q) {
        return new QuestionSummary(
                q.getId(),
                q.getSubjectId(),
                q.getTopicId(),
                q.getType(),
                q.getDifficulty(),
                q.getStem(),
                q.getDefaultMarks(),
                sortedTagNames(q),
                q.getCreatedBy(),
                q.getCreatedAt(),
                q.getUpdatedAt(),
                q.getDeletedAt(),
                q.getVersion());
    }

    public static QuestionResponse toResponse(Question q) {
        List<QuestionOptionResponse> options = q.getOptions().stream()
                .sorted(Comparator.comparingInt(QuestionOption::getPosition))
                .map(o -> new QuestionOptionResponse(o.getId(), o.getPosition(), o.getContent(), o.isCorrect()))
                .toList();
        return new QuestionResponse(
                q.getId(),
                q.getSubjectId(),
                q.getTopicId(),
                q.getType(),
                q.getDifficulty(),
                q.getStem(),
                q.getExplanation(),
                q.getDefaultMarks(),
                q.getNumericAnswer(),
                q.getNumericTolerance(),
                q.getReferenceAnswer(),
                options,
                sortedTagNames(q),
                q.getCreatedBy(),
                q.getCreatedAt(),
                q.getUpdatedAt(),
                q.getDeletedAt(),
                q.getVersion());
    }

    private static List<String> sortedTagNames(Question q) {
        return q.getTags().stream().map(Tag::getName).sorted().toList();
    }
}
