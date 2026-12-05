# ExamForge Sprint Retrospective & Engineering Summary

## 1. Agile Workflow & Delivery Metrics

ExamForge was built across a focused 3-day sprint by a 3-developer team running parallel feature lanes on a unified pure-Java modular monolith (Java 21, Spring Boot 4.1.3, Thymeleaf SSR, Tailwind CSS, HTMX, PostgreSQL 17).

### 1.1 GitFlow, Ownership & Automated Quality Gates
- **Branching Model:** Long-lived `main` (release-tagged production) and `develop` (integration) protected by `.github/CODEOWNERS` and GitHub Actions required checks (`pr-title`, `backend`, `docker-build`, plus `e2e` on `main`).
- **PR Governance:** All feature, test, chore, and documentation work merged via reviewed PRs using **Conventional Commits** (`amannn/action-semantic-pull-request@v5`) with module-scoped file ownership boundaries to prevent merge conflicts across concurrent waves.
- **Automated CI Pipeline (`CICD-01`..`CICD-17`):**
  - Formatting enforced via `spotless-maven-plugin` (`palantir-java-format`).
  - Unit tests, PostgreSQL 17 Testcontainers `*IT` integration tests, HtmlUnit WebController tests, and `@Tag("e2e")` end-to-end tests.
  - JaCoCo merged coverage gate: **>= 70%** overall bundle line coverage and **>= 90%** inside `com/examforge/grading/engine`.
  - Automated multi-stage Docker build, Compose smoke check (`deploy/scripts/smoke.sh`), GHCR release publishing (`release.yml`), Render deploy hook (`deploy-render`), and CodeQL Java SAST scanning.

### 1.2 Observed Repository Metrics (as of `develop` @ `#51`)

| Metric | Observed Count |
|---|---|
| Total commits on `develop` | **178** (`82` Md Sulaiman, `50` Alif Al Ahad, `46` Mehedi) |
| Merged PRs on `develop` (`#7` – `#51`) | **38 PRs** (across architecture, features, UI, security, E2E, DevOps) |
| Main Java source files | **225** |
| Test Java files (`*Test`, `*IT`, `*E2EIT`) | **79** |
| Thymeleaf SSR templates | **40** |
| Flyway SQL migrations | **7** (`V1__identity.sql` – `V7__attempt_activity_events.sql`) |

---

## 2. Individual Contribution Breakdown

| Developer | GitHub | Core Owned Modules & Deliverables |
|---|---|---|
| **Md. Sulaiman** | `@mdsulaimanshakil` | Project bootstrap (`#7`), Flyway V1–V5 migrations & contracts (`#9`), Dual-chain JWT/Cookie auth & security config (`#11`), Question CRUD API (`#17`), Draft Exam CRUD & publish snapshots (`#19`, `#20`), Student attempt lifecycle, shuffle strategies, flyweight cache, autosave (`clientSeq`) & deadline sweeper (`#26`, `#32`), Exam-taking JS/UI (`#35`), Demo seed exams/attempts (`#39`), Docker Compose, Render deploy & Prometheus/Grafana stack (`#41`), Access-control/concurrency suite (`#43`), E2E Attempt flows (`#50`). |
| **Alif Al Ahad** | `@alifalahad` | Pure `BigDecimal` grading engine & item statistics math (`#8`, >= 90% JaCoCo), Idempotent grading & regrade service (`#16`), Submissions review & manual grading API/UI (`#21`, `#29`), Result publication, dense ranking & `StudentResultProtectionProxy` (`#22`, `#34`), JaCoCo 70%/90% CI gate (`#24`), Exam analytics facade & Chart.js dashboards (`#27`, `#38`), CSV & OpenPDF result exports via Bridge + Adapter (`#42`), E2E grading/results/notifications (`#49`), Attempt activity signal telemetry & teacher timeline (`#51`). |
| **Mehedi** | `@mehedii-13` | Design system shell, Thymeleaf layout fragments, Tailwind tokens & error pages (`#10`), Login/Register/Auth UI (`#14`), Subjects/Topics/Tags API & UI (`#15`), Notification API, listeners & HTMX bell/announcements UI (`#18`, `#36`), Question Bank UI & live Markdown preview (`#25`), Exam list/oversight & 4-step Creation Wizard UI (`#28`, `#33`), Admin User Admin & Profile API/UI (`#37`), Role Dashboards (`#44`), Append-only Audit Log API/UI (`#45`), Bulk CSV Question Import/Export (`#46`), E2E Admin/Teacher/Accessibility/RBAC tests (`#48`), User Manual, Retrospective & `README.md`. |

---

## 3. Key Engineering Challenges & Solutions

1. **Zero-Node Pure Java Stack with Rich SSR Interactivity:**
   - *Challenge:* Delivering responsive dashboards, live question previews, notification popovers, and distraction-free exam taking without introducing a separate React/Node build chain.
   - *Solution:* Spring Boot 4.1.3 + Thymeleaf fragments combined with lightweight HTMX partial swaps (`/notifications/bell`, `/teacher/subjects/{id}/topics-fragment`, `/teacher/exams/{id}/wizard/question-picker`) and focused vanilla JS modules (`exam-taking.js`, `question-editor.js`, `analytics-charts.js`, `grading.js`).
2. **Dual-Chain Security (Stateless REST API + Browser Cookies & CSRF):**
   - *Challenge:* Supporting both `Authorization: Bearer` REST clients and browser SSR logins cleanly under one Spring Security setup.
   - *Solution:* Two ordered `SecurityFilterChain` beans (`@Order(1)` for `/api/**` returning ProblemDetails JSON, `@Order(2)` for browser HTML redirecting to `/login` or `/403`), bridged by `CookieOrHeaderBearerTokenResolver` and `CookieCsrfTokenRepository.withHttpOnlyFalse()`.
3. **Resilient Attempt Autosave Under Poor Network & Deadline Races:**
   - *Challenge:* Preventing stale retried network requests from overwriting newer student answers, and avoiding race conditions between manual submit and timer expiration.
   - *Solution:* Client-assigned monotonic `clientSeq` checked atomically in `AttemptAnswerBatchApplier`, `localStorage` offline queue flushing on reconnect/reload, and transactional finalization (`AttemptFinalizer` + `AttemptDeadlineSweeper`).
4. **Immutable Exam Integrity & Answer-Key Confidentiality:**
   - *Challenge:* Editing questions in the question bank or accidentally exposing grading keys in SSR HTML must never compromise live or graded exams.
   - *Solution:* Frozen JSON snapshots (`QuestionSnapshotFactory` + `PublishedExamPaperFlyweight`) taken on exam publication, strict DTO projection excluding answer keys during `IN_PROGRESS`, and `StudentResultProtectionProxy` enforcing `PENDING_MANUAL` / `SCORE_ONLY` / `FULL_BREAKDOWN` visibility gates.
5. **Parallel Merge Hygiene & CI Formatting Discipline:**
   - *Challenge:* Rapid multi-developer merges across `backend/` risk formatting drift and merge conflicts.
   - *Solution:* Strict file-ownership boundaries by package/template directory, Spotless (`palantir-java-format`) checks in CI, and targeted `@Tag("e2e")` HtmlUnit + `HttpClient` tests separated cleanly from Surefire/Failsafe default runs.

---

## 4. Reflection & Future Roadmap

### What Went Well
- Early contract freeze (`V1`–`V6` migrations, shared exception/pagination primitives, and ownership matrix) allowed 38 PRs to merge with minimal cross-developer conflicts.
- Separating E2E suites per owner (`AdminTeacherFlowE2EIT`, `SecurityAccessE2EIT`, `AttemptFlowE2EIT`, `GradingResultsE2EIT`) enabled parallel wave delivery.

### What Could Be Improved
- Running Spotless formatting locally via pre-commit hooks or local JDK 21 checks prevents avoidable CI formatting round-trips.
- Extracting shared wizard/table form patterns earlier would further trim Thymeleaf template boilerplate.

### Future Roadmap
- Live WebSocket / SSE push notifications for real-time exam announcements and countdown extension broadcasts.
- LaTeX math typesetting (`KaTeX`) inside the question editor and student exam canvas.
- Question bank sharing across departments and scheduled randomized question-pool draws per attempt.

