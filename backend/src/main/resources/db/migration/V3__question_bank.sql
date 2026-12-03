-- V3__question_bank.sql
CREATE TABLE questions (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    subject_id         BIGINT        NOT NULL REFERENCES subjects(id),
    topic_id           BIGINT        REFERENCES topics(id),
    type               VARCHAR(20)   NOT NULL CHECK (type IN ('MCQ','MULTI_SELECT','NUMERIC','SHORT_ANSWER')),
    difficulty         VARCHAR(10)   NOT NULL CHECK (difficulty IN ('EASY','MEDIUM','HARD')),
    stem               TEXT          NOT NULL,
    explanation        TEXT,
    default_marks      NUMERIC(7,2)  NOT NULL CHECK (default_marks > 0),
    numeric_answer     NUMERIC(18,6),
    numeric_tolerance  NUMERIC(18,6) CHECK (numeric_tolerance IS NULL OR numeric_tolerance >= 0),
    reference_answer   TEXT,
    created_by         BIGINT        NOT NULL REFERENCES users(id),
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted_at         TIMESTAMPTZ,
    version            BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT ck_numeric_fields CHECK (type <> 'NUMERIC' OR numeric_answer IS NOT NULL)
);
CREATE INDEX ix_questions_filter ON questions (subject_id, topic_id, type, difficulty) WHERE deleted_at IS NULL;
CREATE INDEX ix_questions_created_by ON questions (created_by);

CREATE TABLE question_options (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    question_id  BIGINT  NOT NULL REFERENCES questions(id) ON DELETE CASCADE,
    position     INT     NOT NULL,
    content      TEXT    NOT NULL,
    correct      BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT uq_option_position UNIQUE (question_id, position)
);

CREATE TABLE question_tags (
    question_id  BIGINT NOT NULL REFERENCES questions(id) ON DELETE CASCADE,
    tag_id       BIGINT NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
    PRIMARY KEY (question_id, tag_id)
);
