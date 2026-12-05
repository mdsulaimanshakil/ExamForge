-- V7__attempt_activity_events.sql
CREATE TABLE attempt_activity_events (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    attempt_id         BIGINT       NOT NULL REFERENCES exam_attempts(id) ON DELETE CASCADE,
    event_type         VARCHAR(40)  NOT NULL
                       CHECK (event_type IN ('TAB_HIDDEN','WINDOW_BLUR','COPY_ATTEMPT','PASTE_ATTEMPT')),
    client_timestamp   TIMESTAMPTZ,
    server_received_at TIMESTAMPTZ  NOT NULL,
    metadata_json      JSONB
);

CREATE INDEX ix_attempt_activity_events_attempt_time
    ON attempt_activity_events (attempt_id, server_received_at);

