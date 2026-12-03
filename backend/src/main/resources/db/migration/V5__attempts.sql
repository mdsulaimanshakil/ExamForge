-- V5__attempts.sql
CREATE TABLE exam_attempts (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    exam_id          BIGINT       NOT NULL REFERENCES exams(id),
    student_id       BIGINT       NOT NULL REFERENCES users(id),
    attempt_number   INT          NOT NULL,
    status           VARCHAR(20)  NOT NULL CHECK (status IN ('IN_PROGRESS','SUBMITTED','AUTO_SUBMITTED','VOIDED')),
    grading_status   VARCHAR(20)  NOT NULL DEFAULT 'NOT_GRADED'
                     CHECK (grading_status IN ('NOT_GRADED','PENDING_REVIEW','FINALIZED')),
    started_at       TIMESTAMPTZ  NOT NULL,
    deadline_at      TIMESTAMPTZ  NOT NULL,
    submitted_at     TIMESTAMPTZ,
    shuffle_seed     BIGINT       NOT NULL,
    question_order   JSONB        NOT NULL,
    score            NUMERIC(7,2),
    percentage       NUMERIC(5,2),
    passed           BOOLEAN,
    teacher_comment  TEXT,
    graded_at        TIMESTAMPTZ,
    finalized_at     TIMESTAMPTZ,
    client_ip        VARCHAR(64),
    user_agent       VARCHAR(255),
    version          BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_attempt_number UNIQUE (exam_id, student_id, attempt_number)
);
CREATE UNIQUE INDEX uq_attempt_in_progress ON exam_attempts (exam_id, student_id) WHERE status = 'IN_PROGRESS';
CREATE INDEX ix_attempts_sweep ON exam_attempts (deadline_at) WHERE status = 'IN_PROGRESS';
CREATE INDEX ix_attempts_exam_grading ON exam_attempts (exam_id, grading_status);
CREATE INDEX ix_attempts_student ON exam_attempts (student_id, submitted_at DESC);

CREATE TABLE attempt_answers (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    attempt_id        BIGINT       NOT NULL REFERENCES exam_attempts(id) ON DELETE CASCADE,
    exam_question_id  BIGINT       NOT NULL REFERENCES exam_questions(id),
    answer            JSONB,
    bookmarked        BOOLEAN      NOT NULL DEFAULT FALSE,
    client_seq        INT          NOT NULL DEFAULT 0,
    saved_at          TIMESTAMPTZ,
    awarded_marks     NUMERIC(7,2),
    outcome           VARCHAR(20)  CHECK (outcome IN ('CORRECT','PARTIAL','INCORRECT','UNANSWERED','PENDING')),
    grading_source    VARCHAR(10)  CHECK (grading_source IN ('AUTO','MANUAL')),
    feedback          TEXT,
    graded_by         BIGINT       REFERENCES users(id),
    graded_at         TIMESTAMPTZ,
    CONSTRAINT uq_attempt_answer UNIQUE (attempt_id, exam_question_id)
);

CREATE TABLE attempt_events (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    attempt_id   BIGINT       NOT NULL REFERENCES exam_attempts(id) ON DELETE CASCADE,
    type         VARCHAR(30)  NOT NULL,
    occurred_at  TIMESTAMPTZ  NOT NULL,
    details      JSONB
);
CREATE INDEX ix_attempt_events_attempt ON attempt_events (attempt_id, occurred_at);
