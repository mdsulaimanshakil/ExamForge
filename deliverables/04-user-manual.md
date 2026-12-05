# ExamForge User Manual & UI Guide

**ExamForge** is a role-based online examination platform built with Java 21, Spring Boot 4.1.3, Thymeleaf SSR, Tailwind CSS, HTMX, and PostgreSQL 17. All exam scheduling windows, attempt timers, grading rules, and result visibility policies are enforced server-side in **UTC**.

---

## 1. Demo-Only Credentials (`demo` Profile)

> [!CAUTION]
> **Demo-Only Accounts:** The accounts below exist **only** when ExamForge is started with the `demo` Spring profile (`SPRING_PROFILES_ACTIVE=prod,demo` or `dev,demo`) via Flyway demo seed scripts (`R__seed_10_users_subjects.sql`..`R__seed_40_results.sql`) and `AdminBootstrapRunner`. Always set strong credentials via `ADMIN_EMAIL` / `ADMIN_PASSWORD` in production and never enable the `demo` profile for live examinations.

| Role | Email | Password | Bootstrap Source |
|---|---|---|---|
| **Admin** | `${ADMIN_EMAIL}` (`admin@examforge.local`) | `${ADMIN_PASSWORD}` (`ChangeMeAdmin123!` in `.env.example`) | `AdminBootstrapRunner` |
| **Teacher 1** | `teacher1@examforge.local` | `Demo1234!` | `R__seed_10_users_subjects.sql` |
| **Teacher 2** | `teacher2@examforge.local` | `Demo1234!` | `R__seed_10_users_subjects.sql` |
| **Student 1** | `student1@examforge.local` | `Demo1234!` | `R__seed_10_users_subjects.sql` |
| **Student 2** | `student2@examforge.local` | `Demo1234!` | `R__seed_10_users_subjects.sql` |
| **Student 3** | `student3@examforge.local` | `Demo1234!` | `R__seed_10_users_subjects.sql` |

---

## 2. Signing In, Navigation & Profile

1. Navigate to **`/login`** (or click **Sign In** from the landing page).
2. Enter your email and password:
   - Web sessions receive `HttpOnly` JWT access/refresh cookies (`CookieOrHeaderBearerTokenResolver`) plus an `XSRF-TOKEN` cookie for CSRF-protected form posts.
   - New students can self-register at **`/register`** (automatically assigned the `STUDENT` role).
3. After sign-in, ExamForge routes you to your role workspace:
   - Admin -> **`/admin`**
   - Teacher -> **`/teacher`**
   - Student -> **`/student`**
4. **Top Navigation Bar:**
   - **Theme Toggle:** Switches between light and dark color tokens.
   - **Notification Bell (`/notifications/bell`):** HTMX popover showing recent alerts and unread badge; click **View all** for **`/notifications`**.
   - **Profile (`/profile`):** Update display name, department/student code, or change your password (`POST /profile/change-password`).

---

## 3. Administrator Guide (`ADMIN`)

Admins oversee platform governance, users, exam oversight, analytics, and the append-only audit trail.

### 3.1 Admin Dashboard (`/admin`)
- Displays active user counts, published/live/ended exam metrics, recent audit events, and quick links to user administration and oversight.

### 3.2 User Management (`/admin/users`, `/admin/users/new`)
1. Open **Users** in the sidebar (`/admin/users`) and filter by search query (`q`), `role`, or account `status` (`ACTIVE`, `DISABLED`).
2. **Create User (`/admin/users/new`):**
   - Provide **Full Name**, **Email**, **Role** (`ADMIN`, `TEACHER`, `STUDENT`), **Temporary Password**, and optional **Department** or **Student Code**.
3. **Change Role / Disable Account / Reset Password:**
   - Use the inline role selector or **Disable / Activate** action on any non-self account.
   - Disabling an account immediately revokes active refresh tokens and blocks subsequent logins (`/login` rejects disabled credentials).
   - Use **Reset Password** to assign a new temporary password for locked-out users.

### 3.3 Platform Oversight & Analytics (`/admin/exams`, `/admin/analytics`)
- **`/admin/exams`:** Inspect all teacher exams across states (`DRAFT`, `PUBLISHED`, `CANCELLED`, `ARCHIVED`) and cancel or archive problematic exams if needed.
- **`/admin/analytics`:** Platform-wide participation, score averages, and assessment trends.

### 3.4 Audit Trail (`/admin/audit-logs`)
- Append-only log recording security and administrative actions (`USER_CREATED`, `USER_STATUS_CHANGED`, `EXAM_PUBLISHED`, `RESULTS_PUBLISHED`, `QUESTIONS_IMPORTED`, etc.).
- Filter by **Actor**, **Action**, **Entity Type**, and **From / To UTC dates**.

---

## 4. Teacher Guide (`TEACHER`)

Teachers manage curriculum taxonomy, author and bulk-import questions, build and publish exams, grade short-answer submissions, publish results, and review analytics.

### 4.1 Subjects & Topics (`/teacher/subjects`)
1. Open **Subjects** (`/teacher/subjects`).
2. Click **New subject** to create a subject with a unique uppercase **Code** (e.g., `CS201`), **Name**, and optional **Description**.
3. Click any subject row to load its **Topics** panel via HTMX and add/edit/delete curriculum topics.

### 4.2 Question Bank (`/teacher/questions`, `/teacher/questions/new`)
1. Open **Question Bank** (`/teacher/questions`) to search, filter by subject, topic, type, or difficulty, duplicate (`POST /teacher/questions/{id}/duplicate`), soft-delete, or restore questions.
2. Click **New question** (`/teacher/questions/new`) to launch the **Split-Pane Live Preview Editor**:
   - Choose **Type**: `MCQ` (single choice), `MULTI_SELECT`, `NUMERIC` (exact answer + optional `±` tolerance), or `SHORT_ANSWER` (with rubric `referenceAnswer`).
   - Pick **Subject**, optional **Topic**, **Difficulty** (`EASY`, `MEDIUM`, `HARD`), **Default Marks**, **Tags**, Markdown **Stem**, and **Explanation**.
   - The right pane (`Live student preview`) updates as you type.
   - Click **Save question** or **Save & create another**.

### 4.3 Bulk CSV Question Import & Export
Open the import modal or export action on **`/teacher/questions`** (backed by `/api/v1/questions/import/template`, `/api/v1/questions/import`, and `/api/v1/questions/export`).

1. Click **Download CSV Template** (`GET /api/v1/questions/import/template`) to obtain the exact 14-column header:
   ```csv
   subject_code,topic_name,type,difficulty,default_marks,prompt_markdown,option_a,option_b,option_c,option_d,correct_answers,reference_answer,explanation_markdown,tags
   ```
2. **Column Rules:**
   - `subject_code`: Must match an existing subject code (e.g., `CS201`).
   - `topic_name`: Optional; auto-resolves within the subject.
   - `type`: `MCQ`, `MULTI_SELECT`, `NUMERIC`, or `SHORT_ANSWER`.
   - `difficulty`: `EASY`, `MEDIUM`, or `HARD`.
   - `default_marks`: Positive decimal (e.g., `2.00`).
   - `option_a`..`option_d`: Required for `MCQ` / `MULTI_SELECT`.
   - `correct_answers`: Comma- or semicolon-separated labels (`A`, or `A;C`) for `MCQ`/`MULTI_SELECT`, or numeric value (with optional tolerance via `numeric` fields in API) for `NUMERIC`.
   - `reference_answer`: Rubric answer for `SHORT_ANSWER`.
3. **Two-Phase Upload:**
   - **Dry Run (`dryRun=true`):** Validates every row and reports exact line numbers and field errors without modifying the database.
   - **Commit (`dryRun=false`):** Atomically imports all valid rows (or rolls back the entire batch on error) and logs a `QUESTIONS_IMPORTED` audit event.
   - Exports neutralize spreadsheet formula prefixes (`=`, `+`, `-`, `@`) to prevent CSV formula injection.

### 4.4 Four-Step Exam Creation Wizard (`/teacher/exams/new`)
1. **Step 1 — Metadata:** Enter exam **Title**, **Subject**, **Description**, and student **Instructions**.
2. **Step 2 — Schedule & Policies:**
   - Set **Window Start (UTC)** and **Window End (UTC)** (`yyyy-MM-ddTHH:mm`).
   - Configure **Duration (minutes)**, **Passing Marks**, **Max Attempts (1–10)**, **Shuffle Questions / Options**, **Negative Marking**, **Multi-Select Scoring** (`ALL_OR_NOTHING` / `PARTIAL_CREDIT`), **Result Visibility** (`FULL_BREAKDOWN` / `SCORE_ONLY`), and optional **Access Code**.
3. **Step 3 — Question Picker & Marks:**
   - Filter the question bank picker by stem, subject, type, or difficulty and click **Add**.
   - Reorder questions (`↑` / `↓`), adjust per-question marks, and click **Save Marks**.
4. **Step 4 — Readiness Checklist & Publish:**
   - ExamForge verifies: at least 1 question assigned, valid schedule & duration, future window (`start < end`), duration fits inside the window, and `passingMarks <= totalMarks`.
   - Click **Publish Exam** to lock structure and freeze immutable question snapshots for student attempts.
   - Published exams can also be cancelled, archived, duplicated, or used to post **Course Announcements** (`POST /teacher/exams/{examId}/announcements`).

### 4.5 Manual Grading, Result Publication & Regrade
1. **Submissions (`/teacher/exams/{examId}/submissions`):**
   - View all student attempts (`IN_PROGRESS`, `SUBMITTED`, `AUTO_SUBMITTED`, `PENDING_MANUAL`, `GRADED`).
   - Attempts with focus switches (`>= 3`) display a neutral informational badge (e.g., `3 focus switches`).
2. **Grade Attempt (`/teacher/attempts/{attemptId}/grade`):**
   - Review objective auto-graded items alongside short-answer responses.
   - Expand the **Activity Timeline** `<details>` panel if you want chronological telemetry (`TAB_HIDDEN`, `WINDOW_BLUR`, `COPY_ATTEMPT`, `PASTE_ATTEMPT`).
   - Enter manual scores (clamped `[0, maxMarks]`) and per-question feedback, save, and click **Finalize attempt**.
3. **Publish Results (`/teacher/exams/{examId}/results`):**
   - Once `"0 pending"` manual items remain, click **Publish Results** to compute dense rankings (`1, 2, 2, 3`) and notify students.
   - **Answer-Key Regrade:** If an objective answer key needs correction after submission, update the key on `/teacher/exams/{examId}/results` and trigger **Regrade** (concurrency-safe bulk recalculation).

### 4.6 Exam Analytics & CSV/PDF Export (`/teacher/exams/{examId}/analytics`)
- View KPI cards, Chart.js score-distribution histogram, top performers, and per-question difficulty (`p-value`) & discrimination index (`D`).
- Export **Summary** or **Detailed** reports in **CSV** or **OpenPDF** format (`GET /api/v1/exams/{examId}/results/export`).

---

## 5. Student Guide (`STUDENT`)

### 5.1 Dashboard & Exam Catalog (`/student`, `/student/exams`)
- **`/student`:** Displays upcoming exams, recent scores, and quick links.
- **`/student/exams`:** Browse published exams by status (`LIVE`, `UPCOMING`, `ENDED`), check window start/end in UTC, duration, remaining attempts, and open **`/student/exams/{examId}`** to review instructions (and enter an access code if required) before clicking **Start Exam**.

### 5.2 Distraction-Free Exam Interface (`/student/attempts/{attemptId}/take`)
- **Single-Question Focus + Navigator:** Switch questions via the sidebar grid or keyboard shortcuts; flag uncertain questions for review.
- **Server-Synchronized Countdown Timer:** Driven by `expiresAt` from the server. When the deadline + grace period expires, the backend `AttemptDeadlineSweeper` automatically finalizes the attempt as `AUTO_SUBMITTED`.
- **Autosave & Offline Recovery:**
  - Answers are persisted incrementally via `PUT /api/v1/attempts/{attemptId}/answers` with monotonic `clientSeq` numbers (stale out-of-order packets are safely ignored without overwriting newer answers).
  - Unsynced selections are buffered in browser `localStorage` and automatically flushed upon reconnection or page reload (`#attempt-bootstrap`).
- **Keyboard Shortcuts** *(when focus is not inside a text input/textarea)*:

| Key | Action |
|---|---|
| `ArrowLeft` | Previous question |
| `ArrowRight` | Next question |
| `B` | Toggle bookmark / flag on the current question |
| `1` – `9` | Select or toggle option `1`–`9` on the current question |
| `Escape` | Close the Review & Submit confirmation modal |

- Click **Review & Submit** -> confirm submission to land on the receipt page (`/student/attempts/{attemptId}/submitted`).

### 5.3 Results & Performance Analytics (`/student/results`, `/student/analytics`)
- **`/student/results/{attemptId}`:**
  - Before publication or while short answers await grading: displays `"Results Pending Publication"` with zero score or answer-key leakage.
  - Under `SCORE_ONLY`: displays your total score, percentage, pass/fail status, and rank while withholding correct answers and explanations.
  - Under `FULL_BREAKDOWN`: displays full per-question scores, options, your answers, correct answers, teacher feedback, and explanations.
- **`/student/analytics`:** Track longitudinal performance trends across completed exams.

---

## 6. Troubleshooting & FAQ

| Symptom | Likely Cause | Resolution |
|---|---|---|
| Cannot publish exam in Wizard Step 4 (`INVALID` / `TOO LONG`) | `windowStart` is not in the future (UTC), `windowStart >= windowEnd`, `durationMinutes` exceeds window length, or `passingMarks > totalMarks`. | Adjust Step 2 UTC dates (`yyyy-MM-ddTHH:mm`), shorten duration, or add questions in Step 3. |
| CSV import rejects rows in Dry Run | Missing required `subject_code`, invalid `type`/`difficulty`, blank `option_a`..`option_d` for MCQ, or invalid `correct_answers` label. | Fix the line numbers returned in the error list; download `/api/v1/questions/import/template` for exact headers. |
| Disabled user cannot log in | Admin set status to `DISABLED`; refresh tokens were revoked. | Ask an Admin to re-activate the account on `/admin/users`. |
| Exam autosave returns `409 ATTEMPT_CLOSED` | Exam deadline elapsed and `AttemptDeadlineSweeper` auto-submitted the attempt. | Refresh the page to redirect to `/student/attempts/{attemptId}/submitted`. |
| Browser loses Wi-Fi mid-exam | Offline banner appears; client queues dirty answers in `localStorage`. | Stay on the tab or reload once reconnected; unsent answers flush automatically before submission. |
| API Swagger UI returns `404` in production | `SWAGGER_ENABLED` defaults to `false` in `application-prod.yml` / `docker-compose.prod.yml`. | Set `SWAGGER_ENABLED=true` in `.env` (for dev/demo verification) or inspect `/api/v3/api-docs` locally. |

