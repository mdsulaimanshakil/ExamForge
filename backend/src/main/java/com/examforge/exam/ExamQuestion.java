package com.examforge.exam;

import com.examforge.grading.QuestionSnapshot;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "exam_questions")
public class ExamQuestion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exam_id", nullable = false)
    private Exam exam;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(nullable = false)
    private int position;

    @Column(nullable = false, precision = 7, scale = 2)
    private BigDecimal marks;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private QuestionSnapshot snapshot;

    protected ExamQuestion() {}

    public ExamQuestion(Exam exam, Long questionId, int position, BigDecimal marks, QuestionSnapshot snapshot) {
        this.exam = exam;
        this.questionId = questionId;
        this.position = position;
        this.marks = marks;
        this.snapshot = snapshot;
    }

    public Long getId() {
        return id;
    }

    public Exam getExam() {
        return exam;
    }

    public Long getQuestionId() {
        return questionId;
    }

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    public BigDecimal getMarks() {
        return marks;
    }

    public void setMarks(BigDecimal marks) {
        this.marks = marks;
    }

    public QuestionSnapshot getSnapshot() {
        return snapshot;
    }

    public void setSnapshot(QuestionSnapshot snapshot) {
        this.snapshot = snapshot;
    }
}
