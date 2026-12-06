<div align="center">

<a href="https://examforge-production-592e1533.up.railway.app">
  <img src=".github/assets/examforge-banner.svg" alt="ExamForge — Server-Authoritative Online Examination Platform" width="100%" />
</a>

<br /><br />

<!-- Primary Action Buttons -->
<a href="https://examforge-7mk4.onrender.com"><img src="https://img.shields.io/badge/LIVE_DEMO-Render_(Primary)-4f46e5?style=for-the-badge&logo=render&logoColor=white" alt="Render Live Demo" /></a>
<a href="https://examforge-production-592e1533.up.railway.app"><img src="https://img.shields.io/badge/LIVE_MIRROR-Railway_(Fast_Boot)-0891b2?style=for-the-badge&logo=railway&logoColor=white" alt="Railway Live Mirror" /></a>
<a href="https://github.com/mdsulaimanshakil/ExamForge/releases/tag/v1.0.0"><img src="https://img.shields.io/badge/RELEASE-v1.0.0-059669?style=for-the-badge&logo=github&logoColor=white" alt="Release v1.0.0" /></a>
<a href="https://github.com/mdsulaimanshakil/ExamForge/pkgs/container/examforge"><img src="https://img.shields.io/badge/GHCR-Docker_Image-7c3aed?style=for-the-badge&logo=docker&logoColor=white" alt="GHCR Image" /></a>

<br /><br />

<!-- Live Status & Verified Metrics Badges -->
[![CI Pipeline](https://github.com/mdsulaimanshakil/ExamForge/actions/workflows/ci.yml/badge.svg?branch=develop)](https://github.com/mdsulaimanshakil/ExamForge/actions/workflows/ci.yml)
[![CodeQL Security](https://github.com/mdsulaimanshakil/ExamForge/actions/workflows/codeql.yml/badge.svg?branch=develop)](https://github.com/mdsulaimanshakil/ExamForge/actions/workflows/codeql.yml)
[![Tests](https://img.shields.io/badge/CI_Tests-259%20Passing-10b981?style=flat-square&logo=junit5&logoColor=white)](#testing)
[![Bundle Coverage](https://img.shields.io/badge/Line_Coverage-88.67%25-4f46e5?style=flat-square)](#testing)
[![Engine Coverage](https://img.shields.io/badge/grading.engine-100.0%25-059669?style=flat-square)](#grading)
[![CodeQL Alerts](https://img.shields.io/badge/CodeQL_Alerts-0%20Open-0d9488?style=flat-square&logo=github&logoColor=white)](#testing)
[![GoF Patterns](https://img.shields.io/badge/GoF_Patterns-12%20Implemented-d97706?style=flat-square)](#gof-patterns)
[![Merged PRs](https://img.shields.io/badge/Merged_PRs-48%20Reviewed-7c3aed?style=flat-square&logo=git&logoColor=white)](#cicd)

<br />

<!-- Quick Jump Bar -->
**[Why ExamForge](#why-examforge)** ·
**[Live Demos](#deployments)** ·
**[Architecture](#architecture)** ·
**[UML & Class Diagrams](#uml-diagrams)** ·
**[GoF Patterns](#gof-patterns)** ·
**[Sequence Diagrams](#sequence-diagrams)** ·
**[State & Activity](#state-diagrams)** ·
**[ER Schema](#er-schema)** ·
**[API Reference](#api)** ·
**[Quick Start](#quickstart)**

<br />

<!-- KPI Snapshot Grid -->
| 📦 Production Code | 🧪 Automated Tests | 📈 Merged Coverage | 🎯 Grading Engine | 🔌 Surface Area | 🗄️ Database | 🧩 GoF Patterns | 🛡️ Security |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **226** Java files<br/><sub>`14` packages</sub> | **259** passing<br/><sub>`0` fail · `0` skip</sub> | **88.67%**<br/><sub>gate `>= 70%`</sub> | **100.0%**<br/><sub>`158/158` lines</sub> | **79** REST ep.<br/><sub>**81** SSR routes</sub> | **17** tables<br/><sub>`V1`–`V7` Flyway</sub> | **12** patterns<br/><sub>`6` req + `6` bonus</sub> | **47** scans<br/><sub>`0` CodeQL alerts</sub> |

<sub>Verified against release <code>v1.0.0</code> · commit <code>2aca38b</code> on <code>main</code> · CI run <code>47542955143</code> · <strong>CSE 3220</strong>, Dept. of CSE, KUET</sub>

</div>

<br />
<img src=".github/assets/section-divider.svg" alt="" width="100%" />

## 🗺️ Diagram & Section Index

> **16 interactive color-coded Mermaid diagrams** + custom vector coverage chart — engineered for crisp rendering in both **GitHub Light** and **Dark** themes.

| # | Section | Color-Coded Diagrams & Key Highlights |
| :---: | :--- | :--- |
| **1** | **[⚡ Why ExamForge?](#why-examforge)** | 5 server-side invariants · role capability matrix · tech stack badges |
| **2** | **[🌐 Live Deployments & Demo Sandbox](#deployments)** | Render, Railway, Docker + Caddy VPS, local stack · demo credentials |
| **3** | **[🏗️ System Architecture](#architecture)** | Runtime topology · 14-package dependency map · dual `SecurityFilterChain` |
| **4** | **[📐 UML Diagrams](#uml-diagrams)** | UML **Use Case** diagram · full UML **Domain Class** diagram (`19` types + enums) |
| **5** | **[🧩 GoF Design Patterns UML & Catalog](#gof-patterns)** | UML Class diagrams for **7 primary** + **5 bonus** GoF patterns · source index |
| **6** | **[🔄 UML Sequence Diagrams](#sequence-diagrams)** | Attempt & submit-vs-sweeper race · auth rotation & reuse · grading/proxy/export · publish & regrade |
| **7** | **[🚦 State Machine & Activity Diagrams](#state-diagrams)** | Composite `ExamStatus` / `AttemptStatus` / `GradingStatus` · end-to-end activity flow |
| **8** | **[🗄️ Database Schema (ER Diagram)](#er-schema)** | Full 17-table `erDiagram` (`V1`–`V7`) · locking & concurrency controls |
| **9** | **[🧮 Deterministic Grading & Item Analysis](#grading)** | Exact `BigDecimal` math · Kelley's 27% formula · worked 10-mark table |
| **10** | **[📡 REST API Contract](#api)** | 79 endpoints across 19 controllers · OpenAPI 3.1 / Swagger · RFC 9457 |
| **11** | **[📊 Testing, Coverage & Observability](#testing)** | 4-tier test pyramid · color JaCoCo SVG chart · Prometheus & Grafana |
| **12** | **[🚀 Quick Start & Verification](#quickstart)** | Docker Compose · Maven dev mode · Spotless / IT / E2E · env vars · repo tree |
| **13** | **[🔁 CI/CD, GitFlow & Dual-Cloud Hosting](#cicd)** | GitHub Actions DAG · colorful `gitGraph` branching model · Render / Railway / VPS |
| **14** | **[👥 Team & Lab Deliverables](#team)** | Authors, KUET rolls, verified commit ownership · deliverable docs |

<img src=".github/assets/section-divider.svg" alt="" width="100%" />

<a id="why-examforge"></a>
## ⚡ 1. Why ExamForge?

Timed online assessments break quickly when built like ordinary CRUD form apps: browser timers can be altered, delayed Wi-Fi autosave retries overwrite newer answers, question-bank edits mutate live exams, and floating-point `double` math introduces rounding drift.

**ExamForge** eliminates every one of those failure modes at the **server and database layer** inside a single deployable pure-Java monolith serving **Thymeleaf + HTMX + Tailwind CSS** interfaces alongside a versioned **`/api/v1/**` JSON REST API**.

### 🛡️ Five Core Invariants

| Classic Exam Failure | ExamForge Server-Side Guarantee | Primary Classes |
| :--- | :--- | :--- |
| 🔴 **Tampered browser countdown** | Deadlines fixed in UTC on start as $t_{\text{dead}} = \min(t_{\text{start}} + d,\; t_{\text{windowEnd}})$; lazy checks + 15 s sweeper close expired attempts after a 5 s grace window. | `AttemptStartService`, `AttemptDeadlineSweeper` |
| 🟠 **Lost or overwritten answers** | Autosaves acquire PostgreSQL `FOR SHARE` and discard out-of-order packets via per-question monotonic `clientSeq`. Finalization acquires `FOR UPDATE`. | `AttemptAnswerService`, `AttemptFinalizer` |
| 🟣 **Bank edits alter live exams** | Publishing freezes every assigned question, option, and answer key into immutable `exam_questions.snapshot` (`JSONB`) shared via an in-memory Flyweight cache. | `QuestionSnapshotFactory`, `QuestionSnapshotFlyweightCache` |
| 🔵 **Floating-point score drift** | All marks, penalties, percentages, and statistics use `java.math.BigDecimal` (`HALF_UP`, scale 2; `MathContext.DECIMAL128` for variance/SD). | `GradingCalculator`, `AnalyticsCalculator` |
| 🟢 **Answer-key leakage** | Live student payloads strip keys and explanations. Post-submission reads pass through a `@Primary` Protection Proxy returning stealth `404`, pre-publish `409`, or redacted keys under `SCORE_ONLY`. | `StudentQuestionMapper`, `StudentResultProtectionProxy` |

### 🎭 Role Workspace Matrix

| Capability | 🔵 `STUDENT` (`/student`) | 🟣 `TEACHER` (`/teacher`) | 🔴 `ADMIN` (`/admin`) |
| :--- | :---: | :---: | :---: |
| Self-registration, profile & password change | ✅ | ✅ *(profile)* | ✅ *(profile)* |
| User CRUD, role assignment, enable/disable, temp password reset | — | — | ✅ |
| Append-only audit log explorer (`actor`, `action`, UTC range) | — | — | ✅ |
| Subjects, topics & tags taxonomy management | — | ✅ | ✅ |
| Question bank (`MCQ`, `MULTI_SELECT`, `NUMERIC`, `SHORT_ANSWER`) + Markdown | — | ✅ | ✅ |
| Formula-safe bulk CSV import (dry-run / atomic) & export | — | ✅ | ✅ |
| 4-step exam wizard, publish / cancel / archive / duplicate | — | ✅ *(own)* | ✅ *(all)* |
| Timed runner, deterministic shuffle, bookmarks, offline retry queue | ✅ | — | — |
| Rate-capped focus / copy / paste activity telemetry | 📤 Emits | 👁️ Reviews | 👁️ Reviews |
| Manual `SHORT_ANSWER` grading, key correction & locked regrade | — | ✅ *(own)* | ✅ *(all)* |
| Result publication (`DENSE_RANK`), Chart.js analytics, CSV / PDF export | ✅ *(published)* | ✅ *(own)* | ✅ *(all)* |
| HTMX notification bell & exam announcements | 🔔 Receives | 📣 Sends | 📣 Sends |

### 🧰 Technology Stack

<div align="center">

![Java 21](https://img.shields.io/badge/Java_21_LTS-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot_4.1.3-6DB33F?style=for-the-badge&logo=springboot&logoColor=white)
![Spring Security](https://img.shields.io/badge/Spring_Security_7-15803d?style=for-the-badge&logo=springsecurity&logoColor=white)
![PostgreSQL 17](https://img.shields.io/badge/PostgreSQL_17-316192?style=for-the-badge&logo=postgresql&logoColor=white)
![Flyway](https://img.shields.io/badge/Flyway_V1--V7-CC0200?style=for-the-badge&logo=flyway&logoColor=white)
![Thymeleaf](https://img.shields.io/badge/Thymeleaf_SSR-005F0F?style=for-the-badge&logo=thymeleaf&logoColor=white)
![HTMX](https://img.shields.io/badge/HTMX_v2-3366CC?style=for-the-badge&logo=htmx&logoColor=white)
![Tailwind CSS](https://img.shields.io/badge/Tailwind_CSS-06B6D4?style=for-the-badge&logo=tailwindcss&logoColor=white)
![Chart.js](https://img.shields.io/badge/Chart.js-FF6384?style=for-the-badge&logo=chartdotjs&logoColor=white)
![Swagger](https://img.shields.io/badge/OpenAPI_3.1-85EA2D?style=for-the-badge&logo=swagger&logoColor=111827)
![Docker](https://img.shields.io/badge/Docker-2496ED?style=for-the-badge&logo=docker&logoColor=white)
![Prometheus](https://img.shields.io/badge/Prometheus_3.2-E6522C?style=for-the-badge&logo=prometheus&logoColor=white)
![Grafana](https://img.shields.io/badge/Grafana_11.5-F46800?style=for-the-badge&logo=grafana&logoColor=white)
![Caddy 2](https://img.shields.io/badge/Caddy_2_TLS-1F88C0?style=for-the-badge&logo=caddy&logoColor=white)

</div>

<details>
<summary><strong>📋 View exact pinned library versions (<code>backend/pom.xml</code>)</strong></summary>

| Layer | Pinned Versions | Role |
| :--- | :--- | :--- |
| **Runtime & Framework** | Java 21 LTS · Spring Boot `4.1.3` · Spring Security 7 | Modular monolith, dual chains, scheduling |
| **Persistence** | PostgreSQL 17 · Hibernate ORM (`ddl-auto: validate`) · Flyway | 7 append-only migrations + 4 demo seeds |
| **API & Docs** | SpringDoc OpenAPI `3.2.0` · RFC 9457 Problem Details | `/api/swagger-ui.html` & `/api/v3/api-docs` |
| **Content & Exports** | CommonMark `0.24.0` · Jsoup `1.18.3` · Commons CSV `1.14.1` · OpenPDF `3.0.5` | XSS-safe Markdown, CWE-1236 safe CSV, PDF |
| **Quality & Testing** | Spotless `3.11.0` (Palantir `2.103.0`) · JUnit 5 · Testcontainers · HtmlUnit · JaCoCo `0.8.16` | Formatting, 259 tests, 70% / 90% gates |
| **Observability** | Actuator · Micrometer · Prometheus `v3.2.1` · Grafana OSS `11.5.2` | `/api/actuator/prometheus` + 6-panel dashboard |

</details>

<br />
<img src=".github/assets/section-divider.svg" alt="" width="100%" />

<a id="deployments"></a>
## 🌐 2. Live Deployments & Demo Sandbox

| Target | Platform | Live Endpoint & Health Probe | Manifest |
| :--- | :--- | :--- | :--- |
| 🟣 **Primary Cloud** | **Render** *(Docker Web Service + Managed Postgres)* | [`examforge-7mk4.onrender.com`](https://examforge-7mk4.onrender.com) · [readiness](https://examforge-7mk4.onrender.com/api/actuator/health/readiness) | [`render.yaml`](render.yaml) |
| 🔵 **Secondary Cloud** | **Railway** *(Root `Dockerfile` + Managed Postgres)* | [`examforge-production-592e1533.up.railway.app`](https://examforge-production-592e1533.up.railway.app) · [readiness](https://examforge-production-592e1533.up.railway.app/api/actuator/health/readiness) | [`Dockerfile`](Dockerfile), [`railway.toml`](railway.toml) |
| 🟢 **Self-Hosted VPS** | **Docker Compose + Caddy 2** *(GHCR + Let's Encrypt)* | Configured via GitHub `vars.APP_BASE_URL` | [`deploy/docker-compose.prod.yml`](deploy/docker-compose.prod.yml) |
| 🟠 **Local Full Stack** | **Docker Compose** *(App + PG + Prometheus + Grafana)* | `http://localhost:8080` · `:9090` · `:3000` | [`docker-compose.yml`](docker-compose.yml) |

> [!NOTE]
> Render's free tier sleeps when idle and may briefly return `503` while waking. Use the **Railway mirror** for instant access, or boot the full stack locally with `docker compose up --build`.

<details>
<summary><strong>🔑 Demo-Only Accounts (active strictly under the <code>demo</code> Spring profile)</strong></summary>

> [!CAUTION]
> Seeded accounts below exist **only** when `SPRING_PROFILES_ACTIVE` includes `demo` (`dev,demo` or `prod,demo`). Never enable `demo` for real examinations, and always rotate `ADMIN_EMAIL`, `ADMIN_PASSWORD`, and `JWT_SECRET`.

| Role | Email | Password | Bootstrap Source |
| :--- | :--- | :--- | :--- |
| 🔴 **Admin** | `${ADMIN_EMAIL}` (`admin@examforge.local`) | `${ADMIN_PASSWORD}` (`ChangeMeAdmin123!` in `.env.example`) | `AdminBootstrapRunner` |
| 🟣 **Teacher 1 / 2** | `teacher1@examforge.local`, `teacher2@examforge.local` | `Demo1234!` | `R__seed_10_users_subjects.sql` |
| 🔵 **Student 1 / 2 / 3** | `student1@examforge.local` .. `student3@examforge.local` | `Demo1234!` | `R__seed_10_users_subjects.sql` |

</details>

<br />
<img src=".github/assets/section-divider.svg" alt="" width="100%" />

<a id="architecture"></a>
## 🏗️ 3. System Architecture

### 3.1 Runtime Topology & Observability

```mermaid
flowchart TB
    subgraph Clients["🌐 Client Layer"]
        Browser["Web Browser<br/>Thymeleaf SSR + HTMX + Tailwind + Chart.js"]:::client
        ApiClient["REST / Swagger Client<br/>Bearer HS256 JWT"]:::client
    end

    Proxy["🔒 Edge TLS / Reverse Proxy<br/>Render · Railway · Caddy 2 VPS"]:::edge

    subgraph App["☕ ExamForge Monolith — Spring Boot 4.1.3 (Java 21 · UID 10001)"]
        direction TB
        ReqId["RequestIdFilter & MdcUserIdFilter<br/>MDC traceId / userId correlation"]:::sec
        subgraph Sec["Dual SecurityFilterChain"]
            ApiChain["@Order(1) /api/**<br/>Stateless JWT · CSRF off · RFC 9457"]:::secApi
            WebChain["@Order(2) /**<br/>HttpOnly Cookies · Silent Refresh · CsrfCookieFilter"]:::secWeb
        end
        subgraph WebLayer["HTTP Entrypoints (160 routes)"]
            RestCtrl["19 @RestControllers<br/>79 JSON / Export Endpoints"]:::ctrl
            MvcCtrl["15 @Controllers<br/>81 SSR / HTMX Routes"]:::ctrl
        end
        subgraph Core["14-Package Modular Domain Core"]
            Services["Domain Services & 12 GoF Patterns<br/>open-in-view = false"]:::domain
            Engines["Pure-Java Zero-Spring Engines<br/>grading.engine · analytics.math"]:::engine
            Events["Spring Domain Events<br/>AFTER_COMMIT · REQUIRES_NEW"]:::amber
            Sweeper["AttemptDeadlineSweeper<br/>@Scheduled fixedDelay = 15s"]:::amber
        end
        Actuator["Actuator + Micrometer<br/>/api/actuator/health · /prometheus"]:::obs
    end

    subgraph Data["🗄️ Persistence & Monitoring"]
        PG[("PostgreSQL 17<br/>17 Tables · Flyway V1–V7<br/>JSONB Snapshots · Row Locks")]:::db
        Prom["Prometheus v3.2.1<br/>Pull every 5s (:9090)"]:::obs
        Graf["Grafana OSS 11.5.2<br/>examforge-overview.json (:3000)"]:::obsGraf
    end

    Browser --> Proxy
    ApiClient --> Proxy
    Proxy --> ReqId
    ReqId --> ApiChain
    ReqId --> WebChain
    ApiChain --> RestCtrl
    WebChain --> MvcCtrl
    RestCtrl --> Services
    MvcCtrl --> Services
    Services --> Engines
    Services --> Events
    Sweeper --> Services
    Services --> PG
    Events --> PG
    Prom -->|scrapes| Actuator
    Graf -->|PromQL| Prom

    classDef client fill:#eef2ff,stroke:#4f46e5,stroke-width:2px,color:#1e1b4b
    classDef edge fill:#1e293b,stroke:#6366f1,stroke-width:2px,color:#ffffff
    classDef sec fill:#fff1f2,stroke:#e11d48,stroke-width:1.8px,color:#881337
    classDef secApi fill:#ffe4e6,stroke:#e11d48,stroke-width:1.8px,color:#881337
    classDef secWeb fill:#fce7f3,stroke:#db2777,stroke-width:1.8px,color:#831843
    classDef ctrl fill:#f5f3ff,stroke:#7c3aed,stroke-width:1.8px,color:#3b0764
    classDef domain fill:#ecfeff,stroke:#0891b2,stroke-width:2px,color:#164e63
    classDef engine fill:#d1fae5,stroke:#059669,stroke-width:2.2px,color:#064e3b
    classDef amber fill:#fef3c7,stroke:#d97706,stroke-width:1.8px,color:#78350f
    classDef db fill:#dbeafe,stroke:#1d4ed8,stroke-width:2.2px,color:#1e3a8a
    classDef obs fill:#ffedd5,stroke:#ea580c,stroke-width:1.8px,color:#7c2d12
    classDef obsGraf fill:#fef9c3,stroke:#ca8a04,stroke-width:1.8px,color:#713f12
```

### 3.2 Modular Monolith Package Dependency Map

All **226 production Java files** sit under `com.examforge.*` across **14 packages**. Both `grading.engine` and `analytics.math` import **zero Spring or JPA types**; cross-cutting side effects decouple through immutable records in `common.event`.

```mermaid
flowchart LR
    web["web<br/>15 SSR Controllers<br/>40 Templates"]:::violet

    subgraph Identity["🔐 Identity & Access"]
        security["security<br/>Dual Chains · JWT · CSRF"]:::rose
        auth["auth<br/>Login · Refresh · Lockout"]:::rose
        user["user<br/>Admin CRUD · Profile"]:::rose
    end

    subgraph Authoring["✍️ Authoring"]
        subject["subject<br/>Subjects · Topics · Tags"]:::indigo
        question["question<br/>Bank · CSV Template"]:::indigo
        exam["exam<br/>Wizard · Publish · Snapshot"]:::indigo
    end

    subgraph Runtime["⚡ Execution & Scoring"]
        attempt["attempt<br/>Runner · Flyweight · Sweeper"]:::cyan
        grading["grading<br/>GradingService"]:::cyan
        ge["grading.engine<br/>PURE JAVA · 100% cov"]:::emerald
    end

    subgraph Outcomes["📊 Results & Insights"]
        result["result<br/>Proxy · Bridge · Adapter"]:::teal
        analytics["analytics<br/>Dashboards · Item Stats"]:::teal
        am["analytics.math<br/>PURE JAVA · 99.2% cov"]:::emerald
    end

    subgraph Async["🔔 Event Subscribers"]
        notif["notification<br/>Bell · Reminders · Factory"]:::amber
        audit["audit<br/>Append-Only Trail"]:::amber
    end

    common["common<br/>BaseEntity · RFC 9457 · common.event.*"]:::slate

    web --> auth
    web --> user
    web --> subject
    web --> question
    web --> exam
    web --> attempt
    web --> result
    web --> analytics
    web --> notif
    web --> audit

    auth --> user
    auth --> security
    question --> subject
    exam --> question
    attempt --> exam
    attempt --> grading
    grading --> ge
    result --> grading
    result -.->|read-only scalar joins| attempt
    analytics --> am
    analytics -.->|read-only scalar joins| attempt

    exam -.->|ExamPublished / Cancelled| common
    attempt -.->|AttemptSubmitted / Pending| common
    result -.->|ResultsPublished| common
    common -.->|AFTER_COMMIT| notif
    common -.->|REQUIRES_NEW| audit

    classDef violet fill:#f5f3ff,stroke:#7c3aed,stroke-width:2px,color:#3b0764
    classDef rose fill:#fff1f2,stroke:#e11d48,stroke-width:1.8px,color:#881337
    classDef indigo fill:#eef2ff,stroke:#4f46e5,stroke-width:1.8px,color:#1e1b4b
    classDef cyan fill:#ecfeff,stroke:#0891b2,stroke-width:1.8px,color:#164e63
    classDef teal fill:#f0fdfa,stroke:#0d9488,stroke-width:1.8px,color:#134e4a
    classDef emerald fill:#059669,stroke:#064e3b,stroke-width:2px,color:#ffffff
    classDef amber fill:#fffbeb,stroke:#d97706,stroke-width:1.8px,color:#78350f
    classDef slate fill:#1e293b,stroke:#475569,stroke-width:2px,color:#ffffff
```

### 3.3 Dual Security Filter Chain (`SecurityConfig`)

Spring Security 7 defers `CsrfToken` resolution until a template accesses `_csrf`; on SSR pages larger than the 8 KB buffer, headers previously flushed before `Set-Cookie: XSRF-TOKEN` could be written. Commit `0fb33ae` resolved this via `NullAuthenticatedSessionStrategy` and an eager `CsrfCookieFilter`.

```mermaid
flowchart LR
    Req(["Incoming HTTP<br/>Request"]):::slate --> Rid["RequestIdFilter<br/>X-Request-Id → MDC"]:::amber

    Rid -->|"/api/**"| A1["@Order(1) API Chain<br/>STATELESS · CSRF off"]:::indigo
    A1 --> A2["CookieOrHeaderBearer<br/>TokenResolver"]:::indigo
    A2 --> A3["Nimbus HS256 JWT<br/>+ MdcUserIdFilter"]:::cyan
    A3 --> A4["@PreAuthorize +<br/>ExamAccessPolicy"]:::emerald
    A4 --> A5(["RFC 9457 JSON<br/>401 · 403 · stealth 404"]):::apiOut

    Rid -->|"/** (SSR & HTMX)"| W1["@Order(2) Web Chain<br/>HttpOnly Cookie Session"]:::violet
    W1 --> W2["WebJwtSilentRefreshFilter<br/>Rotates ef_refresh"]:::violet
    W2 --> W3["CookieCsrfTokenRepo<br/>+ eager CsrfCookieFilter"]:::rose
    W3 --> W4["@PreAuthorize + Role<br/>/admin · /teacher · /student"]:::emerald
    W4 --> W5(["HTML / Redirect<br/>302 /login · /403 page"]):::webOut

    classDef slate fill:#0f172a,stroke:#6366f1,stroke-width:2px,color:#ffffff
    classDef amber fill:#fef3c7,stroke:#d97706,stroke-width:1.8px,color:#78350f
    classDef indigo fill:#eef2ff,stroke:#4f46e5,stroke-width:1.8px,color:#1e1b4b
    classDef cyan fill:#ecfeff,stroke:#0891b2,stroke-width:1.8px,color:#164e63
    classDef violet fill:#f5f3ff,stroke:#7c3aed,stroke-width:1.8px,color:#3b0764
    classDef rose fill:#ffe4e6,stroke:#e11d48,stroke-width:1.8px,color:#881337
    classDef emerald fill:#d1fae5,stroke:#059669,stroke-width:1.8px,color:#064e3b
    classDef apiOut fill:#4f46e5,stroke:#312e81,stroke-width:2px,color:#ffffff
    classDef webOut fill:#7c3aed,stroke:#4c1d95,stroke-width:2px,color:#ffffff
```

<br />
<img src=".github/assets/section-divider.svg" alt="" width="100%" />

<a id="uml-diagrams"></a>
## 📐 4. UML Diagrams

### 4.1 UML Use Case Diagram

```mermaid
flowchart LR
    Student(("🔵 Student")):::actorStu
    Teacher(("🟣 Teacher")):::actorTch
    Admin(("🔴 Admin")):::actorAdm
    Clock(("🟠 System Clock<br/>15s Sweeper")):::actorSys

    subgraph Sys["ExamForge System Boundary"]
        direction TB
        subgraph UC_Auth["Identity & Alerts"]
            ucReg(["Register / Login / Logout"]):::ucRose
            ucProf(["Manage Profile & Password"]):::ucRose
            ucNotif(["Read Notification Feed"]):::ucRose
        end
        subgraph UC_Admin["Administration"]
            ucUsers(["Manage Users & Roles"]):::ucRed
            ucReset(["Reset Temp Password"]):::ucRed
            ucAudit(["Inspect Audit Log"]):::ucRed
        end
        subgraph UC_Author["Authoring & Content"]
            ucTax(["Subjects, Topics & Tags"]):::ucIndigo
            ucQBank(["CRUD Questions & Markdown"]):::ucIndigo
            ucCsv(["Bulk CSV Import / Export"]):::ucIndigo
            ucExam(["Author & Publish Exam"]):::ucIndigo
            ucAnn(["Send Announcements"]):::ucIndigo
        end
        subgraph UC_Take["Live Examination"]
            ucBrowse(["Browse Exam Catalog"]):::ucCyan
            ucStart(["Start / Resume Attempt"]):::ucCyan
            ucSave(["Autosave & Bookmarks"]):::ucCyan
            ucSubmit(["Submit Attempt"]):::ucCyan
            ucSweep(["Auto-Submit Expired"]):::ucAmber
            ucTel(["Focus / Paste Telemetry"]):::ucCyan
        end
        subgraph UC_Grade["Grading & Analytics"]
            ucMan(["Grade Short Answers"]):::ucEmerald
            ucKey(["Correct Key & Regrade"]):::ucEmerald
            ucPub(["Publish & Dense Rank"]):::ucEmerald
            ucView(["View Gated Result"]):::ucEmerald
            ucAna(["Item & Score Analytics"]):::ucEmerald
            ucExp(["Export CSV / PDF"]):::ucEmerald
        end
    end

    Student --> ucReg
    Student --> ucProf
    Student --> ucNotif
    Student --> ucBrowse
    Student --> ucStart
    Student --> ucSave
    Student --> ucSubmit
    Student --> ucView
    ucStart -.->|includes| ucTel

    Teacher --> ucReg
    Teacher --> ucProf
    Teacher --> ucNotif
    Teacher --> ucTax
    Teacher --> ucQBank
    Teacher --> ucCsv
    Teacher --> ucExam
    Teacher --> ucAnn
    Teacher --> ucMan
    Teacher --> ucKey
    Teacher --> ucPub
    Teacher --> ucAna
    Teacher --> ucExp

    Admin --> ucReg
    Admin --> ucProf
    Admin --> ucUsers
    Admin --> ucReset
    Admin --> ucAudit
    Admin --> ucExam
    Admin --> ucAna
    Admin --> ucExp

    Clock --> ucSweep
    ucSweep -.->|extends on grace expiry| ucSubmit

    classDef actorStu fill:#0891b2,stroke:#164e63,stroke-width:2px,color:#ffffff
    classDef actorTch fill:#7c3aed,stroke:#4c1d95,stroke-width:2px,color:#ffffff
    classDef actorAdm fill:#e11d48,stroke:#881337,stroke-width:2px,color:#ffffff
    classDef actorSys fill:#d97706,stroke:#78350f,stroke-width:2px,color:#ffffff
    classDef ucRose fill:#fff1f2,stroke:#f43f5e,color:#881337
    classDef ucRed fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef ucIndigo fill:#eef2ff,stroke:#4f46e5,color:#1e1b4b
    classDef ucCyan fill:#ecfeff,stroke:#0891b2,color:#164e63
    classDef ucAmber fill:#fef3c7,stroke:#d97706,color:#78350f
    classDef ucEmerald fill:#ecfdf5,stroke:#059669,color:#064e3b
```

### 4.2 UML Domain Class Diagram

Color-coded by bounded domain: **Slate** (`BaseEntity`), **Rose** (`Identity`), **Indigo** (`Taxonomy & Question Bank`), **Violet** (`Exam & Frozen Snapshot`), **Cyan** (`Attempt & Telemetry`), **Amber** (`Notifications & Audit`), and **Emerald** (`Pure-Java Calculators`). Cross-module links use scalar FK IDs (`Long`) to keep aggregate boundaries crisp while enforcing PostgreSQL foreign keys.

```mermaid
classDiagram
    direction TB

    class BaseEntity {
        <<MappedSuperclass>>
        -Instant createdAt
        -Instant updatedAt
        -long version
        +touchCreated(Instant now) void
        +touchUpdated(Instant now) void
    }

    class User {
        <<Entity>>
        -Long id
        -String email
        -String passwordHash
        -String fullName
        -Role role
        -UserStatus status
        -String studentCode
        -String department
        -int failedLoginCount
        -Instant lockedUntil
    }

    class RefreshToken {
        <<Entity>>
        -Long id
        -Long userId
        -String tokenHash
        -UUID familyId
        -Instant expiresAt
        -Instant usedAt
        -Instant revokedAt
    }

    class Subject {
        <<Entity>>
        -Long id
        -String code
        -String name
        -String description
        -Long createdBy
        -Instant deletedAt
    }

    class Topic {
        <<Entity>>
        -Long id
        -Long subjectId
        -String name
        -Instant createdAt
    }

    class Question {
        <<Entity>>
        -Long id
        -Long subjectId
        -Long topicId
        -QuestionType type
        -Difficulty difficulty
        -String stem
        -String explanation
        -BigDecimal defaultMarks
        -BigDecimal numericAnswer
        -BigDecimal numericTolerance
        +addOption(QuestionOption opt) void
    }

    class QuestionOption {
        <<Entity>>
        -Long id
        -int position
        -String content
        -boolean correct
        +isCorrect() boolean
    }

    class Tag {
        <<Entity>>
        -Long id
        -String name
    }

    class Exam {
        <<Entity>>
        -Long id
        -String title
        -String description
        -Long subjectId
        -Long createdBy
        -ExamStatus status
        -Instant windowStart
        -Instant windowEnd
        -Integer durationMinutes
        -BigDecimal passingMarks
        -ResultVisibility resultVisibility
        -Instant publishedAt
        -Instant resultsPublishedAt
        +isShuffleQuestions() boolean
        +isNegativeMarking() boolean
    }

    class ExamQuestion {
        <<Entity>>
        -Long id
        -int position
        -Long questionId
        -BigDecimal marks
        -QuestionSnapshot snapshot
    }

    class QuestionSnapshot {
        <<record>>
        +Long questionId
        +QuestionType type
        +String stem
        +List~OptionSnapshot~ options
        +BigDecimal numericAnswer
        +BigDecimal tolerance
    }

    class ExamAttempt {
        <<Entity>>
        -Long id
        -long version
        -int attemptNumber
        -Long examId
        -Long studentId
        -AttemptStatus status
        -GradingStatus gradingStatus
        -Instant startedAt
        -Instant deadlineAt
        -Instant submittedAt
        -long shuffleSeed
        -BigDecimal score
    }

    class AttemptAnswer {
        <<Entity>>
        -Long id
        -Long examQuestionId
        -AnswerPayload answer
        -int clientSeq
        -Instant savedAt
        -BigDecimal awardedMarks
        -AnswerOutcome outcome
        +isBookmarked() boolean
    }

    class AttemptEvent {
        <<Entity>>
        -Long id
        -Long attemptId
        -String type
        -Instant occurredAt
        -Map~String,Object~ metadataJson
    }

    class AttemptActivityEvent {
        <<Entity>>
        -Long id
        -Long attemptId
        -AttemptActivityEventType eventType
        -Instant serverReceivedAt
        -Map~String,Object~ metadataJson
    }

    class Notification {
        <<Entity>>
        -Long id
        -Long recipientId
        -NotificationType type
        -String title
        -String message
        -String link
        -Instant readAt
        -Instant createdAt
    }

    class NotificationDispatch {
        <<Entity>>
        -Long id
        -Long examId
        -String kind
        -Instant dispatchedAt
    }

    class AuditLog {
        <<Entity>>
        -Long id
        -Long actorId
        -String actorEmail
        -String action
        -String entityType
        -Long entityId
        -String ipAddress
        -Instant createdAt
    }

    class GradingCalculator {
        <<stateless>>
        +gradeMcq() QuestionScore
        +gradeMultiSelect() QuestionScore
        +gradeNumeric() QuestionScore
        +gradeShortAnswer() QuestionScore
        +computeTotals() TotalScore
    }

    class AnalyticsCalculator {
        <<stateless>>
        +summaryStats() SummaryStats
        +histogram() List~ScoreBin~
        +difficultyP() BigDecimal
        +discriminationD() BigDecimal
    }

    BaseEntity <|-- User
    BaseEntity <|-- Subject
    BaseEntity <|-- Question
    BaseEntity <|-- Exam

    User "1" <.. "0..*" RefreshToken : userId FK
    User "1" <.. "0..*" Subject : createdBy FK
    User "1" <.. "0..*" Notification : recipientId FK
    User "1" <.. "0..*" AuditLog : actorId FK
    User "1" <.. "0..*" ExamAttempt : studentId FK

    Subject "1" <.. "0..*" Topic : subjectId FK
    Subject "1" <.. "0..*" Question : subjectId FK
    Topic "0..1" <.. "0..*" Question : topicId FK
    Subject "1" <.. "0..*" Exam : subjectId FK

    Question "1" *-- "0..*" QuestionOption : owns
    Question "*" -- "*" Tag : question_tags

    Exam "1" *-- "1..*" ExamQuestion : composes
    ExamQuestion "0..*" ..> "1" Question : questionId FK
    ExamQuestion "1" --> "1" QuestionSnapshot : freezes JSONB
    Exam "1" <.. "0..*" ExamAttempt : examId FK
    Exam "1" <.. "0..*" NotificationDispatch : examId FK

    ExamAttempt "1" *-- "0..*" AttemptAnswer : stores
    AttemptAnswer "0..*" ..> "1" ExamQuestion : examQuestionId FK
    ExamAttempt "1" <.. "0..*" AttemptEvent : attemptId FK
    ExamAttempt "1" <.. "0..*" AttemptActivityEvent : attemptId FK

    GradingCalculator ..> QuestionSnapshot : evaluates
    AnalyticsCalculator ..> ExamAttempt : aggregates

    style BaseEntity fill:#1e293b,stroke:#0f172a,stroke-width:2px,color:#ffffff
    style User fill:#fff1f2,stroke:#e11d48,stroke-width:1.8px,color:#881337
    style RefreshToken fill:#ffe4e6,stroke:#e11d48,stroke-width:1.6px,color:#881337
    style Subject fill:#eef2ff,stroke:#4f46e5,stroke-width:1.8px,color:#1e1b4b
    style Topic fill:#e0e7ff,stroke:#4f46e5,stroke-width:1.6px,color:#1e1b4b
    style Question fill:#eef2ff,stroke:#4f46e5,stroke-width:1.8px,color:#1e1b4b
    style QuestionOption fill:#e0e7ff,stroke:#6366f1,stroke-width:1.5px,color:#1e1b4b
    style Tag fill:#e0e7ff,stroke:#6366f1,stroke-width:1.5px,color:#1e1b4b
    style Exam fill:#f5f3ff,stroke:#7c3aed,stroke-width:1.8px,color:#3b0764
    style ExamQuestion fill:#ede9fe,stroke:#7c3aed,stroke-width:1.6px,color:#3b0764
    style QuestionSnapshot fill:#ddd6fe,stroke:#6d28d9,stroke-width:2px,color:#2e1065
    style ExamAttempt fill:#ecfeff,stroke:#0891b2,stroke-width:1.8px,color:#164e63
    style AttemptAnswer fill:#cffafe,stroke:#0891b2,stroke-width:1.6px,color:#164e63
    style AttemptEvent fill:#ecfeff,stroke:#06b6d4,stroke-width:1.5px,color:#164e63
    style AttemptActivityEvent fill:#ecfeff,stroke:#06b6d4,stroke-width:1.5px,color:#164e63
    style Notification fill:#fffbeb,stroke:#d97706,stroke-width:1.6px,color:#78350f
    style NotificationDispatch fill:#fef3c7,stroke:#d97706,stroke-width:1.5px,color:#78350f
    style AuditLog fill:#fef3c7,stroke:#b45309,stroke-width:1.6px,color:#78350f
    style GradingCalculator fill:#d1fae5,stroke:#059669,stroke-width:2px,color:#064e3b
    style AnalyticsCalculator fill:#d1fae5,stroke:#059669,stroke-width:2px,color:#064e3b
```

> **Core Domain Enums:** `Role` (`ADMIN`, `TEACHER`, `STUDENT`) · `UserStatus` (`ACTIVE`, `DISABLED`) · `QuestionType` (`MCQ`, `MULTI_SELECT`, `NUMERIC`, `SHORT_ANSWER`) · `Difficulty` (`EASY`, `MEDIUM`, `HARD`) · `ExamStatus` (`DRAFT`, `PUBLISHED`, `CANCELLED`, `ARCHIVED`) · `AttemptStatus` (`IN_PROGRESS`, `SUBMITTED`, `AUTO_SUBMITTED`, `VOIDED`) · `GradingStatus` (`NOT_GRADED`, `PENDING_REVIEW`, `FINALIZED`) · `ResultVisibility` (`SCORE_ONLY`, `FULL_BREAKDOWN`) · `MultiSelectScoring` (`ALL_OR_NOTHING`, `PARTIAL`)

<br />
<img src=".github/assets/section-divider.svg" alt="" width="100%" />

<a id="gof-patterns"></a>
## 🧩 5. GoF Design Patterns UML & Catalog

Color Legend: &nbsp; 🟣 **Creational** *(Indigo)* &nbsp;·&nbsp; 🔵 **Structural** *(Teal / Cyan)* &nbsp;·&nbsp; 🟠 **Behavioral** *(Amber)*

### 5.1 UML Class Diagram — 7 Primary GoF Patterns

```mermaid
classDiagram
    direction TB

    namespace Creational_Patterns {
        class ExamRulesRegistry {
            <<singleton>>
            +int MIN_DURATION_MINUTES$
            +int MAX_DURATION_MINUTES$
            +int MAX_ATTEMPTS$
            +int MAX_AUTOSAVE_BATCH$
            -ExamRulesRegistry INSTANCE$
            -ExamRulesRegistry()
            +getInstance()$ ExamRulesRegistry
            +validateDuration(int min, List v) void
            +validateMaxAttempts(int n, List v) void
            +validateNegativeRatio(BigDecimal r, List v) void
        }

        class QuestionSnapshotFactory {
            <<Component>>
            +createFrom(Question src) QuestionSnapshot
        }

        class QuestionSnapshot {
            <<record>>
            +Long questionId
            +QuestionType type
            +String stem
            +List~OptionSnapshot~ options
        }

        class NotificationFactory {
            <<Component>>
            +forExamPublished() Notification
            +forResultsPublished() Notification
            +forSubmissionReceived() Notification
        }

        class ReportRendererFactory {
            <<Component>>
            +forFormat(String fmt) ReportFormatRenderer
        }
    }

    namespace Structural_Flyweight {
        class QuestionSnapshotFlyweightCache {
            <<FlyweightFactory>>
            -int MAX_ENTRIES$
            -ConcurrentHashMap cache
            +getOrLoad(Exam exam) PublishedExamPaperFlyweight
            +evict(Long examId) void
            +size() int
        }

        class PublishedExamPaperFlyweight {
            <<record>>
            +Long examId
            +Instant publishedAt
            +Map~Long,QuestionSnapshot~ snapshots
            +Map~Long,BigDecimal~ marks
        }
    }

    namespace Behavioral_Strategy {
        class StudentQuestionMapper {
            <<Context>>
            -ShuffleStrategy deterministicShuffle
            -ShuffleStrategy noOpShuffle
            +computeQuestionOrder() List~Long~
            +mapQuestions() List~StudentQuestionDto~
        }

        class ShuffleStrategy {
            <<interface>>
            +order(List~T~ items, long seed) List~T~
        }

        class DeterministicSeedShuffleStrategy {
            +order(List~T~ items, long seed) List~T~
        }

        class NoOpShuffleStrategy {
            +order(List~T~ items, long seed) List~T~
        }
    }

    namespace Structural_ProtectionProxy {
        class StudentResultController {
            <<Client>>
            +getDetail() StudentResultDetail
            +list() Page
        }

        class StudentResultQuery {
            <<interface>>
            +listStudentResults(Long studentId, Pageable p) Page
            +getStudentResultDetail(Long attemptId, Long studentId) StudentResultDetail
        }

        class StudentResultProtectionProxy {
            <<Primary Proxy>>
            -RealStudentResultQuery realStudentResultQuery
            +listStudentResults(Long studentId, Pageable p) Page
            +getStudentResultDetail(Long attemptId, Long studentId) StudentResultDetail
            -redactKeys(StudentResultDetail d) StudentResultDetail
        }

        class RealStudentResultQuery {
            <<RealSubject>>
            -String DENSE_RANK_SQL
            +listStudentResults(Long studentId, Pageable p) Page
            +getStudentResultDetail(Long attemptId, Long studentId) StudentResultDetail
        }
    }

    namespace Structural_Bridge_Adapter {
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

        class CsvReportRenderer {
            +newWriter() TabularReportWriter
        }

        class PdfReportRenderer {
            +newWriter() TabularReportWriter
        }

        class TabularReportWriter {
            <<interface>>
            +writeTitle(String title, String sub) void
            +writeKpiSummary() void
            +writeTable(List headers, List rows) void
            +finish() byte[]
        }

        class CommonsCsvWriterAdapter {
            -CSVPrinter printer
            +sanitizeCsvCell(String v) String
        }

        class OpenPdfDocumentAdapter {
            -Document document
            +writeTable(List headers, List rows) void
            +finish() byte[]
        }

        class BearerTokenResolver {
            <<interface>>
            +resolve(HttpServletRequest req) String
        }

        class CookieOrHeaderBearerTokenResolver {
            +resolve(HttpServletRequest req) String
        }
    }

    QuestionSnapshotFactory ..> QuestionSnapshot : creates
    QuestionSnapshotFlyweightCache "1" o-- "0..256" PublishedExamPaperFlyweight : shares intrinsic
    QuestionSnapshot ..> PublishedExamPaperFlyweight : cached in

    StudentQuestionMapper o--> ShuffleStrategy : delegates ordering
    ShuffleStrategy <|.. DeterministicSeedShuffleStrategy
    ShuffleStrategy <|.. NoOpShuffleStrategy

    StudentResultController --> StudentResultQuery : uses
    StudentResultQuery <|.. StudentResultProtectionProxy
    StudentResultQuery <|.. RealStudentResultQuery
    StudentResultProtectionProxy --> RealStudentResultQuery : delegates after 404/409

    ReportRendererFactory ..> ReportFormatRenderer : creates renderer
    ExamResultReport o--> ReportFormatRenderer : bridges M+N
    ExamResultReport <|-- SummaryResultReport
    ExamResultReport <|-- DetailedResultReport
    ReportFormatRenderer <|.. CsvReportRenderer
    ReportFormatRenderer <|.. PdfReportRenderer
    ReportFormatRenderer ..> TabularReportWriter : adapts
    TabularReportWriter <|.. CommonsCsvWriterAdapter
    TabularReportWriter <|.. OpenPdfDocumentAdapter
    BearerTokenResolver <|.. CookieOrHeaderBearerTokenResolver

    style ExamRulesRegistry fill:#eef2ff,stroke:#4f46e5,stroke-width:2px,color:#1e1b4b
    style QuestionSnapshotFactory fill:#eef2ff,stroke:#4f46e5,stroke-width:2px,color:#1e1b4b
    style QuestionSnapshot fill:#e0e7ff,stroke:#4338ca,stroke-width:1.8px,color:#1e1b4b
    style NotificationFactory fill:#eef2ff,stroke:#6366f1,stroke-width:1.6px,color:#1e1b4b
    style ReportRendererFactory fill:#eef2ff,stroke:#6366f1,stroke-width:1.6px,color:#1e1b4b

    style QuestionSnapshotFlyweightCache fill:#ecfeff,stroke:#0891b2,stroke-width:2px,color:#164e63
    style PublishedExamPaperFlyweight fill:#cffafe,stroke:#0e7490,stroke-width:1.8px,color:#164e63

    style StudentQuestionMapper fill:#fffbeb,stroke:#d97706,stroke-width:2px,color:#78350f
    style ShuffleStrategy fill:#fef3c7,stroke:#b45309,stroke-width:2px,color:#78350f
    style DeterministicSeedShuffleStrategy fill:#fffbeb,stroke:#f59e0b,stroke-width:1.6px,color:#78350f
    style NoOpShuffleStrategy fill:#fffbeb,stroke:#f59e0b,stroke-width:1.6px,color:#78350f

    style StudentResultController fill:#f0fdfa,stroke:#0d9488,stroke-width:1.6px,color:#134e4a
    style StudentResultQuery fill:#ccfbf1,stroke:#0f766e,stroke-width:2px,color:#134e4a
    style StudentResultProtectionProxy fill:#ffe4e6,stroke:#e11d48,stroke-width:2px,color:#881337
    style RealStudentResultQuery fill:#f0fdfa,stroke:#0d9488,stroke-width:1.8px,color:#134e4a

    style ExamResultReport fill:#cffafe,stroke:#0e7490,stroke-width:2px,color:#164e63
    style SummaryResultReport fill:#ecfeff,stroke:#0891b2,stroke-width:1.6px,color:#164e63
    style DetailedResultReport fill:#ecfeff,stroke:#0891b2,stroke-width:1.6px,color:#164e63
    style ReportFormatRenderer fill:#ccfbf1,stroke:#0f766e,stroke-width:2px,color:#134e4a
    style CsvReportRenderer fill:#f0fdfa,stroke:#0d9488,stroke-width:1.6px,color:#134e4a
    style PdfReportRenderer fill:#f0fdfa,stroke:#0d9488,stroke-width:1.6px,color:#134e4a
    style TabularReportWriter fill:#d1fae5,stroke:#059669,stroke-width:2px,color:#064e3b
    style CommonsCsvWriterAdapter fill:#ecfdf5,stroke:#10b981,stroke-width:1.6px,color:#064e3b
    style OpenPdfDocumentAdapter fill:#ecfdf5,stroke:#10b981,stroke-width:1.6px,color:#064e3b
    style BearerTokenResolver fill:#d1fae5,stroke:#059669,stroke-width:1.8px,color:#064e3b
    style CookieOrHeaderBearerTokenResolver fill:#ecfdf5,stroke:#10b981,stroke-width:1.6px,color:#064e3b
```

### 5.2 UML Class Diagram — 5 Bonus GoF Patterns

```mermaid
classDiagram
    direction LR

    namespace Behavioral_Observer {
        class DomainEvents {
            <<common.event>>
            +ExamPublishedEvent
            +ExamCancelledEvent
            +AttemptSubmittedEvent
            +AttemptsPendingReviewEvent
            +ResultsPublishedEvent
            +AuditEvent
        }
        class NotificationEventListener {
            <<AFTER_COMMIT>>
            +onExamPublished() void
            +onAttemptSubmitted() void
            +onResultsPublished() void
        }
        class AuditEventListener {
            <<REQUIRES_NEW>>
            +onAuditEvent() void
        }
    }

    namespace Behavioral_State {
        class ExamService {
            +publish() ExamDetail
            +cancel() ExamDetail
            +archive() ExamDetail
        }
        class AttemptFinalizer {
            +submitByStudent() SubmissionResponse
            +finalizeExpiredInNewTx() boolean
        }
        class LifecycleEnums {
            <<enums>>
            +ExamStatus
            +AttemptStatus
            +GradingStatus
        }
    }

    namespace Behavioral_ChainOfResp {
        class RequestIdFilter {
            +doFilterInternal() void
        }
        class MdcUserIdFilter {
            +doFilterInternal() void
        }
        class WebJwtSilentRefreshFilter {
            +doFilterInternal() void
        }
        class CsrfCookieFilter {
            +doFilterInternal() void
        }
    }

    namespace Structural_Facade {
        class AnalyticsService {
            <<Facade>>
            +getExamSummary() ExamSummary
            +getScoreDistribution() ScoreDistribution
            +getQuestionAnalysis() List
        }
        class ResultExportService {
            <<Facade>>
            +exportExamResults() ExportFile
        }
    }

    namespace Behavioral_TemplateMethod {
        class AbstractCsvProcessor~T~ {
            <<abstract>>
            +processUpload() List~T~
            #validateAndProcessRow()* T
        }
        class QuestionCsvService {
            #validateAndProcessRow() Question
        }
    }

    DomainEvents ..> NotificationEventListener : notifies
    DomainEvents ..> AuditEventListener : notifies
    ExamService --> LifecycleEnums : guards HTTP 409
    AttemptFinalizer --> LifecycleEnums : guards HTTP 409
    RequestIdFilter --> MdcUserIdFilter : next
    MdcUserIdFilter --> WebJwtSilentRefreshFilter : next
    WebJwtSilentRefreshFilter --> CsrfCookieFilter : next
    AbstractCsvProcessor~T~ <|-- QuestionCsvService

    style DomainEvents fill:#fef3c7,stroke:#d97706,stroke-width:2px,color:#78350f
    style NotificationEventListener fill:#fffbeb,stroke:#f59e0b,stroke-width:1.6px,color:#78350f
    style AuditEventListener fill:#fffbeb,stroke:#f59e0b,stroke-width:1.6px,color:#78350f
    style ExamService fill:#eef2ff,stroke:#4f46e5,stroke-width:1.8px,color:#1e1b4b
    style AttemptFinalizer fill:#eef2ff,stroke:#4f46e5,stroke-width:1.8px,color:#1e1b4b
    style LifecycleEnums fill:#e0e7ff,stroke:#4338ca,stroke-width:1.8px,color:#1e1b4b
    style RequestIdFilter fill:#fff1f2,stroke:#e11d48,stroke-width:1.6px,color:#881337
    style MdcUserIdFilter fill:#ffe4e6,stroke:#e11d48,stroke-width:1.6px,color:#881337
    style WebJwtSilentRefreshFilter fill:#fff1f2,stroke:#db2777,stroke-width:1.6px,color:#831843
    style CsrfCookieFilter fill:#fce7f3,stroke:#be185d,stroke-width:1.6px,color:#831843
    style AnalyticsService fill:#ecfeff,stroke:#0891b2,stroke-width:2px,color:#164e63
    style ResultExportService fill:#cffafe,stroke:#0e7490,stroke-width:2px,color:#164e63
    style AbstractCsvProcessor fill:#d1fae5,stroke:#059669,stroke-width:2px,color:#064e3b
    style QuestionCsvService fill:#ecfdf5,stroke:#10b981,stroke-width:1.8px,color:#064e3b
```

### 5.3 Complete 12-Pattern Implementation Index

| # | Pattern | Type | Tier | Implementing Class(es) | Source Links |
| :---: | :--- | :---: | :---: | :--- | :--- |
| **1** | **Singleton** | 🟣 Creational | `Required` | `ExamRulesRegistry` *(Bill Pugh inner static `Holder`)* | [`ExamRulesRegistry.java`](backend/src/main/java/com/examforge/exam/ExamRulesRegistry.java) |
| **2** | **Factory Method** | 🟣 Creational | `Required` | `QuestionSnapshotFactory`, `NotificationFactory`, `ReportRendererFactory` | [`QuestionSnapshotFactory.java`](backend/src/main/java/com/examforge/exam/snapshot/QuestionSnapshotFactory.java) · [`NotificationFactory.java`](backend/src/main/java/com/examforge/notification/factory/NotificationFactory.java) · [`ReportRendererFactory.java`](backend/src/main/java/com/examforge/result/export/bridge/ReportRendererFactory.java) |
| **3** | **Adapter** | 🔵 Structural | `Required` | `CookieOrHeaderBearerTokenResolver`, `CommonsCsvWriterAdapter`, `OpenPdfDocumentAdapter`, `SnapshotGradingAdapter` | [`CookieOrHeaderBearerTokenResolver.java`](backend/src/main/java/com/examforge/security/CookieOrHeaderBearerTokenResolver.java) · [`export/adapter/`](backend/src/main/java/com/examforge/result/export/adapter) · [`SnapshotGradingAdapter.java`](backend/src/main/java/com/examforge/grading/engine/SnapshotGradingAdapter.java) |
| **4** | **Protection Proxy** | 🔵 Structural | `Required` | `StudentResultProtectionProxy` (`@Primary` → `RealStudentResultQuery`) | [`StudentResultProtectionProxy.java`](backend/src/main/java/com/examforge/result/service/StudentResultProtectionProxy.java) |
| **5** | **Flyweight** | 🔵 Structural | `Required` | `QuestionSnapshotFlyweightCache`, `PublishedExamPaperFlyweight` *(cap 256)* | [`attempt/flyweight/`](backend/src/main/java/com/examforge/attempt/flyweight) |
| **6** | **Bridge** | 🔵 Structural | `Required` | `ExamResultReport` (`Summary` / `Detailed`) ↔ `ReportFormatRenderer` (`Csv` / `Pdf`) | [`result/export/bridge/`](backend/src/main/java/com/examforge/result/export/bridge) |
| **7** | **Strategy** | 🟠 Behavioral | `Bonus` | `ShuffleStrategy` (`DeterministicSeedShuffleStrategy`, `NoOpShuffleStrategy`) | [`attempt/shuffle/`](backend/src/main/java/com/examforge/attempt/shuffle) |
| **8** | **Observer** | 🟠 Behavioral | `Bonus` | `NotificationEventListener` (`AFTER_COMMIT`), `AuditEventListener` (`REQUIRES_NEW`) | [`NotificationEventListener.java`](backend/src/main/java/com/examforge/notification/listener/NotificationEventListener.java) · [`AuditEventListener.java`](backend/src/main/java/com/examforge/audit/listener/AuditEventListener.java) |
| **9** | **State** | 🟠 Behavioral | `Bonus` | `ExamStatus`, `AttemptStatus`, `GradingStatus` + lifecycle guards | [`ExamStatus.java`](backend/src/main/java/com/examforge/exam/ExamStatus.java) · [`AttemptStatus.java`](backend/src/main/java/com/examforge/attempt/AttemptStatus.java) · [`AttemptFinalizer.java`](backend/src/main/java/com/examforge/attempt/service/AttemptFinalizer.java) |
| **10** | **Chain of Resp.** | 🟠 Behavioral | `Bonus` | Dual `SecurityFilterChain` + `RequestIdFilter`, `MdcUserIdFilter`, `WebJwtSilentRefreshFilter`, `CsrfCookieFilter` | [`SecurityConfig.java`](backend/src/main/java/com/examforge/security/SecurityConfig.java) · [`RequestIdFilter.java`](backend/src/main/java/com/examforge/common/web/RequestIdFilter.java) · [`MdcUserIdFilter.java`](backend/src/main/java/com/examforge/security/MdcUserIdFilter.java) |
| **11** | **Facade** | 🔵 Structural | `Bonus` | `AnalyticsService`, `ResultExportService` | [`AnalyticsService.java`](backend/src/main/java/com/examforge/analytics/service/AnalyticsService.java) · [`ResultExportService.java`](backend/src/main/java/com/examforge/result/export/ResultExportService.java) |
| **12** | **Template Method** | 🟠 Behavioral | `Bonus` | `AbstractCsvProcessor<T>` → `QuestionCsvService` | [`AbstractCsvProcessor.java`](backend/src/main/java/com/examforge/question/importexport/AbstractCsvProcessor.java) · [`QuestionCsvService.java`](backend/src/main/java/com/examforge/question/importexport/QuestionCsvService.java) |

<br />
<img src=".github/assets/section-divider.svg" alt="" width="100%" />

<a id="sequence-diagrams"></a>
## 🔄 6. UML Sequence Diagrams

### 6.1 Live Exam Attempt, Lock-Safe Autosave & Submit vs. Sweeper Race

Shows how ExamForge guarantees **zero double-starts** (`ATT-08`), **parallel conflict-free autosaves** (`ATT-21`), **stale-packet rejection**, and **exactly-once atomic finalization** (`ATT-22`) when a student submits at the exact millisecond the 15 s deadline sweeper fires.

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'actorBkg': '#eef2ff', 'actorBorder': '#4f46e5', 'actorTextColor': '#1e1b4b', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fef3c7', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#e0e7ff', 'labelBoxBorderColor': '#4f46e5', 'labelTextColor': '#1e1b4b'}}}%%
sequenceDiagram
    autonumber
    actor Student
    participant UI as Exam Runner UI
    participant Start as AttemptStartService
    participant Cache as FlyweightCache
    participant Save as AttemptAnswerService
    participant Fin as AttemptFinalizer
    participant Sweep as AttemptDeadlineSweeper
    participant Grade as GradingService
    participant PG as PostgreSQL 17
    participant Bus as Event Listeners

    rect rgba(79, 70, 229, 0.10)
        Note over Student,PG: Phase 1 — Idempotent Start / Resume (ATT-08)
        Student->>UI: Click "Start Exam"
        UI->>Start: POST /api/v1/student/exams/{examId}/attempts
        Start->>PG: INSERT exam_attempts (partial UK uq_attempt_in_progress)
        alt Concurrent duplicate start click
            PG-->>Start: Unique violation → resume existing IN_PROGRESS row
        else New attempt
            Start->>Start: computeDeadline = min(now + duration, windowEnd)
            PG-->>Start: Attempt created with random shuffleSeed
        end
        Start->>Cache: getOrLoad(exam)
        Cache-->>Start: PublishedExamPaperFlyweight (immutable JSONB snapshots)
        Start->>Start: ShuffleStrategy.order(questionIds, shuffleSeed)
        Start-->>UI: 200/201 AttemptSessionResponse (keys stripped + UTC deadlineAt)
    end

    rect rgba(8, 145, 178, 0.11)
        Note over Student,PG: Phase 2 — Concurrent Lock-Safe Autosave (ATT-21)
        Student->>UI: Select option (clientSeq = 7)
        UI->>Save: PUT /api/v1/attempts/{id}/answers [batch <= 50]
        Save->>PG: SELECT ... FROM exam_attempts WHERE id = ? FOR SHARE
        PG-->>Save: Shared row lock (parallel autosaves allowed)
        alt incoming.clientSeq > stored.clientSeq
            Save->>PG: UPSERT attempt_answers (JSONB payload, clientSeq = 7)
            Save-->>UI: 200 SaveAck (SAVED)
        else Delayed out-of-order retry (clientSeq <= stored)
            Save-->>UI: 200 SaveAck (IGNORED_STALE)
        end
    end

    rect rgba(217, 119, 6, 0.12)
        Note over Student,Bus: Phase 3 — Manual Submit vs. 15s Sweeper Race (ATT-22)
        par Student submits near deadline
            Student->>UI: Click "Submit Exam"
            UI->>Fin: POST /api/v1/attempts/{id}/submit (finalAnswers)
            Fin->>PG: findByIdForUpdate(id) [SELECT ... FOR UPDATE]
            Note over PG: Waits for active FOR SHARE autosaves to commit
            alt now <= deadlineAt + 5s grace
                Fin->>PG: Apply finalAnswers batch & set status = SUBMITTED
            else Past grace window
                Fin->>PG: Ignore lateAnswers & set status = AUTO_SUBMITTED
            end
            Fin->>Grade: gradeAttempt(attempt, frozen snapshots)
            Grade-->>Fin: BigDecimal totals + GradingStatus
            Fin->>PG: COMMIT transaction
            Fin-)Bus: AttemptSubmittedEvent (AFTER_COMMIT)
            opt Contains SHORT_ANSWER questions
                Fin-)Bus: AttemptsPendingReviewEvent (AFTER_COMMIT)
            end
            Fin-->>UI: 200 SubmissionResponse (idempotent on retry)
        and Scheduled sweeper fires every 15s
            Sweep->>PG: findExpiredInProgressIds(now - 5s, limit 50)
            Sweep->>Fin: finalizeExpiredInNewTx(id) [REQUIRES_NEW]
            Fin->>PG: findByIdForUpdate(id) [blocks until winner commits]
            PG-->>Fin: status != IN_PROGRESS (already finalized)
            Fin-->>Sweep: return false (no-op, zero duplicate events)
        end
    end
```

### 6.2 Authentication, Silent Cookie Refresh & Token Reuse Revocation

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'actorBkg': '#fff1f2', 'actorBorder': '#e11d48', 'actorTextColor': '#881337', 'signalColor': '#334155', 'noteBkgColor': '#ede9fe', 'noteBorderColor': '#7c3aed', 'noteTextColor': '#3b0764', 'labelBoxBkgColor': '#ffe4e6', 'labelBoxBorderColor': '#e11d48', 'labelTextColor': '#881337'}}}%%
sequenceDiagram
    autonumber
    actor User
    participant Filter as WebJwtSilentRefreshFilter
    participant Auth as AuthService
    participant PG as PostgreSQL 17
    participant Cookie as AuthCookieService

    rect rgba(5, 150, 105, 0.10)
        Note over User,Cookie: Login + Lockout Guard (5 failures → 15-min HTTP 423)
        User->>Auth: POST /api/v1/auth/login (email, password)
        Auth->>PG: Find user by lowercase email
        alt Account locked (lockedUntil > now)
            Auth-->>User: 423 Locked
        else Bad password or missing / disabled user
            Auth->>PG: Increment failedLoginCount (lock at 5)
            Auth-->>User: 401 Unauthorized (identical body prevents enumeration)
        else Valid BCrypt match
            Auth->>PG: Reset failedLoginCount + store SHA-256(refreshToken) + familyId
            Auth->>Cookie: Emit HttpOnly ef_access (15m) + ef_refresh + XSRF-TOKEN
            Auth-->>User: 200 OK (JWT pair / role workspace redirect)
        end
    end

    rect rgba(225, 29, 72, 0.10)
        Note over User,Cookie: Transparent Refresh Rotation & Theft Detection
        User->>Filter: GET /student/exams (expired ef_access, valid ef_refresh)
        Filter->>Auth: rotateRefreshToken(rawToken)
        Auth->>PG: Lookup refresh_tokens by SHA-256 hash
        alt Token valid & unused (usedAt IS NULL, revokedAt IS NULL)
            Auth->>PG: Set usedAt = now & insert replacement in same familyId
            Auth->>Cookie: Set fresh ef_access + rotated ef_refresh
            Filter-->>User: 200 OK (seamless continuation)
        else Token ALREADY USED (suspected replay / theft)
            Auth->>PG: UPDATE refresh_tokens SET revokedAt = now WHERE familyId = ?
            Auth->>Cookie: Clear auth cookies
            Filter-->>User: 302 /login (or 401 API) — entire family revoked
        end
    end
```

### 6.3 Manual Grading, Result Publication, Protection Proxy & Export Bridge

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'actorBkg': '#ecfdf5', 'actorBorder': '#059669', 'actorTextColor': '#064e3b', 'signalColor': '#334155', 'noteBkgColor': '#cffafe', 'noteBorderColor': '#0891b2', 'noteTextColor': '#164e63', 'labelBoxBkgColor': '#d1fae5', 'labelBoxBorderColor': '#059669', 'labelTextColor': '#064e3b'}}}%%
sequenceDiagram
    autonumber
    actor Teacher
    actor Student
    participant MGrade as ManualGradingService
    participant Pub as ResultPublicationService
    participant Proxy as StudentResultProtectionProxy
    participant Real as RealStudentResultQuery
    participant Exp as ResultExportService
    participant Bridge as ExamResultReport + Renderer
    participant Adapt as TabularReportWriter
    participant PG as PostgreSQL 17
    participant Bus as NotificationListener

    rect rgba(5, 150, 105, 0.10)
        Note over Teacher,PG: Manual Short-Answer Scoring & Finalization
        Teacher->>MGrade: PUT /api/v1/attempts/{id}/manual-grades
        MGrade->>PG: Update SHORT_ANSWER awardedMarks + feedback
        Teacher->>MGrade: POST /api/v1/attempts/{id}/finalize
        MGrade->>PG: Recompute BigDecimal total & set FINALIZED
    end

    rect rgba(225, 29, 72, 0.09)
        Note over Student,Bus: Pre-Publish 409 Gate & Result Publication
        Student->>Proxy: GET /api/v1/student/results/{attemptId}
        Proxy->>PG: Verify attempt.studentId == currentUser
        Proxy-->>Student: 409 Conflict (RESULTS_NOT_READY)
        Teacher->>Pub: POST /api/v1/exams/{examId}/results/publish
        Pub->>PG: Set exams.results_published_at = now
        Pub-)Bus: ResultsPublishedEvent (AFTER_COMMIT)
        Bus->>PG: Insert student notifications (REQUIRES_NEW)
    end

    rect rgba(8, 145, 178, 0.10)
        Note over Student,PG: Protection Proxy Gated Student Read
        Student->>Proxy: GET /api/v1/student/results/{attemptId}
        alt Attempt belongs to another student
            Proxy-->>Student: 404 Not Found (stealth IDOR guard)
        else Owner + published + FINALIZED
            Proxy->>Real: getStudentResultDetail(attemptId, studentId)
            Real->>PG: Query answers + PostgreSQL DENSE_RANK()
            Real-->>Proxy: Full StudentResultDetail
            alt visibility == SCORE_ONLY
                Proxy->>Proxy: redactKeys(detail)
            end
            Proxy-->>Student: 200 OK (policy-compliant breakdown)
        end
    end

    rect rgba(124, 58, 237, 0.10)
        Note over Teacher,Adapt: Bridge + Adapter CSV / PDF Export
        Teacher->>Exp: GET /api/v1/exams/{examId}/results/export?format=pdf&view=detailed
        Exp->>PG: Verify ownership + load ExamExportData
        Exp->>Bridge: ReportRendererFactory.forFormat("pdf") + DetailedResultReport
        Bridge->>Adapt: newWriter() → OpenPdfDocumentAdapter / CommonsCsvWriterAdapter
        Adapt-->>Exp: byte[] document (formula-safe CSV)
        Exp-->>Teacher: 200 OK (Content-Disposition: attachment)
    end
```

### 6.4 Exam Publish Snapshot Freeze & Key-Correction Regrade

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'actorBkg': '#f5f3ff', 'actorBorder': '#7c3aed', 'actorTextColor': '#3b0764', 'signalColor': '#334155', 'noteBkgColor': '#fef3c7', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#ede9fe', 'labelBoxBorderColor': '#7c3aed', 'labelTextColor': '#3b0764'}}}%%
sequenceDiagram
    autonumber
    actor Teacher
    participant ExamSvc as ExamService
    participant SnapFac as QuestionSnapshotFactory
    participant Cache as FlyweightCache
    participant PubSvc as ResultPublicationService
    participant Grade as GradingService
    participant PG as PostgreSQL 17

    rect rgba(79, 70, 229, 0.10)
        Note over Teacher,PG: Publish Freezes Bank State (Immutable JSONB Snapshots)
        Teacher->>ExamSvc: POST /api/v1/exams/{id}/publish
        ExamSvc->>ExamSvc: ExamRulesRegistry.getInstance() validation
        loop Each assigned ExamQuestion
            ExamSvc->>SnapFac: createFrom(question)
            SnapFac-->>ExamSvc: Immutable QuestionSnapshot record
        end
        ExamSvc->>PG: Persist JSONB snapshots & status = PUBLISHED
        ExamSvc-->>Teacher: 200 ExamDetail
    end

    rect rgba(217, 119, 6, 0.11)
        Note over Teacher,PG: Locked Answer-Key Correction & Regrade (commit ee6ebb2)
        Teacher->>PubSvc: PUT /api/v1/exams/{examId}/questions/{eqId}/answer-key
        PubSvc->>PG: Acquire PESSIMISTIC_WRITE lock on Exam row
        PubSvc->>PG: Update frozen snapshot answer key in exam_questions
        PubSvc->>Cache: evict(examId)
        Teacher->>PubSvc: POST /api/v1/exams/{examId}/regrade
        PubSvc->>PG: Acquire PESSIMISTIC_WRITE lock on Exam row
        PubSvc->>Grade: Re-evaluate all submitted attempts via GradingCalculator
        PG-->>PubSvc: Commit updated BigDecimal scores & outcomes
        PubSvc-->>Teacher: 200 RegradeResponse (regraded, changed)
    end
```

<br />
<img src=".github/assets/section-divider.svg" alt="" width="100%" />

<a id="state-diagrams"></a>
## 🚦 7. State Machine & Activity Diagrams

### 7.1 UML State Machines — Exam, Attempt & Grading Lifecycles

Illegal transitions are rejected on the server with **HTTP `409 Conflict`** (`INVALID_STATE` or `ATTEMPT_CLOSED`).

```mermaid
stateDiagram-v2
    direction LR

    state "Exam Lifecycle (ExamStatus)" as ExamSM {
        [*] --> DRAFT : Create draft
        DRAFT --> PUBLISHED : publish() [freeze JSONB]
        PUBLISHED --> CANCELLED : cancel(reason)
        PUBLISHED --> ARCHIVED : archive()
        CANCELLED --> ARCHIVED : archive()
        ARCHIVED --> [*]
    }

    state "Attempt Lifecycle (AttemptStatus)" as AttemptSM {
        [*] --> IN_PROGRESS : startOrResume()
        IN_PROGRESS --> SUBMITTED : submit [<= deadline + 5s]
        IN_PROGRESS --> AUTO_SUBMITTED : past grace / 15s sweeper
        SUBMITTED --> VOIDED : admin void
        AUTO_SUBMITTED --> VOIDED : admin void
        VOIDED --> [*]
    }

    state "Grading Lifecycle (GradingStatus)" as GradingSM {
        [*] --> NOT_GRADED : Attempt started
        NOT_GRADED --> FINALIZED : Auto-grade [objective only]
        NOT_GRADED --> PENDING_REVIEW : Auto-grade [has SHORT_ANSWER]
        PENDING_REVIEW --> FINALIZED : Manual grade + finalize()
        FINALIZED --> FINALIZED : Key fix + regradeExam()
    }

    classDef sDraft fill:#eef2ff,stroke:#4f46e5,stroke-width:2px,color:#1e1b4b
    classDef sActive fill:#ecfeff,stroke:#0891b2,stroke-width:2px,color:#164e63
    classDef sDone fill:#d1fae5,stroke:#059669,stroke-width:2px,color:#064e3b
    classDef sWarn fill:#fef3c7,stroke:#d97706,stroke-width:2px,color:#78350f
    classDef sDanger fill:#ffe4e6,stroke:#e11d48,stroke-width:2px,color:#881337
    classDef sArch fill:#f5f3ff,stroke:#7c3aed,stroke-width:2px,color:#3b0764

    class DRAFT,NOT_GRADED sDraft
    class PUBLISHED,IN_PROGRESS sActive
    class SUBMITTED,FINALIZED sDone
    class AUTO_SUBMITTED,PENDING_REVIEW sWarn
    class CANCELLED,VOIDED sDanger
    class ARCHIVED sArch
```

### 7.2 UML Activity Diagram — End-to-End Assessment Pipeline

```mermaid
flowchart LR
    S1(["1. Author Bank<br/>Questions & CSV"]):::indigo --> S2["2. Build Exam<br/>4-Step Wizard<br/>(DRAFT)"]:::indigo
    S2 --> S3["3. Publish<br/>Freeze JSONB<br/>Snapshots"]:::violet
    S3 --> S4["4. Student Start<br/>Flyweight + Seeded<br/>Shuffle"]:::cyan
    S4 --> S5["5. Autosave Loop<br/>FOR SHARE +<br/>clientSeq + Signals"]:::cyan
    S5 --> D1{"Manual Submit<br/>or 15s Sweeper?"}:::amber
    D1 -->|Manual| S6["6. FOR UPDATE Lock<br/>Auto-Grade Objective<br/>(BigDecimal)"]:::teal
    D1 -->|Expired| S6
    S6 --> D2{"Has Short<br/>Answers?"}:::amber
    D2 -->|Yes| S7["7. Manual Review<br/>Teacher Scores &<br/>Finalizes"]:::rose
    D2 -->|No| S8["8. Publish Results<br/>DENSE_RANK +<br/>Proxy Gate"]:::emerald
    S7 --> S8
    S8 --> S9(["9. Insights & Exports<br/>Chart.js · p / D ·<br/>CSV & PDF"]):::done

    classDef indigo fill:#eef2ff,stroke:#4f46e5,stroke-width:2px,color:#1e1b4b
    classDef violet fill:#f5f3ff,stroke:#7c3aed,stroke-width:2px,color:#3b0764
    classDef cyan fill:#ecfeff,stroke:#0891b2,stroke-width:2px,color:#164e63
    classDef amber fill:#fef3c7,stroke:#d97706,stroke-width:2px,color:#78350f
    classDef teal fill:#ccfbf1,stroke:#0d9488,stroke-width:2px,color:#134e4a
    classDef rose fill:#ffe4e6,stroke:#e11d48,stroke-width:2px,color:#881337
    classDef emerald fill:#d1fae5,stroke:#059669,stroke-width:2px,color:#064e3b
    classDef done fill:#059669,stroke:#064e3b,stroke-width:2px,color:#ffffff
```

<br />
<img src=".github/assets/section-divider.svg" alt="" width="100%" />

<a id="er-schema"></a>
## 🗄️ 8. Database Schema (ER Diagram)

Managed strictly via **7 append-only Flyway migrations** (`V1`–`V7`, validated at startup with `spring.jpa.hibernate.ddl-auto=validate`).

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'primaryColor': '#eef2ff', 'primaryBorderColor': '#4f46e5', 'primaryTextColor': '#0f172a', 'lineColor': '#0891b2', 'secondaryColor': '#ecfeff', 'tertiaryColor': '#ecfdf5', 'attributeBackgroundColorOdd': '#ffffff', 'attributeBackgroundColorEven': '#f8fafc'}}}%%
erDiagram
    users {
        bigint id PK
        varchar email UK "case-insensitive"
        varchar password_hash
        varchar full_name
        varchar role
        varchar status
        int failed_login_count
        timestamptz locked_until
        bigint version
    }

    refresh_tokens {
        bigint id PK
        bigint user_id FK
        varchar token_hash UK "SHA-256"
        uuid family_id
        timestamptz expires_at
        timestamptz used_at
        timestamptz revoked_at
    }

    subjects {
        bigint id PK
        varchar code UK "UPPERCASE"
        varchar name
        bigint created_by FK
        timestamptz deleted_at
        bigint version
    }

    topics {
        bigint id PK
        bigint subject_id FK
        varchar name UK "subject-scoped"
        timestamptz created_at
    }

    tags {
        bigint id PK
        varchar name UK "lowercase"
    }

    questions {
        bigint id PK
        bigint subject_id FK
        bigint topic_id FK
        bigint created_by FK
        varchar type
        varchar difficulty
        text stem
        numeric default_marks
        numeric numeric_answer
        numeric numeric_tolerance
        timestamptz deleted_at
        bigint version
    }

    question_options {
        bigint id PK
        bigint question_id FK
        int position
        text content
        boolean correct
    }

    question_tags {
        bigint question_id FK
        bigint tag_id FK
    }

    exams {
        bigint id PK
        bigint subject_id FK
        bigint created_by FK
        varchar title
        varchar status
        timestamptz window_start
        timestamptz window_end
        int duration_minutes
        numeric passing_marks
        varchar result_visibility
        timestamptz published_at
        timestamptz results_published_at
        bigint version
    }

    exam_questions {
        bigint id PK
        bigint exam_id FK
        bigint question_id FK
        int position "deferrable UK"
        numeric marks
        jsonb snapshot "frozen at publish"
    }

    exam_attempts {
        bigint id PK
        bigint exam_id FK
        bigint student_id FK
        int attempt_number
        varchar status "partial UK IN_PROGRESS"
        varchar grading_status
        timestamptz started_at
        timestamptz deadline_at
        timestamptz submitted_at
        bigint shuffle_seed
        numeric score
        bigint version
    }

    attempt_answers {
        bigint id PK
        bigint attempt_id FK
        bigint exam_question_id FK
        jsonb answer_payload
        int client_seq "monotonic guard"
        boolean bookmarked
        numeric awarded_marks
        varchar outcome
    }

    attempt_events {
        bigint id PK
        bigint attempt_id FK
        varchar type
        timestamptz occurred_at
        jsonb metadata_json
    }

    attempt_activity_events {
        bigint id PK
        bigint attempt_id FK
        varchar event_type
        timestamptz server_received_at
        jsonb metadata_json
    }

    notifications {
        bigint id PK
        bigint recipient_id FK
        varchar type
        varchar title
        text message
        timestamptz read_at
    }

    notification_dispatches {
        bigint id PK
        bigint exam_id FK
        varchar kind "idempotent 24h/1h"
        timestamptz dispatched_at
    }

    audit_logs {
        bigint id PK
        bigint actor_id FK
        varchar actor_email
        varchar action
        varchar entity_type
        bigint entity_id
        varchar ip_address
        timestamptz created_at
    }

    users ||--o{ refresh_tokens : holds
    users ||--o{ subjects : creates
    users ||--o{ questions : authors
    users ||--o{ exams : authors
    users ||--o{ exam_attempts : takes
    users ||--o{ notifications : receives
    users ||--o{ audit_logs : performs

    subjects ||--o{ topics : contains
    subjects ||--o{ questions : categorizes
    topics |o--o{ questions : scopes
    subjects ||--o{ exams : belongs_to

    questions ||--o{ question_options : defines
    questions ||--o{ question_tags : tagged_with
    tags ||--o{ question_tags : labels

    exams ||--o{ exam_questions : composes
    questions ||--o{ exam_questions : referenced_by
    exams ||--o{ exam_attempts : receives
    exams ||--o{ notification_dispatches : schedules

    exam_attempts ||--o{ attempt_answers : stores
    exam_questions ||--o{ attempt_answers : answered_in
    exam_attempts ||--o{ attempt_events : records
    exam_attempts ||--o{ attempt_activity_events : "tracks signals"
```

<details>
<summary><strong>📜 Flyway Migrations (<code>V1</code>–<code>V7</code>) &amp; Database Locking Controls</strong></summary>

| Script | Tables | Key Constraints |
| :--- | :---: | :--- |
| `V1__identity.sql` | 2 | `users`, `refresh_tokens`; case-insensitive `uq_users_email`, lockout timestamps, token families |
| `V2__taxonomy.sql` | 2 | `subjects`, `topics`; uppercase subject codes, subject-scoped unique topic names |
| `V3__question_bank.sql` | 4 | `questions`, `question_options`, `tags`, `question_tags`; soft delete, numeric tolerance |
| `V4__exams.sql` | 2 | `exams`, `exam_questions`; deferrable `uq_exam_position`, frozen `JSONB` snapshot |
| `V5__attempts.sql` | 3 | `exam_attempts`, `attempt_answers`, `attempt_events`; partial unique `uq_attempt_in_progress` |
| `V6__notifications_audit.sql` | 3 | `notifications`, `notification_dispatches`, `audit_logs`; idempotent 24 h / 1 h reminder keys |
| `V7__attempt_activity_events.sql` | 1 | `attempt_activity_events`; throttled focus/copy/paste signals with server UTC timestamps |

**Four PostgreSQL Concurrency Mechanisms:**
1. **`uq_attempt_in_progress`** — Partial unique index allowing at most one `IN_PROGRESS` attempt per `(exam_id, student_id)`.
2. **`FOR SHARE` vs. `FOR UPDATE`** — Parallel autosaves share locks; manual submit & the 15 s sweeper serialize exclusively.
3. **Monotonic `clientSeq`** — Delayed out-of-order network autosave retries are silently ignored.
4. **`@Version` + `PESSIMISTIC_WRITE`** — Optimistic locking protects editing; exam row locks serialize post-publish key correction & regrade.

</details>

<br />
<img src=".github/assets/section-divider.svg" alt="" width="100%" />

<a id="grading"></a>
## 🧮 9. Deterministic Grading & Item Analysis

Every score runs through `com.examforge.grading.engine` (**100.0% line · 95.3% branch · zero Spring imports**) using `BigDecimal` (`RoundingMode.HALF_UP`, scale 2). Negative zero (`-0.00`) normalizes to `0.00`, attempt totals clamp at `0.00` (verified by a **1,000-trial property test**), and `AnalyticsCalculator` preserves `MathContext.DECIMAL128` precision for variance and standard deviation.

Item difficulty ($p_i$) and Kelley's 27% discrimination index ($D_i$) flag items as `TOO_EASY`, `TOO_HARD`, `POOR_DISCRIMINATION`, or `BALANCED`:

$$p_i = \frac{c_i}{n_i}, \qquad\qquad D_i = \frac{c_i^{(U)}}{|U|} - \frac{c_i^{(L)}}{|L|}$$

### 📝 Worked 10.00-Mark Scenario

*Settings:* `negativeMarkingEnabled = true` · `negativeMarkRatio = 0.25` · `multiSelectScoring = PARTIAL` · `passingMarks = 5.00`

| Student | Q1 · `MCQ` (`2.00`) | Q2 · `MULTI_SELECT` (`4.00`, 3 right) | Q3 · `NUMERIC` (`10.00 ± 0.05`, `2.00`) | Q4 · `SHORT_ANSWER` (`2.00`) | Raw Sum | Final | Percent | Dense Rank |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **Nadia Islam** | `+2.00` | `+2.67` *(2/3, 0 wrong)* | `+2.00` *(`10.05`)* | `+1.50` *(manual)* | `+8.17` | **8.17** | 81.70% | 🥇 **1 (Pass)** |
| **Tanjina Akter** | `0.00` *(blank)* | `+4.00` *(3/3)* | `+2.00` *(`10.0` via `compareTo`)* | `+1.00` *(manual)* | `+7.00` | **7.00** | 70.00% | 🥈 **2 (Pass)** |
| **Rafiq Ahmed** | `-0.50` *(wrong)* | `-1.00` *(1 right, 1 wrong)* | `-0.50` *(`10.051`)* | `0.00` *(blank)* | `-2.00` | **0.00** | 0.00% | 🔴 **3 (Fail)** |

<br />
<img src=".github/assets/section-divider.svg" alt="" width="100%" />

<a id="api"></a>
## 📡 10. REST API Contract

**79 JSON & export endpoints** across **19 `@RestController`s**, returning **RFC 9457 Problem Details** (`application/problem+json`) with stable error codes and `traceId`. Swagger UI is available at `/api/swagger-ui.html` (spec at `/api/v3/api-docs`) when `SWAGGER_ENABLED=true`.

| Module | Key Routes | Access | Purpose |
| :--- | :--- | :---: | :--- |
| **Auth** | `POST /api/v1/auth/{register,login,refresh,logout}` · `GET /api/v1/auth/me` | `Public / Auth` | Registration, JWT pair issuance & rotation, session identity |
| **Admin Users** | `GET\|POST /api/v1/admin/users` · `PATCH .../{id}/{role,status}` · `POST .../reset-password` | 🔴 `ADMIN` | User lifecycle, role assignment, enable/disable, temp password |
| **Profile** | `GET\|PATCH\|PUT /api/v1/profile` · `POST /api/v1/profile/change-password` | `Auth` | Update profile fields and rotate own password |
| **Audit Logs** | `GET /api/v1/admin/audit-logs` | 🔴 `ADMIN` | Filter append-only trail by actor, action, entity, UTC range |
| **Taxonomy** | `GET\|POST /api/v1/subjects` · `PUT\|DELETE .../{id}` · `.../{id}/topics` · `/api/v1/tags` | 🟣 `TEACHER+` | Curriculum subjects, topics, and question tags |
| **Questions** | `GET\|POST /api/v1/questions` · `GET\|PUT\|DELETE .../{id}` · `.../{id}/{restore,duplicate}` | 🟣 `TEACHER+` | Question bank CRUD, search, soft-delete/restore, clone |
| **CSV I/O** | `GET /api/v1/questions/import/template` · `POST .../import` · `GET .../export` | 🟣 `TEACHER+` | Template, dry-run/atomic import, CWE-1236 formula-safe CSV |
| **Exams** | `GET\|POST /api/v1/exams` · `PUT .../{id}/questions` · `POST .../{id}/{publish,cancel,archive,duplicate}` | 🟣 `TEACHER+` | Exam authoring, rule validation, assignment, lifecycle |
| **Attempts** | `GET /api/v1/student/exams` · `POST .../{examId}/attempts` · `PUT /api/v1/attempts/{id}/answers` · `POST .../submit` | 🔵 `STUDENT` | Catalog, start/resume, `clientSeq` autosave, idempotent submit |
| **Activity** | `POST /api/v1/attempts/{id}/events` (`STUDENT`) · `GET .../events` (`TEACHER+`) | `Role-scoped` | Throttled focus/copy/paste telemetry & review timeline |
| **Grading & Results** | `.../submissions` · `.../review` · `PUT .../manual-grades` · `POST .../finalize` · `POST .../results/publish` · `PUT .../answer-key` · `POST .../regrade` · `GET .../results/export` · `GET /api/v1/student/results[/{id}]` | `Role-scoped` | Manual review, finalization, publication, dense rank, regrade, CSV/PDF export, gated student detail |
| **Analytics** | `GET /api/v1/analytics/exams/{id}/{summary,score-distribution,questions,top-performers}` · `.../students/{me,id}/performance` · `/api/v1/dashboard/{admin,teacher,student}` | `Role-scoped` | Score bins, difficulty/discrimination, trends, role KPIs |
| **Notifications** | `GET /api/v1/notifications[/unread-count]` · `PATCH .../{id}/read` · `POST .../read-all` · `POST /api/v1/exams/{id}/announcements` | `Auth / TEACHER` | Notification feed, unread badge, exam announcements |
| **Time & Ops** | `GET /api/v1/time` · `GET /api/actuator/health[/liveness\|readiness]` · `/api/actuator/prometheus` | `Public / Ops` | Authoritative UTC clock sync, probes, Micrometer metrics |

<br />
<img src=".github/assets/section-divider.svg" alt="" width="100%" />

<a id="testing"></a>
## 📊 11. Testing, Coverage & Observability

### 🧪 Four-Tier Verification Pyramid *(CI Run `47542955143`)*

| Tier | Engine | Executions | CI Runtime | What It Verifies |
| :--- | :--- | :---: | :---: | :--- |
| 🟢 **1 · Unit** | JUnit 5 + Mockito | **125** | `13.27 s` | `GradingCalculator` *(incl. 1,000-trial property test)*, `AnalyticsCalculator`, GoF patterns, CSV sanitization |
| 🔵 **2 · Integration (`*IT`)** | Testcontainers PostgreSQL 17 | **126** | `38.45 s` | Flyway `V1`–`V7`, 4 `CountDownLatch` concurrency suites, 59-case `AccessControlMatrixIT`, CSRF & headers |
| 🟣 **3 · End-to-End (`e2e`)** | HtmlUnit + HTTP vs. Compose | **8** | `167.65 s` | Admin/teacher authoring, timed runner reload & auto-submit, grading/export, cross-role RBAC crawl |
| 🟠 **4 · Static Analysis** | Spotless + GitHub CodeQL | **47 runs** | — | Zero formatting drift · **0 open CodeQL security alerts** (Java & JavaScript) |

### 📈 Merged JaCoCo 0.8.16 Coverage Chart

<div align="center">
  <img src=".github/assets/jacoco-coverage.svg" alt="JaCoCo 0.8.16 Merged Coverage Chart across all 14 packages" width="100%" />
</div>

<br />

| High-Risk Subpackage | Line Coverage | Branch Coverage | Subpackage | Line Coverage | Branch Coverage |
| :--- | :---: | :---: | :--- | :---: | :---: |
| `grading.engine` | 🟢 **100.0%** (`158/158`) | `95.3%` | `exam.snapshot` | 🔵 **97.1%** (`33/34`) | `71.4%` |
| `result.export.bridge` | 🟢 **100.0%** (`86/86`) | `56.4%` | `security` | 🔵 **93.9%** (`229/244`) | `70.0%` |
| `common.web` | 🟢 **100.0%** (`55/55`) | `90.0%` | `attempt.flyweight` | 🔵 **93.5%** (`29/31`) | `66.7%` |
| `analytics.math` | 🟢 **99.2%** (`127/128`) | **98.5%** | `common.config` | 🔵 **93.2%** (`82/88`) | `75.0%` |
| `attempt.activity` | 🟢 **98.7%** (`76/77`) | `88.9%` | `result.export.adapter` | 🟣 **87.1%** (`122/140`) | `69.7%` |

### 🔭 Prometheus & Grafana Monitoring

- [`monitoring/prometheus.yml`](monitoring/prometheus.yml) scrapes `/api/actuator/prometheus` every **5 s** (`application="examforge"`; returns external `403` via [`deploy/Caddyfile`](deploy/Caddyfile) on VPS hosts).
- [`monitoring/grafana/dashboards/examforge-overview.json`](monitoring/grafana/dashboards/examforge-overview.json) auto-provisions **6 live panels**: HTTP request rate, HTTP p95 latency, `5xx` error rate, JVM heap memory, process CPU usage, and HikariCP connections (`idle` / `active`).

> [!TIP]
> To populate the HTTP p95 latency histogram panel (`http_server_requests_seconds_bucket`), set `management.metrics.distribution.percentiles-histogram.http.server.requests=true`.

<br />
<img src=".github/assets/section-divider.svg" alt="" width="100%" />

<a id="quickstart"></a>
## 🚀 12. Quick Start & Verification

### 🐳 Full Stack via Docker Compose *(App + Postgres 17 + Prometheus + Grafana)*

```bash
cp .env.example .env
docker compose up --build
```

| Service | Local URL | Purpose |
| :--- | :--- | :--- |
| 🟣 **ExamForge App** | `http://localhost:8080` | Web SSR UI + REST API (`/api/v1/**`) |
| 🟢 **Swagger UI** | `http://localhost:8080/api/swagger-ui.html` | Interactive OpenAPI 3.1 (`SWAGGER_ENABLED=true`) |
| 🟠 **Prometheus** | `http://localhost:9090` | Scrapes `/api/actuator/prometheus` every 5 s |
| 🟡 **Grafana** | `http://localhost:3000` | Pre-provisioned `examforge-overview` dashboard |

### ☕ Local Development Mode *(Maven + Dev Postgres)*

```bash
docker compose -f docker-compose.dev.yml up -d
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev,demo
```

### ✅ Formatting, Tests & E2E Suite

```bash
# Spotless format check + unit tests + PostgreSQL Testcontainers *IT + JaCoCo gates (70% / 90%)
cd backend && ./mvnw -B -ntp spotless:check verify

# Full black-box Java @Tag("e2e") suite against live Compose stack
docker compose -f deploy/docker-compose.e2e.yml up -d --build --wait
cd backend && ./mvnw -B -ntp failsafe:integration-test failsafe:verify -Dgroups=e2e -Dtest.excluded.groups=none
docker compose -f deploy/docker-compose.e2e.yml down -v
```

<details>
<summary><strong>⚙️ Environment Variables Reference (<code>.env.example</code> &amp; <code>deploy/.env.example</code>)</strong></summary>

| Variable | Default / Example | Required | Purpose |
| :--- | :--- | :---: | :--- |
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | `examforge` / `examforge` / strong secret | Yes | PostgreSQL 17 container credentials |
| `SPRING_PROFILES_ACTIVE` | `prod,demo` *(use `prod` for real exams)* | Yes | Security mode and optional repeatable demo seed loading |
| `JWT_SECRET` | Random secret (`>= 32` bytes, verified at boot) | Yes | HS256 JWT signing key |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | `admin@examforge.local` / strong secret | Yes | Initial `ADMIN` account created by `AdminBootstrapRunner` |
| `COOKIE_SECURE` | `true` (HTTPS) / `false` (HTTP localhost) | Yes | `Secure` attribute on `ef_access`, `ef_refresh`, `XSRF-TOKEN` |
| `SWAGGER_ENABLED` | `false` (`true` for dev/demo) | No | Exposes `/api/swagger-ui.html` and `/api/v3/api-docs` |
| `GRAFANA_ADMIN_USER`, `GRAFANA_ADMIN_PASSWORD` | `admin` / strong secret | Compose | Grafana dashboard login |
| `APP_TAG`, `APP_DOMAIN`, `APP_BASE_URL`, `CORS_ALLOWED_ORIGINS` | `v1.0.0` / `https://...` | Prod VPS | Caddy TLS, GHCR image pin, and CORS origin whitelist |

</details>

<details>
<summary><strong>📁 Repository Tree</strong></summary>

```text
ExamForge/
├── .github/
│   ├── CODEOWNERS                      # Mandatory module reviewer routing
│   ├── dependabot.yml                  # Automated dependency update PRs
│   ├── assets/                         # Custom vector banner, divider, footer & JaCoCo SVG
│   └── workflows/
│       ├── ci.yml                      # pr-title · backend · docker-build · e2e · deploy-render
│       ├── release.yml                 # GHCR publish · GitHub Release · SSH deploy / rollback
│       └── codeql.yml                  # Java & JavaScript static security analysis
├── backend/
│   ├── Dockerfile                      # Two-stage Temurin 21 build + non-root runtime
│   ├── pom.xml                         # Pinned dependencies, Spotless & JaCoCo gates
│   └── src/
│       ├── main/java/com/examforge/    # 14 domain packages (226 Java files)
│       ├── main/resources/
│       │   ├── db/migration/           # V1__identity.sql .. V7__attempt_activity_events.sql
│       │   ├── db/seed/                # R__seed_10..40 (demo profile only)
│       │   ├── templates/              # 40 Thymeleaf SSR + HTMX HTML views
│       │   └── static/                 # Tailwind utilities, exam-taking.js, analytics JS
│       └── test/java/com/examforge/    # 80 files (30 unit, 37 *IT, 4 E2E, 9 helpers)
├── deploy/
│   ├── Caddyfile                       # Automatic HTTPS + external 403 on /prometheus
│   ├── docker-compose.prod.yml         # Self-hosted VPS stack pinned to GHCR digest/tag
│   ├── docker-compose.e2e.yml          # Live E2E test harness
│   └── scripts/                        # smoke.sh & reset-demo.sh
├── monitoring/
│   ├── prometheus.yml                  # 5s scrape config
│   └── grafana/                        # Provisioned datasource + 6-panel dashboard JSON
├── deliverables/                       # Architecture, test/security, user manual & retro docs
├── Dockerfile                          # Root mirror for Railway builder
├── render.yaml                         # Render blueprint (Web Service + Postgres)
├── railway.toml                        # Railway readiness check & restart policy
└── docker-compose.yml                  # Local full stack (App + PG + Prometheus + Grafana)
```

</details>

<br />
<img src=".github/assets/section-divider.svg" alt="" width="100%" />

<a id="cicd"></a>
## 🔁 13. CI/CD, GitFlow & Dual-Cloud Hosting

### 13.1 GitHub Actions Pipeline DAG

```mermaid
flowchart LR
    Trigger(["🚀 Push / PR / v* Tag"]):::slate --> Lint["pr-title<br/>Conventional Commits<br/>26-scope allow-list"]:::amber
    Trigger --> Backend["backend<br/>Spotless · 125 Unit · 126 IT<br/>JaCoCo >= 70% / 90%"]:::indigo
    Trigger --> CodeQL["codeql.yml<br/>Java & JS SAST<br/>47 clean runs"]:::rose

    Backend --> Docker["docker-build<br/>Multi-stage JAR image<br/>3 Compose checks + smoke.sh"]:::cyan
    Docker -->|"PR into main"| E2E["e2e<br/>docker-compose.e2e.yml<br/>8 HtmlUnit scenarios"]:::violet
    Docker -->|"push to main"| Render(["deploy-render<br/>Deploy Hook +<br/>/readiness poll"]):::emerald
    E2E -->|"required check"| Render
    Trigger -->|"git tag v*"| Release(["release.yml<br/>GHCR + GitHub Release<br/>SSH deploy / rollback"]):::release

    classDef slate fill:#0f172a,stroke:#6366f1,stroke-width:2px,color:#ffffff
    classDef amber fill:#fef3c7,stroke:#d97706,stroke-width:1.8px,color:#78350f
    classDef indigo fill:#eef2ff,stroke:#4f46e5,stroke-width:2px,color:#1e1b4b
    classDef rose fill:#ffe4e6,stroke:#e11d48,stroke-width:1.8px,color:#881337
    classDef cyan fill:#ecfeff,stroke:#0891b2,stroke-width:2px,color:#164e63
    classDef violet fill:#f5f3ff,stroke:#7c3aed,stroke-width:2px,color:#3b0764
    classDef emerald fill:#059669,stroke:#064e3b,stroke-width:2px,color:#ffffff
    classDef release fill:#4f46e5,stroke:#312e81,stroke-width:2px,color:#ffffff
```

### 13.2 GitFlow Branching Model *(`48` Merged PRs · `53` Branches · `5` Tags)*

Both `develop` and `main` block direct and force pushes, require one `CODEOWNERS` approval, preserve merge commits, and validate Conventional Commit PR titles.

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'git0': '#4f46e5', 'git1': '#059669', 'git2': '#0891b2', 'git3': '#d97706', 'git4': '#7c3aed', 'git5': '#e11d48', 'gitBranchLabel0': '#ffffff', 'gitBranchLabel1': '#ffffff', 'gitBranchLabel2': '#ffffff', 'gitBranchLabel3': '#ffffff', 'gitBranchLabel4': '#ffffff', 'gitBranchLabel5': '#ffffff', 'tagLabelColor': '#ffffff', 'tagLabelBackground': '#0f172a', 'tagLabelBorder': '#10b981', 'commitLabelColor': '#1e293b', 'commitLabelBackground': '#f1f5f9'}}}%%
gitGraph
    commit id: "init"
    branch develop
    checkout develop
    commit id: "V1-V6 schema"
    branch feature/auth-security
    checkout feature/auth-security
    commit id: "dual filter chain"
    checkout develop
    branch feature/grading-engine
    checkout feature/grading-engine
    commit id: "BigDecimal math"
    checkout develop
    merge feature/auth-security id: "PR auth"
    merge feature/grading-engine id: "PR grading"
    checkout main
    merge develop id: "release v0.2.0" tag: "v0.2.0"
    checkout develop
    branch feature/attempt-engine
    checkout feature/attempt-engine
    commit id: "locks + sweeper"
    checkout develop
    branch feature/analytics-export
    checkout feature/analytics-export
    commit id: "Bridge + Adapter"
    checkout develop
    merge feature/attempt-engine id: "PR attempt"
    merge feature/analytics-export id: "PR exports"
    commit id: "PR 55 CSRF fix"
    commit id: "PR 56 Railway"
    checkout main
    merge develop id: "PR 58 release" tag: "v1.0.0"
```

### 13.3 Multi-Platform Deployment Guides

<details>
<summary><strong>🟣 Platform 1 (Primary) — Render (<code>render.yaml</code> + CI Deploy Hook)</strong></summary>

1. [`render.yaml`](render.yaml) provisions managed PostgreSQL (`examforge-db`) and a Docker Web Service built from `./backend/Dockerfile` (`COOKIE_SECURE=true`, auto-generated `JWT_SECRET` & `ADMIN_PASSWORD`, probe `/api/actuator/health/readiness`).
2. Configure GitHub secret `RENDER_DEPLOY_HOOK_URL` and variables `RENDER_DEPLOY_ENABLED=true`, `RENDER_APP_URL=https://examforge-7mk4.onrender.com`.
3. Every merge to `main` invokes `deploy-render` in [`.github/workflows/ci.yml`](.github/workflows/ci.yml) and polls readiness until `UP`.

</details>

<details>
<summary><strong>🔵 Platform 2 (Secondary) — Railway (Root <code>Dockerfile</code> + <code>railway.toml</code>)</strong></summary>

1. Builds from root [`Dockerfile`](Dockerfile) with [`railway.toml`](railway.toml) probing `/api/actuator/health/readiness` (`healthcheckTimeout = 300`, `ON_FAILURE` restart policy, max 3 retries).
2. [`CloudPlatformEnvironmentPostProcessor`](backend/src/main/java/com/examforge/common/config/CloudPlatformEnvironmentPostProcessor.java) registers lowest-precedence fallback properties mapping `DATABASE_URL` and `RAILWAY_PUBLIC_DOMAIN` into Spring datasource & CORS settings without affecting Render or Testcontainers (`test` profile skipped).

</details>

<details>
<summary><strong>🟢 Optional Self-Hosted — Docker Compose + Caddy 2 HTTPS VPS (<code>deploy/</code>)</strong></summary>

1. Copy [`deploy/.env.example`](deploy/.env.example), [`deploy/docker-compose.prod.yml`](deploy/docker-compose.prod.yml), and [`deploy/Caddyfile`](deploy/Caddyfile) to `/opt/examforge/`.
2. Set `APP_DOMAIN` / `APP_BASE_URL` for automatic Let's Encrypt TLS; Caddy returns `403` on external `/api/actuator/prometheus` requests.
3. Configure `DEPLOY_HOST`, `DEPLOY_USER`, `DEPLOY_SSH_KEY`, and `DEPLOY_ENABLED=true`. Tag pushes (`v*`) publish to GHCR and roll out automatically.
4. **Zero-Downtime Rollback Drill (`CICD-16`):** Re-run **Actions → Release → Run workflow** targeting any prior `v*` tag to redeploy that exact immutable GHCR image.

</details>

<br />
<img src=".github/assets/section-divider.svg" alt="" width="100%" />

<a id="team"></a>
## 👥 14. Team & Lab Deliverables

Built for **CSE 3220: Software Engineering & Project Management Laboratory** · Department of Computer Science and Engineering · **Khulna University of Engineering & Technology (KUET)**.

| Developer | Roll | GitHub | Commits\* | Vertical Ownership |
| :--- | :---: | :--- | :---: | :--- |
| **Md. Sulaiman** | `2207011` | [![@mdsulaimanshakil](https://img.shields.io/badge/@mdsulaimanshakil-4f46e5?style=flat-square&logo=github&logoColor=white)](https://github.com/mdsulaimanshakil) | **57** <sub>(`97` w/ merges)</sub> | Bootstrap, Flyway `V1`–`V6`, dual-chain JWT/cookie auth & PR #55 CSRF fix, question/exam APIs & snapshots, attempt engine / sweeper & runner UI, demo seeds, Docker / GHCR / Render / Railway / Caddy / monitoring, E2E attempt flows |
| **Alif Al Ahad** | `2207016` | [![@alifalahad](https://img.shields.io/badge/@alifalahad-0891b2?style=flat-square&logo=github&logoColor=white)](https://github.com/alifalahad) | **43** <sub>(`51` w/ merges)</sub> | Pure `BigDecimal` grading & analytics math (`100%` / `99.2%` cov.), manual grading, publication & dense rank, `StudentResultProtectionProxy`, Chart.js analytics, CSV/PDF Bridge+Adapter exports, `V7` telemetry, security/concurrency ITs, E2E grading flows |
| **Mehedi Hasan** | `2207028` | [![@mehedii-13](https://img.shields.io/badge/@mehedii--13-059669?style=flat-square&logo=github&logoColor=white)](https://github.com/mehedii-13) | **47** <sub>(`48` w/ merges)</sub> | Thymeleaf design system shell, auth views, taxonomy API/UI, question bank UI & CSV import/export, 4-step exam wizard, notification bell & scheduler, admin user management, dashboards, audit trail, E2E admin/security flows, user manual |

<sub>*Verified via <code>git shortlog -sn --no-merges develop</code> (57 + 43 + 47 = 147 non-merge; 196 total on <code>develop</code>, 200 on <code>main</code>).</sub>

### 📚 Course Deliverable Documents

| Document | Link |
| :--- | :--- |
| 🏗️ **Architecture, Design Patterns, API & Deployment** | [`deliverables/01-architecture-and-deployment.md`](deliverables/01-architecture-and-deployment.md) |
| 🧪 **Testing, JaCoCo Coverage, Grading Math & Security** | [`deliverables/03-test-and-security-report.md`](deliverables/03-test-and-security-report.md) |
| 📖 **User Manual & Role-by-Role UI Guide** | [`deliverables/04-user-manual.md`](deliverables/04-user-manual.md) |
| 🧭 **Sprint Retrospective & Contribution Summary** | [`deliverables/05-sprint-retrospective.md`](deliverables/05-sprint-retrospective.md) |
| 🤝 **Contributing & Conventional Commits Guide** | [`CONTRIBUTING.md`](CONTRIBUTING.md) |

<br />

<div align="center">
  <a href="https://github.com/mdsulaimanshakil/ExamForge/releases/tag/v1.0.0">
    <img src=".github/assets/examforge-footer.svg" alt="ExamForge v1.0.0 Footer" width="100%" />
  </a>
</div>
