package com.examforge.attempt.service;

import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.StudentExamBucket;
import com.examforge.attempt.dto.AttemptDtos.StudentExamCard;
import com.examforge.attempt.dto.AttemptDtos.StudentExamInstructions;
import com.examforge.common.exception.NotFoundException;
import com.examforge.common.web.PageResponse;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamAvailability;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.exam.ExamRepository;
import com.examforge.exam.ExamStatus;
import com.examforge.exam.service.ExamAvailabilityCalculator;
import com.examforge.subject.Subject;
import com.examforge.subject.SubjectRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudentExamService {

    private final ExamRepository examRepository;
    private final ExamQuestionRepository examQuestionRepository;
    private final ExamAttemptRepository examAttemptRepository;
    private final SubjectRepository subjectRepository;
    private final ExamAvailabilityCalculator availabilityCalculator;
    private final Clock clock;

    public StudentExamService(
            ExamRepository examRepository,
            ExamQuestionRepository examQuestionRepository,
            ExamAttemptRepository examAttemptRepository,
            SubjectRepository subjectRepository,
            ExamAvailabilityCalculator availabilityCalculator,
            Clock clock) {
        this.examRepository = examRepository;
        this.examQuestionRepository = examQuestionRepository;
        this.examAttemptRepository = examAttemptRepository;
        this.subjectRepository = subjectRepository;
        this.availabilityCalculator = availabilityCalculator;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<StudentExamCard> listExams(Long studentId, StudentExamBucket bucket, Pageable pageable) {
        List<Exam> publishedExams = examRepository.findAll((root, query, cb) ->
                cb.and(cb.isNull(root.get("deletedAt")), cb.equal(root.get("status"), ExamStatus.PUBLISHED)));
        publishedExams.sort(
                Comparator.comparing(Exam::getWindowStart, Comparator.nullsLast(Comparator.naturalOrder())));

        List<ExamAttempt> studentAttempts =
                examAttemptRepository.findAll((root, query, cb) -> cb.equal(root.get("studentId"), studentId));
        Map<Long, List<ExamAttempt>> attemptsByExam = new HashMap<>();
        for (ExamAttempt attempt : studentAttempts) {
            attemptsByExam
                    .computeIfAbsent(attempt.getExamId(), ignored -> new ArrayList<>())
                    .add(attempt);
        }

        Map<Long, String> subjectNames = new HashMap<>();
        List<StudentExamCard> filtered = new ArrayList<>();
        for (Exam exam : publishedExams) {
            List<ExamAttempt> attempts = attemptsByExam.getOrDefault(exam.getId(), List.of());
            ExamAvailability availability = availabilityCalculator.calculate(exam);
            Long inProgressId = findInProgressAttemptId(attempts);
            int attemptsUsed = attempts.size();

            if (bucket != null
                    && !matchesBucket(
                            bucket, availability, inProgressId, attemptsUsed, exam.getMaxAttempts(), attempts)) {
                continue;
            }
            String subjectName = subjectNames.computeIfAbsent(
                    exam.getSubjectId(),
                    sid -> subjectRepository.findById(sid).map(Subject::getName).orElse(""));
            long questionCount = examQuestionRepository.countByExamId(exam.getId());
            filtered.add(new StudentExamCard(
                    exam.getId(),
                    exam.getTitle(),
                    subjectName,
                    exam.getWindowStart(),
                    exam.getWindowEnd(),
                    exam.getDurationMinutes(),
                    exam.getTotalMarks(),
                    questionCount,
                    attemptsUsed,
                    exam.getMaxAttempts(),
                    hasAccessCode(exam),
                    inProgressId,
                    availability));
        }

        int pageSize = Math.min(Math.max(pageable.getPageSize(), 1), 100);
        int pageNumber = Math.max(pageable.getPageNumber(), 0);
        int start = Math.min(pageNumber * pageSize, filtered.size());
        int end = Math.min(start + pageSize, filtered.size());
        Page<StudentExamCard> page =
                new PageImpl<>(filtered.subList(start, end), PageRequest.of(pageNumber, pageSize), filtered.size());
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public StudentExamInstructions getInstructions(Long examId, Long studentId) {
        Exam exam = examRepository
                .findByIdAndDeletedAtIsNull(examId)
                .filter(e -> e.getStatus() == ExamStatus.PUBLISHED)
                .orElseThrow(() -> NotFoundException.of("Exam", examId));

        Instant now = clock.instant();
        ExamAvailability availability = availabilityCalculator.calculate(exam);
        List<ExamAttempt> attempts = examAttemptRepository.findAll((root, query, cb) ->
                cb.and(cb.equal(root.get("examId"), examId), cb.equal(root.get("studentId"), studentId)));
        Long inProgressId = findInProgressAttemptId(attempts);
        String subjectName = subjectRepository
                .findById(exam.getSubjectId())
                .map(Subject::getName)
                .orElse("");
        long questionCount = examQuestionRepository.countByExamId(exam.getId());

        int effectiveDuration = computeEffectiveDurationMinutes(exam, now);

        return new StudentExamInstructions(
                exam.getId(),
                exam.getTitle(),
                exam.getDescription(),
                exam.getInstructions(),
                subjectName,
                exam.getWindowStart(),
                exam.getWindowEnd(),
                exam.getDurationMinutes(),
                effectiveDuration,
                exam.getTotalMarks(),
                exam.getPassingMarks(),
                questionCount,
                exam.isShuffleQuestions(),
                exam.isShuffleOptions(),
                exam.isNegativeMarkingEnabled(),
                exam.getNegativeMarkRatio(),
                exam.getMultiSelectScoring(),
                attempts.size(),
                exam.getMaxAttempts(),
                hasAccessCode(exam),
                inProgressId,
                availability,
                now);
    }

    static int computeEffectiveDurationMinutes(Exam exam, Instant now) {
        int duration = exam.getDurationMinutes() != null ? exam.getDurationMinutes() : 0;
        if (exam.getWindowEnd() == null) {
            return duration;
        }
        if (!now.isBefore(exam.getWindowEnd())) {
            return 0;
        }
        if (exam.getWindowStart() != null && now.isBefore(exam.getWindowStart())) {
            return duration;
        }
        long remainingMinutes = Math.max(0L, ChronoUnit.MINUTES.between(now, exam.getWindowEnd()));
        return (int) Math.min(duration, remainingMinutes);
    }

    private static boolean matchesBucket(
            StudentExamBucket bucket,
            ExamAvailability availability,
            Long inProgressId,
            int attemptsUsed,
            int maxAttempts,
            List<ExamAttempt> attempts) {
        return switch (bucket) {
            case UPCOMING -> availability == ExamAvailability.UPCOMING;
            case ONGOING -> inProgressId != null;
            case AVAILABLE ->
                availability == ExamAvailability.LIVE && inProgressId == null && attemptsUsed < maxAttempts;
            case COMPLETED ->
                inProgressId == null
                        && (attempts.stream()
                                        .anyMatch(a -> a.getStatus() == AttemptStatus.SUBMITTED
                                                || a.getStatus() == AttemptStatus.AUTO_SUBMITTED)
                                || (availability == ExamAvailability.ENDED && attemptsUsed > 0));
        };
    }

    private static Long findInProgressAttemptId(List<ExamAttempt> attempts) {
        return attempts.stream()
                .filter(a -> a.getStatus() == AttemptStatus.IN_PROGRESS)
                .map(ExamAttempt::getId)
                .findFirst()
                .orElse(null);
    }

    private static boolean hasAccessCode(Exam exam) {
        return exam.getAccessCode() != null && !exam.getAccessCode().isBlank();
    }
}
