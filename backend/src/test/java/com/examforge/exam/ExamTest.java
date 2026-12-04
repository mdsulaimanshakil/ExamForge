package com.examforge.exam;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ExamTest {

    @Test
    void exposesConfiguredExamProperties() {
        Exam exam = new Exam("Midterm", "Description", "Instructions", 12L, 34L);
        Instant start = Instant.parse("2026-12-01T09:00:00Z");
        Instant end = Instant.parse("2026-12-01T10:00:00Z");
        Instant published = Instant.parse("2026-11-30T12:00:00Z");

        exam.setTitle("Final");
        exam.setDescription("Updated description");
        exam.setInstructions("Updated instructions");
        exam.setSubjectId(56L);
        exam.setStatus(ExamStatus.PUBLISHED);
        exam.setWindowStart(start);
        exam.setWindowEnd(end);
        exam.setDurationMinutes(60);
        exam.setTotalMarks(new BigDecimal("80.00"));
        exam.setPassingMarks(new BigDecimal("40.00"));
        exam.setShuffleQuestions(true);
        exam.setShuffleOptions(true);
        exam.setNegativeMarkingEnabled(true);
        exam.setNegativeMarkRatio(new BigDecimal("0.250"));
        exam.setMultiSelectScoring(MultiSelectScoring.PARTIAL);
        exam.setMaxAttempts(3);
        exam.setAccessCode("MIDTERM");
        exam.setResultVisibility(ResultVisibility.FULL_BREAKDOWN);
        exam.setPublishedAt(published);
        exam.setCancelledAt(published);
        exam.setArchivedAt(published);
        exam.setResultsPublishedAt(published);
        exam.setDeletedAt(published);

        assertThat(exam.getId()).isNull();
        assertThat(exam.getTitle()).isEqualTo("Final");
        assertThat(exam.getDescription()).isEqualTo("Updated description");
        assertThat(exam.getInstructions()).isEqualTo("Updated instructions");
        assertThat(exam.getSubjectId()).isEqualTo(56L);
        assertThat(exam.getCreatedBy()).isEqualTo(34L);
        assertThat(exam.getStatus()).isEqualTo(ExamStatus.PUBLISHED);
        assertThat(exam.getWindowStart()).isEqualTo(start);
        assertThat(exam.getWindowEnd()).isEqualTo(end);
        assertThat(exam.getDurationMinutes()).isEqualTo(60);
        assertThat(exam.getTotalMarks()).isEqualByComparingTo("80.00");
        assertThat(exam.getPassingMarks()).isEqualByComparingTo("40.00");
        assertThat(exam.isShuffleQuestions()).isTrue();
        assertThat(exam.isShuffleOptions()).isTrue();
        assertThat(exam.isNegativeMarkingEnabled()).isTrue();
        assertThat(exam.getNegativeMarkRatio()).isEqualByComparingTo("0.250");
        assertThat(exam.getMultiSelectScoring()).isEqualTo(MultiSelectScoring.PARTIAL);
        assertThat(exam.getMaxAttempts()).isEqualTo(3);
        assertThat(exam.getAccessCode()).isEqualTo("MIDTERM");
        assertThat(exam.getResultVisibility()).isEqualTo(ResultVisibility.FULL_BREAKDOWN);
        assertThat(exam.getPublishedAt()).isEqualTo(published);
        assertThat(exam.getCancelledAt()).isEqualTo(published);
        assertThat(exam.getArchivedAt()).isEqualTo(published);
        assertThat(exam.getResultsPublishedAt()).isEqualTo(published);
        assertThat(exam.getDeletedAt()).isEqualTo(published);
    }

    @Test
    void initializesDraftDefaults() {
        Exam exam = new Exam("Midterm", null, null, 12L, 34L);

        assertThat(exam.getStatus()).isEqualTo(ExamStatus.DRAFT);
        assertThat(exam.getTotalMarks()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(exam.getPassingMarks()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(exam.isShuffleQuestions()).isFalse();
        assertThat(exam.isShuffleOptions()).isFalse();
        assertThat(exam.isNegativeMarkingEnabled()).isFalse();
        assertThat(exam.getNegativeMarkRatio()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(exam.getMultiSelectScoring()).isEqualTo(MultiSelectScoring.ALL_OR_NOTHING);
        assertThat(exam.getMaxAttempts()).isEqualTo(1);
        assertThat(exam.getResultVisibility()).isEqualTo(ResultVisibility.SCORE_ONLY);
    }
}
