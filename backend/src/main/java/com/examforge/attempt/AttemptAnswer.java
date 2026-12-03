package com.examforge.attempt;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "attempt_answers")
public class AttemptAnswer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "attempt_id", nullable = false)
    private ExamAttempt attempt;

    @Column(name = "exam_question_id", nullable = false)
    private Long examQuestionId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private AnswerPayload answer;

    @Column(nullable = false)
    private boolean bookmarked;

    @Column(name = "client_seq", nullable = false)
    private int clientSeq;

    @Column(name = "saved_at")
    private Instant savedAt;

    @Column(name = "awarded_marks", precision = 7, scale = 2)
    private BigDecimal awardedMarks;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private AnswerOutcome outcome;

    @Enumerated(EnumType.STRING)
    @Column(name = "grading_source", length = 10)
    private GradingSource gradingSource;

    @Column(columnDefinition = "text")
    private String feedback;

    @Column(name = "graded_by")
    private Long gradedBy;

    @Column(name = "graded_at")
    private Instant gradedAt;

    protected AttemptAnswer() {}

    public AttemptAnswer(ExamAttempt attempt, Long examQuestionId) {
        this.attempt = attempt;
        this.examQuestionId = examQuestionId;
    }

    public Long getId() {
        return id;
    }

    public ExamAttempt getAttempt() {
        return attempt;
    }

    public Long getExamQuestionId() {
        return examQuestionId;
    }

    public AnswerPayload getAnswer() {
        return answer;
    }

    public void setAnswer(AnswerPayload answer) {
        this.answer = answer;
    }

    public boolean isBookmarked() {
        return bookmarked;
    }

    public void setBookmarked(boolean bookmarked) {
        this.bookmarked = bookmarked;
    }

    public int getClientSeq() {
        return clientSeq;
    }

    public void setClientSeq(int clientSeq) {
        this.clientSeq = clientSeq;
    }

    public Instant getSavedAt() {
        return savedAt;
    }

    public void setSavedAt(Instant savedAt) {
        this.savedAt = savedAt;
    }

    public BigDecimal getAwardedMarks() {
        return awardedMarks;
    }

    public void setAwardedMarks(BigDecimal awardedMarks) {
        this.awardedMarks = awardedMarks;
    }

    public AnswerOutcome getOutcome() {
        return outcome;
    }

    public void setOutcome(AnswerOutcome outcome) {
        this.outcome = outcome;
    }

    public GradingSource getGradingSource() {
        return gradingSource;
    }

    public void setGradingSource(GradingSource gradingSource) {
        this.gradingSource = gradingSource;
    }

    public String getFeedback() {
        return feedback;
    }

    public void setFeedback(String feedback) {
        this.feedback = feedback;
    }

    public Long getGradedBy() {
        return gradedBy;
    }

    public void setGradedBy(Long gradedBy) {
        this.gradedBy = gradedBy;
    }

    public Instant getGradedAt() {
        return gradedAt;
    }

    public void setGradedAt(Instant gradedAt) {
        this.gradedAt = gradedAt;
    }
}
