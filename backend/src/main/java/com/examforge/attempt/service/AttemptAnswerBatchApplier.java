package com.examforge.attempt.service;

import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptAnswerRepository;
import com.examforge.attempt.AttemptErrorCodes;
import com.examforge.attempt.AttemptProperties;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.dto.AttemptDtos.AnswerSeqRef;
import com.examforge.attempt.dto.AttemptDtos.SaveAnswerItem;
import com.examforge.attempt.flyweight.PublishedExamPaperFlyweight;
import com.examforge.attempt.flyweight.QuestionSnapshotFlyweightCache;
import com.examforge.common.exception.BadRequestException;
import com.examforge.common.exception.FieldViolation;
import com.examforge.exam.Exam;
import com.examforge.grading.OptionSnapshot;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.QuestionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Shared answer-batch validation and monotonic {@code clientSeq} upsert logic. */
@Component
class AttemptAnswerBatchApplier {

    private static final int MAX_SHORT_ANSWER_LENGTH = 5_000;

    private final AttemptAnswerRepository attemptAnswerRepository;
    private final QuestionSnapshotFlyweightCache flyweightCache;
    private final AttemptProperties attemptProperties;

    AttemptAnswerBatchApplier(
            AttemptAnswerRepository attemptAnswerRepository,
            QuestionSnapshotFlyweightCache flyweightCache,
            AttemptProperties attemptProperties) {
        this.attemptAnswerRepository = attemptAnswerRepository;
        this.flyweightCache = flyweightCache;
        this.attemptProperties = attemptProperties;
    }

    BatchResult applyInCurrentTx(ExamAttempt attempt, Exam exam, List<SaveAnswerItem> items, Instant savedAt) {
        if (items == null || items.isEmpty()) {
            return new BatchResult(List.of(), List.of());
        }
        if (items.size() > attemptProperties.autosaveMaxBatch()) {
            throw BadRequestException.validation(
                    "answers", "Batch size cannot exceed " + attemptProperties.autosaveMaxBatch());
        }

        PublishedExamPaperFlyweight paper = flyweightCache.getOrLoad(exam);
        validateItems(items, paper);

        Map<Long, AttemptAnswer> existingByEqId = new HashMap<>();
        for (AttemptAnswer row : attemptAnswerRepository.findByAttemptIdOrderByExamQuestionIdAsc(attempt.getId())) {
            existingByEqId.put(row.getExamQuestionId(), row);
        }

        List<AnswerSeqRef> accepted = new ArrayList<>();
        List<AnswerSeqRef> ignoredStale = new ArrayList<>();
        List<AttemptAnswer> toSave = new ArrayList<>();

        for (SaveAnswerItem item : items) {
            AttemptAnswer row = existingByEqId.get(item.examQuestionId());
            if (row == null) {
                row = new AttemptAnswer(attempt, item.examQuestionId());
                existingByEqId.put(item.examQuestionId(), row);
            }
            if (item.clientSeq() > row.getClientSeq()) {
                row.setAnswer(normalizePayload(item.answer()));
                row.setBookmarked(item.bookmarked());
                row.setClientSeq(item.clientSeq());
                row.setSavedAt(savedAt);
                toSave.add(row);
                accepted.add(new AnswerSeqRef(item.examQuestionId(), item.clientSeq()));
            } else {
                ignoredStale.add(new AnswerSeqRef(item.examQuestionId(), item.clientSeq()));
            }
        }

        if (!toSave.isEmpty()) {
            attemptAnswerRepository.saveAllAndFlush(toSave);
        }
        return new BatchResult(accepted, ignoredStale);
    }

    private void validateItems(List<SaveAnswerItem> items, PublishedExamPaperFlyweight paper) {
        List<FieldViolation> violations = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            SaveAnswerItem item = items.get(i);
            QuestionSnapshot snap = paper.snapshotsByExamQuestionId().get(item.examQuestionId());
            if (snap == null) {
                violations.add(new FieldViolation(
                        "answers[" + i + "].examQuestionId", "Question does not belong to this exam"));
                continue;
            }
            AnswerPayload payload = item.answer();
            if (payload == null) {
                continue;
            }
            validatePayloadMatchesSnapshot(i, payload, snap, violations);
        }
        if (!violations.isEmpty()) {
            throw BadRequestException.validation(violations);
        }
    }

    private void validatePayloadMatchesSnapshot(
            int index, AnswerPayload payload, QuestionSnapshot snap, List<FieldViolation> violations) {
        QuestionType expectedType = snap.type();
        QuestionType actualType = payloadType(payload);
        if (expectedType != actualType) {
            throw new BadRequestException(
                    AttemptErrorCodes.ANSWER_TYPE_MISMATCH,
                    "Answer type " + actualType + " does not match question type " + expectedType + ".");
        }

        switch (payload) {
            case AnswerPayload.McqAnswer mcq -> {
                Set<Long> validIds = optionIds(snap);
                if (mcq.selectedOptionId() == null || !validIds.contains(mcq.selectedOptionId())) {
                    violations.add(new FieldViolation(
                            "answers[" + index + "].answer.selectedOptionId",
                            "Selected option does not belong to this question"));
                }
            }
            case AnswerPayload.MultiSelectAnswer multi -> {
                Set<Long> validIds = optionIds(snap);
                List<Long> selected = multi.selectedOptionIds();
                if (selected == null) {
                    violations.add(new FieldViolation(
                            "answers[" + index + "].answer.selectedOptionIds", "selectedOptionIds is required"));
                } else {
                    Set<Long> unique = new HashSet<>(selected);
                    if (unique.size() != selected.size()) {
                        violations.add(new FieldViolation(
                                "answers[" + index + "].answer.selectedOptionIds",
                                "selectedOptionIds must be distinct"));
                    }
                    if (selected.size() > validIds.size() || !validIds.containsAll(selected)) {
                        violations.add(new FieldViolation(
                                "answers[" + index + "].answer.selectedOptionIds",
                                "All selected options must belong to this question"));
                    }
                }
            }
            case AnswerPayload.NumericAnswer num -> {
                if (num.value() == null || num.value().isBlank()) {
                    throw new BadRequestException(
                            AttemptErrorCodes.INVALID_NUMERIC_ANSWER, "Numeric answer value must not be blank.");
                }
                try {
                    new BigDecimal(num.value().trim());
                } catch (NumberFormatException ex) {
                    throw new BadRequestException(
                            AttemptErrorCodes.INVALID_NUMERIC_ANSWER,
                            "Numeric answer '" + num.value() + "' is not a valid number.");
                }
            }
            case AnswerPayload.ShortAnswer shortAns -> {
                if (shortAns.text() != null && shortAns.text().trim().length() > MAX_SHORT_ANSWER_LENGTH) {
                    violations.add(new FieldViolation(
                            "answers[" + index + "].answer.text",
                            "Short answer cannot exceed " + MAX_SHORT_ANSWER_LENGTH + " characters"));
                }
            }
        }
    }

    private static AnswerPayload normalizePayload(AnswerPayload payload) {
        if (payload instanceof AnswerPayload.ShortAnswer sa && sa.text() != null) {
            return new AnswerPayload.ShortAnswer(sa.text().trim());
        }
        if (payload instanceof AnswerPayload.NumericAnswer num && num.value() != null) {
            return new AnswerPayload.NumericAnswer(num.value().trim());
        }
        return payload;
    }

    private static QuestionType payloadType(AnswerPayload payload) {
        return switch (payload) {
            case AnswerPayload.McqAnswer ignored -> QuestionType.MCQ;
            case AnswerPayload.MultiSelectAnswer ignored -> QuestionType.MULTI_SELECT;
            case AnswerPayload.NumericAnswer ignored -> QuestionType.NUMERIC;
            case AnswerPayload.ShortAnswer ignored -> QuestionType.SHORT_ANSWER;
        };
    }

    private static Set<Long> optionIds(QuestionSnapshot snap) {
        if (snap.options() == null) {
            return Set.of();
        }
        return snap.options().stream().map(OptionSnapshot::id).collect(Collectors.toSet());
    }

    record BatchResult(List<AnswerSeqRef> accepted, List<AnswerSeqRef> ignoredStale) {}
}
