-- R__seed_20_questions.sql
-- Idempotent demo seed questions covering MCQ, MULTI_SELECT, NUMERIC, and SHORT_ANSWER.

INSERT INTO tags (name)
VALUES ('complexity'), ('searching'), ('trees'), ('graphs'), ('architecture'), ('testing'), ('ci-cd'), ('algorithms')
ON CONFLICT (name) DO NOTHING;

-- 1. MCQ (CS201 / Searching & Sorting)
INSERT INTO questions (subject_id, topic_id, type, difficulty, stem, explanation, default_marks, created_by)
SELECT s.id, t.id, 'MCQ', 'EASY',
       'What is the worst-case time complexity of **binary search** on a sorted array of `n` elements?',
       'Each comparison halves the remaining search interval.', 1.00, u.id
FROM subjects s
JOIN topics t ON t.subject_id = s.id AND t.name = 'Searching & Sorting'
JOIN users u ON lower(u.email) = 'teacher1@examforge.local'
WHERE upper(s.code) = 'CS201' AND s.deleted_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM questions q WHERE q.stem LIKE 'What is the worst-case time complexity of **binary search**%');

INSERT INTO question_options (question_id, position, content, correct)
SELECT q.id, v.pos, v.txt, v.ok
FROM questions q
CROSS JOIN (VALUES (1, 'O(1)', FALSE), (2, 'O(log n)', TRUE), (3, 'O(n)', FALSE), (4, 'O(n log n)', FALSE)) AS v(pos, txt, ok)
WHERE q.stem LIKE 'What is the worst-case time complexity of **binary search**%'
ON CONFLICT (question_id, position) DO NOTHING;

-- 2. MCQ (CS201 / Trees & Graphs)
INSERT INTO questions (subject_id, topic_id, type, difficulty, stem, explanation, default_marks, created_by)
SELECT s.id, t.id, 'MCQ', 'MEDIUM',
       'Which traversal of a Binary Search Tree (BST) visits nodes in **non-decreasing sorted order**?',
       'In-order traversal visits left subtree, root, then right subtree.', 2.00, u.id
FROM subjects s
JOIN topics t ON t.subject_id = s.id AND t.name = 'Trees & Graphs'
JOIN users u ON lower(u.email) = 'teacher1@examforge.local'
WHERE upper(s.code) = 'CS201' AND s.deleted_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM questions q WHERE q.stem LIKE 'Which traversal of a Binary Search Tree%');

INSERT INTO question_options (question_id, position, content, correct)
SELECT q.id, v.pos, v.txt, v.ok
FROM questions q
CROSS JOIN (VALUES (1, 'Pre-order', FALSE), (2, 'In-order', TRUE), (3, 'Post-order', FALSE), (4, 'Level-order', FALSE)) AS v(pos, txt, ok)
WHERE q.stem LIKE 'Which traversal of a Binary Search Tree%'
ON CONFLICT (question_id, position) DO NOTHING;

-- 3. MCQ (CS201 / Trees & Graphs)
INSERT INTO questions (subject_id, topic_id, type, difficulty, stem, explanation, default_marks, created_by)
SELECT s.id, t.id, 'MCQ', 'MEDIUM',
       'Which data structure is primarily used by **Breadth-First Search (BFS)**?',
       'BFS explores vertices level by level using a FIFO queue.', 1.00, u.id
FROM subjects s
JOIN topics t ON t.subject_id = s.id AND t.name = 'Trees & Graphs'
JOIN users u ON lower(u.email) = 'teacher1@examforge.local'
WHERE upper(s.code) = 'CS201' AND s.deleted_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM questions q WHERE q.stem LIKE 'Which data structure is primarily used by **Breadth-First Search%');

INSERT INTO question_options (question_id, position, content, correct)
SELECT q.id, v.pos, v.txt, v.ok
FROM questions q
CROSS JOIN (VALUES (1, 'Stack', FALSE), (2, 'Queue', TRUE), (3, 'Disjoint Set', FALSE), (4, 'Hash Table', FALSE)) AS v(pos, txt, ok)
WHERE q.stem LIKE 'Which data structure is primarily used by **Breadth-First Search%'
ON CONFLICT (question_id, position) DO NOTHING;

-- 4. MULTI_SELECT (CS201 / Searching & Sorting)
INSERT INTO questions (subject_id, topic_id, type, difficulty, stem, explanation, default_marks, created_by)
SELECT s.id, t.id, 'MULTI_SELECT', 'MEDIUM',
       'Select **all** sorting algorithms with `O(n log n)` worst-case or average-case time complexity:',
       'Merge Sort and Heap Sort guarantee O(n log n) worst-case; Quick Sort is O(n log n) average-case.', 3.00, u.id
FROM subjects s
JOIN topics t ON t.subject_id = s.id AND t.name = 'Searching & Sorting'
JOIN users u ON lower(u.email) = 'teacher1@examforge.local'
WHERE upper(s.code) = 'CS201' AND s.deleted_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM questions q WHERE q.stem LIKE 'Select **all** sorting algorithms with%');

INSERT INTO question_options (question_id, position, content, correct)
SELECT q.id, v.pos, v.txt, v.ok
FROM questions q
CROSS JOIN (VALUES (1, 'Merge Sort', TRUE), (2, 'Bubble Sort', FALSE), (3, 'Heap Sort', TRUE), (4, 'Quick Sort', TRUE)) AS v(pos, txt, ok)
WHERE q.stem LIKE 'Select **all** sorting algorithms with%'
ON CONFLICT (question_id, position) DO NOTHING;

-- 5. MULTI_SELECT (CS301 / System Architecture)
INSERT INTO questions (subject_id, topic_id, type, difficulty, stem, explanation, default_marks, created_by)
SELECT s.id, t.id, 'MULTI_SELECT', 'EASY',
       'Which HTTP status codes represent **client-side errors**?',
       '4xx status codes (400, 403, 404, 409) indicate client errors; 500 is a server error.', 2.00, u.id
FROM subjects s
JOIN topics t ON t.subject_id = s.id AND t.name = 'System Architecture'
JOIN users u ON lower(u.email) = 'teacher2@examforge.local'
WHERE upper(s.code) = 'CS301' AND s.deleted_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM questions q WHERE q.stem LIKE 'Which HTTP status codes represent **client-side errors**%');

INSERT INTO question_options (question_id, position, content, correct)
SELECT q.id, v.pos, v.txt, v.ok
FROM questions q
CROSS JOIN (VALUES (1, '400 Bad Request', TRUE), (2, '404 Not Found', TRUE), (3, '500 Internal Server Error', FALSE), (4, '409 Conflict', TRUE)) AS v(pos, txt, ok)
WHERE q.stem LIKE 'Which HTTP status codes represent **client-side errors**%'
ON CONFLICT (question_id, position) DO NOTHING;

-- 6. MULTI_SELECT (CS301 / Testing & CI/CD)
INSERT INTO questions (subject_id, topic_id, type, difficulty, stem, explanation, default_marks, created_by)
SELECT s.id, t.id, 'MULTI_SELECT', 'MEDIUM',
       'Which practices belong to a **Continuous Integration (CI)** pipeline?',
       'CI automates formatting checks, builds, and automated unit/integration tests on every commit.', 2.00, u.id
FROM subjects s
JOIN topics t ON t.subject_id = s.id AND t.name = 'Testing & CI/CD'
JOIN users u ON lower(u.email) = 'teacher2@examforge.local'
WHERE upper(s.code) = 'CS301' AND s.deleted_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM questions q WHERE q.stem LIKE 'Which practices belong to a **Continuous Integration%');

INSERT INTO question_options (question_id, position, content, correct)
SELECT q.id, v.pos, v.txt, v.ok
FROM questions q
CROSS JOIN (VALUES (1, 'Automated unit & integration tests', TRUE), (2, 'Skipping code formatting checks', FALSE), (3, 'Enforced pull-request status checks', TRUE), (4, 'Manual FTP upload without builds', FALSE)) AS v(pos, txt, ok)
WHERE q.stem LIKE 'Which practices belong to a **Continuous Integration%'
ON CONFLICT (question_id, position) DO NOTHING;

-- 7. NUMERIC (CS201 / Trees & Graphs)
INSERT INTO questions (subject_id, topic_id, type, difficulty, stem, explanation, default_marks, numeric_answer, numeric_tolerance, created_by)
SELECT s.id, t.id, 'NUMERIC', 'EASY',
       'How many edges does a connected tree with **15 vertices** have?',
       'Any tree with V vertices has exactly V - 1 edges.', 1.00, 14.000000, 0.000000, u.id
FROM subjects s
JOIN topics t ON t.subject_id = s.id AND t.name = 'Trees & Graphs'
JOIN users u ON lower(u.email) = 'teacher1@examforge.local'
WHERE upper(s.code) = 'CS201' AND s.deleted_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM questions q WHERE q.stem LIKE 'How many edges does a connected tree with **15 vertices**%');

-- 8. NUMERIC (CS201 / Searching & Sorting)
INSERT INTO questions (subject_id, topic_id, type, difficulty, stem, explanation, default_marks, numeric_answer, numeric_tolerance, created_by)
SELECT s.id, t.id, 'NUMERIC', 'MEDIUM',
       'What is the maximum height of a complete binary tree containing **31 nodes** (root at height 0)?',
       '31 = 2^5 - 1, giving 5 levels (heights 0 through 4).', 2.00, 4.000000, 0.000000, u.id
FROM subjects s
JOIN topics t ON t.subject_id = s.id AND t.name = 'Searching & Sorting'
JOIN users u ON lower(u.email) = 'teacher1@examforge.local'
WHERE upper(s.code) = 'CS201' AND s.deleted_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM questions q WHERE q.stem LIKE 'What is the maximum height of a complete binary tree%');

-- 9. NUMERIC (CS301 / System Architecture)
INSERT INTO questions (subject_id, topic_id, type, difficulty, stem, explanation, default_marks, numeric_answer, numeric_tolerance, created_by)
SELECT s.id, t.id, 'NUMERIC', 'HARD',
       'If an API handles **240 requests in 16 seconds**, what is the average throughput in requests per second?',
       '240 / 16 = 15.0 requests/sec.', 2.00, 15.000000, 0.100000, u.id
FROM subjects s
JOIN topics t ON t.subject_id = s.id AND t.name = 'System Architecture'
JOIN users u ON lower(u.email) = 'teacher2@examforge.local'
WHERE upper(s.code) = 'CS301' AND s.deleted_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM questions q WHERE q.stem LIKE 'If an API handles **240 requests in 16 seconds**%');

-- 10. SHORT_ANSWER (CS201 / Trees & Graphs)
INSERT INTO questions (subject_id, topic_id, type, difficulty, stem, explanation, default_marks, reference_answer, created_by)
SELECT s.id, t.id, 'SHORT_ANSWER', 'HARD',
       'Explain why **Dijkstra''s algorithm** fails when a graph contains negative edge weights.',
       'Dijkstra greedily finalizes the closest unvisited node assuming future paths cannot decrease total distance.',
       5.00,
       'Dijkstra assumes path weights are monotonically non-decreasing; a negative edge discovered later can shorten an already finalized vertex.',
       u.id
FROM subjects s
JOIN topics t ON t.subject_id = s.id AND t.name = 'Trees & Graphs'
JOIN users u ON lower(u.email) = 'teacher1@examforge.local'
WHERE upper(s.code) = 'CS201' AND s.deleted_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM questions q WHERE q.stem LIKE 'Explain why **Dijkstra''s algorithm** fails%');

-- 11. SHORT_ANSWER (CS301 / System Architecture)
INSERT INTO questions (subject_id, topic_id, type, difficulty, stem, explanation, default_marks, reference_answer, created_by)
SELECT s.id, t.id, 'SHORT_ANSWER', 'MEDIUM',
       'Describe how **optimistic locking** prevents lost updates in concurrent REST requests.',
       'Each update checks a version column and rejects stale edits with 409 Conflict.',
       4.00,
       'A version column increments on each commit; if a client sends a stale version, the update fails with 409 Conflict rather than overwriting newer changes.',
       u.id
FROM subjects s
JOIN topics t ON t.subject_id = s.id AND t.name = 'System Architecture'
JOIN users u ON lower(u.email) = 'teacher2@examforge.local'
WHERE upper(s.code) = 'CS301' AND s.deleted_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM questions q WHERE q.stem LIKE 'Describe how **optimistic locking** prevents%');

-- 12. SHORT_ANSWER (CS301 / Testing & CI/CD)
INSERT INTO questions (subject_id, topic_id, type, difficulty, stem, explanation, default_marks, reference_answer, created_by)
SELECT s.id, t.id, 'SHORT_ANSWER', 'EASY',
       'What is the difference between a **unit test** and an **integration test** in Spring Boot?',
       'Unit tests isolate a single class in memory; integration tests wire real database/HTTP layers.',
       3.00,
       'Unit tests verify an isolated class with mocked dependencies, whereas integration tests boot the Spring context against real infrastructure such as Testcontainers PostgreSQL.',
       u.id
FROM subjects s
JOIN topics t ON t.subject_id = s.id AND t.name = 'Testing & CI/CD'
JOIN users u ON lower(u.email) = 'teacher2@examforge.local'
WHERE upper(s.code) = 'CS301' AND s.deleted_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM questions q WHERE q.stem LIKE 'What is the difference between a **unit test**%');

-- Attach tags idempotently
INSERT INTO question_tags (question_id, tag_id)
SELECT q.id, tg.id
FROM questions q
JOIN tags tg ON tg.name = 'algorithms'
WHERE q.stem LIKE '%binary search%' OR q.stem LIKE '%Dijkstra%'
ON CONFLICT DO NOTHING;

INSERT INTO question_tags (question_id, tag_id)
SELECT q.id, tg.id
FROM questions q
JOIN tags tg ON tg.name = 'trees'
WHERE q.stem LIKE '%Binary Search Tree%' OR q.stem LIKE '%connected tree%'
ON CONFLICT DO NOTHING;

INSERT INTO question_tags (question_id, tag_id)
SELECT q.id, tg.id
FROM questions q
JOIN tags tg ON tg.name = 'ci-cd'
WHERE q.stem LIKE '%Continuous Integration%' OR q.stem LIKE '%unit test%'
ON CONFLICT DO NOTHING;

