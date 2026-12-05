# ExamForge — System Architecture, GoF Design Patterns & DevOps Runbook

> **Architecture Stack:** Pure Java 21 · Spring Boot 4.1.3 · Spring Security 7 · Thymeleaf SSR · Tailwind CSS · HTMX 2 · Chart.js 4 · PostgreSQL 17 · Flyway · Apache Commons CSV · OpenPDF · Micrometer/Prometheus · Grafana · Caddy 2
>
> **Primary Owner:** Md. Sulaiman (`@mdsulaimanshakil`) · **Repository:** `mdsulaimanshakil/ExamForge`

---

## 1. High-Level System Architecture

ExamForge is architected as a **pure-Java modular monolith** packaged into a single Spring Boot OCI container (`backend/Dockerfile`). Rather than splitting across a separate Node/React SPA and backend API, Spring Boot 4.1.3 serves both:

1. **Server-Side Rendered Web UI (`/**`)** via Thymeleaf templates, Tailwind CSS utility tokens, progressive-enhancement HTMX fragments (notification bell polling, topic panels, inline actions), and lightweight vanilla JS modules (`exam-taking.js`, `analytics-charts.js`, `question-editor.js`, `exam-wizard.js`).
2. **Versioned JSON & Binary REST API (`/api/v1/**`)** documented with SpringDoc OpenAPI 3 (`/api/swagger-ui.html`, `/api/v3/api-docs`), returning strict RFC 9457 `ProblemDetail` payloads (`GlobalExceptionHandler`) and exporting CSV/PDF result packages.

```mermaid
flowchart LR
    Client["Browser (Thymeleaf + HTMX + JS) / REST Client"]
    Proxy["Caddy 2 Reverse Proxy (TLS 443, HSTS, Security Headers, Blocks /api/actuator/prometheus)"]
    subgraph App["Single Container: examforge (Java 21 + Spring Boot 4.1.3, port 8080)"]
        direction TB
        Filters["RequestIdFilter -> Dual Spring Security 7 Chains (/api/** & /**) -> WebJwtSilentRefreshFilter -> MdcUserIdFilter"]
        WebControllers["Web Controllers (Auth, Dashboard, Subject, Question, Exam, StudentExam, Attempt, Grading, Result, Analytics, Notification, Audit)"]
        RestControllers["REST Controllers (/api/v1/** + OpenAPI + /api/actuator/**)"]
        CoreModules["Modular Domain Services: auth, user, subject, question, exam, attempt, grading, result, analytics, notification, audit"]
        Scheduler["Spring Virtual Threads & Schedulers: AttemptDeadlineSweeper (15s), ExamReminderScheduler (5m)"]
        Filters --> WebControllers
        Filters --> RestControllers
        WebControllers --> CoreModules
        RestControllers --> CoreModules
        Scheduler --> CoreModules
    end
    DB["PostgreSQL 17 (Flyway V1-V7 Schema, JSONB Snapshots, Row Locks)"]
    Prom["Prometheus (Scrapes /api/actuator/prometheus every 5s)"]
    Grafana["Grafana OSS (Provisioned ExamForge Dashboard :3000)"]

    Client -->|"HTTPS :443"| Proxy
    Proxy -->|"HTTP :8080"| Filters
    CoreModules -->|"HikariCP + JPA/Hibernate validate"| DB
    Prom -->|"Internal Docker Network"| RestControllers
    Grafana -->|"PromQL"| Prom
```

### 1.1 Modular Package Structure (`backend/src/main/java/com/examforge/`)

| Package | Responsibility | Key Entry Points |
|---|---|---|
| `security` & `auth` | Dual Security chains, HS256 JWT mint/validate, `ef_access` / `ef_refresh` rotation, Admin bootstrap | `SecurityConfig`, `JwtTokenService`, `CookieOrHeaderBearerTokenResolver`, `WebJwtSilentRefreshFilter` |
| `user` & `subject` | Users/profiles, admin management, subjects/topics/tags taxonomy | `AdminUserService`, `ProfileService`, `TaxonomyService` |
| `question` | Multi-type question bank (`MCQ`, `MULTI_SELECT`, `NUMERIC`, `SHORT_ANSWER`), bulk CSV import/export | `QuestionService`, `QuestionValidator`, `AbstractCsvProcessor`, `QuestionCsvService` |
| `exam` | Exam drafts, `QuestionSnapshot` freeze on publish, lifecycle state transitions, access policy | `ExamService`, `ExamRulesRegistry`, `QuestionSnapshotFactory`, `ExamAvailabilityCalculator` |
| `attempt` | Attempt start/resume, deterministic shuffle, `FOR SHARE` autosave, `FOR UPDATE` finalizer, deadline sweeper, activity telemetry | `AttemptStartService`, `AttemptAnswerService`, `AttemptFinalizer`, `AttemptDeadlineSweeper`, `AttemptActivityController` |
| `grading` | Pure `BigDecimal` (scale 2) objective grading engine, partial credit, negative marking | `GradingServiceImpl`, `GradingCalculator`, `SnapshotGradingAdapter`, `ScoringRules` |
| `result` | Short-answer manual grading, result publication, answer-key correction + regrade, student proxy, CSV/PDF export | `ManualGradingService`, `ResultPublicationService`, `StudentResultProtectionProxy`, `ResultExportService` |
| `analytics` | Psychometric item analysis (`p`-value, discrimination index `D`), score histograms, role dashboards | `AnalyticsService`, `AnalyticsCalculator` |
| `notification` | Domain-event notification persistence & reminder scheduler | `NotificationFactory`, `NotificationEventListener`, `ExamReminderScheduler` |
| `audit` | Append-only sanitized audit log across auth, taxonomy, exam, attempt & grading actions | `AuditActions`, `AuditEventListener`, `AuditLogService` |
| `web` | Thymeleaf SSR view controllers & HTMX fragment endpoints | `AuthWebController`, `DashboardWebController`, `AttemptWebController`, `GradingWebController` |
| `common` | Clock, CORS, OpenAPI, Markdown sanitizer, `RequestIdFilter`, RFC 9457 exception handling, domain events | `OpenApiConfig`, `GlobalExceptionHandler`, `MarkdownService`, `ClockConfig` |

---

## 2. GoF Design Pattern Catalog (6 Required + 6 Bonus)

ExamForge explicitly applies **12 Gang of Four (GoF) design patterns**: all **6 course-required patterns** plus **6 architectural bonus patterns**. Every pattern lives in production code and is backed by dedicated unit/integration tests.

### 2.1 Master Pattern Inventory

| # | Pattern | Type | Tier | Java Implementation Classes (`backend/src/main/java/com/examforge/...`) | Automated Test Coverage |
|---|---|---|---|---|---|
| 1 | **Singleton** | Creational | **Required** | `exam/ExamRulesRegistry.java` | `exam/ExamRulesAndAvailabilityTest.java` |
| 2 | **Factory Method** | Creational | **Required** | `exam/snapshot/QuestionSnapshotFactory.java`, `notification/factory/NotificationFactory.java`, `result/export/bridge/ReportRendererFactory.java` | `exam/QuestionSnapshotFactoryTest.java`, `notification/NotificationEventListenerTest.java`, `result/export/ResultExportBridgeUnitTest.java` |
| 3 | **Adapter** | Structural | **Required** | `security/CookieOrHeaderBearerTokenResolver.java`, `result/export/adapter/CommonsCsvWriterAdapter.java`, `result/export/adapter/OpenPdfDocumentAdapter.java` *(+ `grading/engine/SnapshotGradingAdapter.java`)* | `security/SecurityChainIT.java`, `result/export/ResultExportBridgeUnitTest.java`, `grading/engine/SnapshotGradingAdapterTest.java` |
| 4 | **Protection Proxy** | Structural | **Required** | `result/service/StudentResultQuery.java`, `result/service/RealStudentResultQuery.java`, `result/service/StudentResultProtectionProxy.java` (`@Primary`) | `result/service/StudentResultProtectionProxyTest.java` |
| 5 | **Flyweight** | Structural | **Required** | `attempt/flyweight/QuestionSnapshotFlyweightCache.java`, `attempt/flyweight/PublishedExamPaperFlyweight.java` | `attempt/QuestionSnapshotFlyweightCacheTest.java` |
| 6 | **Bridge** | Structural | **Required** | `result/export/bridge/ExamResultReport.java` (`SummaryResultReport`, `DetailedResultReport`) ↔ `ReportFormatRenderer` (`CsvReportRenderer`, `PdfReportRenderer`) | `result/export/ResultExportBridgeUnitTest.java`, `result/export/ResultExportIT.java` |
| 7 | **Strategy** | Behavioral | Bonus | `attempt/shuffle/ShuffleStrategy.java` (`NoOpShuffleStrategy`, `DeterministicSeedShuffleStrategy`) | `attempt/ShuffleAndDeadlineTest.java` |
| 8 | **Observer** | Behavioral | Bonus | `notification/listener/NotificationEventListener.java`, `audit/listener/AuditEventListener.java` + `common/event/*` | `notification/NotificationEventListenerTest.java`, `audit/AuditLogIT.java` |
| 9 | **State** | Behavioral | Bonus | `exam/ExamStatus.java` (`ExamService`), `attempt/AttemptStatus.java` (`AttemptFinalizer`) | `exam/ExamPublishAndLifecycleIT.java`, `attempt/AttemptAutosaveAndSubmitIT.java` |
| 10 | **Chain of Responsibility** | Behavioral | Bonus | `security/SecurityConfig.java`, `common/web/RequestIdFilter.java`, `security/WebJwtSilentRefreshFilter.java`, `security/MdcUserIdFilter.java` | `security/SecurityChainIT.java`, `security/AccessControlMatrixIT.java` |
| 11 | **Facade** | Structural | Bonus | `analytics/service/AnalyticsService.java` | `analytics/service/AnalyticsServiceUnitTest.java`, `web/AnalyticsWebControllerIT.java` |
| 12 | **Template Method** | Behavioral | Bonus | `question/importexport/AbstractCsvProcessor.java` (`QuestionCsvService.java`); `support/AbstractIntegrationTest.java`, `e2e/AbstractE2ETest.java` | `question/importexport/QuestionImportExportIT.java` |

---

### 2.2 Creational & Structural Patterns (Required: Singleton, Factory, Flyweight)

```mermaid
classDiagram
    class ExamRulesRegistry {
        -ExamRulesRegistry()
        +getInstance()$ ExamRulesRegistry
        +validateDuration(durationMinutes, violations)
        +validateMaxAttempts(maxAttempts, violations)
        +validateNegativeRatio(ratio, violations)
    }

    class QuestionSnapshotFactory {
        +createFrom(Question source) QuestionSnapshot
    }
    class NotificationFactory {
        -Clock clock
        +forExamPublished(recipientId, event) Notification
        +forExamCancelled(recipientId, event) Notification
        +forSubmissionReceived(event) Notification
        +forGradingRequired(event) Notification
        +forResultsPublished(studentId, event) Notification
        +forReminder(recipientId, exam, kind, leadTime) Notification
        +forAnnouncement(recipientId, examId, examTitle, title, message) Notification
    }
    class QuestionSnapshotFlyweightCache {
        -int MAX_ENTRIES = 256
        -ConcurrentHashMap~String, PublishedExamPaperFlyweight~ cache
        +getOrLoad(Exam exam) PublishedExamPaperFlyweight
        +evict(Long examId) void
        +size() int
    }
    class PublishedExamPaperFlyweight {
        +Long examId
        +Instant publishedAt
        +Map~Long, QuestionSnapshot~ snapshotsByExamQuestionId
        +Map~Long, BigDecimal~ marksByExamQuestionId
    }

    QuestionSnapshotFlyweightCache --> PublishedExamPaperFlyweight : caches intrinsic exam paper
    QuestionSnapshotFactory ..> Exam : freezes snapshot at publish
```

1. **Singleton (`com.examforge.exam.ExamRulesRegistry`):** Uses the thread-safe **Bill Pugh initialization-on-demand holder idiom** (`private static final class Holder`) with a private constructor so exam rule bounds (`MIN_DURATION_MINUTES = 1`, `MAX_DURATION_MINUTES = 600`, `MIN_ATTEMPTS = 1`, `MAX_ATTEMPTS = 10`, negative mark ratio `0..1`, `MAX_AUTOSAVE_BATCH = 50`) stay consistent across exam creation/editing and attempt runtime checks without Spring container coupling.
2. **Factory Method (`QuestionSnapshotFactory`, `NotificationFactory`, `ReportRendererFactory`):**
   - `QuestionSnapshotFactory.createFrom(Question)` converts mutable JPA `Question` entities (switching on `MCQ`/`MULTI_SELECT`, `NUMERIC`, `SHORT_ANSWER`) into immutable `QuestionSnapshot` records stored inside `exam_questions.snapshot` (`JSONB`) when an exam transitions to `PUBLISHED`. Future edits or soft-deletes in the question bank never corrupt historical exams.
   - `NotificationFactory` constructs strongly typed `Notification` entities across six distinct domain triggers with sanitized metadata maps and injected `Clock` timestamps.
   - `ReportRendererFactory.forFormat(String)` resolves `"csv"` or `"pdf"` into the matching Bridge implementor (`CsvReportRenderer` or `PdfReportRenderer`) and raises `VALIDATION_FAILED` for unsupported formats.
3. **Flyweight (`QuestionSnapshotFlyweightCache` + `PublishedExamPaperFlyweight`):**
   - Concurrent students sitting the same exam need immutable question stems, options, and marks on every `PUT /answers` validation and `GET /take` load.
   - Instead of re-querying and deserializing `JSONB` snapshots from PostgreSQL per request, `QuestionSnapshotFlyweightCache` shares one immutable `PublishedExamPaperFlyweight` per `(examId + ":" + publishedAtEpochMilli)` across all student threads in a bounded `ConcurrentHashMap` (`MAX_ENTRIES = 256`).
   - Regrading/answer-key correction calls `evict(examId)` so corrected snapshots propagate immediately.

---

### 2.3 Structural Security & Export Patterns (Required: Protection Proxy, Bridge, Adapter)

```mermaid
classDiagram
    class StudentResultQuery {
        <<interface>>
        +listStudentResults(studentId, pageable) PageResponse~StudentResultRow~
        +getStudentResultDetail(attemptId, studentId) StudentResultDetail
    }
    class RealStudentResultQuery {
        +listStudentResults(studentId, pageable)
        +getStudentResultDetail(attemptId, studentId)
    }
    class StudentResultProtectionProxy {
        -RealStudentResultQuery realStudentResultQuery
        +listStudentResults(studentId, pageable)
        +getStudentResultDetail(attemptId, studentId)
    }
    StudentResultQuery <|.. RealStudentResultQuery
    StudentResultQuery <|.. StudentResultProtectionProxy
    StudentResultProtectionProxy --> RealStudentResultQuery : delegates after checks

    class ExamResultReport {
        <<abstract>>
        #ReportFormatRenderer renderer
        +generate(ExamExportData data)* byte[]
    }
    class SummaryResultReport {
        +generate(ExamExportData data) byte[]
    }
    class DetailedResultReport {
        +generate(ExamExportData data) byte[]
    }
    class ReportFormatRenderer {
        <<interface>>
        +contentType() String
        +fileExtension() String
        +newWriter() TabularReportWriter
    }
    class CsvReportRenderer
    class PdfReportRenderer
    class TabularReportWriter {
        <<interface>>
        +writeTitle(title, subtitle)
        +writeKpiSummary(kpis)
        +writeTable(headers, rows)
        +finish() byte[]
    }
    class CommonsCsvWriterAdapter
    class OpenPdfDocumentAdapter

    ExamResultReport <|-- SummaryResultReport
    ExamResultReport <|-- DetailedResultReport
    ExamResultReport o-- ReportFormatRenderer : bridges layout to format
    ReportFormatRenderer <|.. CsvReportRenderer
    ReportFormatRenderer <|.. PdfReportRenderer
    TabularReportWriter <|.. CommonsCsvWriterAdapter
    TabularReportWriter <|.. OpenPdfDocumentAdapter
    CsvReportRenderer ..> CommonsCsvWriterAdapter : creates
    PdfReportRenderer ..> OpenPdfDocumentAdapter : creates
```

4. **Protection Proxy (`StudentResultProtectionProxy` `@Primary` → `RealStudentResultQuery`):**
   - `StudentResultController` and `ResultWebController` depend solely on the `StudentResultQuery` interface.
   - `StudentResultProtectionProxy` intercepts every student result read and enforces three security invariants before delegating or transforming results:
     - **Ownership (`SEC-09`):** non-owners or missing IDs receive `404 RESOURCE_NOT_FOUND` (preventing ID enumeration).
     - **Publication Gate (`RES-07`):** unpublished rows in `listStudentResults` have scores/ranks masked (`null`); direct `getStudentResultDetail` throws `409 RESULTS_NOT_READY`.
     - **Visibility Redaction (`RES-08`):** when an exam has `ResultVisibility.SCORE_ONLY`, `correctAnswer` and `explanation` are stripped from every `QuestionResultItem` in memory.
5. **Bridge (`ExamResultReport` ↔ `ReportFormatRenderer`):**
   - Separates **report layout abstraction** (`SummaryResultReport` for executive KPI metrics vs. `DetailedResultReport` for full 14-column ranked candidate tables) from **output format implementation** (`CsvReportRenderer` vs. `PdfReportRenderer`). New report layouts or formats scale independently ($M + N$ classes instead of $M \times N$).
6. **Adapter (`CookieOrHeaderBearerTokenResolver`, `CommonsCsvWriterAdapter`, `OpenPdfDocumentAdapter`):**
   - `CookieOrHeaderBearerTokenResolver` implements Spring Security's `BearerTokenResolver`, adapting `DefaultBearerTokenResolver` (`Authorization: Bearer ...`) with fallback extraction from the `ef_access` HttpOnly cookie so both REST API clients and Thymeleaf/HTMX browser requests share one JWT authentication pipeline.
   - `CommonsCsvWriterAdapter` and `OpenPdfDocumentAdapter` implement the unified `TabularReportWriter` target interface, adapting Apache Commons CSV (`CSVPrinter` + UTF-8 BOM + **CWE-1236 formula neutralization** prefixing `'=`, `'+'`, `'-'`, `'@'`, `'\t'`, `'\r'` with `'`) and OpenPDF (`Document`, `PdfWriter`, landscape `PdfPTable`).

---

### 2.4 Behavioral & Facade Patterns (Bonus Patterns 7–12)

```mermaid
classDiagram
    class ShuffleStrategy {
        <<interface>>
        +order(List~T~ items, long seed) List~T~
    }
    class NoOpShuffleStrategy
    class DeterministicSeedShuffleStrategy
    ShuffleStrategy <|.. NoOpShuffleStrategy
    ShuffleStrategy <|.. DeterministicSeedShuffleStrategy

    class AbstractCsvProcessor~T~ {
        <<abstract>>
        +processUpload(file, headers, errors, rowCountOut) List~T~
        #validateAndProcessRow(record, rowNumber, errors)* T
        #validateUploadFile(file)
        #parseCsvRows(file, requiredHeaders)
    }
    class QuestionCsvService {
        +importCsv(file, dryRun, currentUser)
        +exportCsv(filter, currentUser)
        #validateAndProcessRow(record, rowNumber, errors)
    }
    AbstractCsvProcessor <|-- QuestionCsvService

    class AnalyticsService {
        +getAdminDashboard()
        +getTeacherDashboard(teacherId)
        +getStudentDashboard(studentId)
        +getExamSummary(examId, user)
        +getScoreDistribution(examId, bins, user)
        +getQuestionItemAnalysis(examId, user)
    }
```

7. **Strategy (`ShuffleStrategy`):** `StudentQuestionMapper` selects `DeterministicSeedShuffleStrategy` (using per-attempt `shuffle_seed` so page reloads preserve identical question/option order) or `NoOpShuffleStrategy` without conditional branching in attempt rendering.
8. **Observer (`NotificationEventListener` & `AuditEventListener`):** Both `@Component` listeners subscribe to `ExamPublishedEvent`, `ExamCancelledEvent`, `AttemptSubmittedEvent`, `AttemptsPendingReviewEvent`, `ResultsPublishedEvent`, and `AuditEvent` via `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` + `@Transactional(propagation = Propagation.REQUIRES_NEW)`. Notification/audit writes never roll back core exam/attempt transactions and never emit notifications for rolled-back transactions.
9. **State (`ExamStatus` & `AttemptStatus`):** `ExamService` enforces legal transitions (`DRAFT -> PUBLISHED -> ARCHIVED` / `PUBLISHED -> CANCELLED -> ARCHIVED`, blocking question/mark edits after `PUBLISHED`), while `AttemptFinalizer` enforces `IN_PROGRESS -> SUBMITTED / AUTO_SUBMITTED` under row lock (voiding `IN_PROGRESS -> VOIDED` on exam cancel).
10. **Chain of Responsibility (`SecurityConfig` & Servlet Filters):** `RequestIdFilter` populates request trace correlation; `@Order(1)` `/api/**` executes Bearer/cookie JWT parsing -> `MdcUserIdFilter` -> authorization -> `ProblemSecurityHandlers`; `@Order(2)` `/**` executes `WebJwtSilentRefreshFilter` -> `MdcUserIdFilter` -> CSRF verification -> authorization.
11. **Facade (`AnalyticsService`):** Hides joins across `AnalyticsQueryRepository`, `ExamAccessPolicy`, `AnalyticsCalculator`, `AuditLog`, and `Notification` behind coarse-grained methods (`getAdminDashboard()`, `getTeacherDashboard()`, `getStudentDashboard()`, `getExamSummary()`, `getScoreDistribution()`, `getQuestionItemAnalysis()`), consumed identically by `AnalyticsController`, `DashboardController`, `AnalyticsWebController`, and `DashboardWebController`.
12. **Template Method (`AbstractCsvProcessor<T>` + Test Harnesses):** `AbstractCsvProcessor.processUpload(...)` locks down invariant safety steps (<= 2 MB upload check, UTF-8 BOM handling, header verification, <= 500 row limit, formula neutralization) while delegating row parsing to `QuestionCsvService.validateAndProcessRow(...)`. Test infrastructure uses the same pattern via `AbstractIntegrationTest` and `AbstractE2ETest`.

---

## 3. Dual-Chain Security Architecture & Answer-Key Isolation

ExamForge uses **zero server `HttpSession` state** (`SessionCreationPolicy.STATELESS` on both filter chains) while delivering seamless cookie-authenticated SSR browsing and stateless Bearer token API access:

```mermaid
sequenceDiagram
    actor User as Browser / API Client
    participant Filters as SecurityFilterChain (@Order 1 /api/** or @Order 2 /**)
    participant Refresh as WebJwtSilentRefreshFilter
    participant Auth as AuthService & JwtTokenService
    participant Ctrl as Controller / Service

    User->>Filters: GET /student/exams (expired ef_access cookie, valid ef_refresh cookie)
    Filters->>Refresh: Run before UsernamePasswordAuthenticationFilter
    Refresh->>Auth: Validate & rotate refresh token family (SHA-256 hashed in DB)
    Auth-->>Refresh: New short-lived ef_access (15m) + rotated ef_refresh (7d, Strict HttpOnly)
    Refresh->>Refresh: Set SecurityContextHolder + Set-Cookie headers
    Refresh->>Ctrl: Continue request without forced re-login
    Ctrl-->>User: 200 OK (Thymeleaf HTML + XSRF-TOKEN cookie)

    User->>Filters: PUT /api/v1/attempts/{id}/answers (Bearer token or ef_access cookie)
    Filters->>Ctrl: CookieOrHeaderBearerTokenResolver extracts JWT -> OAuth2 Resource Server
    Ctrl-->>User: 200 SaveAck JSON (or 401/403 RFC 9457 ProblemDetail with traceId)
```

### Key Security Invariants
- **Cookie Security:** `ef_access` and `ef_refresh` are `HttpOnly`, `SameSite=Strict`, and `Secure=${COOKIE_SECURE:true}` behind reverse proxies (`server.forward-headers-strategy: framework`). `XSRF-TOKEN` uses `CookieCsrfTokenRepository.withHttpOnlyFalse()` for Thymeleaf HTML forms and HTMX/fetch requests.
- **Refresh Token Family Reuse Detection (`SEC-03..06`):** `refresh_tokens` stores SHA-256 token hashes (`token_hash`) with `family_id`, `replaced_by_id`, and `revoked_at`; presenting a previously rotated token revokes the entire family.
- **Account Lockout (`AuthService`):** 5 consecutive failed logins lock an account for 15 minutes (`PT15M`).
- **Strict Answer-Key Non-Leakage (`SEC-13`):** `StudentQuestionDto` and `StudentOptionDto` contain **no** `correct`, `numericAnswer`, `numericTolerance`, `referenceAnswer`, or `explanation` fields, making key leakage in `/api/v1/attempts/*` JSON and `#attempt-bootstrap` HTML structurally impossible.

---

## 4. Database Schema Overview (PostgreSQL 17 · Flyway `V1`–`V7`)

Schema changes are strictly append-only via Flyway (`spring.jpa.hibernate.ddl-auto: validate`) across **7 migrations (17 tables)**, plus repeatable `R__seed_10*`..`R__seed_40*` fixtures restricted to the `demo` profile:

```mermaid
erDiagram
    users ||--o{ refresh_tokens : owns
    users ||--o{ subjects : creates
    subjects ||--o{ topics : contains
    subjects ||--o{ questions : classifies
    questions ||--o{ question_options : has
    questions ||--o{ question_tags : tagged_with
    tags ||--o{ question_tags : labels
    subjects ||--o{ exams : categorizes
    exams ||--o{ exam_questions : freezes_snapshot
    questions ||--o{ exam_questions : sourced_from
    exams ||--o{ exam_attempts : taken_in
    users ||--o{ exam_attempts : submits
    exam_attempts ||--o{ attempt_answers : records
    exam_attempts ||--o{ attempt_events : logs_lifecycle
    exam_attempts ||--o{ attempt_activity_events : logs_focus_signals
    users ||--o{ notifications : receives
    users ||--o{ audit_logs : performs
```

| Migration | Tables Created | Key Design Invariants |
|---|---|---|
| `V1__identity.sql` | `users`, `refresh_tokens` | Email uniqueness, bcrypt password hashes, lockout counters, SHA-256 refresh token rotation lineage |
| `V2__taxonomy.sql` | `subjects`, `topics`, `tags` | Hierarchical taxonomy for question bank and exam categorization |
| `V3__question_bank.sql` | `questions`, `question_options`, `question_tags` | Multi-type question storage, soft delete (`deleted_at`), optimistic `@Version` |
| `V4__exams.sql` | `exams`, `exam_questions` | Schedule window, negative marking / visibility settings, frozen `JSONB snapshot` on `exam_questions` |
| `V5__attempts.sql` | `exam_attempts`, `attempt_answers`, `attempt_events` | Partial unique index ensuring <= 1 active `IN_PROGRESS` attempt per `(exam_id, student_id)`, monotonic `client_seq`, `JSONB` typed `AnswerPayload` |
| `V6__notifications_audit.sql` | `notifications`, `notification_dispatches`, `audit_logs` | Read/unread bell notifications, reminder deduplication, append-only sanitized audit records |
| `V7__attempt_activity_events.sql` | `attempt_activity_events` | Stretch WP A09 telemetry (`TAB_HIDDEN`, `WINDOW_BLUR`, `COPY_ATTEMPT`, `PASTE_ATTEMPT`) indexed on `(attempt_id, server_received_at)` |

---

## 5. Concurrency Control & Pessimistic Locking Design

ExamForge handles three critical multi-threaded race conditions directly in PostgreSQL:

```mermaid
sequenceDiagram
    participant Autosave1 as Thread A: PUT /answers (seq=5)
    participant Autosave2 as Thread B: PUT /answers (seq=2 stale)
    participant Finalizer as Thread C: Submit / Sweeper
    participant PG as PostgreSQL 17 Row Lock (exam_attempts.id)

    Autosave1->>PG: SELECT ... FOR SHARE (PESSIMISTIC_READ)
    Autosave2->>PG: SELECT ... FOR SHARE (runs concurrently!)
    Finalizer->>PG: SELECT ... FOR UPDATE (waits for active FOR SHARE txs)
    Autosave1->>PG: clientSeq 5 > current -> UPSERT answer, commit & release FOR SHARE
    Autosave2->>PG: clientSeq 2 <= 5 -> ignoredStale, preserves answer 5, release FOR SHARE
    PG-->>Finalizer: Acquires exclusive FOR UPDATE lock cleanly (no deadlock!)
    Finalizer->>PG: status=SUBMITTED/AUTO_SUBMITTED + gradeAttempt() in same tx -> commit
```

1. **Autosave vs. Finalization (`AttemptAnswerService` vs. `AttemptFinalizer`):**
   - Concurrent `PUT /api/v1/attempts/{id}/answers` calls take **`PESSIMISTIC_READ` (`SELECT ... FOR SHARE`)** via `ExamAttemptRepository.findByIdForShare(id)`, allowing concurrent autosave batches from the same student to execute without blocking one another, and releasing the transaction **before** calling lazy expiry finalization (preventing shared-to-exclusive lock-upgrade deadlocks).
   - `AttemptFinalizer` (`submitByStudent` and `finalizeExpiredInNewTx` called by `AttemptDeadlineSweeper` every `15s`) acquires **`PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`)** via `findByIdForUpdate(id)`, checks `status == IN_PROGRESS`, transitions state atomically, invokes `GradingService.gradeAttempt`, and emits `AttemptSubmittedEvent` **at most once** (`ATT-22`).
2. **Monotonic `clientSeq` Replay Protection (`AttemptAnswerBatchApplier`):** Every answer upsert verifies `item.clientSeq() > row.getClientSeq()`. Delayed offline packets (`clientSeq <= stored`) return HTTP `200 SaveAck` inside `ignoredStale` without overwriting newer responses.
3. **Concurrent Answer-Key Regrade Serialization (`ResultPublicationService`):** `publishResults`, `correctAnswerKey`, and `regradeExam` acquire `LockModeType.PESSIMISTIC_WRITE` on the `Exam` entity row (`entityManager.find(Exam.class, examId, LockModeType.PESSIMISTIC_WRITE)`), guaranteeing serial execution across concurrent instructor edits and mathematically consistent dense rankings (`RegradeConcurrencyIT`).

---

## 6. Deployment Topologies, Observability & CI/CD Runbook

### 6.1 Single-Container Build (`backend/Dockerfile`)

- **Build stage (`eclipse-temurin:21-jdk`):** Pre-caches Maven dependencies (`./mvnw -B -ntp -q dependency:go-offline`) and builds the self-contained Spring Boot fat JAR (`-DskipTests -Djacoco.skip=true`).
- **Runtime stage (`eclipse-temurin:21-jre`):** Runs under a dedicated unprivileged system user `examforge` (`UID/GID 10001`), exposes `8080`, configures `-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError -Duser.timezone=UTC`, and starts `java -jar /app/app.jar`.

### 6.2 Three Compose Environments

| File | Purpose | Services & Exposed Ports |
|---|---|---|
| Root `docker-compose.yml` | Evaluation / Local Observability Stack (`docker compose up --build`) | `postgres` (`postgres:17-alpine`), `app` (`:8080`), `prometheus` (`prom/prometheus:v3.2.1` `:9090`), `grafana` (`grafana/grafana-oss:11.5.2` `:3000` with provisioned datasource & `examforge-overview.json`) on `examforge_net` |
| `deploy/docker-compose.prod.yml` | HTTPS Production VPS Stack (`ghcr.io/mdsulaimanshakil/examforge:<tag>`) | `postgres`, `app` (internal `8080` only + read-safe `/tmp` tmpfs), `caddy` (`caddy:2-alpine` `:80/:443` with `deploy/Caddyfile` HSTS/security headers & `403` block on `/api/actuator/prometheus` and `/api/actuator/metrics*`) |
| `deploy/docker-compose.e2e.yml` | Automated CI & Pre-Demo E2E Verification (`prod,demo` profile) | `postgres`, `app` (`127.0.0.1:8080:8080`, healthcheck probing `/api/actuator/health/readiness`) |

### 6.3 Prometheus + Grafana Observability Stack

- **Metrics Exposure (`backend/src/main/resources/application.yml`):** Exposes `health,info,metrics,prometheus` under `/api/actuator` via `micrometer-registry-prometheus` with common tag `application=examforge` and Kubernetes-style `/api/actuator/health/readiness` probes (`probes.enabled: true`).
- **Scrape Config (`monitoring/prometheus.yml`):** Scrapes `app:8080/api/actuator/prometheus` every `5s` inside `examforge_net`.
- **Security Isolation:** `SecurityConfig` permits internal network scraping of `/api/actuator/prometheus`, while `deploy/Caddyfile` explicitly responds `403` to public requests targeting `/api/actuator/prometheus` or `/api/actuator/metrics*`.

### 6.4 Cloud Deployment & GitHub Actions Pipeline (`.github/workflows/`)

- **Primary PaaS (`render.yaml` Blueprint):** Provisions managed PostgreSQL (`examforge-db`) and Docker Web Service (`examforge`, `SPRING_PROFILES_ACTIVE=prod,demo`, `COOKIE_SECURE=true`, auto-generated `JWT_SECRET` & `ADMIN_PASSWORD`), deployed live at `https://examforge-7mk4.onrender.com` with `autoDeploy: false` so CI controls production rollouts.
- **Secondary PaaS (Railway via `Dockerfile` + `railway.toml`):** Deployed live at `https://examforge-production-592e1533.up.railway.app` backed by Railway Managed PostgreSQL, `/api/actuator/health/readiness` healthchecks, and `CloudPlatformEnvironmentPostProcessor` bridging `DATABASE_URL` / `RAILWAY_PUBLIC_DOMAIN` into Spring Boot properties.
- **`ci.yml` Jobs:**
  1. `pr-title`: Enforces Conventional Commits scope & lowercase subject on PRs.
  2. `backend`: JDK 21 Spotless check, Maven Surefire unit tests, Failsafe `*IT` against Testcontainers PostgreSQL 17, JaCoCo gate (`>= 70%` overall, `>= 90%` on `com/examforge/grading/engine`).
  3. `docker-build`: Multi-stage Docker build + `docker compose config -q` across all 3 Compose files (`CICD-11`) + live `deploy/docker-compose.e2e.yml` smoke test via `deploy/scripts/smoke.sh` (`CICD-12`).
  4. `e2e`: Runs on PRs targeting `main` against `docker-compose.e2e.yml`, running `@Tag("e2e")` HtmlUnit/HTTP suites (`CICD-14`).
  5. `deploy-render`: On `push` to `main` (when `vars.RENDER_DEPLOY_ENABLED == 'true'`), triggers `secrets.RENDER_DEPLOY_HOOK_URL` and polls `${{ vars.RENDER_APP_URL }}/api/actuator/health/readiness`.
- **`codeql.yml` (`CICD-17`):** Static Java security analysis on pushes/PRs to `develop` and `main`.

### 6.5 Release Pipeline & Rollback Verification (`release.yml` · `CICD-15` / `CICD-16`)

1. **Automated Tag Releases (`v*`):** Pushing an annotated tag on `main` triggers `.github/workflows/release.yml`:
   - `build-and-push-images` pushes immutable OCI images `ghcr.io/mdsulaimanshakil/examforge:<tag>` and `:latest` and creates a GitHub Release (`--prerelease` for `-rc` tags).
   - Verified completed workflow runs on `mdsulaimanshakil/ExamForge`:
     - `v0.2.0`: Release run `47381287548` (success)
     - `v0.3.0`: Release run `47417323139` (success)
     - `v0.9.0-rc.1`: CI `main` + `deploy-render` run `47498145781` (success), Release run `47499527940` (success)
2. **Rollback Drill Procedure (`CICD-16`):**
   - `release.yml` defines a `workflow_dispatch` input `tag` (`Existing tag to (re)deploy, e.g. v0.9.0-rc.1`).
   - When dispatched against a prior GHCR image tag (`DEPLOY_ENABLED=true` for VPS targets), `deploy-production` rewrites `APP_TAG=${TAG}` in `/opt/examforge/.env`, pulls that immutable GHCR tag (`docker compose -f docker-compose.prod.yml pull && up -d --remove-orphans`), and verifies `${{ vars.APP_BASE_URL }}/api/actuator/health/readiness` returns `{"status":"UP"}`.
   - **Live Multi-Platform Status:** GHCR image artifacts (`v0.2.0`, `v0.3.0`, `v0.9.0-rc.1`), live Render primary (`https://examforge-7mk4.onrender.com`), and live Railway secondary (`https://examforge-production-592e1533.up.railway.app`) are active; live `workflow_dispatch` rollback drill evidence is captured during Checkpoint R8 / final release verification.

---

## 7. Architecture Decision Records (ADRs 01–06)

### ADR-01: Pure Java Spring Boot + Thymeleaf SSR + HTMX Monolith over Separate React/Node Stack
- **Status:** Accepted
- **Context:** A 3-developer team needed high feature velocity, type-safe form/API validation, end-to-end automated security checks, and single-command `docker compose up --build` deployment without maintaining dual build toolchains or CORS/BFF glue.
- **Decision:** Build 100% of ExamForge UI (`/**`) and REST API (`/api/v1/**`) inside one Java 21 / Spring Boot 4.1.3 application (`backend/Dockerfile`) using Thymeleaf SSR, Tailwind CSS, HTMX 2 partial updates, Chart.js 4, and focused vanilla JS (`exam-taking.js`, `analytics-charts.js`).
- **Consequences:** Single JAR artifact (~`eclipse-temurin:21-jre` runtime), zero Node/npm runtime dependencies, pure-Java Testcontainers + HtmlUnit E2E coverage, and simpler CD across Render and Docker Compose.

### ADR-02: Dual-Chain Stateless JWT + HttpOnly Cookie Auth with Silent Refresh over Server `HttpSession`
- **Status:** Accepted
- **Context:** REST endpoints require standard `Authorization: Bearer` tokens, whereas browser UI routes require CSRF-protected forms, transparent token renewal during multi-hour exams, and zero sticky session storage across container restarts.
- **Decision:** Configure two stateless `SecurityFilterChain` beans in `SecurityConfig`: `@Order(1) /api/**` (Bearer/cookie resolver via `CookieOrHeaderBearerTokenResolver`, CSRF disabled, JSON RFC 9457 `ProblemDetail` errors) and `@Order(2) /**` (CSRF via `CookieCsrfTokenRepository.withHttpOnlyFalse()`, `WebJwtSilentRefreshFilter` rotating SHA-256 `refresh_tokens` families via `HttpOnly` `Strict` cookies, HTML redirects).
- **Consequences:** Horizontal scaling without Redis session replication, reuse detection across rotated refresh token families, and zero accidental exposure of access/refresh JWTs to JavaScript (`XSS` resilience).

### ADR-03: Immutable JSONB `QuestionSnapshot` Freeze at Publish + Flyweight Cache
- **Status:** Accepted
- **Context:** Editing or deleting a question bank item after students have started or completed an exam would corrupt scoring fairness, historical breakdowns, and regrade determinism.
- **Decision:** Freeze each assigned question into an immutable `QuestionSnapshot` JSONB column on `exam_questions` via `QuestionSnapshotFactory` at `PUBLISH` time, and cache per-exam immutable maps inside `QuestionSnapshotFlyweightCache` (`MAX_ENTRIES = 256`), stripping answer-key fields in `StudentQuestionDto` and `StudentResultProtectionProxy`.
- **Consequences:** Historical exams stay reproducible forever, concurrent attempt reads share one flyweight map in memory, and answer-key corrections mutate only the frozen snapshot followed by explicit cache `evict(examId)` and regrade.

### ADR-04: Pessimistic `FOR SHARE` / `FOR UPDATE` Row Locking + Monotonic `clientSeq` over Optimistic Retries
- **Status:** Accepted
- **Context:** Rapid exam autosaves, stale offline replay batches, manual student submission, and background 15-second `AttemptDeadlineSweeper` runs race on the same `exam_attempts` row.
- **Decision:** Autosave transactions take `PESSIMISTIC_READ` (`SELECT ... FOR SHARE`) and drop the lock before triggering lazy finalization; finalization acquires `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`) and persists status + score atomically; answer upserts enforce `clientSeq > stored.clientSeq`.
- **Consequences:** Parallel autosaves proceed without blocking one another, finalization never deadlocks or double-emits `AttemptSubmittedEvent` (`AttemptSweeperConcurrencyIT`), and stale replays return `200 ignoredStale` cleanly.

### ADR-05: Deterministic `BigDecimal` Scale-2 Grading & Bridge/Adapter Formula-Safe Export
- **Status:** Accepted
- **Context:** Floating-point arithmetic introduces rounding drift in negative/partial-credit scoring, while spreadsheet exports from student short answers risk CSV formula injection (`CWE-1236`).
- **Decision:** Compute all scores, negative deductions, clamping (`>= 0`, `<= max`), and dense ranks using `BigDecimal` (`RoundingMode.HALF_UP`, scale `2`) inside pure unit-tested domain classes (`GradingCalculator`, >= 90% JaCoCo gate), and decouple export formats via Bridge (`ExamResultReport` ↔ `ReportFormatRenderer`) + Object Adapters (`CommonsCsvWriterAdapter`, `OpenPdfDocumentAdapter`).
- **Consequences:** Zero floating-point score discrepancies, UTF-8 BOM + `'`-prefixed formula neutralization on CSV cells, and modular CSV/PDF export extensibility.

### ADR-06: Single-Container Multi-Platform Delivery & Embedded Prometheus/Grafana Observability
- **Status:** Accepted
- **Context:** Deployment must run identically via local `docker compose up --build`, Render Blueprint PaaS, a secondary cloud platform, and an optional Caddy HTTPS Linux stack with live telemetry.
- **Decision:** Package one non-root multi-stage OCI image (`backend/Dockerfile`), expose Micrometer `/api/actuator/prometheus` metrics (`application=examforge`), bundle Prometheus + Grafana dashboards in root `docker-compose.yml`, block public metrics scraping in `deploy/Caddyfile`, and gate Render + GHCR rollouts through GitHub Actions (`ci.yml` / `release.yml`).
- **Consequences:** Identical artifact behavior from CI E2E containers to Render/VPS production, real-time JVM/HTTP observability locally on `:9090` / `:3000`, and single-click GHCR tag rollbacks.

---

## 8. OpenAPI Specification & Operational Endpoints

OpenAPI 3 metadata is configured in `com.examforge.common.config.OpenApiConfig` and `backend/src/main/resources/application.yml` (`bearerAuth` JWT scheme + RFC 9457 `ProblemDetail` error semantics):

- **Interactive Swagger UI (Local / Render Demo with `SWAGGER_ENABLED=true`):**
  - Local Docker / Dev: `http://localhost:8080/api/swagger-ui.html`
  - Live Render Primary (`prod,demo`): `https://examforge-7mk4.onrender.com/api/swagger-ui.html`
- **Raw OpenAPI JSON Schema:**
  - Local Docker / Dev: `http://localhost:8080/api/v3/api-docs`
  - Live Render Primary (`prod,demo`): `https://examforge-7mk4.onrender.com/api/v3/api-docs`
- **Health & Observability Endpoints:**
  - Readiness Probe: `/api/actuator/health/readiness` (`{"status":"UP"}`)
  - Prometheus Scrape: `/api/actuator/prometheus` (permitted inside `examforge_net`, blocked publicly by `deploy/Caddyfile` with `403`)
  - Grafana Dashboard (Local Compose): `http://localhost:3000` (`monitoring/grafana/dashboards/examforge-overview.json`)
- **Production Hardening Note:** `application-prod.yml` disables both `/api/v3/api-docs` and `/api/swagger-ui.html` by default (`SWAGGER_ENABLED:false`) unless explicitly enabled for demo/staging (`render.yaml` / `.env.example`).
