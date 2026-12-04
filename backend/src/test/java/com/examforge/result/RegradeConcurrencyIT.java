package com.examforge.result;

import static org.assertj.core.api.Assertions.assertThat;

import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptAnswerRepository;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.common.event.AuditEvent;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.exam.ExamRepository;
import com.examforge.exam.ExamStatus;
import com.examforge.exam.MultiSelectScoring;
import com.examforge.exam.ResultVisibility;
import com.examforge.grading.GradingService;
import com.examforge.grading.OptionSnapshot;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.Difficulty;
import com.examforge.question.Question;
import com.examforge.question.QuestionRepository;
import com.examforge.question.QuestionType;
import com.examforge.result.dto.ResultPublicationDtos.AnswerKeyCorrectionRequest;
import com.examforge.result.dto.ResultPublicationDtos.RegradeResponse;
import com.examforge.result.dto.ResultPublicationDtos.StudentResultDetail;
import com.examforge.result.service.ResultPublicationService;
import com.examforge.result.service.StudentResultQuery;
import com.examforge.security.AuthenticatedUser;
import com.examforge.subject.Subject;
import com.examforge.subject.SubjectRepository;
import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

@RecordApplicationEvents
class RegradeConcurrencyIT extends AbstractIntegrationTest {

    @Autowired
    UserRepository userRepository;

    @Autowired
    SubjectRepository subjectRepository;

    @Autowired
    QuestionRepository questionRepository;

    @Autowired
    ExamRepository examRepository;

    @Autowired
    ExamQuestionRepository examQuestionRepository;

    @Autowired
    ExamAttemptRepository examAttemptRepository;

    @Autowired
    AttemptAnswerRepository attemptAnswerRepository;

    @Autowired
    GradingService gradingService;

    @Autowired
    ResultPublicationService resultPublicationService;

    @Autowired
    StudentResultQuery studentResultQuery;

    @Autowired
    ApplicationEvents events;

    @Test
    void concurrentKeyCorrectionAndRegradeSerializeViaPessimisticLockWithoutLostUpdates() throws Exception {
        Instant t0 = clock.instant();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User teacher = createUser("rc-t-" + suffix + "@examforge.local", Role.TEACHER, null);
        User s1 = createUser("rc-s1-" + suffix + "@examforge.local", Role.STUDENT, "RC-1");
        User s2 = createUser("rc-s2-" + suffix + "@examforge.local", Role.STUDENT, "RC-2");
        User s3 = createUser("rc-s3-" + suffix + "@examforge.local", Role.STUDENT, "RC-3");

        Subject subject = subjectRepository.saveAndFlush(
                new Subject("RC" + suffix.toUpperCase(), "Concurrent Systems", null, teacher.getId()));

        Exam exam = new Exam("Concurrent Regrade Exam", "Desc", "Instr", subject.getId(), teacher.getId());
        exam.setStatus(ExamStatus.PUBLISHED);
        exam.setWindowStart(t0.minus(3, ChronoUnit.HOURS));
        exam.setWindowEnd(t0.minus(1, ChronoUnit.HOURS));
        exam.setDurationMinutes(60);
        exam.setTotalMarks(new BigDecimal("10.00"));
        exam.setPassingMarks(new BigDecimal("5.00"));
        exam.setMultiSelectScoring(MultiSelectScoring.ALL_OR_NOTHING);
        exam.setMaxAttempts(1);
        exam.setResultVisibility(ResultVisibility.FULL_BREAKDOWN);
        exam.setPublishedAt(t0.minus(4, ChronoUnit.HOURS));
        exam.setResultsPublishedAt(t0.minus(30, ChronoUnit.MINUTES));
        exam = examRepository.saveAndFlush(exam);

        ExamQuestion q1 = addQuestion(
                exam,
                teacher.getId(),
                1,
                new BigDecimal("5.00"),
                new QuestionSnapshot(
                        5001L,
                        QuestionType.MCQ,
                        Difficulty.MEDIUM,
                        "Q1 key initially option 1",
                        "Q1",
                        List.of(new OptionSnapshot(1L, "Opt 1", true), new OptionSnapshot(2L, "Opt 2", false)),
                        null,
                        null,
                        null));

        ExamQuestion q2 = addQuestion(
                exam,
                teacher.getId(),
                2,
                new BigDecimal("5.00"),
                new QuestionSnapshot(
                        5002L,
                        QuestionType.MCQ,
                        Difficulty.MEDIUM,
                        "Q2 key initially option 3",
                        "Q2",
                        List.of(new OptionSnapshot(3L, "Opt 3", true), new OptionSnapshot(4L, "Opt 4", false)),
                        null,
                        null,
                        null));

        // Student 1 picked (2, 4); Student 2 picked (2, 3); Student 3 picked (1, 3)
        ExamAttempt a1 = saveGradedAttempt(exam, s1.getId(), q1.getId(), 2L, q2.getId(), 4L, t0);
        ExamAttempt a2 = saveGradedAttempt(exam, s2.getId(), q1.getId(), 2L, q2.getId(), 3L, t0);
        ExamAttempt a3 = saveGradedAttempt(exam, s3.getId(), q1.getId(), 1L, q2.getId(), 3L, t0);

        AuthenticatedUser teacherAuth = new AuthenticatedUser(teacher.getId(), teacher.getEmail(), Role.TEACHER);

        // Concurrent key corrections on Q1 (1->2) and Q2 (3->4) plus multiple concurrent regrade calls
        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>(threads);
        final Long examId = exam.getId();

        try {
            futures.add(pool.submit(() -> {
                ready.countDown();
                startGate.await();
                resultPublicationService.correctAnswerKey(
                        examId, q1.getId(), new AnswerKeyCorrectionRequest(2L, null, null, null, null), teacherAuth);
                return resultPublicationService.regradeExam(examId, teacherAuth);
            }));
            futures.add(pool.submit(() -> {
                ready.countDown();
                startGate.await();
                resultPublicationService.correctAnswerKey(
                        examId, q2.getId(), new AnswerKeyCorrectionRequest(4L, null, null, null, null), teacherAuth);
                return resultPublicationService.regradeExam(examId, teacherAuth);
            }));
            for (int i = 2; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    startGate.await();
                    RegradeResponse r = resultPublicationService.regradeExam(examId, teacherAuth);
                    assertThat(r.regraded()).isEqualTo(3);
                    return r;
                }));
            }

            ready.await();
            startGate.countDown();
            for (Future<?> f : futures) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }

        // Verify persisted snapshots reflect both key updates (Q1=2, Q2=4)
        ExamQuestion finalQ1 =
                examQuestionRepository.findByExamIdAndId(examId, q1.getId()).orElseThrow();
        ExamQuestion finalQ2 =
                examQuestionRepository.findByExamIdAndId(examId, q2.getId()).orElseThrow();
        assertThat(finalQ1.getSnapshot().options().stream()
                        .filter(o -> o.correct())
                        .map(OptionSnapshot::id))
                .containsExactly(2L);
        assertThat(finalQ2.getSnapshot().options().stream()
                        .filter(o -> o.correct())
                        .map(OptionSnapshot::id))
                .containsExactly(4L);

        // Because every regrade reads latest committed snapshots under Exam FOR UPDATE, a follow-up check
        // or the last regrade yields deterministic scores: s1=(2,4)->10.00 (#1), s2=(2,3)->5.00 (#2), s3=(1,3)->0.00
        // (#3)
        // Note: if both corrections happened before a final regrade serialized after them, scores already equal 10/5/0.
        // We assert scores match the final snapshots (or zero changed on verify if already caught up):
        ExamAttempt finalA1 = examAttemptRepository.findById(a1.getId()).orElseThrow();
        ExamAttempt finalA2 = examAttemptRepository.findById(a2.getId()).orElseThrow();
        ExamAttempt finalA3 = examAttemptRepository.findById(a3.getId()).orElseThrow();
        assertThat(finalA1.getScore()).isEqualByComparingTo("10.00");
        assertThat(finalA2.getScore()).isEqualByComparingTo("5.00");
        assertThat(finalA3.getScore()).isEqualByComparingTo("0.00");

        StudentResultDetail d1 = studentResultQuery.getStudentResultDetail(a1.getId(), s1.getId());
        StudentResultDetail d2 = studentResultQuery.getStudentResultDetail(a2.getId(), s2.getId());
        StudentResultDetail d3 = studentResultQuery.getStudentResultDetail(a3.getId(), s3.getId());
        assertThat(d1.rank()).isEqualTo(1);
        assertThat(d2.rank()).isEqualTo(2);
        assertThat(d3.rank()).isEqualTo(3);

        long keyAuditCount = events.stream(AuditEvent.class)
                .filter(e -> "ANSWER_KEY_CORRECTED".equals(e.action()))
                .count();
        long regradeAuditCount = events.stream(AuditEvent.class)
                .filter(e -> "ATTEMPTS_REGRADED".equals(e.action())
                        && String.valueOf(examId).equals(e.entityId()))
                .count();
        assertThat(keyAuditCount).isEqualTo(2);
        assertThat(regradeAuditCount).isEqualTo(threads);
    }

    private User createUser(String email, Role role, String code) {
        User u = new User(
                email,
                "$2a$10$dummyhashforregradeconcurrencyit000000000000",
                role.name(),
                role,
                UserStatus.ACTIVE,
                code,
                "CS");
        u.touchCreated(clock.instant());
        return userRepository.saveAndFlush(u);
    }

    private ExamQuestion addQuestion(
            Exam exam, Long teacherId, int position, BigDecimal marks, QuestionSnapshot snapshot) {
        Question q = questionRepository.saveAndFlush(new Question(
                exam.getSubjectId(),
                null,
                snapshot.type(),
                snapshot.difficulty(),
                snapshot.stem(),
                snapshot.explanation(),
                marks,
                null,
                null,
                null,
                teacherId));
        return examQuestionRepository.saveAndFlush(new ExamQuestion(exam, q.getId(), position, marks, snapshot));
    }

    private ExamAttempt saveGradedAttempt(
            Exam exam, Long studentId, Long q1Id, Long opt1, Long q2Id, Long opt2, Instant now) {
        ExamAttempt attempt = new ExamAttempt(
                exam.getId(),
                studentId,
                1,
                now.minus(2, ChronoUnit.HOURS),
                now.minus(1, ChronoUnit.HOURS),
                11L,
                List.of(q1Id, q2Id),
                "127.0.0.1",
                "JUnit");
        attempt.setStatus(AttemptStatus.SUBMITTED);
        attempt.setSubmittedAt(now.minus(90, ChronoUnit.MINUTES));
        attempt = examAttemptRepository.saveAndFlush(attempt);

        AttemptAnswer ans1 = new AttemptAnswer(attempt, q1Id);
        ans1.setAnswer(new AnswerPayload.McqAnswer(opt1));
        ans1.setClientSeq(1);
        attemptAnswerRepository.saveAndFlush(ans1);

        AttemptAnswer ans2 = new AttemptAnswer(attempt, q2Id);
        ans2.setAnswer(new AnswerPayload.McqAnswer(opt2));
        ans2.setClientSeq(1);
        attemptAnswerRepository.saveAndFlush(ans2);

        gradingService.gradeAttempt(attempt);
        return attempt;
    }
}
