package com.examforge.attempt;

import static org.assertj.core.api.Assertions.assertThat;

import com.examforge.attempt.dto.AttemptDtos.SaveAnswerItem;
import com.examforge.attempt.dto.AttemptDtos.SaveAnswersRequest;
import com.examforge.attempt.service.AttemptAnswerService;
import com.examforge.attempt.service.AttemptDeadlineSweeper;
import com.examforge.attempt.service.AttemptDeadlineSweeper.SweepResult;
import com.examforge.attempt.service.AttemptFinalizer;
import com.examforge.attempt.service.AttemptStartService;
import com.examforge.common.event.AttemptSubmittedEvent;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.exam.ExamRepository;
import com.examforge.exam.ExamStatus;
import com.examforge.exam.MultiSelectScoring;
import com.examforge.exam.ResultVisibility;
import com.examforge.grading.OptionSnapshot;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.Difficulty;
import com.examforge.question.Question;
import com.examforge.question.QuestionRepository;
import com.examforge.question.QuestionType;
import com.examforge.subject.Subject;
import com.examforge.subject.SubjectRepository;
import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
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
class AttemptSweeperConcurrencyIT extends AbstractIntegrationTest {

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
    AttemptStartService attemptStartService;

    @Autowired
    AttemptAnswerService attemptAnswerService;

    @Autowired
    AttemptFinalizer attemptFinalizer;

    @Autowired
    AttemptDeadlineSweeper attemptDeadlineSweeper;

    @Autowired
    AttemptProperties attemptProperties;

    @Autowired
    ApplicationEvents events;

    @Test
    void att22_concurrentManualSubmitAndDeadlineSweeperFinalizeCleanlyWithSingleEvent() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User teacher = createUser("swp-t-" + suffix + "@examforge.local", Role.TEACHER);
        User student = createUser("swp-s-" + suffix + "@examforge.local", Role.STUDENT);
        Subject subject = subjectRepository.saveAndFlush(
                new Subject("SWC" + suffix.toUpperCase(), "Concurrency Systems", null, teacher.getId()));

        Instant t0 = Instant.parse("2025-01-01T09:00:00Z");
        clock.set(t0);

        Exam exam = new Exam("Boundary Race Exam " + suffix, "Desc", "Instr", subject.getId(), teacher.getId());
        exam.setStatus(ExamStatus.PUBLISHED);
        exam.setWindowStart(t0);
        exam.setWindowEnd(t0.plus(Duration.ofHours(2)));
        exam.setDurationMinutes(30);
        exam.setTotalMarks(new BigDecimal("10.00"));
        exam.setPassingMarks(new BigDecimal("5.00"));
        exam.setMultiSelectScoring(MultiSelectScoring.ALL_OR_NOTHING);
        exam.setMaxAttempts(1);
        exam.setResultVisibility(ResultVisibility.FULL_BREAKDOWN);
        exam.setPublishedAt(t0.minus(Duration.ofHours(1)));
        exam = examRepository.saveAndFlush(exam);

        Question q1 = questionRepository.saveAndFlush(new Question(
                subject.getId(),
                null,
                QuestionType.MCQ,
                Difficulty.MEDIUM,
                "Which lock serializes row updates in PostgreSQL?",
                "SELECT FOR UPDATE",
                new BigDecimal("10.00"),
                null,
                null,
                null,
                teacher.getId()));
        ExamQuestion eq1 = examQuestionRepository.saveAndFlush(new ExamQuestion(
                exam,
                q1.getId(),
                1,
                new BigDecimal("10.00"),
                new QuestionSnapshot(
                        q1.getId(),
                        QuestionType.MCQ,
                        Difficulty.MEDIUM,
                        q1.getStem(),
                        q1.getExplanation(),
                        List.of(
                                new OptionSnapshot(101L, "FOR UPDATE", true),
                                new OptionSnapshot(102L, "NOLOCK", false)),
                        null,
                        null,
                        null)));

        Long attemptId = attemptStartService
                .startOrResume(exam.getId(), null, student.getId(), "127.0.0.1", "att22")
                .session()
                .attemptId();

        attemptAnswerService.saveAnswers(
                attemptId,
                new SaveAnswersRequest(
                        List.of(new SaveAnswerItem(eq1.getId(), new AnswerPayload.McqAnswer(101L), false, 1))),
                student.getId());

        // Move clock 1 second past deadline + graceSeconds so both manual late submit & sweeper race
        ExamAttempt active = examAttemptRepository.findById(attemptId).orElseThrow();
        clock.set(active.getDeadlineAt().plusSeconds(attemptProperties.graceSeconds() + 1L));

        int totalThreads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>(totalThreads);

        try {
            for (int i = 0; i < totalThreads; i++) {
                final boolean runManualSubmit = (i % 2 == 0);
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    startGate.await();
                    if (runManualSubmit) {
                        var submission = attemptFinalizer.submitByStudent(attemptId, List.of(), student.getId());
                        assertThat(submission.status()).isIn(AttemptStatus.SUBMITTED, AttemptStatus.AUTO_SUBMITTED);
                    } else {
                        SweepResult result = attemptDeadlineSweeper.sweepExpiredAttempts();
                        assertThat(result.errors()).isZero();
                    }
                    return null;
                }));
            }
            ready.await();
            startGate.countDown();
            for (Future<?> future : futures) {
                future.get();
            }
        } finally {
            pool.shutdownNow();
        }

        ExamAttempt finished = examAttemptRepository.findById(attemptId).orElseThrow();
        assertThat(finished.getStatus()).isIn(AttemptStatus.SUBMITTED, AttemptStatus.AUTO_SUBMITTED);
        assertThat(finished.getStatus()).isEqualTo(AttemptStatus.AUTO_SUBMITTED);
        assertThat(finished.getGradingStatus()).isEqualTo(GradingStatus.FINALIZED);
        assertThat(finished.getScore()).isEqualByComparingTo("10.00");
        assertThat(finished.getPassed()).isTrue();

        long eventCount = events.stream(AttemptSubmittedEvent.class)
                .filter(e -> e.attemptId().equals(attemptId))
                .count();
        assertThat(eventCount).isEqualTo(1);
    }

    private User createUser(String email, Role role) {
        User u = new User(
                email,
                "$2a$10$dummyhashforattemptsweeperconcurrencyit",
                role.name(),
                role,
                UserStatus.ACTIVE,
                null,
                null);
        u.touchCreated(clock.instant());
        return userRepository.saveAndFlush(u);
    }
}
