package com.examforge.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.exam.Exam;
import com.examforge.exam.ExamRepository;
import com.examforge.question.QuestionRepository;
import com.examforge.subject.SubjectRepository;
import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.UserRepository;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.test.context.ActiveProfiles;

@AutoConfigureMetrics
@ActiveProfiles({"test", "demo"})
class DemoSeedIT extends AbstractIntegrationTest {

    @Autowired
    UserRepository userRepository;

    @Autowired
    SubjectRepository subjectRepository;

    @Autowired
    QuestionRepository questionRepository;

    @Autowired
    ExamRepository examRepository;

    @Test
    void demoProfileSeedsCompleteDataAndExposesActuatorHealthAndPrometheus() throws Exception {
        assertThat(userRepository.findByEmailIgnoreCase("teacher1@examforge.local"))
                .isPresent();
        assertThat(userRepository.findByEmailIgnoreCase("student1@examforge.local"))
                .isPresent();
        assertThat(subjectRepository.count()).isGreaterThanOrEqualTo(2);
        assertThat(questionRepository.count()).isGreaterThanOrEqualTo(12);
        assertThat(examRepository.findAll())
                .extracting(Exam::getTitle)
                .contains(
                        "Software Engineering Midterm — Live Demo",
                        "Database Systems Quiz 01",
                        "Operating Systems Quiz — Needs Review",
                        "Computer Networks Final Exam");

        mvc.perform(get("/api/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mvc.perform(get("/api/actuator/prometheus"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("jvm_memory_used_bytes")));
    }
}
