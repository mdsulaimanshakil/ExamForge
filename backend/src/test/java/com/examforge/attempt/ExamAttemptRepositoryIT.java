package com.examforge.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.examforge.exam.Exam;
import com.examforge.exam.ExamRepository;
import com.examforge.subject.Subject;
import com.examforge.subject.SubjectRepository;
import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

class ExamAttemptRepositoryIT extends AbstractIntegrationTest {

    @Autowired
    UserRepository userRepository;

    @Autowired
    SubjectRepository subjectRepository;

    @Autowired
    ExamRepository examRepository;

    @Autowired
    ExamAttemptRepository attemptRepository;

    @Test
    void partialUniqueIndexBlocksConcurrentInProgressButAllowsRetryAfterSubmit() {
        Instant now = clock.instant();
        String suffix = String.valueOf(System.nanoTime());

        User teacher = userRepository.save(new User(
                "t-" + suffix + "@examforge.local",
                "$2a$10$hash",
                "Teacher",
                Role.TEACHER,
                UserStatus.ACTIVE,
                null,
                null));
        User student = userRepository.save(new User(
                "s-" + suffix + "@examforge.local",
                "$2a$10$hash",
                "Student",
                Role.STUDENT,
                UserStatus.ACTIVE,
                "S-" + suffix,
                "CS"));
        Subject subject =
                subjectRepository.save(new Subject("CS" + (suffix.hashCode() & 0xFFFF), "CS", null, teacher.getId()));
        Exam exam = new Exam("Attempt Uniqueness Exam", null, null, subject.getId(), teacher.getId());
        exam.setMaxAttempts(2);
        exam = examRepository.save(exam);

        ExamAttempt first = attemptRepository.saveAndFlush(new ExamAttempt(
                exam.getId(),
                student.getId(),
                1,
                now,
                now.plus(60, ChronoUnit.MINUTES),
                42L,
                List.of(1L),
                "127.0.0.1",
                "JUnit"));

        ExamAttempt duplicateInProgress = new ExamAttempt(
                exam.getId(),
                student.getId(),
                2,
                now,
                now.plus(60, ChronoUnit.MINUTES),
                43L,
                List.of(1L),
                "127.0.0.1",
                "JUnit");
        assertThatThrownBy(() -> attemptRepository.saveAndFlush(duplicateInProgress))
                .isInstanceOf(DataIntegrityViolationException.class);

        first.setStatus(AttemptStatus.SUBMITTED);
        first.setSubmittedAt(now.plus(10, ChronoUnit.MINUTES));
        attemptRepository.saveAndFlush(first);

        ExamAttempt second = attemptRepository.saveAndFlush(new ExamAttempt(
                exam.getId(),
                student.getId(),
                2,
                now.plus(15, ChronoUnit.MINUTES),
                now.plus(75, ChronoUnit.MINUTES),
                44L,
                List.of(1L),
                "127.0.0.1",
                "JUnit"));

        assertThat(second.getId()).isNotNull();
        assertThat(attemptRepository.countByExamIdAndStudentId(exam.getId(), student.getId()))
                .isEqualTo(2);
    }
}
