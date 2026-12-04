package com.examforge.attempt.service;

import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptAnswerRepository;
import com.examforge.attempt.AttemptErrorCodes;
import com.examforge.attempt.AttemptProperties;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.dto.AttemptDtos.AttemptAnswerDto;
import com.examforge.attempt.dto.AttemptDtos.AttemptSessionResponse;
import com.examforge.attempt.dto.AttemptDtos.StartAttemptResult;
import com.examforge.attempt.dto.AttemptDtos.StudentQuestionDto;
import com.examforge.attempt.mapper.StudentQuestionMapper;
import com.examforge.common.exception.ConflictException;
import com.examforge.common.exception.ForbiddenException;
import com.examforge.common.exception.NotFoundException;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.exam.ExamRepository;
import com.examforge.exam.ExamStatus;
import com.examforge.grading.GradingService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AttemptStartService {

    private final ExamRepository examRepository;
    private final ExamQuestionRepository examQuestionRepository;
    private final ExamAttemptRepository examAttemptRepository;
    private final AttemptAnswerRepository attemptAnswerRepository;
    private final StudentQuestionMapper studentQuestionMapper;
    private final GradingService gradingService;
    private final AttemptProperties attemptProperties;
    private final TransactionTemplate writeTx;
    private final TransactionTemplate readTx;
    private final Clock clock;

    public AttemptStartService(
            ExamRepository examRepository,
            ExamQuestionRepository examQuestionRepository,
            ExamAttemptRepository examAttemptRepository,
            AttemptAnswerRepository attemptAnswerRepository,
            StudentQuestionMapper studentQuestionMapper,
            GradingService gradingService,
            AttemptProperties attemptProperties,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.examRepository = examRepository;
        this.examQuestionRepository = examQuestionRepository;
        this.examAttemptRepository = examAttemptRepository;
        this.attemptAnswerRepository = attemptAnswerRepository;
        this.studentQuestionMapper = studentQuestionMapper;
        this.gradingService = gradingService;
        this.attemptProperties = attemptProperties;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.writeTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.readTx = new TransactionTemplate(transactionManager);
        this.readTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.readTx.setReadOnly(true);
        this.clock = clock;
    }

    /**
     * Starts a new attempt or resumes an active {@code IN_PROGRESS} attempt idempotently.
     *
     * <p>Runs the create path in a dedicated transaction so a concurrent {@code uq_attempt_in_progress}
     * violation ({@code ATT-08}) can cleanly recover in a fresh read transaction and return the
     * winning attempt.
     */
    public StartAttemptResult startOrResume(
            Long examId, String accessCode, Long studentId, String clientIp, String userAgent) {
        try {
            StartOutcome outcome =
                    writeTx.execute(status -> doStartOrResume(examId, accessCode, studentId, clientIp, userAgent));
            if (outcome == null) {
                throw new IllegalStateException("Attempt start transaction returned null outcome.");
            }
            if (outcome.expiredClosed()) {
                throw new ConflictException(
                        AttemptErrorCodes.ATTEMPT_CLOSED, "Your previous attempt expired and has been auto-submitted.");
            }
            return outcome.result();
        } catch (DataIntegrityViolationException ex) {
            StartAttemptResult recovered = readTx.execute(status -> loadExistingInProgress(examId, studentId));
            if (recovered != null) {
                return recovered;
            }
            throw ex;
        }
    }

    @Transactional(readOnly = true)
    public AttemptSessionResponse getAttemptSession(Long attemptId, Long studentId) {
        ExamAttempt attempt = examAttemptRepository
                .findById(attemptId)
                .filter(a -> a.getStudentId().equals(studentId))
                .orElseThrow(() -> NotFoundException.of("Attempt", attemptId));
        Exam exam = examRepository
                .findByIdAndDeletedAtIsNull(attempt.getExamId())
                .orElseThrow(() -> NotFoundException.of("Exam", attempt.getExamId()));
        return buildSession(exam, attempt, clock.instant());
    }

    public static Instant computeDeadline(Instant startedAt, int durationMinutes, Instant windowEnd) {
        Instant durationEnd = startedAt.plus(Duration.ofMinutes(durationMinutes));
        return durationEnd.isBefore(windowEnd) ? durationEnd : windowEnd;
    }

    private StartOutcome doStartOrResume(
            Long examId, String accessCode, Long studentId, String clientIp, String userAgent) {
        Exam exam = examRepository
                .findByIdAndDeletedAtIsNull(examId)
                .orElseThrow(() -> NotFoundException.of("Exam", examId));

        Instant now = clock.instant();
        if (exam.getStatus() != ExamStatus.PUBLISHED
                || exam.getWindowStart() == null
                || exam.getWindowEnd() == null
                || now.isBefore(exam.getWindowStart())
                || !now.isBefore(exam.getWindowEnd())) {
            throw new ConflictException(AttemptErrorCodes.EXAM_NOT_LIVE, "This exam is not currently live.");
        }

        Optional<ExamAttempt> existingOpt =
                examAttemptRepository.findByExamIdAndStudentIdAndStatus(examId, studentId, AttemptStatus.IN_PROGRESS);
        if (existingOpt.isPresent()) {
            ExamAttempt existing = existingOpt.get();
            Instant graceDeadline = existing.getDeadlineAt().plusSeconds(attemptProperties.graceSeconds());
            if (!now.isAfter(graceDeadline)) {
                return StartOutcome.of(new StartAttemptResult(buildSession(exam, existing, now), false));
            }
            existing.setStatus(AttemptStatus.AUTO_SUBMITTED);
            existing.setSubmittedAt(existing.getDeadlineAt());
            examAttemptRepository.saveAndFlush(existing);
            gradingService.gradeAttempt(existing);
            return StartOutcome.expired();
        }

        if (exam.getAccessCode() != null && !exam.getAccessCode().isBlank()) {
            String provided = accessCode != null ? accessCode.trim() : "";
            if (!constantTimeEquals(exam.getAccessCode(), provided)) {
                throw new ForbiddenException(AttemptErrorCodes.INVALID_ACCESS_CODE, "Invalid exam access code.");
            }
        }

        int attemptsUsed = examAttemptRepository.countByExamIdAndStudentId(examId, studentId);
        if (attemptsUsed >= exam.getMaxAttempts()) {
            throw new ConflictException(
                    AttemptErrorCodes.MAX_ATTEMPTS_REACHED, "Maximum attempts reached for this exam.");
        }

        Instant deadlineAt = computeDeadline(now, exam.getDurationMinutes(), exam.getWindowEnd());
        long shuffleSeed = ThreadLocalRandom.current().nextLong();
        List<Long> examQuestionIds = examQuestionRepository.findByExamIdOrderByPositionAsc(examId).stream()
                .map(ExamQuestion::getId)
                .toList();
        List<Long> questionOrder = studentQuestionMapper.computeQuestionOrder(exam, examQuestionIds, shuffleSeed);

        ExamAttempt created = new ExamAttempt(
                examId,
                studentId,
                attemptsUsed + 1,
                now,
                deadlineAt,
                shuffleSeed,
                questionOrder,
                truncate(clientIp, 64),
                truncate(userAgent, 255));
        ExamAttempt saved = examAttemptRepository.saveAndFlush(created);

        List<AttemptAnswer> emptyAnswers = questionOrder.stream()
                .map(eqId -> new AttemptAnswer(saved, eqId))
                .toList();
        attemptAnswerRepository.saveAll(emptyAnswers);

        return StartOutcome.of(new StartAttemptResult(buildSession(exam, saved, now), true));
    }

    private StartAttemptResult loadExistingInProgress(Long examId, Long studentId) {
        Exam exam = examRepository
                .findByIdAndDeletedAtIsNull(examId)
                .orElseThrow(() -> NotFoundException.of("Exam", examId));
        return examAttemptRepository
                .findByExamIdAndStudentIdAndStatus(examId, studentId, AttemptStatus.IN_PROGRESS)
                .map(existing -> new StartAttemptResult(buildSession(exam, existing, clock.instant()), false))
                .orElse(null);
    }

    private AttemptSessionResponse buildSession(Exam exam, ExamAttempt attempt, Instant serverTime) {
        List<StudentQuestionDto> questions = studentQuestionMapper.mapQuestions(exam, attempt);
        List<AttemptAnswerDto> answers =
                attemptAnswerRepository.findByAttemptIdOrderByExamQuestionIdAsc(attempt.getId()).stream()
                        .map(a -> new AttemptAnswerDto(
                                a.getExamQuestionId(), a.getAnswer(), a.isBookmarked(), a.getClientSeq()))
                        .toList();
        return new AttemptSessionResponse(
                attempt.getId(),
                exam.getId(),
                exam.getTitle(),
                attempt.getStatus(),
                attempt.getAttemptNumber(),
                attempt.getStartedAt(),
                attempt.getDeadlineAt(),
                serverTime,
                exam.getTotalMarks(),
                exam.isNegativeMarkingEnabled(),
                questions,
                answers);
    }

    private static boolean constantTimeEquals(String expected, String actual) {
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private record StartOutcome(StartAttemptResult result, boolean expiredClosed) {
        static StartOutcome of(StartAttemptResult result) {
            return new StartOutcome(result, false);
        }

        static StartOutcome expired() {
            return new StartOutcome(null, true);
        }
    }
}
