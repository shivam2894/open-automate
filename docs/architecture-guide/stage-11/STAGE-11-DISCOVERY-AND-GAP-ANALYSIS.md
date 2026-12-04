# Stage 11 — Discovery & Gap Analysis

**Project:** OpenAutomate  
**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution`  
**Baseline HEAD SHA:** `23d14c8727fa0b3611dfa4efe021241befb4f086`  
**Mode:** READ-ONLY Discovery & Planning (Revised in Stage 11A.1; No Stage 11 code implemented)

---

## 1. Executive Summary

Following the **PASS** closure of Stage 10 (Deployment Explorer), the OpenAutomate Architecture & Engineering Guide (`/admin/architecture`) now provides 10 available sections covering System Overview, Onboarding, 3-View Explorer, Feature Catalog, Data Flows & Messaging, Execution Engine, Database & Storage, Security Architecture, Configuration Explorer, Monitoring & Observability, and Deployment Explorer.

Three planned sections remain in [`sections.ts`](file:///Users/shivam/Desktop/open-automate/frontend/src/data/architecture-guide/sections.ts#L173-L208):
1. `troubleshooting-trees` (Section 11)
2. `adrs-glossary` (Section 12)
3. `developer-extension-guide` (Section 13)

Repository-wide discovery reveals that **reconciled Engineering Decisions (ADRs + Glossary)** and **Developer Extension Workflows (including a runnable Local Development & First Grid Execution playbook)** represent the highest-value next Stage 11 scope, because existing root/design docs (`README.md`, `docs/evolve/application-wide-infrastructure-architecture-decisions.md`) contain drifted claims relative to the actual codebase, and developers currently lack step-by-step extension and local-run recipes across `execution-core`, `backend`, `worker`, `frontend`, and `extension`.

---

## 2. Repository Baseline

- **Branch:** `conditional_execution`
- **HEAD SHA:** `23d14c8727fa0b3611dfa4efe021241befb4f086`
- **Working Tree:** `19` pre-existing modified tracked files and existing Stage 0–10 guide artifacts preserved untouched.

---

## 3. Existing Architecture Guide Inventory (Stages 0–10)

| Section ID | Title | Status |
|---|---|---|
| `system-overview` | System Overview & Onboarding Path | `available` |
| `architecture-explorer` | Architecture Explorer (3 Views) | `available` |
| `feature-catalog` | Feature-to-Code Catalog | `available` |
| `data-flow-messaging` | Data Flow, Sequences & Messaging | `available` |
| `execution-engine` | Execution Engine Deep Dive & Simulators | `available` |
| `database-storage` | Database & Storage Explorer | `available` |
| `security-architecture` | Security Architecture | `available` |
| `configuration-explorer` | Configuration Explorer | `available` |
| `monitoring-observability` | Monitoring & Observability Explorer | `available` |
| `deployment-explorer` | Deployment Explorer | `available` |
| `troubleshooting-trees` | Troubleshooting & Diagnostic Trees | `planned` |
| `adrs-glossary` | Architecture Decisions (ADRs) & Glossary | `planned` |
| `developer-extension-guide` | Developer Extension Guide | `planned` |

---

## 4. Source Architecture Findings

- **Maven Reactor (`pom.xml`):** Java 21, Spring Boot 4.1.2, Playwright 1.49.0, 3 modules:
  - `execution-core/`: `TestNode` (9 `@JsonSubTypes` in `TestNode.java`), `ActionType` (71 actions), `LocatorStrategy` (8 strategies), `FlowExecutionEngine`, `StepExecutor`, `BrowserSessionContext`, `ConsoleLogMasker`.
  - `backend/`: `41` `*Controller.java` files, `GlobalExceptionHandler.java` (47+ domain exception classes mapped to `ApiErrorResponse`), `V1__init_openautomate_platform.sql` (`40` Flyway tables in `1` migration), Redis Cache (`6379`) & State (`6380`), RabbitMQ Outbox/DLQ, STOMP WebSockets.
  - `worker/`: `WorkerApplication` (`WebApplicationType.NONE`, `RabbitAutoConfiguration` excluded), HTTP/HTTPS polling via `WorkerControlPlaneClient` (`OPENAUTOMATE_WORKER_CONTROL_PLANE_URL`, `OPENAUTOMATE_WORKER_BOOTSTRAP_TOKEN`), `RemoteExecutionRunner`.
- **Frontend (`frontend/`) & Extension (`extension/`):** React 18.3.1, TypeScript 5.6.3, Vite 5.4.11, `@xyflow/react`, `motion`, Chrome MV3 recorder/spy extension.
- **Infrastructure (`docker/docker-compose.yml`):** `19` services, `9` networks, `10` named volumes, Prometheus (`27` recording / `20` alert rules), Grafana (`14` dashboards), Loki, Tempo, Alloy, Alertmanager.

---

## 5. Remaining Documentation & Onboarding Gaps

### Developer Onboarding Gaps
1. **`README.md` Drift:** `README.md:9-24` still documents Java 17, Spring Boot 3.3.x, and a 2-module layout (`backend/` + `frontend/`), omitting `execution-core/`, `worker/`, `extension/`, Redis (`6379`/`6380`), RabbitMQ, and local worker startup.
2. **Existing `OnboardingPathSection` (`onboarding.ts`):** Covers conceptual module orientation (`onb-01`..`onb-05`+) well, but lacks a runnable local-development recipe for starting dependencies, backend, frontend, and a standalone Grid worker, and executing a first local Grid run.

### ADR Documentation Assessment & Inventory Scope
- `docs/evolve/application-wide-infrastructure-architecture-decisions.md` defines `38+` identifiable ADR entries (including duplicate `ADR-30` and `ADR-31` numbering at lines 46–47 and 55–56), and `docs/architecture-guide/stage-0/STAGE-0-OPEN-QUESTIONS-AND-DECISIONS.md` records baseline guide decisions.
- **Explicit Drift Candidates Found:**
  - `ADR-02` & `ADR-06`: Document pure outbound AMQP worker communication, whereas the implemented worker excludes `RabbitAutoConfiguration` and polls Control Plane over HTTP/HTTPS (`WorkerControlPlaneClient`).
  - `ADR-10` & `ADR-33`: Cite `15` or `16` containers, whereas canonical `docker/docker-compose.yml` runs `19` services across `9` networks.
- **Duplicate Numbering (`ADR-30` / `ADR-31`):** Must be represented with unique catalog IDs while preserving the original documented ADR numbers and source locations, without silently renumbering or merging unverified entries.
- **Missing Rationale:** Historical rationale for why workers transitioned from AMQP to HTTP polling or why single-file `V1` Flyway initialization was chosen is not recorded in code; missing rationale must be explicitly marked `rationaleKnown: false` (`Unknown / Pending Owner Confirmation`) rather than invented.
- **Intended Coverage:** Stage 11B will catalog **all identifiable ADR records** from `docs/evolve/application-wide-infrastructure-architecture-decisions.md` plus Stage 0 baseline decisions, clearly distinguishing reconciled records from those pending owner confirmation.

### Extension Workflow Analysis (10 Playbooks)
Mapped actual extension and onboarding workflows:
1. **Local Development Environment & First Grid Execution** (Java 21, Maven 3.9+, Node, PostgreSQL, Redis 6379/6380, RabbitMQ, `backend`, `frontend`, `worker`, outbound polling, first Grid execution, logs, safe shutdown).
2. **Add Browser Action (`ActionType`)**: `execution-core/.../ActionType.java` → `StepExecutor.java` → `frontend/` step editor & action metadata → unit/integration tests.
3. **Add Locator Strategy (`LocatorStrategy`)**: `execution-core/.../LocatorStrategy.java` → `TestObjectResolver` → `extension/` `locator-engine.ts` → tests.
4. **Add `TestNode` AST Subtype (`TestNode`)**: `execution-core/.../TestNode.java` (`@JsonSubTypes`) → `NodeExecutor` + `FlowExecutionEngine` → `frontend/src/components/tests/*NodeCard.tsx`.
5. **Add REST Endpoint & Exception**: `backend/.../controller/` → `service/` → `GlobalExceptionHandler.java` → `frontend/src/api/client.ts`.
6. **Add Flyway Migration**: New forward-only `V2__*.sql` under `backend/src/main/resources/db/migration/` (never edit applied `V1`; `F10A-03` rollback limitation) → JPA entity & repository.
7. **Add Frontend Feature**: `frontend/src/pages/` or `components/` → `App.tsx` / route guards → Vitest + `tsc` + `build`.
8. **Add Micrometer Metric**: `PlatformExecutionMetricsService` → Prometheus rules → Grafana dashboards (Stage 9 cross-links).
9. **Add Configuration Property**: Spring `@Value`/`@ConfigurationProperties` → `docker/docker-compose.yml` → Stage 8 `cfg-*` catalog.
10. **Add Compose Service**: `docker/docker-compose.yml` → networks/volumes/healthchecks → `assemble_release_bundle.sh` / `verify_gates.py` → Stage 10 `svc-*` catalog.

### Troubleshooting Assessment
- Stage 9 (`16` observability diagnostic scenarios) and Stage 10 (`8` deployment findings) already cover runtime telemetry and infrastructure troubleshooting.
- Remaining gap: `GlobalExceptionHandler.java` exception-to-HTTP-to-UI mapping and cross-layer diagnostic decision trees — **deferred to Stage 12** (`troubleshooting-trees`) to avoid duplicating Stages 9 & 10.

---

## 6. Ranked Opportunities & Scope Boundaries

| Rank | Candidate Scope | Onboarding Value | Duplication Risk | Recommended Placement |
|---:|---|---|---|---|
| **1** | **ADRs (Reconciled vs. Code) & Domain Glossary (`adrs-glossary`)** | Very High | Low | **Stage 11 Core (Section 12)** |
| **2** | **Developer Extension Guide & Local Setup Playbooks (`developer-extension-guide`)** | Very High | Low | **Stage 11 Core (Section 13)** |
| **3** | **Exception & Error-Code Reference + Unified Diagnostic Trees (`troubleshooting-trees`)** | High | Medium (overlaps Stage 9/10) | **Deferred to Stage 12** |
| **4** | **Code-Level Call Graph / AST Indexer** | Medium | High maintenance | **Deferred / Not Recommended** |
| **5** | **Stage 10D Low/Info Backlog (`F10D-01`–`F10D-04`) & Stage 10 Operational Findings** | Low | None | **Independent Maintenance Backlog** |

### Explicit Exclusions from Stage 11
- No `troubleshooting-trees` UI or `GlobalExceptionHandler` diagnostic tree explorer (deferred to Stage 12).
- No dynamic backend API, database table, or AST/source-code indexing daemon.
- No remediation of `F10D-01`–`F10D-04` or `F10A-01`–`F10A-08`.
- No edits to `README.md`, `docs/evolve/`, or Stage 9/10 metadata/UI.
