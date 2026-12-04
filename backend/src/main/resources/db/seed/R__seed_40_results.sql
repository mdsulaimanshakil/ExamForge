-- R__seed_40_results.sql
-- Idempotent demo seed for finalized & published exam results (owned by Alif).
-- Guarded with WHERE EXISTS so it executes safely even before R__seed_30_exams_attempts.sql exists.

UPDATE exams e
SET results_published_at = COALESCE(e.results_published_at, e.window_end + INTERVAL '1 hour')
WHERE e.deleted_at IS NULL
  AND e.status = 'PUBLISHED'
  AND e.window_end IS NOT NULL
  AND e.window_end < now()
  AND e.results_published_at IS NULL
  AND EXISTS (
      SELECT 1
      FROM exam_attempts a
      WHERE a.exam_id = e.id
        AND a.grading_status = 'FINALIZED'
        AND a.status IN ('SUBMITTED', 'AUTO_SUBMITTED')
  )
  AND NOT EXISTS (
      SELECT 1
      FROM exam_attempts a
      WHERE a.exam_id = e.id
        AND a.grading_status = 'PENDING_REVIEW'
        AND a.status IN ('SUBMITTED', 'AUTO_SUBMITTED')
  );

INSERT INTO notifications (recipient_id, type, title, message, link, metadata)
SELECT DISTINCT
    a.student_id,
    'RESULTS_PUBLISHED',
    'Results published: ' || e.title,
    'Your results for ' || e.title || ' are now available.',
    '/student/results/' || a.id,
    jsonb_build_object('examId', e.id, 'attemptId', a.id)
FROM exam_attempts a
JOIN exams e ON e.id = a.exam_id
WHERE e.deleted_at IS NULL
  AND e.results_published_at IS NOT NULL
  AND a.grading_status = 'FINALIZED'
  AND a.status IN ('SUBMITTED', 'AUTO_SUBMITTED')
  AND EXISTS (SELECT 1 FROM users u WHERE u.id = a.student_id)
  AND NOT EXISTS (
      SELECT 1
      FROM notifications n
      WHERE n.recipient_id = a.student_id
        AND n.type = 'RESULTS_PUBLISHED'
        AND n.link = '/student/results/' || a.id
  );

