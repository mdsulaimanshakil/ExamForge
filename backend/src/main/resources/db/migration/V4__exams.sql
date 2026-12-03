-- V4__exams.sql
CREATE TABLE exams (
    id                        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    title                     VARCHAR(200)  NOT NULL,
    description               TEXT,
    instructions              TEXT,
    subject_id                BIGINT        NOT NULL REFERENCES subjects(id),
    created_by                BIGINT        NOT NULL REFERENCES users(id),
    status                    VARCHAR(20)   NOT NULL DEFAULT 'DRAFT'
                              CHECK (status IN ('DRAFT','PUBLISHED','CANCELLED','ARCHIVED')),
    window_start              TIMESTAMPTZ,
    window_end                TIMESTAMPTZ,
    duration_minutes          INT           CHECK (duration_minutes BETWEEN 1 AND 600),
    total_marks               NUMERIC(7,2)  NOT NULL DEFAULT 0,
    passing_marks             NUMERIC(7,2)  NOT NULL DEFAULT 0,
    shuffle_questions         BOOLEAN       NOT NULL DEFAULT FALSE,
    shuffle_options           BOOLEAN       NOT NULL DEFAULT FALSE,
    negative_marking_enabled  BOOLEAN       NOT NULL DEFAULT FALSE,
    negative_mark_ratio       NUMERIC(4,3)  NOT NULL DEFAULT 0 CHECK (negative_mark_ratio BETWEEN 0 AND 1),
    multi_select_scoring      VARCHAR(20)   NOT NULL DEFAULT 'ALL_OR_NOTHING'
                              CHECK (multi_select_scoring IN ('ALL_OR_NOTHING','PARTIAL')),
    max_attempts              INT           NOT NULL DEFAULT 1 CHECK (max_attempts BETWEEN 1 AND 10),
    access_code               VARCHAR(32),
    result_visibility         VARCHAR(20)   NOT NULL DEFAULT 'SCORE_ONLY'
                              CHECK (result_visibility IN ('SCORE_ONLY','FULL_BREAKDOWN')),
    published_at              TIMESTAMPTZ,
    cancelled_at              TIMESTAMPTZ,
    archived_at               TIMESTAMPTZ,
    results_published_at      TIMESTAMPTZ,
    created_at                TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at                TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted_at                TIMESTAMPTZ,
    version                   BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT ck_exam_window CHECK (window_start IS NULL OR window_end IS NULL OR window_end > window_start)
);
CREATE INDEX ix_exams_status_window ON exams (status, window_start, window_end) WHERE deleted_at IS NULL;
CREATE INDEX ix_exams_created_by ON exams (created_by);

CREATE TABLE exam_questions (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    exam_id      BIGINT       NOT NULL REFERENCES exams(id) ON DELETE CASCADE,
    question_id  BIGINT       NOT NULL REFERENCES questions(id),
    position     INT          NOT NULL,
    marks        NUMERIC(7,2) NOT NULL CHECK (marks > 0),
    snapshot     JSONB,
    CONSTRAINT uq_exam_question UNIQUE (exam_id, question_id),
    CONSTRAINT uq_exam_position UNIQUE (exam_id, position) DEFERRABLE INITIALLY DEFERRED
);
