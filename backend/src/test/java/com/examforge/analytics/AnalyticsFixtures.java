package com.examforge.analytics;

import com.examforge.attempt.AnswerOutcome;
import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptAnswerRepository;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.GradingSource;
import com.examforge.attempt.GradingStatus;
import com.examforge.audit.AuditLog;
import com.examforge.audit.AuditLogRepository;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.exam.ExamRepository;
import com.examforge.exam.ExamStatus;
import com.examforge.exam.ResultVisibility;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.notification.Notification;
import com.examforge.notification.NotificationRepository;
import com.examforge.notification.NotificationType;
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
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

/** Module-local JPA fixture builder for {@link AnalyticsIT}. */
@Component
class AnalyticsFixtures {

    private static final AtomicLong SEQUENCE = new AtomicLong(1);

    private final UserRepository userRepository;
    private final SubjectRepository subjectRepository;
    private final QuestionRepository questionRepository;
    private final ExamRepository examRepository;
    private final ExamQuestionRepository examQuestionRepository;
    private final ExamAttemptRepository examAttemptRepository;
    private final AttemptAnswerRepository attemptAnswerRepository;
    private final AuditLogRepository auditLogRepository;
    private final NotificationRepository notificationRepository;

    AnalyticsFixtures(
            UserRepository userRepository,
            SubjectRepository subjectRepository,
            QuestionRepository questionRepository,
            ExamRepository examRepository,
            ExamQuestionRepository examQuestionRepository,
            ExamAttemptRepository examAttemptRepository,
            AttemptAnswerRepository attemptAnswerRepository,
            AuditLogRepository auditLogRepository,
            NotificationRepository notificationRepository) {
        this.userRepository = userRepository;
        this.subjectRepository = subjectRepository;
        this.questionRepository = questionRepository;
        this.examRepository = examRepository;
        this.examQuestionRepository = examQuestionRepository;
        this.examAttemptRepository = examAttemptRepository;
        this.attemptAnswerRepository = attemptAnswerRepository;
        this.auditLogRepository = auditLogRepository;
        this.notificationRepository = notificationRepository;
    }

    User createUser(Role role, String namePrefix) {
        long seq = SEQUENCE.getAndIncrement();
        return userRepository.saveAndFlush(new User(
                "anl-" + role.name().toLowerCase() + "-" + seq + "@examforge.local",
                "$2a$10$dummyhashvalueforanalyticsintegrationtest00000000000000",
                namePrefix + " " + seq,
                role,
                UserStatus.ACTIVE,
                role == Role.STUDENT ? "ANL-STU-" + seq : null,
                "CS"));
    }

    Subject createSubject(Long teacherId) {
        long seq = SEQUENCE.getAndIncrement();
        return subjectRepository.saveAndFlush(new Subject("ANL" + seq, "Analytics Subject " + seq, null, teacherId));
    }

    Exam createExam(
            String title,
            Long subjectId,
            Long teacherId,
            ExamStatus status,
            Instant windowStart,
            Instant windowEnd,
            BigDecimal totalMarks,
            BigDecimal passingMarks,
            Instant resultsPublishedAt) {
        Exam exam = new Exam(title, "Desc", "Instr", subjectId, teacherId);
        exam.setStatus(status);
        exam.setWindowStart(windowStart);
        exam.setWindowEnd(windowEnd);
        exam.setDurationMinutes(60);
        exam.setTotalMarks(totalMarks);
        exam.setPassingMarks(passingMarks);
        exam.setMaxAttempts(3);
        exam.setResultVisibility(ResultVisibility.FULL_BREAKDOWN);
        if (status == ExamStatus.PUBLISHED) {
            exam.setPublishedAt(windowStart.minus(1, ChronoUnit.HOURS));
        }
        exam.setResultsPublishedAt(resultsPublishedAt);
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

    ExamAttempt createAttempt(
            Exam exam,
            Long studentId,
            int attemptNumber,
            AttemptStatus status,
            GradingStatus gradingStatus,
            Instant startedAt,
            Instant submittedAt,
            BigDecimal score,
            BigDecimal totalMarks,
            Boolean passed,
            List<Long> questionIds) {
        ExamAttempt attempt = new ExamAttempt(
                exam.getId(),
                studentId,
                attemptNumber,
                startedAt,
                startedAt.plus(1, ChronoUnit.HOURS),
                1000L + attemptNumber,
                questionIds,
                "127.0.0.1",
                "JUnit");
        attempt.setStatus(status);
        attempt.setGradingStatus(gradingStatus);
        attempt.setSubmittedAt(submittedAt);
        attempt.setScore(score);
        if (score != null && totalMarks != null && totalMarks.compareTo(BigDecimal.ZERO) > 0) {
            attempt.setPercentage(score.multiply(new BigDecimal("100")).divide(totalMarks, 2, RoundingMode.HALF_UP));
        }
        attempt.setPassed(passed);
        if (gradingStatus == GradingStatus.FINALIZED) {
            attempt.setGradedAt(submittedAt);
            attempt.setFinalizedAt(submittedAt);
        }
        return examAttemptRepository.saveAndFlush(attempt);
    }

    AttemptAnswer createGradedAnswer(
            ExamAttempt attempt,
            Long examQuestionId,
            AnswerPayload payload,
            BigDecimal awardedMarks,
            AnswerOutcome outcome,
            Instant gradedAt) {
        AttemptAnswer answer = new AttemptAnswer(attempt, examQuestionId);
        answer.setAnswer(payload);
        answer.setClientSeq(1);
        answer.setAwardedMarks(awardedMarks);
        answer.setOutcome(outcome);
        answer.setGradingSource(GradingSource.AUTO);
        answer.setGradedAt(gradedAt);
        return attemptAnswerRepository.saveAndFlush(answer);
    }

    AuditLog createAuditLog(User actor, String action, String entityType, String entityId, Instant createdAt) {
        return auditLogRepository.saveAndFlush(new AuditLog(
                actor.getId(), actor.getEmail(), action, entityType, entityId, Map.of(), "127.0.0.1", createdAt));
    }

    Notification createNotification(Long recipientId, String title, Instant createdAt) {
        return notificationRepository.saveAndFlush(new Notification(
                recipientId,
                NotificationType.EXAM_PUBLISHED,
                title,
                "Check exam details",
                "/student/exams",
                Map.of(),
                createdAt));
    }
}
