package com.examforge.db;

import static org.assertj.core.api.Assertions.assertThat;

import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.attempt.GradingStatus;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.exam.ExamRepository;
import com.examforge.support.AbstractIntegrationTest;
import java.sql.Connection;
import java.util.List;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles({"test", "demo"})
class DemoSeedSqlIT extends AbstractIntegrationTest {

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    ExamRepository examRepository;

    @Autowired
    ExamQuestionRepository examQuestionRepository;

    @Autowired
    ExamAttemptRepository examAttemptRepository;

    @Test
    void demoSeedScriptsLoadAllShowcaseExamsAndStayIdempotentWhenExecutedTwice() throws Exception {
        // Verify Flyway migrations + repeatable seeds loaded all 4 showcase exams
        List<Exam> exams = examRepository.findAll();
        assertThat(exams)
                .extracting(Exam::getTitle)
                .contains(
                        "Software Engineering Midterm — Live Demo",
                        "Database Systems Quiz 01",
                        "Operating Systems Quiz — Needs Review",
                        "Computer Networks Final Exam");

        Exam liveDemo = exams.stream()
                .filter(e -> "Software Engineering Midterm — Live Demo".equals(e.getTitle()))
                .findFirst()
                .orElseThrow();
        List<ExamQuestion> liveQuestions = examQuestionRepository.findByExamIdOrderByPositionAsc(liveDemo.getId());
        assertThat(liveQuestions).hasSize(10);
        assertThat(liveQuestions).allMatch(eq -> eq.getSnapshot() != null);

        Exam gradedQuiz = exams.stream()
                .filter(e -> "Database Systems Quiz 01".equals(e.getTitle()))
                .findFirst()
                .orElseThrow();
        assertThat(gradedQuiz.getResultsPublishedAt()).isNotNull();
        assertThat(examAttemptRepository.findByExamIdAndGradingStatus(gradedQuiz.getId(), GradingStatus.FINALIZED))
                .hasSize(6);

        Exam pendingExam = exams.stream()
                .filter(e -> "Operating Systems Quiz — Needs Review".equals(e.getTitle()))
                .findFirst()
                .orElseThrow();
        var pendingAttempts =
                examAttemptRepository.findByExamIdAndGradingStatus(pendingExam.getId(), GradingStatus.PENDING_REVIEW);
        assertThat(pendingAttempts).hasSize(2).allMatch(a -> a.getStatus() == AttemptStatus.SUBMITTED);

        int examCountBefore = count("exams");
        int examQuestionCountBefore = count("exam_questions");
        int attemptCountBefore = count("exam_attempts");
        int answerCountBefore = count("attempt_answers");
        int notificationCountBefore = count("notifications");
        assertThat(notificationCountBefore).isGreaterThanOrEqualTo(2);

        // Execute Flyway migrate check + re-execute all repeatable seed scripts directly a second time
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration", "classpath:db/seed")
                .load()
                .migrate();

        try (Connection conn = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(conn, new ClassPathResource("db/seed/R__seed_10_users_subjects.sql"));
            ScriptUtils.executeSqlScript(conn, new ClassPathResource("db/seed/R__seed_20_questions.sql"));
            ScriptUtils.executeSqlScript(conn, new ClassPathResource("db/seed/R__seed_30_exams_attempts.sql"));
            ScriptUtils.executeSqlScript(conn, new ClassPathResource("db/seed/R__seed_40_results.sql"));
        }

        // Row counts must be strictly identical after repeated execution
        assertThat(count("exams")).isEqualTo(examCountBefore);
        assertThat(count("exam_questions")).isEqualTo(examQuestionCountBefore);
        assertThat(count("exam_attempts")).isEqualTo(attemptCountBefore);
        assertThat(count("attempt_answers")).isEqualTo(answerCountBefore);
        assertThat(count("notifications")).isEqualTo(notificationCountBefore);
    }

    private int count(String table) {
        Integer value = jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Integer.class);
        return value != null ? value : 0;
    }
}
