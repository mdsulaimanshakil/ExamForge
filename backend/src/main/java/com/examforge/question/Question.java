package com.examforge.question;

import com.examforge.common.persistence.BaseEntity;
import com.examforge.subject.Tag;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Entity
@Table(name = "questions")
public class Question extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "subject_id", nullable = false)
    private Long subjectId;

    @Column(name = "topic_id")
    private Long topicId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private QuestionType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Difficulty difficulty;

    @Column(nullable = false, columnDefinition = "text")
    private String stem;

    @Column(columnDefinition = "text")
    private String explanation;

    @Column(name = "default_marks", nullable = false, precision = 7, scale = 2)
    private BigDecimal defaultMarks;

    @Column(name = "numeric_answer", precision = 18, scale = 6)
    private BigDecimal numericAnswer;

    @Column(name = "numeric_tolerance", precision = 18, scale = 6)
    private BigDecimal numericTolerance;

    @Column(name = "reference_answer", columnDefinition = "text")
    private String referenceAnswer;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @OneToMany(mappedBy = "question", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    private List<QuestionOption> options = new ArrayList<>();

    @ManyToMany
    @JoinTable(
            name = "question_tags",
            joinColumns = @JoinColumn(name = "question_id"),
            inverseJoinColumns = @JoinColumn(name = "tag_id"))
    private Set<Tag> tags = new HashSet<>();

    protected Question() {}

    public Question(
            Long subjectId,
            Long topicId,
            QuestionType type,
            Difficulty difficulty,
            String stem,
            String explanation,
            BigDecimal defaultMarks,
            BigDecimal numericAnswer,
            BigDecimal numericTolerance,
            String referenceAnswer,
            Long createdBy) {
        this.subjectId = subjectId;
        this.topicId = topicId;
        this.type = type;
        this.difficulty = difficulty;
        this.stem = stem;
        this.explanation = explanation;
        this.defaultMarks = defaultMarks;
        this.numericAnswer = numericAnswer;
        this.numericTolerance = numericTolerance;
        this.referenceAnswer = referenceAnswer;
        this.createdBy = createdBy;
    }

    public void addOption(QuestionOption option) {
        option.setQuestion(this);
        this.options.add(option);
    }

    public Long getId() {
        return id;
    }

    public Long getSubjectId() {
        return subjectId;
    }

    public void setSubjectId(Long subjectId) {
        this.subjectId = subjectId;
    }

    public Long getTopicId() {
        return topicId;
    }

    public void setTopicId(Long topicId) {
        this.topicId = topicId;
    }

    public QuestionType getType() {
        return type;
    }

    public void setType(QuestionType type) {
        this.type = type;
    }

    public Difficulty getDifficulty() {
        return difficulty;
    }

    public void setDifficulty(Difficulty difficulty) {
        this.difficulty = difficulty;
    }

    public String getStem() {
        return stem;
    }

    public void setStem(String stem) {
        this.stem = stem;
    }

    public String getExplanation() {
        return explanation;
    }

    public void setExplanation(String explanation) {
        this.explanation = explanation;
    }

    public BigDecimal getDefaultMarks() {
        return defaultMarks;
    }

    public void setDefaultMarks(BigDecimal defaultMarks) {
        this.defaultMarks = defaultMarks;
    }

    public BigDecimal getNumericAnswer() {
        return numericAnswer;
    }

    public void setNumericAnswer(BigDecimal numericAnswer) {
        this.numericAnswer = numericAnswer;
    }

    public BigDecimal getNumericTolerance() {
        return numericTolerance;
    }

    public void setNumericTolerance(BigDecimal numericTolerance) {
        this.numericTolerance = numericTolerance;
    }

    public String getReferenceAnswer() {
        return referenceAnswer;
    }

    public void setReferenceAnswer(String referenceAnswer) {
        this.referenceAnswer = referenceAnswer;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }

    public List<QuestionOption> getOptions() {
        return options;
    }

    public Set<Tag> getTags() {
        return tags;
    }
}
