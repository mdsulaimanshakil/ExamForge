package com.examforge.question.service;

import com.examforge.common.exception.BadRequestException;
import com.examforge.common.exception.FieldViolation;
import com.examforge.question.dto.QuestionOptionRequest;
import com.examforge.question.dto.QuestionRequest;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** Pure per-type domain validation rules for question bank items. */
@Component
public class QuestionValidator {

    public void validate(QuestionRequest request) {
        List<FieldViolation> violations = new ArrayList<>();
        List<QuestionOptionRequest> options = request.options() == null ? List.of() : request.options();

        if (request.defaultMarks() == null || request.defaultMarks().compareTo(BigDecimal.ZERO) <= 0) {
            violations.add(new FieldViolation("defaultMarks", "defaultMarks must be greater than 0"));
        }

        switch (request.type()) {
            case MCQ -> validateMcq(request, options, violations);
            case MULTI_SELECT -> validateMultiSelect(request, options, violations);
            case NUMERIC -> validateNumeric(request, options, violations);
            case SHORT_ANSWER -> validateShortAnswer(request, options, violations);
        }

        if (!violations.isEmpty()) {
            throw BadRequestException.validation(violations);
        }
    }

    private void validateMcq(
            QuestionRequest request, List<QuestionOptionRequest> options, List<FieldViolation> violations) {
        if (options.size() < 2 || options.size() > 8) {
            violations.add(new FieldViolation("options", "MCQ questions must have between 2 and 8 options"));
        }
        long correctCount =
                options.stream().filter(QuestionOptionRequest::correct).count();
        if (correctCount != 1) {
            violations.add(new FieldViolation("options", "MCQ questions need exactly one correct option"));
        }
        forbidNumericAndReference(request, violations);
    }

    private void validateMultiSelect(
            QuestionRequest request, List<QuestionOptionRequest> options, List<FieldViolation> violations) {
        if (options.size() < 2 || options.size() > 10) {
            violations.add(new FieldViolation("options", "MULTI_SELECT questions must have between 2 and 10 options"));
        }
        long correctCount =
                options.stream().filter(QuestionOptionRequest::correct).count();
        if (correctCount < 1) {
            violations.add(new FieldViolation("options", "MULTI_SELECT questions need at least one correct option"));
        }
        forbidNumericAndReference(request, violations);
    }

    private void validateNumeric(
            QuestionRequest request, List<QuestionOptionRequest> options, List<FieldViolation> violations) {
        if (!options.isEmpty()) {
            violations.add(new FieldViolation("options", "NUMERIC questions must not have options"));
        }
        if (request.numericAnswer() == null) {
            violations.add(new FieldViolation("numericAnswer", "numericAnswer is required for NUMERIC questions"));
        }
        if (request.numericTolerance() != null && request.numericTolerance().compareTo(BigDecimal.ZERO) < 0) {
            violations.add(new FieldViolation("numericTolerance", "numericTolerance must be >= 0"));
        }
        if (request.referenceAnswer() != null && !request.referenceAnswer().isBlank()) {
            violations.add(new FieldViolation("referenceAnswer", "referenceAnswer is only valid for SHORT_ANSWER"));
        }
    }

    private void validateShortAnswer(
            QuestionRequest request, List<QuestionOptionRequest> options, List<FieldViolation> violations) {
        if (!options.isEmpty()) {
            violations.add(new FieldViolation("options", "SHORT_ANSWER questions must not have options"));
        }
        if (request.numericAnswer() != null) {
            violations.add(new FieldViolation("numericAnswer", "numericAnswer is only valid for NUMERIC questions"));
        }
        if (request.numericTolerance() != null) {
            violations.add(
                    new FieldViolation("numericTolerance", "numericTolerance is only valid for NUMERIC questions"));
        }
    }

    private void forbidNumericAndReference(QuestionRequest request, List<FieldViolation> violations) {
        if (request.numericAnswer() != null) {
            violations.add(new FieldViolation("numericAnswer", "numericAnswer is only valid for NUMERIC questions"));
        }
        if (request.numericTolerance() != null) {
            violations.add(
                    new FieldViolation("numericTolerance", "numericTolerance is only valid for NUMERIC questions"));
        }
        if (request.referenceAnswer() != null && !request.referenceAnswer().isBlank()) {
            violations.add(new FieldViolation("referenceAnswer", "referenceAnswer is only valid for SHORT_ANSWER"));
        }
    }
}
