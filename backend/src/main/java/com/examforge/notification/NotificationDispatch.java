package com.examforge.notification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "notification_dispatches")
public class NotificationDispatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "exam_id", nullable = false)
    private Long examId;

    @Column(nullable = false, length = 30)
    private String kind;

    @Column(name = "dispatched_at", nullable = false)
    private Instant dispatchedAt;

    protected NotificationDispatch() {}

    public NotificationDispatch(Long examId, String kind, Instant dispatchedAt) {
        this.examId = examId;
        this.kind = kind;
        this.dispatchedAt = dispatchedAt;
    }

    @PrePersist
    void onCreate() {
        if (this.dispatchedAt == null) {
            this.dispatchedAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public Long getExamId() {
        return examId;
    }

    public String getKind() {
        return kind;
    }

    public Instant getDispatchedAt() {
        return dispatchedAt;
    }
}
