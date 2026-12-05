package com.examforge.attempt.activity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Persisted client-side focus or clipboard telemetry event attached to an active attempt. */
@Entity
@Table(name = "attempt_activity_events")
public class AttemptActivityEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "attempt_id", nullable = false)
    private Long attemptId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 40)
    private AttemptActivityEventType eventType;

    @Column(name = "client_timestamp")
    private Instant clientTimestamp;

    @Column(name = "server_received_at", nullable = false)
    private Instant serverReceivedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata_json", columnDefinition = "jsonb")
    private Map<String, Object> metadataJson;

    protected AttemptActivityEvent() {}

    public AttemptActivityEvent(
            Long attemptId,
            AttemptActivityEventType eventType,
            Instant clientTimestamp,
            Instant serverReceivedAt,
            Map<String, Object> metadataJson) {
        this.attemptId = attemptId;
        this.eventType = eventType;
        this.clientTimestamp = clientTimestamp;
        this.serverReceivedAt = serverReceivedAt;
        this.metadataJson = metadataJson;
    }

    public Long getId() {
        return id;
    }

    public Long getAttemptId() {
        return attemptId;
    }

    public AttemptActivityEventType getEventType() {
        return eventType;
    }

    public Instant getClientTimestamp() {
        return clientTimestamp;
    }

    public Instant getServerReceivedAt() {
        return serverReceivedAt;
    }

    public Map<String, Object> getMetadataJson() {
        return metadataJson;
    }
}

