-- R__seed_10_users_subjects.sql
-- Idempotent demo seed for teachers, students, subjects, and topics.
-- Admin is NEVER seeded in SQL (bootstrapped from ADMIN_EMAIL / ADMIN_PASSWORD).
-- Demo password for all seeded non-admin accounts: Demo1234!

INSERT INTO users (email, password_hash, full_name, role, status, student_code, department)
SELECT 'teacher1@examforge.local',
       '$2a$10$r7.fwQnz45g4nnBl6fsjbu6oOqQrOb3MRr1Z.t0xSXHkIa2Hcn1bi',
       'Dr. Ayesha Rahman',
       'TEACHER',
       'ACTIVE',
       NULL,
       'Computer Science'
WHERE NOT EXISTS (SELECT 1 FROM users WHERE lower(email) = 'teacher1@examforge.local');

INSERT INTO users (email, password_hash, full_name, role, status, student_code, department)
SELECT 'teacher2@examforge.local',
       '$2a$10$r7.fwQnz45g4nnBl6fsjbu6oOqQrOb3MRr1Z.t0xSXHkIa2Hcn1bi',
       'Prof. Kamal Hossain',
       'TEACHER',
       'ACTIVE',
       NULL,
       'Software Engineering'
WHERE NOT EXISTS (SELECT 1 FROM users WHERE lower(email) = 'teacher2@examforge.local');

INSERT INTO users (email, password_hash, full_name, role, status, student_code, department)
SELECT 'student1@examforge.local',
       '$2a$10$r7.fwQnz45g4nnBl6fsjbu6oOqQrOb3MRr1Z.t0xSXHkIa2Hcn1bi',
       'Nadia Islam',
       'STUDENT',
       'ACTIVE',
       'STU-2026-001',
       'Computer Science'
WHERE NOT EXISTS (SELECT 1 FROM users WHERE lower(email) = 'student1@examforge.local');

INSERT INTO users (email, password_hash, full_name, role, status, student_code, department)
SELECT 'student2@examforge.local',
       '$2a$10$r7.fwQnz45g4nnBl6fsjbu6oOqQrOb3MRr1Z.t0xSXHkIa2Hcn1bi',
       'Rafiq Ahmed',
       'STUDENT',
       'ACTIVE',
       'STU-2026-002',
       'Computer Science'
WHERE NOT EXISTS (SELECT 1 FROM users WHERE lower(email) = 'student2@examforge.local');

INSERT INTO users (email, password_hash, full_name, role, status, student_code, department)
SELECT 'student3@examforge.local',
       '$2a$10$r7.fwQnz45g4nnBl6fsjbu6oOqQrOb3MRr1Z.t0xSXHkIa2Hcn1bi',
       'Tanjina Akter',
       'STUDENT',
       'ACTIVE',
       'STU-2026-003',
       'Software Engineering'
WHERE NOT EXISTS (SELECT 1 FROM users WHERE lower(email) = 'student3@examforge.local');

INSERT INTO subjects (code, name, description, created_by)
SELECT 'CS201',
       'Data Structures & Algorithms',
       'Core linear structures, trees, graphs, sorting, and complexity analysis.',
       (SELECT id FROM users WHERE lower(email) = 'teacher1@examforge.local')
WHERE NOT EXISTS (SELECT 1 FROM subjects WHERE upper(code) = 'CS201' AND deleted_at IS NULL);

INSERT INTO subjects (code, name, description, created_by)
SELECT 'CS301',
       'Software Engineering',
       'Requirements engineering, modular architecture, testing, and CI/CD delivery.',
       (SELECT id FROM users WHERE lower(email) = 'teacher2@examforge.local')
WHERE NOT EXISTS (SELECT 1 FROM subjects WHERE upper(code) = 'CS301' AND deleted_at IS NULL);

INSERT INTO topics (subject_id, name)
SELECT s.id, t.name
FROM subjects s
CROSS JOIN (VALUES ('Trees & Graphs'), ('Searching & Sorting')) AS t(name)
WHERE upper(s.code) = 'CS201' AND s.deleted_at IS NULL
ON CONFLICT (subject_id, name) DO NOTHING;

INSERT INTO topics (subject_id, name)
SELECT s.id, t.name
FROM subjects s
CROSS JOIN (VALUES ('System Architecture'), ('Testing & CI/CD')) AS t(name)
WHERE upper(s.code) = 'CS301' AND s.deleted_at IS NULL
ON CONFLICT (subject_id, name) DO NOTHING;
