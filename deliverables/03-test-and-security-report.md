# ExamForge — Test Report, Grading Mathematical Specification & Security Audit

> **Document Owner:** Alif (`@alifalahad`) · **Reviewer:** Md. Sulaiman (`@mdsulaimanshakil`)
> **Branch:** `docs/testing-security` · **Baseline:** `develop` (`071a903`, post-`v0.9.0-rc.1` `a7557c2` & Step 37 `#51`)
> **Architecture Scope:** 100% Pure Java 21 (Temurin LTS) · Spring Boot 4.1.3 · Spring Security 7 · Thymeleaf SSR · PostgreSQL 17 + Flyway (`V1`–`V7`)

---

## 1. Executive Verification Summary

ExamForge verifies correctness, concurrency safety, mathematical precision, and authorization invariants through a **4-tier automated test pyramid** managed exclusively by Maven (`./mvnw`) and GitHub Actions:

| Tier | Runner & Plugin | Scope & Infrastructure | Implemented Coverage (Repository Inventory) |
|---|---|---|---|
| **Tier 1 — Pure Unit & MVC Slice Tests** | Maven Surefire (`**/*Test.java`) | Pure Java domain math, services (Mockito), Security/WebMvc slices, Thymeleaf fragment rendering, HtmlUnit SSR assertions; zero DB/Docker required | **29 executable test files** (+ 2 abstract bases), **119 `@Test`/`@ParameterizedTest` methods** (**121** JUnit executions locally: `Tests run: 121, Failures: 0, Errors: 0, Skipped: 0`) |
| **Tier 2 — PostgreSQL Integration Suites** | Maven Failsafe (`**/*IT.java`, `@Tag("e2e")` excluded by default) | Full Spring Boot application context + **Testcontainers PostgreSQL 17** (`AbstractIntegrationTest`) + Flyway `V1`–`V7` + Hibernate `validate` + injected `MutableClock` + multi-threaded `CountDownLatch` concurrency suites | **37 non-E2E `*IT.java` files**, **69 `@Test`/`@ParameterizedTest` methods** (**125** JUnit executions when expanding `AccessControlMatrixIT` `SEC-14`'s 57 parametrized route/actor combinations) |
| **Tier 3 — Pure-Java Full-Stack E2E** | Maven Failsafe (`-Dgroups=e2e -Dtest.excluded.groups=none`) | **HtmlUnit (`org.htmlunit:htmlunit`)** browser journeys + `java.net.http.HttpClient` REST API calls against live containerized `deploy/docker-compose.e2e.yml` stack (`http://localhost:8080`) | **4 E2E suites** (`AdminTeacherFlowE2EIT`, `AttemptFlowE2EIT`, `GradingResultsE2EIT`, `SecurityAccessE2EIT`), **8 end-to-end scenarios (`E2E-01`..`E2E-08`)** |
| **Tier 4 — Container, CI/CD & SAST Gates** | GitHub Actions (`ci.yml`, `release.yml`, `codeql.yml`) | Conventional PR title lint, Spotless formatting, JaCoCo dual gate, Docker build, Compose validation (`config -q`), live `smoke.sh`, Render deploy, GHCR publish, CodeQL SAST | **17 pipeline & operational checks (`CICD-01`..`CICD-17`)** |

> **Local Environment Verification Note:** On the local macOS workstation used to compile this report (Docker daemon stopped), `./mvnw clean jacoco:prepare-agent test jacoco:report` executed all **121 unit tests** cleanly with `0` failures/errors/skips. Testcontainers `*IT` (`125` executions) and live Docker Compose `@Tag("e2e")` (`E2E-01`..`E2E-08`) run automatically in GitHub Actions (`backend`, `docker-build`, and PR-to-`main` `e2e` jobs).

---

## 2. Requirements-to-Test Traceability Matrix

### 2.1 Authentication, Security Chain & User Administration

| IDs | Capability / Guarantee | Test Class (`backend/src/test/java/com/examforge/...`) | Test Method(s) / Assertions |
|---|---|---|---|
| `SEC-01`..`SEC-04` | Dual-chain security: API `401`/`403` RFC 9457 `ProblemDetail` (`UNAUTHENTICATED`, `ACCESS_DENIED`); web `/login` and `/403` redirects; forged/malformed/expired JWT rejection; silent `ef_refresh` rotation on web UI | `security/SecurityChainIT.java` | `apiUnauthenticatedReturns401ProblemJsonWhileWebRedirectsToLogin`, `invalidForgedAndExpiredJwtAreRejected401`, `wrongRoleGets403ProblemJsonOnApiAndRedirect403OnWeb`, `webChainSilentlyRefreshesExpiredAccessCookieUsingRefreshCookie` |
| `SEC-05`, `USR-01`..`USR-05` | Admin user creation (`409` duplicate email), paginated search/filter, role change & disable invalidating refresh tokens (`401`), self-disable/self-role-change/last-admin guards (`409`), user profile & password change; teacher/student denied `403` | `user/AdminUserAndProfileIT.java` | `usr01_05_and_sec05_adminUserManagementProfileAndGuards` |
| `AUTH-01`..`AUTH-06` | Registration (case-insensitive duplicate `409`, role escalation ignored), login/refresh rotation/reuse-revocation/logout, 5-failure lockout (`423`), disabled-user & anti-enumeration error parity, idempotent admin bootstrap | `auth/AuthFlowIT.java`, `auth/AuthServiceUnitTest.java`, `auth/AuthControllerValidationTest.java`, `security/JwtTokenServiceTest.java` | 4 IT scenarios in `AuthFlowIT`; 6 unit tests in `AuthServiceUnitTest` (`reusedRefreshTokenRevokesEntireFamily`, `cookieServiceProducesHttpOnlyStrictCookies`, etc.); 4 JWT validation unit tests in `JwtTokenServiceTest`; 2 CORS/validation tests in `AuthControllerValidationTest` |

### 2.2 Taxonomy, Question Bank, Bulk CSV Import/Export & Exam Authoring

| IDs | Capability / Guarantee | Test Class | Test Method(s) / Assertions |
|---|---|---|---|
| `TAX-01`..`TAX-05` | Subject CRUD, duplicate code `409`, optimistic lock version checks, referenced subject delete guard (`409`), duplicate topic rejection (`409`), lowercase tag idempotency, student `403` | `subject/TaxonomyApiIT.java`, `subject/SubjectWebControllerIT.java` | `tax01_...` through `tax05_...` (5 IT methods); `teacherRendersSubjectsPageAndCanManageSubjectsWhileStudentGets403` |
| `QBK-01`..`QBK-04`, `SEC-04` | Question creation validator (`MCQ` 1 correct option, `MULTI_SELECT` >= 1, `NUMERIC` required + tolerance >= 0, `SHORT_ANSWER` zero options), search/filter/sort, stale version `409`, soft delete/restore, duplicate | `question/service/QuestionValidatorTest.java`, `question/QuestionBankIT.java`, `web/QuestionWebControllerIT.java` | 4 unit methods in `QuestionValidatorTest`; `createSearchFilterSortOwnershipStaleVersionDeleteRestoreAndDuplicate`; `ui07_teacherQuestionBankLifecycleAndStudentForbidden` |
| `IMP-01`..`IMP-04` | Bulk CSV template download (4 sample rows), dry-run validation (`0` DB writes), all-or-nothing rollback on single invalid row (`IMP-03`), formula neutralization on export + round-trip re-import + student `403` (`IMP-04`) | `question/importexport/QuestionImportExportIT.java` | `imp01_04_templateDryRunAtomicRollbackFormulaSanitizeRoundTripAndRbac` |
| `EXM-01`..`EXM-06`, `SEC-06` | `ExamRulesRegistry` singleton bounds, `ExamAvailabilityCalculator` clock states, `QuestionSnapshotFactory` frozen snapshots, draft CRUD, non-owner `403` (`SEC-06`), publish/archive/cancel lifecycle & post-publish snapshot isolation | `exam/ExamAccessPolicyTest.java`, `exam/ExamRulesAndAvailabilityTest.java`, `exam/QuestionSnapshotFactoryTest.java`, `exam/ExamTest.java`, `exam/ExamDraftAndQuestionsIT.java`, `exam/ExamPublishAndLifecycleIT.java` | 10 unit methods across 4 exam unit classes + 2 end-to-end persistence IT suites |

### 2.3 Attempt Engine, Concurrency, Sweeper & Activity Signals

| IDs | Capability / Guarantee | Test Class | Test Method(s) / Assertions |
|---|---|---|---|
| `ATT-01`..`ATT-10`, `SEC-08`, `SEC-12` | Live window gating (`UPCOMING`/`LIVE`/`ENDED`), access code verification (`403`), deterministic seed shuffling, `deadlineAt = min(startedAt + duration, windowEnd)`, resume idempotency, `5`-thread concurrent start -> single DB row (`ATT-08`), zero answer-key leakage (`SEC-12`), cross-student `404` (`SEC-08`) | `attempt/ShuffleAndDeadlineTest.java`, `attempt/QuestionSnapshotFlyweightCacheTest.java`, `attempt/ExamAttemptRepositoryIT.java`, `attempt/AttemptStartAndResumeIT.java` | `studentCatalogStartResumeKeySafetyOwnershipAndMaxAttempts`, `fiveSimultaneousStartRequestsCreateExactlyOneAttemptRow`, `partialUniqueIndexBlocksConcurrentInProgressButAllowsRetryAfterSubmit` |
| `ATT-11`..`ATT-21`, `ATT-24`..`ATT-30`, `SEC-10` | Polymorphic JSON answer round-trip, batch autosave, monotonic `clientSeq` stale packet guard (`ATT-12`), grace window (`5s`) acceptance vs lazy close (`409 ATTEMPT_CLOSED`), type/option/numeric validation (`400`), cross-student `404` (`SEC-10`), idempotent submit (`ATT-20`), **8-thread** submit+autosave race (`ATT-21`), per-attempt isolated deadline sweeper (`ATT-26`) | `attempt/AnswerPayloadJsonTest.java`, `attempt/AttemptDeadlineSweeperTest.java`, `attempt/AttemptAutosaveAndSubmitIT.java` | 5 JSON unit tests + 1 sweeper fault-isolation unit test + `autosaveValidationClientSeqGuardGraceWindowOwnershipAndIdempotentSubmit`, `eightConcurrentThreadsSubmittingAndAutosavingFinalizeExactlyOnce`, `sweeperFinalizesOnlyExpiredAttemptsPastGraceWindow` |
| `ATT-22` | Multi-threaded race between `AttemptFinalizer.submitByStudent(...)` and `AttemptDeadlineSweeper.sweepExpiredAttempts()` using `CountDownLatch` at deadline boundary | `attempt/AttemptSweeperConcurrencyIT.java` | `att22_concurrentManualSubmitAndDeadlineSweeperFinalizeCleanlyWithSingleEvent` (zero deadlocks, valid terminal status `SUBMITTED` or `AUTO_SUBMITTED`, `AttemptSubmittedEvent` fires once) |
| `A09` (`V7`) | Non-invasive focus telemetry (`TAB_HIDDEN`, `WINDOW_BLUR`, `COPY_ATTEMPT`, `PASTE_ATTEMPT`), `202 Accepted`, 200-event cap, `IN_PROGRESS` & ownership guards, teacher timeline & submissions focus badge | `attempt/activity/AttemptActivityServiceTest.java`, `attempt/activity/AttemptActivityEventIT.java`, `web/GradingWebControllerTest.java` | `recordEventEnforcesOwnershipStateAnd200EventCap`, `getEventsAggregatesCountsAndBatchCountHandlesEmptyInput`, `logsSignalsWithValidationOwnershipCapAndTeacherReviewPanel` |

### 2.4 Grading Engine, Manual Grading, Publication, Ranking, Regrade & Export

| IDs | Capability / Guarantee | Test Class | Test Method(s) / Assertions |
|---|---|---|---|
| `GRD-01`..`GRD-13`, `GRD-16` | Pure `BigDecimal` grading for `MCQ`, `MULTI_SELECT` (`ALL_OR_NOTHING` & `PARTIAL`), `NUMERIC` (with tolerance), `SHORT_ANSWER`, negative marking floor (`-0.00` normalized to `0.00`), attempt total flooring at `0.00`, percentage & pass status, **1,000-trial randomized property invariant** (`0 <= score <= totalMarks`, `0 <= % <= 100`) | `grading/engine/GradingCalculatorTest.java`, `grading/engine/SnapshotGradingAdapterTest.java` | `grd01_...` through `grd13_...` + `grd16_propertyInvariantScoreAlwaysBetweenZeroAndTotalMarksAcross1000RandomSets` + `validatesScoringRulesAndCalculatorArguments` (15 methods); 7 adapter unit tests in `SnapshotGradingAdapterTest` |
| `GRD-14`..`GRD-15` | Transactional `gradeAttempt` idempotency (`@Version` unchanged on repeat call) and `regradeAttempt` recomputing objective answers while preserving & clamping manual short-answer scores | `grading/GradingServiceIT.java` | `grd14_gradeAttemptIsIdempotentAndLeavesDbUntouchedOnSecondCall`, `grd15_regradeRecalculatesObjectiveScoresWhilePreservingManualShortAnswerMarks`, `regradeClampsManualMarksExceedingQuestionMaxMarks` |
| `RES-01`..`RES-03`, `SEC-07` | Submission search/filter/sort allow-listing, manual grade range validation & `SHORT_ANSWER`-only restriction, finalize rejecting `PENDING` reviews (`409`) before recomputing totals & emitting `AuditEvent`, non-owner `403` (`SEC-07`) | `result/service/ManualGradingServiceUnitTest.java`, `result/ManualGradingIT.java` | 4 unit methods in `ManualGradingServiceUnitTest`; `res01_...`, `res02_...`, `res03_...`, `sec07_...` in `ManualGradingIT` |
| `RES-04`..`RES-11`, `SEC-09` | Window-end (`409`) & pending-review (`409`) publish gates, event publication, unpublished score masking & `409` detail guard (`RES-07`), `SCORE_ONLY` redaction via `StudentResultProtectionProxy` (`RES-08`), cross-student stealth `404` (`SEC-09`), PostgreSQL `DENSE_RANK()` across best attempts (`RES-09`), answer-key correction & objective regrade (`RES-10`, `RES-11`), concurrent key correction + regrade serialization | `result/service/ResultPublicationServiceUnitTest.java`, `result/service/StudentResultProtectionProxyTest.java`, `result/ResultPublicationIT.java`, `result/RegradeConcurrencyIT.java` | 3 + 3 unit methods; 3 comprehensive publication/rank/regrade IT methods; `concurrentKeyCorrectionAndRegradeSerializeViaPessimisticLockWithoutLostUpdates` (`CountDownLatch` pessimistic write lock serialization) |
| `EXP-01` | GoF Bridge + Adapter + Factory CSV & OpenPDF export (`SummaryResultReport` & `DetailedResultReport` across `CsvReportRenderer` / `PdfReportRenderer`), CWE-1236 formula neutralization (`=HYPERLINK(...)` -> `'=HYPERLINK(...)`), `%PDF-` binary verification via `PdfReader`, non-owner/student `403` | `result/export/ResultExportBridgeUnitTest.java`, `result/export/ResultExportIT.java` | `sanitizeCsvCell_neutralizesAllDangerousFormulaPrefixes`, `bridgeAbstractions_workWithBothCsvAndPdfRenderersAndFactoryRejectsUnknownFormat`, `exportController_setsAttachmentSecurityHeadersAndEnforcesRole`, `exp01_exportsSanitizedCsvAndOpenPdfWithOwnershipAndUiButtons` |

### 2.5 Analytics, Notifications, Audit, DB Schema & Web UI Layer

| IDs | Capability / Guarantee | Test Class | Test Method(s) / Assertions |
|---|---|---|---|
| `ANL-01`..`ANL-07` | Summary stats (mean, median, high, low, population stdDev), configurable percentage histogram bins (inclusive upper bound on last bin), difficulty ($p$-value) & top/bottom 27% discrimination ($D$), zero-attempt safe defaults, student performance ownership (`403` cross-student), role dashboard Facade (`AnalyticsService`) | `analytics/math/AnalyticsCalculatorTest.java`, `analytics/service/AnalyticsServiceUnitTest.java`, `analytics/AnalyticsIT.java` | 8 math unit tests (`anl01_...`..`anl05_...`), 3 service unit tests, 4 Postgres analytics IT methods (`anl01_to_anl04_...`, `anl05_...`, `anl06_...`, `anl07_...`) |
| `NTF-01`..`NTF-07`, `SEC-11` | Domain event -> notification dispatch (`ExamPublishedEvent`, `ResultsPublishedEvent`), unread counts, mark-read, ownership `404` (`SEC-11`), scheduler deduplication (`notification_dispatches`), listener error isolation (`NTF-07`), announcements | `notification/NotificationEventListenerTest.java`, `notification/NotificationModuleIT.java`, `web/NotificationWebControllerIT.java` | `ntf07_listenerSwallowsPersistenceFailuresWithoutPropagating`, `ntf01_...`, `ntf03_...`, `ui13_bellCentreMarkReadOwnershipAndTeacherAnnouncement` |
| `AUD-01`..`AUD-03` | `@TransactionalEventListener(AFTER_COMMIT)` + `REQUIRES_NEW` append-only persistence, REST & Thymeleaf filtering by actor/action/entityType/date range, non-admin `403` & zero credential/token leakage | `audit/AuditLogIT.java` | `aud01_03_listenerFiltersSanitizationAndSecurityGuards` |
| `UI-01`..`UI-14` | Error pages (`/403`, `/404`, `/500`) without stack traces, public static CSS/JS, role navigation layouts, Auth/Register/Login/Logout UI, Subjects, Questions, Exam List & 4-Step Wizard, Manual Grading UI (`UI-08`), Results UI (`UI-10`), Student Distraction-Free Exam UI (`UI-11`/`UI-12`), Bell UI (`UI-13`), Chart.js Analytics Dashboards (`UI-14`), Role Overviews | `web/UiFoundationWebTest.java`, `web/AnalyticsWebControllerTest.java`, `web/GradingWebControllerTest.java`, `web/ResultWebControllerTest.java`, `web/{Auth,Dashboard,Exam,ExamWizard,Grading,Notification,Question,Result,StudentExam,Analytics}WebControllerIT.java`, `subject/SubjectWebControllerIT.java` | 12 web slice methods (`14` Surefire executions) across 4 `*Web*Test` files + 11 `*WebControllerIT` suites |
| `DB-01`..`DB-03` | Flyway `V1`–`V7` migration + Hibernate `ddl-auto: validate`, `R__seed_10..40` SQL repeatability & showcase counts, Spring `demo` profile boot & Actuator health/Prometheus readiness | `db/SchemaValidationIT.java`, `db/DemoSeedSqlIT.java`, `db/DemoSeedIT.java`, `ApplicationIT.java` | `flywayV1ToV7MigratedAndHibernateValidated`, `demoSeedScriptsLoadAllShowcaseExamsAndStayIdempotentWhenExecutedTwice`, `demoProfileSeedsCompleteDataAndExposesActuatorHealthAndPrometheus`, plus 5 `ApplicationIT` smoke checks |

### 2.6 Comprehensive Security Matrix (`SEC-13`, `SEC-14`, `SEC-16`) & `@Tag("e2e")` Suite (`E2E-01`..`E2E-08`)

| IDs | Scenario Verified | Test Class | Exact Assertions |
|---|---|---|---|
| `SEC-14` | Full 5-actor (`ANON_API`, `ANON_HTML`, `ADMIN`, `TEACHER_A`, `TEACHER_B`, `STUDENT_A`, `STUDENT_B`) access-control & resource-ownership matrix | `security/AccessControlMatrixIT.java` | `sec14_enforcesRoleAndResourceOwnershipMatrix` — **57 parametrized route/method/actor cases** verifying `401` (anon API), `302 -> /login` (anon HTML), `200` (owner/admin), `403` (cross-role & `TEACHER_B` non-owner across API & SSR), and `404` (`STUDENT_B` on `STUDENT_A` attempts/results API & result UI; `403` on `/take` UI) |
| `SEC-13` | Answer-key & explanation non-leakage audit | `security/AccessControlMatrixIT.java` | `sec13_answerKeyNonLeakageAcrossCatalogStartAutosaveTakeSubmitAndScoreOnlyResults` — asserts catalog detail, attempt start, `/take` HTML + `#attempt-bootstrap`, autosave, submit, and `SCORE_ONLY` results omit `isCorrect`, `correctOptionId(s)`, `numericAnswer`, `numericTolerance`, `referenceAnswer`, `explanation`, and sentinel strings |
| `SEC-16` | Security headers, browser redirects, and CSRF enforcement | `security/AccessControlMatrixIT.java` | `sec16_securityHeadersBrowserRedirectsAndCsrfProtectionAreEnforced` — verifies `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: strict-origin-when-cross-origin`, `/admin/users -> 302 /403` for HTML student, `403` on web `POST` without CSRF token, `3xx` with valid CSRF |
| `E2E-01`, `E2E-02` | Admin Subject + Teacher creation + Audit verification + Disable login denial; Teacher Question Bank -> 4-Step Exam Wizard -> Publish -> Student visibility | `e2e/AdminTeacherFlowE2EIT.java` | `adminManagesSubjectUserAuditAndDisable`, `teacherCreatesQuestionsBuildsAndPublishesExamVisibleToStudent` |
| `E2E-03`, `E2E-05`, `E2E-06` | Student catalog -> start -> answer -> page reload `#attempt-bootstrap` persistence -> submit -> receipt redirect; Short-window deadline expiry + `AttemptDeadlineSweeper` `AUTO_SUBMITTED` + `409 ATTEMPT_CLOSED`; Stale `clientSeq` non-overwrite + reconnect replay | `e2e/AttemptFlowE2EIT.java` | `studentStartsExamAnswersReloadsPreservingDataAndSubmits`, `shortDurationAttemptExpiresAndAutoSubmits`, `staleClientSeqDoesNotOverwriteNewerAnswerBeforeReconnectBatch` |
| `E2E-04` | End-to-end Manual Grading (`4.50`) -> Finalize (`9.50 / 10.00`) -> Window wait -> Publish Results -> Analytics JSON + CSV/PDF downloads -> Student unread bell + Mark Read -> Student result (`RANK #1`, `"Clear reasoning"`) + secondary `SCORE_ONLY` exam redaction | `e2e/GradingResultsE2EIT.java` | `e2e04_manualGradingPublishExportNotificationAndPolicyGating` |
| `E2E-07`, `E2E-08` | Multi-role HTML semantic & accessibility crawl (`/login`, `/admin`, `/notifications`, `/teacher`, `/teacher/exams`, `/student`, `/student/exams`: non-empty `<title>`, `<html lang="en">`, single `<main>`, `<h1>`, `img[alt]`, labeled form controls) & cross-role UI denial | `e2e/SecurityAccessE2EIT.java` | `semanticStructureAndAccessibilityAudit`, `roleBasedAccessControlDeniesUnauthorizedAccess` |

---

## 3. CI/CD Automated Quality & Security Checks (`CICD-01`..`CICD-17`)

All CI/CD checks execute purely on Java 21, Maven, Docker/Testcontainers, and GitHub Actions (zero Node/npm steps), defined in `.github/workflows/ci.yml`, `.github/workflows/release.yml`, and `.github/workflows/codeql.yml`:

| ID | Check / Gate | Workflow & Job | Trigger | Enforced Criteria / Source Verification |
|---|---|---|---|---|
| `CICD-01` | Conventional Commit PR Title Lint | `ci.yml` -> `pr-title` | All PRs (`develop`, `main`) | `amannn/action-semantic-pull-request@v5`: allowed types (`feat`..`release`), exact 26-scope allow-list, lowercase subject pattern `^(?![A-Z]).+$` |
| `CICD-02` | Java Formatting Check | `ci.yml` -> `backend` | All PRs & pushes (`develop`, `main`) | `./mvnw -B -ntp spotless:check` (Palantir Java Format `2.103.0`, unused import removal, import order, trailing whitespace/newline) |
| `CICD-03` | Unit Test Execution | `ci.yml` -> `backend` | All PRs & pushes | `./mvnw -B -ntp verify` runs Surefire `**/*Test.java` (`121` tests verified locally with `0` failures) |
| `CICD-04` | PostgreSQL 17 `*IT` & Flyway Migrations | `ci.yml` -> `backend` | All PRs & pushes | Failsafe runs `**/*IT.java` against Testcontainers `postgres:17-alpine` with Flyway `V1`–`V7` (`V7` verified in `SchemaValidationIT` PR `#51`) |
| `CICD-05` | JaCoCo Dual Coverage Gate | `ci.yml` -> `backend` | All PRs & pushes | `jacoco-maven-plugin` `0.8.16` merges `jacoco.exec` + `jacoco-it.exec` into `jacoco-merged.exec` and fails build if bundle `< 0.70` or `com/examforge/grading/engine` `< 0.90` |
| `CICD-06` | Thymeleaf SSR & HtmlUnit Web Tests | `ci.yml` -> `backend` | All PRs & pushes | `UiFoundationWebTest`, `AnalyticsWebControllerTest`, `GradingWebControllerTest`, `ResultWebControllerTest`, + 11 `*WebControllerIT` suites |
| `CICD-07` | Access-Control Matrix & Concurrency Suites | `ci.yml` -> `backend` | All PRs & pushes | `AccessControlMatrixIT` (`SEC-13`/`14`/`16`), `AttemptAutosaveAndSubmitIT` (`ATT-21`), `AttemptSweeperConcurrencyIT` (`ATT-22`), `RegradeConcurrencyIT` |
| `CICD-08` | Demo Seed Idempotency & Actuator Metrics | `ci.yml` -> `backend` | All PRs & pushes | `DemoSeedIT` + `DemoSeedSqlIT` verifying demo profile startup, `/api/actuator/health/readiness`, and `/api/actuator/prometheus` |
| `CICD-09` | Single-Container Docker Build | `ci.yml` -> `docker-build` | All PRs & pushes | Multi-stage `backend/Dockerfile` (`examforge-backend:ci`) via `docker/build-push-action@v6` |
| `CICD-10` | Actuator Health & Security Headers | `ci.yml` -> `backend` & `docker-build` | All PRs & pushes | `ApplicationIT.healthEndpointIsPublicAndUp`, `AccessControlMatrixIT.sec16`, and `deploy/scripts/smoke.sh` |
| `CICD-11` | Docker Compose Configuration Validation | `ci.yml` -> `docker-build` | All PRs & pushes | `docker compose ... config -q` on `docker-compose.yml`, `deploy/docker-compose.prod.yml`, and `deploy/docker-compose.e2e.yml` |
| `CICD-12` | Live E2E Stack Container Smoke Test | `ci.yml` -> `docker-build` | All PRs & pushes | Boots `deploy/docker-compose.e2e.yml` with throwaway runtime secrets and executes `bash deploy/scripts/smoke.sh http://127.0.0.1:8080` |
| `CICD-13` | Versioned GHCR Image & GitHub Release | `release.yml` -> `build-and-push-images` | Git tag `v*` / `workflow_dispatch` | Pushes `ghcr.io/mdsulaimanshakil/examforge:<tag>` + `:latest` and creates GitHub release (`--prerelease` for `-rc.*`) |
| `CICD-14` | Full Pure-Java `@Tag("e2e")` Suite | `ci.yml` -> `e2e` | PRs targeting `main` | Boots `deploy/docker-compose.e2e.yml`, runs `smoke.sh`, and executes `./mvnw failsafe:integration-test failsafe:verify -Dgroups=e2e -Dtest.excluded.groups=none` (`E2E-01`..`E2E-08`) |
| `CICD-15` | Automated Deploy & Readiness Verification | `ci.yml` -> `deploy-render`; `release.yml` -> `deploy-production` | `push` to `main` (`RENDER_DEPLOY_ENABLED=true`) / tag `v*` (`DEPLOY_ENABLED=true`) | Render Deploy Hook + 5-min polling on `/api/actuator/health/readiness`; optional SSH Compose rollout on VPS + smoke poll |
| `CICD-16` | Production Rollback Drill | `release.yml` -> `workflow_dispatch` (`tag` input) | Manual trigger | Re-deploys an existing GHCR tag cleanly via `release.yml` (`git tag` / GHCR immutable image); verified by team on GitHub Actions during RC validation |
| `CICD-17` | CodeQL SAST & Dependency Hygiene | `codeql.yml` + `.github/dependabot.yml` | `push` to `develop`, Monday `03:00` cron, `workflow_dispatch` | `github/codeql-action` (`java-kotlin`, `javascript-typescript`, `build-mode: none`) + weekly Maven/Docker/Actions Dependabot PRs; final alert triage verified in GitHub **Security -> Code scanning** |

---

## 4. JaCoCo Coverage Configuration & Verified Metrics

### 4.1 Configured Maven Enforcement (`backend/pom.xml`)

During `./mvnw -B -ntp verify` (run automatically on every PR by `ci.yml` -> `backend`), JaCoCo `0.8.16`:
1. Instruments Surefire (`jacoco.exec`) via `prepare-agent` and Failsafe (`jacoco-it.exec`) via `prepare-agent-integration`.
2. Merges both execution datasets into `target/jacoco-merged.exec` (`merge-results`).
3. Generates HTML/CSV/XML reports under `target/site/jacoco` (`report`).
4. Enforces **two hard minimum `LINE` coverage gates** (`check`):
   - **Whole Bundle (`BUNDLE`):** `COVEREDRATIO >= 0.70` (**70%** line coverage minimum, raised from 50% at Checkpoint R3).
   - **Critical Domain Math (`PACKAGE` `com/examforge/grading/engine`):** `COVEREDRATIO >= 0.90` (**90%** line coverage minimum).

### 4.2 Empirically Observed Unit-Test JaCoCo Measurements (`jacoco.exec` Only)

Executing `./mvnw -B -ntp -o -Daether.syncContext.named.factory=noop clean jacoco:prepare-agent test jacoco:report -Djacoco.dataFile=target/jacoco.exec` locally on `develop` (`071a903`) across the **121 unit test executions** yielded the following exact measurements prior to merging CI's Testcontainers `*IT` data (`jacoco-it.exec`):

| Package | Unit Lines Covered | Unit Line % | Unit Branches Covered | Unit Branch % | Notes |
|---|---|---|---|---|---|
| **`com.examforge.grading.engine`** *(90% CI Gate)* | **158 / 158** | **100.0%** | **100 / 106** | **94.3%** | Exceeds the 90% CI package gate on unit tests alone |
| **`com.examforge.analytics.math`** | **127 / 128** | **99.2%** | **65 / 66** | **98.5%** | Stateless statistical, histogram & item-analysis math |
| **`com.examforge.exam.snapshot`** | **33 / 34** | **97.1%** | 5 / 7 | 71.4% | Frozen question snapshot factory |
| **`com.examforge.analytics.service`** | **370 / 383** | **96.6%** | 87 / 136 | 64.0% | `AnalyticsService` Facade & role dashboard aggregations |
| **`com.examforge.result.export.bridge`** | **82 / 86** | **95.3%** | 30 / 55 | 54.5% | `ExamResultReport`, `DetailedResultReport`, `SummaryResultReport`, `ReportRendererFactory` |
| **`com.examforge.exam`** | **136 / 144** | **94.4%** | **18 / 20** | **90.0%** | Domain entity, `ExamRulesRegistry`, `ExamAccessPolicy`, availability |
| **`com.examforge.attempt.flyweight`** | **29 / 31** | **93.5%** | 8 / 12 | 66.7% | `QuestionSnapshotFlyweightCache` & `PublishedExamPaperFlyweight` |
| **`com.examforge.attempt.activity`** | **69 / 77** | **89.6%** | **16 / 18** | **88.9%** | `AttemptActivityService` & event DTOs/entities |
| **`com.examforge.common.web`** | **49 / 55** | **89.1%** | 14 / 20 | 70.0% | `MarkdownService`, `Pageables`, `PageResponse` |
| **`com.examforge.result.export.adapter`** | **122 / 140** | **87.1%** | 46 / 66 | 69.7% | `CommonsCsvWriterAdapter` & `OpenPdfDocumentAdapter` |
| **Unit-Only Total (`*Test.java` only)** | **2765 / 7107** | **38.9%** | **689 / 2597** | **26.5%** | Controller/Repository/JPA/Flyway packages execute in `*IT` (`jacoco-it.exec`) during CI `verify` to satisfy the >= **70.0%** merged bundle gate |

---

## 5. Mathematical Specification

### 5.1 Precision, Scale & Rounding Policy

All monetary-grade marks, percentages, ranks, and psychometric indices are implemented using `java.math.BigDecimal` (zero binary floating-point `double`/`float` arithmetic in score determination):
- **Standard Output Scale & Rounding:** scale `2`, `RoundingMode.HALF_UP` (e.g., `2.665 -> 2.67`, `0.00` positive zero).
- **High-Precision Intermediates (`AnalyticsCalculator`):** `MathContext.DECIMAL128` (34 decimal digits) for exact variance $\sigma^2$ and square-root $\sqrt{\cdot}$ before rounding to scale `2`.

### 5.2 Per-Question & Attempt Grading (`GradingCalculator` + `SnapshotGradingAdapter`)

Let $M > 0$ be a question's configured `maxMarks`, negative marking config $(e \in \{\text{true}, \text{false}\}, r \in [0, 1])$, and multi-select mode $s \in \{\text{ALL\_OR\_NOTHING}, \text{PARTIAL}\}$. Define the **wrong-answer penalty**:
$$\text{wrong}(M, e, r) = \begin{cases} 0.00 & \text{if } \neg e \\ \max_{\text{zero-norm}}\big(-\operatorname{round}_2(M \cdot r)\big) & \text{if } e \text{ (where } -0.00 \mapsto 0.00\text{)} \end{cases}$$

1. **Single-Choice MCQ (`MCQ`, also covering True/False):**
   $$a = \begin{cases} 0.00 \text{ (UNANSWERED)} & \text{if } x = \text{null} \\ \operatorname{round}_2(M) \text{ (CORRECT)} & \text{if } x = c \\ \text{wrong}(M, e, r) \text{ (INCORRECT)} & \text{if } x \neq c \end{cases}$$
2. **Multi-Select (`MULTI_SELECT`):** Given non-empty correct set $C$ and student selection set $S$:
   - If $S = \emptyset$ or null: $0.00$ (`UNANSWERED`).
   - If $S = C$: $\operatorname{round}_2(M)$ (`CORRECT`).
   - If $s = \text{ALL\_OR\_NOTHING}$: $\text{wrong}(M, e, r)$ (`INCORRECT`).
   - If $s = \text{PARTIAL}$: let $k^+ = |S \cap C|$, $k^- = |S \setminus C|$, and $\text{net} = k^+ - k^-$.
     - If $\text{net} \le 0$: $\text{wrong}(M, e, r)$ (`INCORRECT`).
     - Otherwise compute $\text{raw} = \operatorname{round}_2\!\left(\frac{M \cdot \text{net}}{|C|}\right)$; if $\text{raw} \le 0.00$ return $\text{wrong}(M, e, r)$ (`INCORRECT`), else return $\text{raw}$ (`PARTIAL`).
3. **Numeric (`NUMERIC`):** Given expected value $E$ and effective tolerance $\tau = \max(0, \text{tolerance})$:
   $$a = \begin{cases} 0.00 \text{ (UNANSWERED)} & \text{if } x = \text{null} \\ \operatorname{round}_2(M) \text{ (CORRECT)} & \text{if } |x - E| \le \tau \\ \text{wrong}(M, e, r) \text{ (INCORRECT)} & \text{if } |x - E| > \tau \end{cases}$$
4. **Short Answer (`SHORT_ANSWER`):**
   - If response text is `null` or blank (`isBlank()`): $0.00$ (`UNANSWERED`, `GradingSource.AUTO`).
   - Otherwise: `awardedMarks = null`, outcome `PENDING`, `GradingSource.MANUAL`.
5. **Manual Grading & Objective Regrade Clamping (`ManualGradingService` & `GradingServiceImpl`):**
   - Teacher manual marks on `SHORT_ANSWER` are strictly validated to $0 \le a \le M$ and rounded to scale `2` (`HALF_UP`).
   - During objective answer-key regrade (`regradeAttempt`), preserved `MANUAL` answers (`outcome != PENDING`, non-null `awardedMarks`) keep their marks clamped to $\min(\operatorname{round}_2(a), \operatorname{round}_2(M))$, preventing inconsistent totals if `maxMarks` was adjusted prior to regrading.
6. **Attempt Totals (`computeTotals`):** Skipping `null` (`PENDING`) marks:
   $$\text{score} = \max\!\left(0.00,\; \operatorname{round}_2\!\left(\sum_{i} a_i\right)\right), \qquad \text{percentage} = \begin{cases} \operatorname{round}_2\!\left(\frac{\text{score} \cdot 100}{T}\right) & T > 0 \\ 0.00 & T = 0 \end{cases}$$
   $$\text{passed} = (\text{score} \ge \text{passingMarks})$$
   This satisfies the invariant $0.00 \le \text{score} \le T$ verified across 1,000 randomized trials (`GRD-16`).

### 5.3 Dense Ranking & Percentile (`RealStudentResultQuery`)

Across all `FINALIZED` attempts (`SUBMITTED` or `AUTO_SUBMITTED`, non-null `score`) for an exam:
1. For each student $u$, compute their **best finalized score** $B_u = \max_{a \in \text{Attempts}(u)} \text{score}(a)$.
2. Rank students using PostgreSQL window function `DENSE_RANK() OVER (ORDER BY best_score DESC)` (e.g., two tied first-place students share rank `1`, next lower score receives rank `2`), with `rankOutOf` equal to the number of distinct ranked students $N$.
3. Compute student $u$'s **percentile**:
   $$\text{percentile}(u) = \operatorname{round}_2\!\left(\frac{|\{v : B_v \le B_u\}| \cdot 100}{N}\right)$$

### 5.4 Descriptive Statistics, Histograms & Psychometric Item Analysis (`AnalyticsCalculator` + `AnalyticsService`)

For finalized attempt scores $x_1 \le x_2 \le \dots \le x_n$ ($n \ge 1$):
- **Mean:** $\mu = \frac{1}{n}\sum_{i=1}^n x_i$ (high-precision `DECIMAL128`, output rounded to scale `2`).
- **Median:** $x_{\lfloor n/2 \rfloor}$ if $n$ odd; $\operatorname{round}_2\!\left(\frac{x_{n/2 - 1} + x_{n/2}}{2}\right)$ if $n$ even.
- **Population Standard Deviation:** $\sigma = \operatorname{round}_2\!\left(\sqrt{\frac{1}{n}\sum_{i=1}^n (x_i - \mu)^2}\right)$ (`DECIMAL128`).
- **Score Distribution Bins (`scoreDistribution`):** Given bin count $b$ (clamped to $[2, 20]$ in `AnalyticsService`), bin $i \in \{0,\dots,b-1\}$ spans $\left[\frac{100 i}{b},\; \frac{100(i+1)}{b}\right)$ for $i < b - 1$ and closed interval $\left[\frac{100(b-1)}{b},\; 100.00\right]$ for $i = b - 1$. A percentage $p \le 0$ maps to bin `0`; $p \ge 100$ maps to bin `b - 1`; otherwise $\min\!\left(b - 1,\; \lfloor p \cdot b / 100 \rfloor\right)$.
- **Difficulty Index ($p$-value):**
  $$p\text{-value} = \begin{cases} \operatorname{round}_2\!\left(\frac{\text{correctCount}}{\text{attemptedCount}}\right) & \text{attemptedCount} > 0 \\ 0.00 & \text{attemptedCount} = 0 \end{cases}$$
- **Discrimination Index ($D$, Kelley 27% Method):** Let $n$ be finalized attempt count. If $n < 4$, $D = 0.00$. Otherwise sort students descending by attempt total score, set group size $g = \max(1, \operatorname{round}(0.27 \cdot n))$, let $p_{\text{top}} = \text{correct}_{\text{top } g} / g$ and $p_{\text{bottom}} = \text{correct}_{\text{bottom } g} / g$, and compute:
  $$D = \operatorname{round}_2(p_{\text{top}} - p_{\text{bottom}})$$
- **Automated Psychometric Flags (`AnalyticsService.classifyItemFlag`):**
  - `INSUFFICIENT_DATA`: finalized count $< 4$ or `attemptedCount == 0`
  - `TOO_HARD`: $p\text{-value} < 0.25$
  - `TOO_EASY`: $p\text{-value} > 0.85$
  - `POOR_DISCRIMINATION`: $D < 0.20$
  - `BALANCED`: otherwise

---

## 6. Security Verification Audit Checklist

| Domain | Mechanism / Policy Implemented | Evidence in Production Code | Automated Verification & Status |
|---|---|---|---|
| **Password Hashing & Brute-Force Protection** | `BCryptPasswordEncoder` (`SecurityConfig`); account locks after **5 failed attempts** for `PT15M` returning `423 ACCOUNT_LOCKED`; non-existent/disabled users return generic `401` (`AuthService`) to prevent user enumeration | `SecurityConfig.java`, `AuthService.java`, `application.yml` | Verified (`AuthFlowIT`, `AuthServiceUnitTest`) |
| **Access JWT Signing & Claims** | **`HS256` (`HmacSHA256`)** via Nimbus (`JwtConfig` + `JwtTokenService`) with **fail-fast startup** if `jwt.secret` is blank or `< 32` bytes (256 bits); clock-synced `JwtTimestampValidator(Duration.ZERO)` and `JwtIssuerValidator("examforge")`; `PT15M` TTL | `JwtConfig.java`, `JwtTokenService.java`, `application.yml`, `application-prod.yml` | Verified (`JwtTokenServiceTest`, `SecurityChainIT`) |
| **Refresh Token Rotation & Cookie Security** | 256-bit `SecureRandom` opaque tokens stored exclusively as **SHA-256 hex digests** with `family_id`; PostgreSQL **`FOR UPDATE` row lock** on refresh; **reuse of used/revoked token revokes entire token family** (`AuthService.refresh`); cookies `HttpOnly`, `SameSite=Strict`, `Secure=true` default (`COOKIE_SECURE` env override) | `AuthService.java`, `AuthCookieService.java`, `RefreshTokenRepository.java` | Verified (`AuthServiceUnitTest`, `AuthFlowIT`, `SecurityChainIT`) |
| **Dual-Chain Auth & Cookie Bridge** | `@Order(1)` `/api/**` stateless OAuth2 Resource Server resolving `Authorization: Bearer` first, then `ef_access` cookie (`CookieOrHeaderBearerTokenResolver` Adapter); `@Order(2)` `/**` Thymeleaf web chain with `WebJwtSilentRefreshFilter` silent rotation + browser `/login` & `/403` redirects | `SecurityConfig.java`, `CookieOrHeaderBearerTokenResolver.java`, `WebJwtSilentRefreshFilter.java` | Verified (`SecurityChainIT`, `AuthWebControllerIT`) |
| **CSRF Protection** | Web filter chain uses `CookieCsrfTokenRepository.withHttpOnlyFalse()` protecting state-changing browser HTML form POSTs (`ignoringRequestMatchers(isJsonRequest)` for JSON API calls); `/api/**` chain is stateless JWT | `SecurityConfig.java` | Verified (`AccessControlMatrixIT.sec16` rejects CSRF-missing web POSTs with `403`, `E2E-01..08`) |
| **Ownership & Stealth `404` Isolation** | Method-level `@PreAuthorize` on controllers + `ExamAccessPolicy` (`403` for non-owner teacher) + stealth **`404 RESOURCE_NOT_FOUND`** for cross-student attempts, results (`StudentResultProtectionProxy`), and notifications | `ExamAccessPolicy.java`, `StudentResultProtectionProxy.java`, `AttemptFinalizer.java`, `NotificationService.java` | Verified (`AccessControlMatrixIT.sec14`, `AttemptAutosaveAndSubmitIT`, `ResultPublicationIT`, `NotificationModuleIT`) |
| **Answer-Key & Result Policy Redaction** | Frozen snapshots stripped of answer/explanation keys by `StudentQuestionMapper`; `StudentResultProtectionProxy` blocks pre-publication (`409 RESULTS_NOT_READY`) and strips `correctAnswer`/`explanation` when `ResultVisibility.SCORE_ONLY` | `StudentQuestionMapper.java`, `StudentResultProtectionProxy.java` | Verified (`AccessControlMatrixIT.sec13`, `StudentResultProtectionProxyTest`, `GradingResultsE2EIT`) |
| **Markdown XSS Sanitization** | User-supplied Markdown (stems, explanations, instructions) parsed by CommonMark and cleaned via **Jsoup `Safelist.relaxed()`** (strips `<script>`, `onclick`/event handlers, `javascript:` URLs; enforces `rel="noopener noreferrer nofollow"` on links) + Thymeleaf auto-escaping | `MarkdownService.java` | Verified (`MarkdownServiceTest` — 7 unit tests) |
| **CSV Formula Injection (CWE-1236)** | Both `CommonsCsvWriterAdapter.sanitizeCsvCell` (result exports) and `AbstractCsvProcessor.sanitizeFormulaCell` (question bulk CSV import/export) prefix values starting with `=`, `+`, `-`, `@`, `\t`, or `\r` with `'`; upload capped at **2 MB / 500 rows** | `CommonsCsvWriterAdapter.java`, `AbstractCsvProcessor.java` | Verified (`ResultExportBridgeUnitTest`, `ResultExportIT` `EXP-01`, `QuestionImportExportIT` `IMP-04`) |
| **Concurrency Serialization** | PostgreSQL `FOR UPDATE` row locks on `AttemptStartService` (unique partial index guard), `AttemptFinalizer` (manual submit & isolated `REQUIRES_NEW` sweeper), `AttemptAnswerBatchApplier` (monotonic `clientSeq`), and `ResultPublicationService` (`PESSIMISTIC_WRITE` on `Exam` during publish, key correction, and regrade) | `AttemptFinalizer.java`, `AttemptStartService.java`, `AttemptDeadlineSweeper.java`, `ResultPublicationService.java` | Verified (`AttemptStartAndResumeIT` 5-thread, `AttemptAutosaveAndSubmitIT` 8-thread `ATT-21`, `AttemptSweeperConcurrencyIT` `ATT-22`, `RegradeConcurrencyIT`) |
| **HTTP Security Headers & Error Hygiene** | Spring Security sets `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: strict-origin-when-cross-origin`; `server.error.include-stacktrace: never` & `include-message: never`; Caddy adds `Strict-Transport-Security`, `Permissions-Policy`, `-Server`, and blocks public `/api/actuator/prometheus` (`403`). **Finding / Recommendation:** No `Content-Security-Policy` header is currently emitted by `SecurityConfig` or `deploy/Caddyfile` because Tailwind Play CDN runs inline/CDN scripts; adding a nonce-based CSP if vendor assets are self-hosted is recommended post-`v1.0.0`. | `SecurityConfig.java`, `application.yml`, `deploy/Caddyfile` | Verified (`AccessControlMatrixIT.sec16`, `smoke.sh`, `UiFoundationWebTest`, grep audit across `backend/` and `deploy/`) |
| **Audit Trail & Secret Safety** | Append-only `AuditEventListener` (`AFTER_COMMIT` + `REQUIRES_NEW`), zero update/delete operations on `audit_logs`, logs include MDC `requestId`/`userId` with zero credentials/tokens/cookies; production profile disables Swagger UI by default (`SWAGGER_ENABLED: false`) | `AuditEventListener.java`, `AuditLogService.java`, `application.yml`, `application-prod.yml`, `AuthService.java` | Verified (`AuditLogIT` `AUD-01..03`, `AuthServiceUnitTest`) |
| **SAST, Secret Protection & Dependencies** | `.github/workflows/codeql.yml` scans `java-kotlin` & `javascript-typescript`; `.github/dependabot.yml` tracks Maven, Docker & GitHub Actions; GitHub Secret Scanning & Push Protection enabled in repo settings | `.github/workflows/codeql.yml`, `.github/dependabot.yml` | Workflow & Dependabot configured; confirm zero open Critical/High alerts in GitHub **Security -> Code scanning** before Checkpoint R7 (`v1.0.0-rc.2`) |
