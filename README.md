# ExamForge

> **Pure-Java Online Examination Platform** — Server-enforced timing, immutable question snapshots, idempotent autosave & submission, deterministic `BigDecimal` grading, rich analytics, and role-based workflows.
> Java 21 · Spring Boot 4.1.3 · Thymeleaf SSR · Tailwind CSS · HTMX · PostgreSQL 17 · Docker · Prometheus & Grafana

[![CI](https://github.com/mdsulaimanshakil/ExamForge/actions/workflows/ci.yml/badge.svg?branch=develop)](https://github.com/mdsulaimanshakil/ExamForge/actions/workflows/ci.yml)

---

## 1. Overview, Team & Deployment URLs

ExamForge is a single deployable pure-Java Spring Boot 4.1.3 application serving both server-rendered **Thymeleaf + HTMX + Tailwind CSS** web interfaces and a versioned **JSON REST API (`/api/v1/**`)** backed by **PostgreSQL 17** and **Flyway** (`V1`–`V7`).

### Team Members

| Developer | GitHub | Primary Responsibilities |
|---|---|---|
| **Md. Sulaiman** | [@mdsulaimanshakil](https://github.com/mdsulaimanshakil) | Core architecture, Flyway schema, dual-chain JWT/cookie security, Question/Exam REST APIs, Attempt engine, Exam-taking UI, DevOps, CI/CD, E2E attempt flows |
| **Alif Al Ahad** | [@alifalahad](https://github.com/alifalahad) | Pure `BigDecimal` grading engine (>= 90% coverage), manual grading, result publication & proxy gating, Chart.js analytics, CSV/PDF exports, activity telemetry, E2E grading flows |
| **Mehedi** | [@mehedii-13](https://github.com/mehedii-13) | Thymeleaf design system shell, auth/taxonomy/question-bank/wizard UIs, bulk CSV import/export, notifications bell, admin user management, audit log, dashboards, E2E admin/security flows, documentation |

### Deployment Targets

| Environment | Platform | URL / Entry Point | Configuration |
|---|---|---|---|
| **Primary Deployment** | **Render** (Docker Web Service + Managed PostgreSQL) | [`https://examforge-7mk4.onrender.com`](https://examforge-7mk4.onrender.com) ([readiness](https://examforge-7mk4.onrender.com/api/actuator/health/readiness)) | [`render.yaml`](render.yaml) |
| **2nd Deployment Platform** | **Railway** (Root `Dockerfile` + `railway.toml` + Managed PostgreSQL) | [`https://examforge-production-592e1533.up.railway.app`](https://examforge-production-592e1533.up.railway.app) ([readiness](https://examforge-production-592e1533.up.railway.app/api/actuator/health/readiness)) | [`Dockerfile`](Dockerfile), [`railway.toml`](railway.toml) |
| **Optional VPS Stack** | **Docker + Caddy VPS** (GHCR container + PostgreSQL 17 + automatic Let's Encrypt TLS) | Configured via GitHub `vars.APP_BASE_URL` | [`deploy/docker-compose.prod.yml`](deploy/docker-compose.prod.yml) |
| **Local Full Stack** | **Docker Compose** (App + PostgreSQL + Prometheus + Grafana) | `http://localhost:8080` (App), `:9090` (Prometheus), `:3000` (Grafana) | [`docker-compose.yml`](docker-compose.yml) |

---

## 2. System Architecture

```mermaid
flowchart TB
    Browser["Web Browser (Thymeleaf SSR + HTMX + Vanilla JS)"]
    ApiClient["REST / OpenAPI Client (Bearer JWT)"]
    Proxy["Reverse Proxy / TLS (Caddy or Render Edge)"]

    subgraph SpringBoot["ExamForge Spring Boot 4.1.3 (Java 21)"]
        ApiChain["@Order(1) API FilterChain (/api/** stateless JWT)"]
        WebChain["@Order(2) Web FilterChain (Cookies + CSRF + Silent Refresh)"]
        Controllers["Web & REST Controllers"]
        Domain["Domain Services, Grading Engine & GoF Patterns"]
        Sweeper["Scheduled Deadline Sweeper & Event Listeners"]
        Actuator["Actuator & Micrometer (/api/actuator/prometheus)"]
    end

    Postgres[("PostgreSQL 17 (Flyway V1-V7)")]
    Prom["Prometheus (:9090)"]
    Grafana["Grafana Dashboards (:3000)"]

    Browser --> Proxy
    ApiClient --> Proxy
    Proxy --> ApiChain
    Proxy --> WebChain
    ApiChain --> Controllers
    WebChain --> Controllers
    Controllers --> Domain
    Sweeper --> Domain
    Domain --> Postgres
    Prom -->|Scrapes| Actuator
    Grafana -->|Queries| Prom
```

---

## 3. Database Schema (ER Diagram)

Schema managed strictly via Flyway migrations (`V1__identity.sql` through `V7__attempt_activity_events.sql`):

```mermaid
erDiagram
    users ||--o{ refresh_tokens : holds
    users ||--o{ subjects : creates
    users ||--o{ questions : authors
    users ||--o{ exams : authors
    users ||--o{ exam_attempts : takes
    users ||--o{ notifications : receives
    users ||--o{ audit_logs : performs

    subjects ||--o{ topics : contains
    subjects ||--o{ questions : categorizes
    topics ||--o{ questions : scopes
    subjects ||--o{ exams : belongs_to

    questions ||--o{ question_options : defines
    questions ||--o{ question_tags : tagged_with
    tags ||--o{ question_tags : labels

    exams ||--o{ exam_questions : includes
    questions ||--o{ exam_questions : referenced_by
    exams ||--o{ exam_attempts : receives
    exams ||--o{ notification_dispatches : schedules

    exam_attempts ||--o{ attempt_answers : stores
    exam_questions ||--o{ attempt_answers : answered_in
    exam_attempts ||--o{ attempt_events : records
    exam_attempts ||--o{ attempt_activity_events : tracks_signals
```

---

## 4. GoF Design Patterns Catalog

ExamForge implements all **6 mandatory course GoF patterns** plus **6 additional GoF patterns**:

### Mandatory Patterns (6)

| Pattern | Implementation Class(es) | Source File Path | Role in ExamForge |
|---|---|---|---|
| **Singleton** | `ExamRulesRegistry` | `backend/src/main/java/com/examforge/exam/ExamRulesRegistry.java` | Central Spring-managed registry of validated exam durations, attempt caps, and scoring policy defaults |
| **Factory** | `NotificationFactory`<br>`QuestionSnapshotFactory`<br>`ReportRendererFactory` | `backend/src/main/java/com/examforge/notification/factory/NotificationFactory.java`<br>`backend/src/main/java/com/examforge/exam/snapshot/QuestionSnapshotFactory.java`<br>`backend/src/main/java/com/examforge/result/export/bridge/ReportRendererFactory.java` | Creates typed notifications, immutable question snapshots on exam publish, and CSV/PDF renderers |
| **Adapter** | `CookieOrHeaderBearerTokenResolver`<br>`CommonsCsvWriterAdapter`<br>`OpenPdfDocumentAdapter`<br>`SnapshotGradingAdapter` | `backend/src/main/java/com/examforge/security/CookieOrHeaderBearerTokenResolver.java`<br>`backend/src/main/java/com/examforge/result/export/adapter/CommonsCsvWriterAdapter.java`<br>`backend/src/main/java/com/examforge/result/export/adapter/OpenPdfDocumentAdapter.java`<br>`backend/src/main/java/com/examforge/grading/engine/SnapshotGradingAdapter.java` | Bridges HTTP cookies to Bearer JWT tokens, adapts Apache Commons CSV & OpenPDF behind `TabularReportWriter`, and adapts frozen snapshots to `GradingCalculator` |
| **Proxy** | `StudentResultProtectionProxy` | `backend/src/main/java/com/examforge/result/service/StudentResultProtectionProxy.java` | Enforces ownership and `SCORE_ONLY` / `FULL_BREAKDOWN` / unpublished gating before exposing results |
| **Flyweight** | `QuestionSnapshotFlyweightCache`<br>`PublishedExamPaperFlyweight` | `backend/src/main/java/com/examforge/attempt/flyweight/QuestionSnapshotFlyweightCache.java`<br>`backend/src/main/java/com/examforge/attempt/flyweight/PublishedExamPaperFlyweight.java` | Shares immutable published exam question paper snapshots across concurrent student attempts in memory |
| **Bridge** | `ExamResultReport` (`SummaryResultReport`, `DetailedResultReport`) <-> `ReportFormatRenderer` (`CsvReportRenderer`, `PdfReportRenderer`) | `backend/src/main/java/com/examforge/result/export/bridge/` | Decouples report abstraction hierarchy (summary vs. detailed) from export format renderer (CSV vs. PDF) |

### Bonus Patterns (6)

| Pattern | Implementation Class(es) | Source File Path | Role in ExamForge |
|---|---|---|---|
| **Strategy** | `ShuffleStrategy` (`DeterministicSeedShuffleStrategy`, `NoOpShuffleStrategy`) | `backend/src/main/java/com/examforge/attempt/shuffle/` | Pluggable deterministic per-attempt or non-shuffled question/option ordering |
| **Observer** | `NotificationEventListener`<br>`AuditEventListener` | `backend/src/main/java/com/examforge/notification/listener/NotificationEventListener.java`<br>`backend/src/main/java/com/examforge/audit/listener/AuditEventListener.java` | Reacts asynchronously/transactionally to domain events for notifications and audit logging |
| **State** | `ExamStatus`, `AttemptStatus`, `GradingStatus` + server lifecycle guards | `backend/src/main/java/com/examforge/exam/ExamStatus.java`<br>`backend/src/main/java/com/examforge/attempt/AttemptStatus.java`<br>`backend/src/main/java/com/examforge/attempt/service/AttemptFinalizer.java` | Enforces legal exam (`DRAFT` -> `PUBLISHED` -> `CANCELLED`/`ARCHIVED`) and attempt (`IN_PROGRESS` -> `SUBMITTED`/`AUTO_SUBMITTED` -> `GRADED`) transitions |
| **Chain of Responsibility** | Ordered `SecurityFilterChain`s + `RequestIdFilter`, `MdcUserIdFilter`, `WebJwtSilentRefreshFilter` | `backend/src/main/java/com/examforge/security/SecurityConfig.java`<br>`backend/src/main/java/com/examforge/common/web/RequestIdFilter.java` | Sequential request correlation, JWT extraction/refresh, authentication, and authorization handling |
| **Facade** | `AnalyticsService`, `ResultExportService` | `backend/src/main/java/com/examforge/analytics/service/AnalyticsService.java`<br>`backend/src/main/java/com/examforge/result/export/ResultExportService.java` | Coordinates repositories, statistics math, protection rules, and export bridges behind a single entry point |
| **Template Method** | `AbstractCsvProcessor` -> `QuestionCsvService` | `backend/src/main/java/com/examforge/question/importexport/AbstractCsvProcessor.java`<br>`backend/src/main/java/com/examforge/question/importexport/QuestionCsvService.java` | Defines shared file-size/CSV parsing/header validation skeleton while subclasses process domain rows |

---

## 5. REST API Endpoints

OpenAPI / Swagger UI (when `SWAGGER_ENABLED=true`): `http://localhost:8080/api/swagger-ui.html` (OpenAPI spec at `/api/v3/api-docs`).

| Module | Method & Path | Access | Purpose |
|---|---|---|---|
| **Auth** | `POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh`, `POST /api/v1/auth/logout`, `GET /api/v1/auth/me` | Public / Auth | Registration, JWT pair issuance & rotation, logout, session identity |
| **Admin Users** | `GET /api/v1/admin/users`, `POST /api/v1/admin/users`, `PATCH /api/v1/admin/users/{id}/role`, `PATCH /api/v1/admin/users/{id}/status`, `POST /api/v1/admin/users/{id}/reset-password` | `ADMIN` | Search/create users, assign roles, disable/enable, reset temp password |
| **Profile** | `GET /api/v1/profile`, `PATCH\|PUT /api/v1/profile`, `POST /api/v1/profile/change-password` | Authenticated | View/update profile fields and change own password |
| **Audit Logs** | `GET /api/v1/admin/audit-logs` | `ADMIN` | Query append-only audit trail by actor, action, entity type, UTC window |
| **Taxonomy** | `GET\|POST /api/v1/subjects`, `PUT\|DELETE /api/v1/subjects/{id}`, `GET\|POST /api/v1/subjects/{id}/topics`, `PUT\|DELETE /api/v1/topics/{id}`, `GET\|POST /api/v1/tags` | `TEACHER` / `ADMIN` | Manage curriculum subjects, topics, and question tags |
| **Questions** | `GET\|POST /api/v1/questions`, `GET\|PUT\|DELETE /api/v1/questions/{id}`, `POST /api/v1/questions/{id}/restore`, `POST /api/v1/questions/{id}/duplicate` | `TEACHER` / `ADMIN` | Question bank CRUD, search, soft-delete/restore, duplicate |
| **CSV Import/Export** | `GET /api/v1/questions/import/template`, `POST /api/v1/questions/import`, `GET /api/v1/questions/export` | `TEACHER` / `ADMIN` | CSV template, dry-run/atomic bulk import, formula-safe CSV export |
| **Exams** | `GET\|POST /api/v1/exams`, `GET\|PUT\|DELETE /api/v1/exams/{id}`, `PUT /api/v1/exams/{id}/questions`, `POST /api/v1/exams/{id}/{publish,cancel,archive,duplicate}` | `TEACHER` / `ADMIN` | Exam authoring, schedule/rules, question assignment, lifecycle |
| **Student Attempts** | `GET /api/v1/student/exams`, `GET /api/v1/student/exams/{examId}`, `POST /api/v1/student/exams/{examId}/attempts`, `GET /api/v1/attempts/{attemptId}`, `PUT /api/v1/attempts/{attemptId}/answers`, `POST /api/v1/attempts/{attemptId}/submit` | `STUDENT` | Browse published catalog, start/resume attempt, autosave (`clientSeq`), submit |
| **Activity Signals** | `POST /api/v1/attempts/{attemptId}/events` (`STUDENT`), `GET /api/v1/attempts/{attemptId}/events` (`TEACHER` / `ADMIN`) | Role-scoped | Rate-capped focus/visibility telemetry & teacher review timeline |
| **Grading & Results** | `GET /api/v1/exams/{examId}/submissions`, `GET /api/v1/attempts/{attemptId}/review`, `PUT /api/v1/attempts/{attemptId}/manual-grades`, `POST /api/v1/attempts/{attemptId}/finalize`, `GET /api/v1/exams/{examId}/results/summary`, `POST /api/v1/exams/{examId}/results/publish`, `PUT /api/v1/exams/{examId}/questions/{examQuestionId}/answer-key`, `POST /api/v1/exams/{examId}/regrade`, `GET /api/v1/exams/{examId}/results/export`, `GET /api/v1/student/results`, `GET /api/v1/student/results/{attemptId}` | Teacher / Student | Manual grading, finalization, publication & dense rank, regrade, CSV/PDF export, student results |
| **Analytics & Dashboards** | `GET /api/v1/analytics/exams/{examId}/{summary,score-distribution,questions,top-performers}`, `GET /api/v1/analytics/students/{me,studentId}/performance`, `GET /api/v1/dashboard/{admin,teacher,student}` | Role-scoped | Exam metrics, item difficulty/discrimination, student trend, dashboards |
| **Notifications** | `GET /api/v1/notifications`, `GET /api/v1/notifications/unread-count`, `PATCH /api/v1/notifications/{id}/read`, `POST /api/v1/notifications/read-all`, `POST /api/v1/exams/{examId}/announcements` | Authenticated / Teacher | Notification center feed, unread counter, read receipts, exam announcements |

---

## 6. Run & Verification Instructions

### 6.1 Full Docker Compose Stack (App + PostgreSQL + Prometheus + Grafana)
```bash
cp .env.example .env
docker compose up --build
```
- **ExamForge App:** `http://localhost:8080`
- **Prometheus:** `http://localhost:9090` (scrapes `/api/actuator/prometheus`)
- **Grafana:** `http://localhost:3000` (auto-provisioned `examforge-overview.json` dashboard)

### 6.2 Local Development Mode (Maven + Dev Postgres)
```bash
docker compose -f docker-compose.dev.yml up -d
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev,demo
```
- **Swagger UI:** `http://localhost:8080/api/swagger-ui.html`
- **Demo Accounts:** See [`deliverables/04-user-manual.md`](deliverables/04-user-manual.md) or [`backend/src/main/resources/db/seed/SEED-FILES.txt`](backend/src/main/resources/db/seed/SEED-FILES.txt).

### 6.3 Verification & E2E Test Suite
```bash
# Spotless check, unit tests, PostgreSQL Testcontainers *IT, and JaCoCo gates (70% overall / 90% grading engine)
cd backend && ./mvnw -B -ntp spotless:check verify

# Full black-box Java @Tag("e2e") suite against live Compose stack
docker compose -f deploy/docker-compose.e2e.yml up -d --build --wait
cd backend && ./mvnw -B -ntp failsafe:integration-test failsafe:verify -Dgroups=e2e -Dtest.excluded.groups=none
docker compose -f deploy/docker-compose.e2e.yml down -v
```

### 6.4 Environment Variables Reference ([`.env.example`](.env.example) & [`deploy/.env.example`](deploy/.env.example))

| Variable | Default / Example | Required | Purpose |
|---|---|---|---|
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | `examforge` / `examforge` / strong secret | Yes | PostgreSQL container database credentials |
| `SPRING_PROFILES_ACTIVE` | `prod,demo` (use `prod` for real exams) | Yes | Controls prod security settings and optional demo seeding |
| `JWT_SECRET` | >= 32-byte random secret | Yes | HMAC/JWT signing secret |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | `admin@examforge.local` / strong secret | Yes | Bootstraps initial `ADMIN` account on startup |
| `COOKIE_SECURE` | `true` (HTTPS) / `false` (HTTP localhost) | Yes | Controls `Secure` flag on JWT/XSRF cookies |
| `SWAGGER_ENABLED` | `false` (`true` for dev/demo) | No | Enables `/api/swagger-ui.html` |
| `GRAFANA_ADMIN_USER`, `GRAFANA_ADMIN_PASSWORD` | `admin` / strong secret | Compose | Grafana UI login for local monitoring stack |
| `APP_TAG`, `APP_DOMAIN`, `APP_BASE_URL`, `CORS_ALLOWED_ORIGINS` | `v0.9.0-rc.1` / `https://...` | Prod VPS | Caddy domain TLS & CORS configuration in `deploy/docker-compose.prod.yml` |

---

## 7. CI/CD Pipeline & GitFlow Governance

ExamForge follows **GitFlow** (`main` <- `develop` <- `feature/*`, `test/*`, `docs/*`, `bugfix/*`):

- **`develop` Branch Protection:** Requires `pr-title` (Conventional Commits lint), `backend` (Spotless + unit + Testcontainers `*IT` + JaCoCo >= 70% overall / >= 90% grading engine), and `docker-build` (multi-stage Dockerfile build + Compose config check + live `deploy/scripts/smoke.sh`).
- **`main` Branch Protection:** Enforces all `develop` checks **plus** `e2e` (boots `deploy/docker-compose.e2e.yml` and runs all Java `@Tag("e2e")` HtmlUnit + HTTP end-to-end tests against port `8080`).
- **Release & Security Workflows:**
  - `.github/workflows/ci.yml`: Runs CI checks on PRs/pushes and automatically triggers `deploy-render` on pushes to `main` when `vars.RENDER_DEPLOY_ENABLED == 'true'`.
  - `.github/workflows/release.yml`: On `v*` tag push (or manual `workflow_dispatch` rollback), builds & pushes immutable images to GHCR (`ghcr.io/<owner>/examforge:<tag>`), creates a GitHub Release, and rolls out over SSH when `vars.DEPLOY_ENABLED == 'true'`.
  - `.github/workflows/codeql.yml`: Automated Java CodeQL static analysis on pushes/PRs to `develop` and `main`.

---

## 8. Dual-Platform Deployment Documentation (+5 Bonus)

ExamForge ships ready-to-run infrastructure configs for two independent deployment platforms without altering application code:

### Platform 1 (Primary): Render (`render.yaml` + CI Deploy Hook)
- **Live URL:** [`https://examforge-7mk4.onrender.com`](https://examforge-7mk4.onrender.com)
1. Blueprint [`render.yaml`](render.yaml) provisions:
   - Free managed PostgreSQL database (`examforge-db`) injecting `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`.
   - Docker-based Web Service (`examforge`) built from `./backend/Dockerfile` with `SPRING_PROFILES_ACTIVE=prod,demo`, auto-generated `JWT_SECRET` & `ADMIN_PASSWORD`, `COOKIE_SECURE=true`, and readiness healthcheck `/api/actuator/health/readiness`.
2. In GitHub Repository Settings, configure:
   - Secret `RENDER_DEPLOY_HOOK_URL` (Render service Deploy Hook URL).
   - Variable `RENDER_DEPLOY_ENABLED=true` and `RENDER_APP_URL=https://examforge-7mk4.onrender.com`.
3. Every merge to `main` automatically invokes Render's Deploy Hook via `deploy-render` in [`.github/workflows/ci.yml`](.github/workflows/ci.yml) and polls `/api/actuator/health/readiness` until `UP`.

### Platform 2 (Secondary): Railway ([`Dockerfile`](Dockerfile) + [`railway.toml`](railway.toml))
- **Live URL:** [`https://examforge-production-592e1533.up.railway.app`](https://examforge-production-592e1533.up.railway.app)
1. Builds from the repository-root multi-stage [`Dockerfile`](Dockerfile) (Java 21 build + `eclipse-temurin:21-jre` non-root runtime) with [`railway.toml`](railway.toml) configured for `/api/actuator/health/readiness` (`healthcheckTimeout = 300`, `ON_FAILURE` restart policy).
2. [`CloudPlatformEnvironmentPostProcessor`](backend/src/main/java/com/examforge/common/config/CloudPlatformEnvironmentPostProcessor.java) automatically translates Railway's `DATABASE_URL` and `RAILWAY_PUBLIC_DOMAIN` (plus `PG*` variables in [`application-prod.yml`](backend/src/main/resources/application-prod.yml)) into Spring datasource and CORS origin properties without changing core application code.

### Optional Self-Hosted Platform: Docker Compose + Caddy HTTPS on Linux VPS (`deploy/`)
1. Copy [`deploy/.env.example`](deploy/.env.example) to `/opt/examforge/.env` along with [`deploy/docker-compose.prod.yml`](deploy/docker-compose.prod.yml) and [`deploy/Caddyfile`](deploy/Caddyfile).
2. Set `APP_DOMAIN` / `APP_BASE_URL` (e.g., `<vm-ip>.sslip.io` or custom domain); Caddy automatically provisions and renews Let's Encrypt TLS certificates in front of the `app:8080` container.
3. Configure GitHub secrets (`DEPLOY_HOST`, `DEPLOY_USER`, `DEPLOY_SSH_KEY`) and repository variables (`DEPLOY_ENABLED=true`, `APP_BASE_URL`) so pushing a Git tag (`git tag -a v1.0.0 ... && git push origin v1.0.0`) publishes to GHCR, deploys via `release.yml`, and verifies readiness via `curl` / `deploy/scripts/smoke.sh`.
4. **Zero-Downtime Rollback Drill (`CICD-16`):** Trigger **Actions -> Release -> Run workflow** with a prior `v*` tag to redeploy that exact GHCR digest cleanly.

---

## 9. SE Lab Deliverables

- [Architecture, Design Patterns, API & Deployment Report](deliverables/01-architecture-and-deployment.md)
- [Testing, JaCoCo Coverage, Grading Math & Security Report](deliverables/03-test-and-security-report.md)
- [User Manual & Role-by-Role UI Guide](deliverables/04-user-manual.md)
- [Sprint Retrospective & Contribution Summary](deliverables/05-sprint-retrospective.md)
- [Contributing & Conventional Commits Guide](CONTRIBUTING.md)
