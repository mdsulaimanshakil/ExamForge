-- R__seed_30_exams_attempts.sql
-- Idempotent demo seed for 4 showcase exams, frozen question snapshots, finalized & pending attempts,
-- answer breakdowns, and initial notifications (owned by Sulaiman).

-- ============================================================================
-- 1. Showcase Exams (4 distinct lifecycle & availability states)
-- ============================================================================

-- Exam 1: Published & Live Exam (no pre-existing student1 attempt -> ready for live "Start Exam" demo)
INSERT INTO exams (
    title, description, instructions, subject_id, created_by, status,
    window_start, window_end, duration_minutes, total_marks, passing_marks,
    shuffle_questions, shuffle_options, negative_marking_enabled, negative_mark_ratio,
    multi_select_scoring, max_attempts, access_code, result_visibility, published_at
)
SELECT
    'Software Engineering Midterm — Live Demo',
    'Comprehensive live midterm covering data structures, HTTP semantics, CI/CD, and locking.',
    'Read each question carefully. Your answers autosave automatically and submit when the timer ends.',
    s.id,
    u.id,
    'PUBLISHED',
    now() - INTERVAL '1 day',
    now() + INTERVAL '30 days',
    60,
    20.00,
    10.00,
    FALSE,
    TRUE,
    FALSE,
    0.000,
    'PARTIAL',
    2,
    NULL,
    'FULL_BREAKDOWN',
    now() - INTERVAL '2 days'
FROM subjects s
JOIN users u ON lower(u.email) = 'teacher1@examforge.local'
WHERE upper(s.code) = 'CS301' AND s.deleted_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM exams e WHERE e.title = 'Software Engineering Midterm — Live Demo' AND e.deleted_at IS NULL);

-- Exam 2: Published, Ended & Results Published (with 6 finalized attempts for rich analytics & exports)
INSERT INTO exams (
    title, description, instructions, subject_id, created_by, status,
    window_start, window_end, duration_minutes, total_marks, passing_marks,
    shuffle_questions, shuffle_options, negative_marking_enabled, negative_mark_ratio,
    multi_select_scoring, max_attempts, access_code, result_visibility, published_at, results_published_at
)
SELECT
    'Database Systems Quiz 01',
    'Evaluates binary search, BST traversals, graph BFS, sorting complexity, and tree bounds.',
    'All questions are objective and automatically graded under partial-credit multi-select rules.',
    s.id,
    u.id,
    'PUBLISHED',
    now() - INTERVAL '3 days',
    now() - INTERVAL '1 day',
    45,
    10.00,
    5.00,
    FALSE,
    FALSE,
    FALSE,
    0.000,
    'PARTIAL',
    2,
    NULL,
    'FULL_BREAKDOWN',
    now() - INTERVAL '4 days',
    now() - INTERVAL '12 hours'
FROM subjects s
JOIN users u ON lower(u.email) = 'teacher1@examforge.local'
WHERE upper(s.code) = 'CS201' AND s.deleted_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM exams e WHERE e.title = 'Database Systems Quiz 01' AND e.deleted_at IS NULL);

-- Exam 3: Ended Exam Awaiting Manual Grading (2 submitted attempts in PENDING_REVIEW)
INSERT INTO exams (
    title, description, instructions, subject_id, created_by, status,
    window_start, window_end, duration_minutes, total_marks, passing_marks,
    shuffle_questions, shuffle_options, negative_marking_enabled, negative_mark_ratio,
    multi_select_scoring, max_attempts, access_code, result_visibility, published_at
)
SELECT
    'Operating Systems Quiz — Needs Review',
    'Mixed objective + short-answer assessment requiring instructor review before result publication.',
    'Answer both the objective checks and the written algorithm explanation concisely.',
    s.id,
    u.id,
    'PUBLISHED',
    now() - INTERVAL '12 hours',
    now() - INTERVAL '2 hours',
    60,
    10.00,
    5.00,
    FALSE,
    FALSE,
    FALSE,
    0.000,
    'ALL_OR_NOTHING',
    1,
    NULL,
    'FULL_BREAKDOWN',
    now() - INTERVAL '1 day'
FROM subjects s
JOIN users u ON lower(u.email) = 'teacher1@examforge.local'
WHERE upper(s.code) = 'CS201' AND s.deleted_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM exams e WHERE e.title = 'Operating Systems Quiz — Needs Review' AND e.deleted_at IS NULL);

-- Exam 4: Upcoming Published Exam (populates Upcoming tab in student catalog)
INSERT INTO exams (
    title, description, instructions, subject_id, created_by, status,
    window_start, window_end, duration_minutes, total_marks, passing_marks,
    shuffle_questions, shuffle_options, negative_marking_enabled, negative_mark_ratio,
    multi_select_scoring, max_attempts, access_code, result_visibility, published_at
)
SELECT
    'Computer Networks Final Exam',
    'Scheduled end-of-term examination covering REST architecture, CI/CD, and concurrency.',
    'Closed-book examination. Access code will be shared in the exam hall 5 minutes before start.',
    s.id,
    u.id,
    'PUBLISHED',
    now() + INTERVAL '5 days',
    now() + INTERVAL '7 days',
    90,
    13.00,
    6.50,
    TRUE,
    TRUE,
    TRUE,
    0.250,
    'PARTIAL',
    1,
    'CN2026',
    'SCORE_ONLY',
    now() - INTERVAL '6 hours'
FROM subjects s
JOIN users u ON lower(u.email) = 'teacher1@examforge.local'
WHERE upper(s.code) = 'CS301' AND s.deleted_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM exams e WHERE e.title = 'Computer Networks Final Exam' AND e.deleted_at IS NULL);

-- ============================================================================
-- 2. Exam Questions & Frozen JSONB QuestionSnapshots
-- ============================================================================

-- Exam 1: 10 frozen snapshots (3 MCQ, 3 MULTI_SELECT, 3 NUMERIC, 1 SHORT_ANSWER = 20.00 total)
WITH target_exam AS (
    SELECT id FROM exams WHERE title = 'Software Engineering Midterm — Live Demo' AND deleted_at IS NULL LIMIT 1
),
picked(pos, stem_prefix) AS (
    VALUES
        (1,  'What is the worst-case time complexity of **binary search**%'),
        (2,  'Which traversal of a Binary Search Tree%'),
        (3,  'Which data structure is primarily used by **Breadth-First Search%'),
        (4,  'Select **all** sorting algorithms with%'),
        (5,  'Which HTTP status codes represent **client-side errors**%'),
        (6,  'Which practices belong to a **Continuous Integration%'),
        (7,  'How many edges does a connected tree with **15 vertices**%'),
        (8,  'What is the maximum height of a complete binary tree%'),
        (9,  'If an API handles **240 requests in 16 seconds**%'),
        (10, 'Describe how **optimistic locking** prevents%')
)
INSERT INTO exam_questions (exam_id, question_id, position, marks, snapshot)
SELECT
    te.id,
    q.id,
    p.pos,
    q.default_marks,
    jsonb_build_object(
        'questionId', q.id,
        'type', q.type,
        'difficulty', q.difficulty,
        'stem', q.stem,
        'explanation', q.explanation,
        'options', COALESCE(
            (SELECT jsonb_agg(jsonb_build_object('id', o.id, 'content', o.content, 'correct', o.correct) ORDER BY o.position)
             FROM question_options o WHERE o.question_id = q.id),
            '[]'::jsonb),
        'numericAnswer', q.numeric_answer,
        'numericTolerance', q.numeric_tolerance,
        'referenceAnswer', q.reference_answer
    )
FROM target_exam te
JOIN picked p ON TRUE
JOIN questions q ON q.stem LIKE p.stem_prefix AND q.deleted_at IS NULL
ON CONFLICT (exam_id, question_id) DO NOTHING;

-- Exam 2: 6 CS201 objective questions (total 10.00 marks)
WITH target_exam AS (
    SELECT id FROM exams WHERE title = 'Database Systems Quiz 01' AND deleted_at IS NULL LIMIT 1
),
picked(pos, stem_prefix) AS (
    VALUES
        (1, 'What is the worst-case time complexity of **binary search**%'),
        (2, 'Which traversal of a Binary Search Tree%'),
        (3, 'Which data structure is primarily used by **Breadth-First Search%'),
        (4, 'Select **all** sorting algorithms with%'),
        (5, 'How many edges does a connected tree with **15 vertices**%'),
        (6, 'What is the maximum height of a complete binary tree%')
)
INSERT INTO exam_questions (exam_id, question_id, position, marks, snapshot)
SELECT
    te.id,
    q.id,
    p.pos,
    q.default_marks,
    jsonb_build_object(
        'questionId', q.id,
        'type', q.type,
        'difficulty', q.difficulty,
        'stem', q.stem,
        'explanation', q.explanation,
        'options', COALESCE(
            (SELECT jsonb_agg(jsonb_build_object('id', o.id, 'content', o.content, 'correct', o.correct) ORDER BY o.position)
             FROM question_options o WHERE o.question_id = q.id),
            '[]'::jsonb),
        'numericAnswer', q.numeric_answer,
        'numericTolerance', q.numeric_tolerance,
        'referenceAnswer', q.reference_answer
    )
FROM target_exam te
JOIN picked p ON TRUE
JOIN questions q ON q.stem LIKE p.stem_prefix AND q.deleted_at IS NULL
ON CONFLICT (exam_id, question_id) DO NOTHING;

-- Exam 3: 3 objective + 1 SHORT_ANSWER (total 10.00 marks)
WITH target_exam AS (
    SELECT id FROM exams WHERE title = 'Operating Systems Quiz — Needs Review' AND deleted_at IS NULL LIMIT 1
),
picked(pos, stem_prefix) AS (
    VALUES
        (1, 'What is the worst-case time complexity of **binary search**%'),
        (2, 'Which traversal of a Binary Search Tree%'),
        (3, 'What is the maximum height of a complete binary tree%'),
        (4, 'Explain why **Dijkstra''s algorithm** fails%')
)
INSERT INTO exam_questions (exam_id, question_id, position, marks, snapshot)
SELECT
    te.id,
    q.id,
    p.pos,
    q.default_marks,
    jsonb_build_object(
        'questionId', q.id,
        'type', q.type,
        'difficulty', q.difficulty,
        'stem', q.stem,
        'explanation', q.explanation,
        'options', COALESCE(
            (SELECT jsonb_agg(jsonb_build_object('id', o.id, 'content', o.content, 'correct', o.correct) ORDER BY o.position)
             FROM question_options o WHERE o.question_id = q.id),
            '[]'::jsonb),
        'numericAnswer', q.numeric_answer,
        'numericTolerance', q.numeric_tolerance,
        'referenceAnswer', q.reference_answer
    )
FROM target_exam te
JOIN picked p ON TRUE
JOIN questions q ON q.stem LIKE p.stem_prefix AND q.deleted_at IS NULL
ON CONFLICT (exam_id, question_id) DO NOTHING;

-- Exam 4: 5 CS301 questions with frozen snapshots (total 13.00 marks)
WITH target_exam AS (
    SELECT id FROM exams WHERE title = 'Computer Networks Final Exam' AND deleted_at IS NULL LIMIT 1
),
picked(pos, stem_prefix) AS (
    VALUES
        (1, 'Which HTTP status codes represent **client-side errors**%'),
        (2, 'Which practices belong to a **Continuous Integration%'),
        (3, 'If an API handles **240 requests in 16 seconds**%'),
        (4, 'Describe how **optimistic locking** prevents%'),
        (5, 'What is the difference between a **unit test**%')
)
INSERT INTO exam_questions (exam_id, question_id, position, marks, snapshot)
SELECT
    te.id,
    q.id,
    p.pos,
    q.default_marks,
    jsonb_build_object(
        'questionId', q.id,
        'type', q.type,
        'difficulty', q.difficulty,
        'stem', q.stem,
        'explanation', q.explanation,
        'options', COALESCE(
            (SELECT jsonb_agg(jsonb_build_object('id', o.id, 'content', o.content, 'correct', o.correct) ORDER BY o.position)
             FROM question_options o WHERE o.question_id = q.id),
            '[]'::jsonb),
        'numericAnswer', q.numeric_answer,
        'numericTolerance', q.numeric_tolerance,
        'referenceAnswer', q.reference_answer
    )
FROM target_exam te
JOIN picked p ON TRUE
JOIN questions q ON q.stem LIKE p.stem_prefix AND q.deleted_at IS NULL
ON CONFLICT (exam_id, question_id) DO NOTHING;

-- ============================================================================
-- 3. Finalized Attempts & Answer Breakdowns for Exam 2 ("Database Systems Quiz 01")
-- ============================================================================

WITH exam_ctx AS (
    SELECT e.id AS exam_id,
           COALESCE((SELECT jsonb_agg(eq.id ORDER BY eq.position) FROM exam_questions eq WHERE eq.exam_id = e.id), '[]'::jsonb) AS q_order
    FROM exams e
    WHERE e.title = 'Database Systems Quiz 01' AND e.deleted_at IS NULL
    LIMIT 1
),
attempt_seed(email, attempt_no, seed, started_off, sub_off, score, pct, passed, comment) AS (
    VALUES
        ('student1@examforge.local', 1, 1001, INTERVAL '2 days 4 hours',  INTERVAL '2 days 3 hours 20 minutes',  7.00,  70.00, TRUE,  'Solid grasp of searching and sorting.'),
        ('student1@examforge.local', 2, 1002, INTERVAL '1 day 10 hours', INTERVAL '1 day 9 hours 25 minutes',   10.00, 100.00, TRUE,  'Perfect score on retake!'),
        ('student2@examforge.local', 1, 1003, INTERVAL '2 days 8 hours',  INTERVAL '2 days 7 hours 18 minutes',   6.00,  60.00, TRUE,  'Review BST ordering and partial options.'),
        ('student2@examforge.local', 2, 1004, INTERVAL '1 day 8 hours',  INTERVAL '1 day 7 hours 15 minutes',    9.00,  90.00, TRUE,  'Strong improvement on attempt 2.'),
        ('student3@examforge.local', 1, 1005, INTERVAL '2 days 6 hours',  INTERVAL '2 days 5 hours 15 minutes',   4.00,  40.00, FALSE, 'Please review BFS and tree height formula.'),
        ('student3@examforge.local', 2, 1006, INTERVAL '1 day 5 hours',  INTERVAL '1 day 4 hours 22 minutes',    8.00,  80.00, TRUE,  'Well done on sorting and BST.')
)
INSERT INTO exam_attempts (
    exam_id, student_id, attempt_number, status, grading_status,
    started_at, deadline_at, submitted_at, shuffle_seed, question_order,
    score, percentage, passed, teacher_comment, graded_at, finalized_at
)
SELECT
    ec.exam_id,
    u.id,
    s.attempt_no,
    'SUBMITTED',
    'FINALIZED',
    now() - s.started_off,
    (now() - s.started_off) + INTERVAL '45 minutes',
    now() - s.sub_off,
    s.seed,
    ec.q_order,
    s.score,
    s.pct,
    s.passed,
    s.comment,
    now() - s.sub_off,
    now() - s.sub_off
FROM exam_ctx ec
JOIN attempt_seed s ON TRUE
JOIN users u ON lower(u.email) = s.email
ON CONFLICT (exam_id, student_id, attempt_number) DO NOTHING;

-- Per-question graded answers for the 6 finalized attempts above
WITH exam_ctx AS (
    SELECT id AS exam_id FROM exams WHERE title = 'Database Systems Quiz 01' AND deleted_at IS NULL LIMIT 1
),
eq_map AS (
    SELECT eq.id AS eq_id, eq.position, q.id AS q_id
    FROM exam_questions eq
    JOIN exam_ctx ec ON ec.exam_id = eq.exam_id
    JOIN questions q ON q.id = eq.question_id
),
ans_spec(email, attempt_no, pos, awarded, outcome, opt_pos_1, opt_pos_2, opt_pos_3, num_val) AS (
    VALUES
        -- student1 attempt 1 -> 1 + 2 + 1 + 3 + 0 + 0 = 7.00
        ('student1@examforge.local', 1, 1, 1.00, 'CORRECT',   2, NULL, NULL, NULL),
        ('student1@examforge.local', 1, 2, 2.00, 'CORRECT',   2, NULL, NULL, NULL),
        ('student1@examforge.local', 1, 3, 1.00, 'CORRECT',   2, NULL, NULL, NULL),
        ('student1@examforge.local', 1, 4, 3.00, 'CORRECT',   1, 3, 4, NULL),
        ('student1@examforge.local', 1, 5, 0.00, 'INCORRECT', NULL, NULL, NULL, '15'),
        ('student1@examforge.local', 1, 6, 0.00, 'INCORRECT', NULL, NULL, NULL, '5'),
        -- student1 attempt 2 -> 1 + 2 + 1 + 3 + 1 + 2 = 10.00
        ('student1@examforge.local', 2, 1, 1.00, 'CORRECT',   2, NULL, NULL, NULL),
        ('student1@examforge.local', 2, 2, 2.00, 'CORRECT',   2, NULL, NULL, NULL),
        ('student1@examforge.local', 2, 3, 1.00, 'CORRECT',   2, NULL, NULL, NULL),
        ('student1@examforge.local', 2, 4, 3.00, 'CORRECT',   1, 3, 4, NULL),
        ('student1@examforge.local', 2, 5, 1.00, 'CORRECT',   NULL, NULL, NULL, '14'),
        ('student1@examforge.local', 2, 6, 2.00, 'CORRECT',   NULL, NULL, NULL, '4'),
        -- student2 attempt 1 -> 1 + 0 + 1 + 2 + 0 + 2 = 6.00
        ('student2@examforge.local', 1, 1, 1.00, 'CORRECT',   2, NULL, NULL, NULL),
        ('student2@examforge.local', 1, 2, 0.00, 'INCORRECT', 1, NULL, NULL, NULL),
        ('student2@examforge.local', 1, 3, 1.00, 'CORRECT',   2, NULL, NULL, NULL),
        ('student2@examforge.local', 1, 4, 2.00, 'PARTIAL',   1, 3, NULL, NULL),
        ('student2@examforge.local', 1, 5, 0.00, 'INCORRECT', NULL, NULL, NULL, '13'),
        ('student2@examforge.local', 1, 6, 2.00, 'CORRECT',   NULL, NULL, NULL, '4'),
        -- student2 attempt 2 -> 1 + 2 + 1 + 2 + 1 + 2 = 9.00
        ('student2@examforge.local', 2, 1, 1.00, 'CORRECT',   2, NULL, NULL, NULL),
        ('student2@examforge.local', 2, 2, 2.00, 'CORRECT',   2, NULL, NULL, NULL),
        ('student2@examforge.local', 2, 3, 1.00, 'CORRECT',   2, NULL, NULL, NULL),
        ('student2@examforge.local', 2, 4, 2.00, 'PARTIAL',   1, 3, NULL, NULL),
        ('student2@examforge.local', 2, 5, 1.00, 'CORRECT',   NULL, NULL, NULL, '14'),
        ('student2@examforge.local', 2, 6, 2.00, 'CORRECT',   NULL, NULL, NULL, '4'),
        -- student3 attempt 1 -> 1 + 0 + 0 + 2 + 1 + 0 = 4.00
        ('student3@examforge.local', 1, 1, 1.00, 'CORRECT',   2, NULL, NULL, NULL),
        ('student3@examforge.local', 1, 2, 0.00, 'INCORRECT', 3, NULL, NULL, NULL),
        ('student3@examforge.local', 1, 3, 0.00, 'UNANSWERED', NULL, NULL, NULL, NULL),
        ('student3@examforge.local', 1, 4, 2.00, 'PARTIAL',   1, 3, NULL, NULL),
        ('student3@examforge.local', 1, 5, 1.00, 'CORRECT',   NULL, NULL, NULL, '14'),
        ('student3@examforge.local', 1, 6, 0.00, 'INCORRECT', NULL, NULL, NULL, '5'),
        -- student3 attempt 2 -> 1 + 2 + 0 + 3 + 0 + 2 = 8.00
        ('student3@examforge.local', 2, 1, 1.00, 'CORRECT',   2, NULL, NULL, NULL),
        ('student3@examforge.local', 2, 2, 2.00, 'CORRECT',   2, NULL, NULL, NULL),
        ('student3@examforge.local', 2, 3, 0.00, 'INCORRECT', 1, NULL, NULL, NULL),
        ('student3@examforge.local', 2, 4, 3.00, 'CORRECT',   1, 3, 4, NULL),
        ('student3@examforge.local', 2, 5, 0.00, 'INCORRECT', NULL, NULL, NULL, '16'),
        ('student3@examforge.local', 2, 6, 2.00, 'CORRECT',   NULL, NULL, NULL, '4')
)
INSERT INTO attempt_answers (
    attempt_id, exam_question_id, answer, bookmarked, client_seq, saved_at,
    awarded_marks, outcome, grading_source, graded_at
)
SELECT
    a.id,
    em.eq_id,
    CASE
        WHEN sp.outcome = 'UNANSWERED' THEN NULL
        WHEN sp.num_val IS NOT NULL THEN jsonb_build_object('type', 'NUMERIC', 'value', sp.num_val)
        WHEN sp.pos = 4 THEN jsonb_build_object(
            'type', 'MULTI_SELECT',
            'selectedOptionIds', (
                SELECT jsonb_agg(o.id ORDER BY o.position)
                FROM question_options o
                WHERE o.question_id = em.q_id
                  AND o.position IN (sp.opt_pos_1, sp.opt_pos_2, sp.opt_pos_3)
            )
        )
        ELSE jsonb_build_object(
            'type', 'MCQ',
            'selectedOptionId', (
                SELECT o.id FROM question_options o WHERE o.question_id = em.q_id AND o.position = sp.opt_pos_1
            )
        )
    END,
    FALSE,
    1,
    a.submitted_at - INTERVAL '1 minute',
    sp.awarded,
    sp.outcome,
    'AUTO',
    a.graded_at
FROM ans_spec sp
JOIN users u ON lower(u.email) = sp.email
JOIN exam_ctx ec ON TRUE
JOIN exam_attempts a ON a.exam_id = ec.exam_id AND a.student_id = u.id AND a.attempt_number = sp.attempt_no
JOIN eq_map em ON em.position = sp.pos
ON CONFLICT (attempt_id, exam_question_id) DO NOTHING;

-- ============================================================================
-- 4. Pending Review Attempts for Exam 3 ("Operating Systems Quiz — Needs Review")
-- ============================================================================

WITH exam_ctx AS (
    SELECT e.id AS exam_id,
           COALESCE((SELECT jsonb_agg(eq.id ORDER BY eq.position) FROM exam_questions eq WHERE eq.exam_id = e.id), '[]'::jsonb) AS q_order
    FROM exams e
    WHERE e.title = 'Operating Systems Quiz — Needs Review' AND e.deleted_at IS NULL
    LIMIT 1
),
pending_seed(email, seed, started_off, sub_off) AS (
    VALUES
        ('student1@examforge.local', 2001, INTERVAL '5 hours', INTERVAL '4 hours 15 minutes'),
        ('student2@examforge.local', 2002, INTERVAL '4 hours', INTERVAL '3 hours 10 minutes')
)
INSERT INTO exam_attempts (
    exam_id, student_id, attempt_number, status, grading_status,
    started_at, deadline_at, submitted_at, shuffle_seed, question_order
)
SELECT
    ec.exam_id,
    u.id,
    1,
    'SUBMITTED',
    'PENDING_REVIEW',
    now() - ps.started_off,
    (now() - ps.started_off) + INTERVAL '60 minutes',
    now() - ps.sub_off,
    ps.seed,
    ec.q_order
FROM exam_ctx ec
JOIN pending_seed ps ON TRUE
JOIN users u ON lower(u.email) = ps.email
ON CONFLICT (exam_id, student_id, attempt_number) DO NOTHING;

WITH exam_ctx AS (
    SELECT id AS exam_id FROM exams WHERE title = 'Operating Systems Quiz — Needs Review' AND deleted_at IS NULL LIMIT 1
),
eq_map AS (
    SELECT eq.id AS eq_id, eq.position, q.id AS q_id
    FROM exam_questions eq
    JOIN exam_ctx ec ON ec.exam_id = eq.exam_id
    JOIN questions q ON q.id = eq.question_id
),
pending_ans(email, pos, awarded, outcome, source, opt_pos, num_val, text_val) AS (
    VALUES
        ('student1@examforge.local', 1, 1.00, 'CORRECT',   'AUTO',   2, NULL, NULL),
        ('student1@examforge.local', 2, 2.00, 'CORRECT',   'AUTO',   2, NULL, NULL),
        ('student1@examforge.local', 3, 2.00, 'CORRECT',   'AUTO',   NULL, '4', NULL),
        ('student1@examforge.local', 4, NULL, 'PENDING',   'MANUAL', NULL, NULL,
         'Dijkstra greedily locks the shortest known distance to a vertex; a negative-weight edge discovered later can violate that invariant and yield a suboptimal distance.'),
        ('student2@examforge.local', 1, 1.00, 'CORRECT',   'AUTO',   2, NULL, NULL),
        ('student2@examforge.local', 2, 0.00, 'INCORRECT', 'AUTO',   1, NULL, NULL),
        ('student2@examforge.local', 3, 2.00, 'CORRECT',   'AUTO',   NULL, '4', NULL),
        ('student2@examforge.local', 4, NULL, 'PENDING',   'MANUAL', NULL, NULL,
         'Negative edges allow paths visited later to reduce a vertex distance after Dijkstra has already marked it visited.')
)
INSERT INTO attempt_answers (
    attempt_id, exam_question_id, answer, bookmarked, client_seq, saved_at,
    awarded_marks, outcome, grading_source
)
SELECT
    a.id,
    em.eq_id,
    CASE
        WHEN pa.opt_pos IS NOT NULL THEN jsonb_build_object(
            'type', 'MCQ',
            'selectedOptionId', (SELECT o.id FROM question_options o WHERE o.question_id = em.q_id AND o.position = pa.opt_pos)
        )
        WHEN pa.num_val IS NOT NULL THEN jsonb_build_object('type', 'NUMERIC', 'value', pa.num_val)
        ELSE jsonb_build_object('type', 'SHORT_ANSWER', 'text', pa.text_val)
    END,
    FALSE,
    1,
    a.submitted_at - INTERVAL '1 minute',
    pa.awarded,
    pa.outcome,
    pa.source
FROM pending_ans pa
JOIN users u ON lower(u.email) = pa.email
JOIN exam_ctx ec ON TRUE
JOIN exam_attempts a ON a.exam_id = ec.exam_id AND a.student_id = u.id AND a.attempt_number = 1
JOIN eq_map em ON em.position = pa.pos
ON CONFLICT (attempt_id, exam_question_id) DO NOTHING;

-- ============================================================================
-- 5. Initial Unread Notifications for Student & Teacher Bell
-- ============================================================================

INSERT INTO notifications (recipient_id, type, title, message, link, metadata)
SELECT
    u.id,
    'EXAM_PUBLISHED',
    'New live exam: ' || e.title,
    'Your Software Engineering Midterm is open for attempts now.',
    '/student/exams/' || e.id,
    jsonb_build_object('examId', e.id)
FROM users u
JOIN exams e ON e.title = 'Software Engineering Midterm — Live Demo' AND e.deleted_at IS NULL
WHERE lower(u.email) = 'student1@examforge.local'
  AND NOT EXISTS (
      SELECT 1 FROM notifications n
      WHERE n.recipient_id = u.id AND n.type = 'EXAM_PUBLISHED' AND n.link = '/student/exams/' || e.id
  );

INSERT INTO notifications (recipient_id, type, title, message, link, metadata)
SELECT
    u.id,
    'GRADING_REQUIRED',
    'Submissions awaiting review: ' || e.title,
    '2 student attempts include short-answer responses waiting for manual grading.',
    '/teacher/exams/' || e.id || '/submissions',
    jsonb_build_object('examId', e.id)
FROM users u
JOIN exams e ON e.title = 'Operating Systems Quiz — Needs Review' AND e.deleted_at IS NULL
WHERE lower(u.email) = 'teacher1@examforge.local'
  AND NOT EXISTS (
      SELECT 1 FROM notifications n
      WHERE n.recipient_id = u.id AND n.type = 'GRADING_REQUIRED' AND n.link = '/teacher/exams/' || e.id || '/submissions'
  );
