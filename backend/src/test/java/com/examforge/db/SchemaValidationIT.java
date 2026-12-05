package com.examforge.db;

import static org.assertj.core.api.Assertions.assertThat;

import com.examforge.support.AbstractIntegrationTest;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class SchemaValidationIT extends AbstractIntegrationTest {

    @Autowired
    Flyway flyway;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void flywayV1ToV7MigratedAndHibernateValidated() {
        var applied = flyway.info().applied();
        assertThat(applied)
                .extracting(info -> info.getVersion().getVersion())
                .containsExactly("1", "2", "3", "4", "5", "6", "7");

        List<String> tables = jdbc.queryForList(
                "SELECT tablename FROM pg_tables WHERE schemaname = 'public' ORDER BY tablename", String.class);
        assertThat(tables)
                .contains(
                        "users",
                        "refresh_tokens",
                        "subjects",
                        "topics",
                        "tags",
                        "questions",
                        "question_options",
                        "question_tags",
                        "exams",
                        "exam_questions",
                        "exam_attempts",
                        "attempt_answers",
                        "attempt_events",
                        "attempt_activity_events",
                        "notifications",
                        "notification_dispatches",
                        "audit_logs");
    }
}
