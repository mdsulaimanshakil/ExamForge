package com.examforge.result;

import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptAnswerRepository;
import com.examforge.attempt.AttemptEvent;
import com.examforge.attempt.AttemptEventRepository;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.exam.ExamRepository;
import com.examforge.exam.ExamStatus;
import com.examforge.exam.MultiSelectScoring;
import com.examforge.exam.ResultVisibility;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.Question;
import com.examforge.question.QuestionRepository;
import com.examforge.question.QuestionType;
import com.examforge.subject.Subject;
import com.examforge.subject.SubjectRepository;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

/** Module-local JPA fixture builder for {@link ManualGradingIT}. */
@Component
class ResultFixtures {

    private static final AtomicLong SEQUENCE = new AtomicLong(1);

    private final UserRepository userRepository;
    private final SubjectRepository subjectRepository;
    private final QuestionRepository questionRepository;
    private final ExamRepository examRepository;
    private final ExamQuestionRepository examQuestionRepository;
    private final ExamAttemptRepository examAttemptRepository;
    private final AttemptAnswerRepository attemptAnswerRepository;
    private final AttemptEventRepository attemptEventRepository;

    ResultFixtures(
            UserRepository userRepository,
            SubjectRepository subjectRepository,
            QuestionRepository questionRepository,
            ExamRepository examRepository,
            ExamQuestionRepository examQuestionRepository,
            ExamAttemptRepository examAttemptRepository,
            AttemptAnswerRepository attemptAnswerRepository,
            AttemptEventRepository attemptEventRepository) {
        this.userRepository = userRepository;
        this.subjectRepository = subjectRepository;
        this.questionRepository = questionRepository;
        this.examRepository = examRepository;
        this.examQuestionRepository = examQuestionRepository;
        this.examAttemptRepository = examAttemptRepository;
        this.attemptAnswerRepository = attemptAnswerRepository;
        this.attemptEventRepository = attemptEventRepository;
    }

    User createUser(Role role, String fullNamePrefix) {
        long seq = SEQUENCE.getAndIncrement();
        return userRepository.saveAndFlush(new User(
                "res-" + role.name().toLowerCase() + "-" + seq + "@examforge.local",
                "$2a$10$dummyhashvalueforresultintegrationtest0000000000000000",
                fullNamePrefix + " " + seq,
                role,
                UserStatus.ACTIVE,
                role == Role.STUDENT ? "RES-STU-" + seq : null,
                "CS"));
    }

    Subject createSubject(Long teacherId) {
        long seq = SEQUENCE.getAndIncrement();
        return subjectRepository.saveAndFlush(new Subject("RES" + seq, "Results Test Subject", null, teacherId));
    }

    Exam createPublishedExam(
            Long subjectId, Long teacherId, BigDecimal totalMarks, BigDecimal passingMarks, Instant now) {
        return createPublishedExam(
                subjectId,
                teacherId,
                totalMarks,
                passingMarks,
                now.minus(2, ChronoUnit.HOURS),
                now.plus(2, ChronoUnit.HOURS),
                ResultVisibility.FULL_BREAKDOWN);
    }

    Exam createPublishedExam(
            Long subjectId,
            Long teacherId,
            BigDecimal totalMarks,
            BigDecimal passingMarks,
            Instant windowStart,
            Instant windowEnd,
            ResultVisibility visibility) {
        Exam exam = new Exam("Manual Grading IT Exam", "Desc", "Instr", subjectId, teacherId);
        exam.setStatus(ExamStatus.PUBLISHED);
        exam.setWindowStart(windowStart);
        exam.setWindowEnd(windowEnd);
        exam.setDurationMinutes(60);
        exam.setTotalMarks(totalMarks);
        exam.setPassingMarks(passingMarks);
        exam.setNegativeMarkingEnabled(false);
        exam.setNegativeMarkRatio(BigDecimal.ZERO);
        exam.setMultiSelectScoring(MultiSelectScoring.ALL_OR_NOTHING);
        exam.setMaxAttempts(3);
        exam.setResultVisibility(visibility);
        exam.setPublishedAt(windowStart.minus(1, ChronoUnit.HOURS));
        return examRepository.saveAndFlush(exam);
    }

    ExamQuestion createExamQuestion(
            Exam exam, Long teacherId, int position, BigDecimal marks, QuestionSnapshot snapshot) {
        Question question = questionRepository.saveAndFlush(new Question(
                exam.getSubjectId(),
                null,
                snapshot.type(),
                snapshot.difficulty(),
                snapshot.stem(),
                snapshot.explanation(),
                marks,
                snapshot.type() == QuestionType.NUMERIC ? snapshot.numericAnswer() : null,
                snapshot.type() == QuestionType.NUMERIC ? snapshot.numericTolerance() : null,
                snapshot.referenceAnswer(),
                teacherId));
        return examQuestionRepository.saveAndFlush(new ExamQuestion(exam, question.getId(), position, marks, snapshot));
    }

    ExamAttempt createSubmittedAttempt(
            Exam exam, Long studentId, int attemptNumber, List<Long> examQuestionIds, Instant now) {
        ExamAttempt attempt = new ExamAttempt(
                exam.getId(),
                studentId,
                attemptNumber,
                now.minus(30, ChronoUnit.MINUTES),
                now.plus(30, ChronoUnit.MINUTES),
                98765L + attemptNumber,
                examQuestionIds,
                "127.0.0.1",
                "JUnit");
        attempt.setStatus(AttemptStatus.SUBMITTED);
        attempt.setSubmittedAt(now);
        return examAttemptRepository.saveAndFlush(attempt);
    }

    AttemptAnswer createAnswer(ExamAttempt attempt, Long examQuestionId, AnswerPayload payload) {
        AttemptAnswer answer = new AttemptAnswer(attempt, examQuestionId);
        answer.setAnswer(payload);
        answer.setClientSeq(1);
        return attemptAnswerRepository.saveAndFlush(answer);
    }

    AttemptEvent createEvent(Long attemptId, String type, Instant occurredAt, Map<String, Object> details) {
        return attemptEventRepository.saveAndFlush(new AttemptEvent(attemptId, type, occurredAt, details));
    }
}
