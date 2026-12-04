# OpenAutomate — Interactive Architecture & Engineering Guide
## Repository Discovery, Architecture Analysis & Implementation Plan (Revised)

**Repository Branch:** `conditional_execution`  
**HEAD Commit:** `23d14c8727fa0b3611dfa4efe021241befb4f086`  
**Working Tree Status:** Clean except untracked `research/` directory (`?? research/`)  
**Status of This Document:** Implementation-Ready Planning Deliverable (No Guide Code Implemented)

---

## A. Executive Summary

### What We Are Building
The **OpenAutomate Architecture & Engineering Guide** is an interactive engineering knowledge base and developer onboarding platform embedded inside the OpenAutomate Admin Console at `/admin/architecture`. It connects OpenAutomate's architectural views, bidirectional feature-to-code traceability, animated execution/failure walkthroughs, database/messaging/observability explorers, and diagnostic decision trees directly to verified repository-relative source files, symbols, APIs, Flyway tables, configurations, and tests.

### Approved Planning Baseline
- **Placement & Access**: Embedded React dashboard at `/admin/architecture`, gated initially under `DevAdminRoute` (`ROLE_DEV_ADMIN`). *(Frontend route gating is not a confidentiality boundary; zero secrets or sensitive operational data may be stored in the guide.)*
- **Runtime & Storage**: Static, typed TypeScript metadata bundled inside `frontend/` — **no new backend runtime service or database schema** unless a demonstrated requirement justifies one.
- **Visualization**: Lazy-loaded `@xyflow/react` (subject to React 18 compatibility and Vite bundle checks) for navigable node/ER/decision graphs, paired with custom SVG + `motion` (already installed) for deterministic step-through execution and failure simulators.
- **Source Navigation**: Copy Path, Copy Symbol, pinned GitHub source link (`VITE_REPO_BLOB_URL` pinned to an exact commit/approved revision), and optional VS Code deep-link **in local development only** — zero local machine paths exposed in production builds and zero filesystem-reading APIs.
- **Delivery Sequence**: **Stage 0** (Repository & Metadata Baseline Reconciliation) followed by **Stages 1–3 (MVP)** and **Stages 4–6 (Full Guide & Validation)**.

---

## B. Existing Application Architecture (Verified from Source)

### 1. Logical Modules (`pom.xml`, `frontend/`, `extension/`)
- **Maven Reactor (`pom.xml`)**: `com.openautomate:openautomate-parent:0.1.0-SNAPSHOT` — **Java 21**, **Spring Boot 4.1.2**, **Playwright 1.49.0**, **JGit 7.1.0.202411261347-r**, **Apache POI 5.4.0**, **Testcontainers 1.20.4**.
  - `execution-core` (`jar`): Canonical `TestNode` AST (9 subtypes), `FlowExecutionEngine`, 9 `NodeExecutor`s, Playwright `StepExecutor`, `BrowserSessionContext`, `ExecutionGuard`, `ConsoleLogMasker`. **48 tests** (38 unit, 10 `*IntegrationTest`).
  - `backend` (`war`, `finalName=ROOT`): Spring Boot Control Plane (`OpenAutomateApplication extends SpringBootServletInitializer`), 40 `*Controller.java` REST/bridge controllers, STOMP WebSocket, PostgreSQL/Flyway/JPA (40 tables/entities in `V1__init_openautomate_platform.sql`), Redis Cache/State, RabbitMQ Outbox/DLQ, JGit collaboration, local execution fallback, Micrometer/OTLP telemetry. **230 tests** (138 unit, 92 `*IntegrationTest`).
  - `worker` (`jar`, `WorkerApplication`): Standalone headless Playwright runner (`WebApplicationType.NONE`, **`RabbitAutoConfiguration` excluded**). Communicates with Control Plane exclusively via outbound HTTP/HTTPS polling (`WorkerControlPlaneClient`). **16 unit tests**.
- **Frontend (`frontend/`)**: React `18.3.1`, TypeScript `5.6.3`, Vite `5.4.11`, Tailwind CSS `3.4.15`, `@base-ui/react`, `motion` `14.6.0`, `three` `0.187.0`, `lucide-react`. **63 Vitest test files**.
- **Browser Extension (`extension/`)**: Manifest V3 Chrome Extension (`OpenAutomate Test Recorder & Object Spy`, v1.0.0) with `service-worker.ts`, `webapp-bridge.ts`, `spy-agent.ts`, `recorder-agent.ts`, `locator-engine.ts`, `frame-discovery.ts`. **11 Vitest test files**.

### 2. Verified Execution Lifecycles (Local vs. Grid)
- **Local Execution**: `ExecutionController` → `ExecutionService` → `FlowExecutionEngine` → `StepExecutor` → `BrowserSessionContext` → Playwright (in-process on Control Plane), persisting `executions`, `step_execution_results`, `execution_artifacts`, and streaming STOMP `/topic/executions/{id}`.
- **Grid/Worker Execution**:
  ```text
  Frontend (ExecutionSettingsModal / SuiteExecutionModal)
    → POST /api/v1/projects/{projectId}/... (ExecutionController / TestSuiteController)
    → ExecutionDispatchService + CanonicalExecutionCoordinationService (7-tier lock order)
        → inserts execution_dispatch_queue + concurrency_reservations
    → Worker Polling (WorkerLifecycleManager → WorkerControlPlaneClient.pollAssignment → GridAssignmentController)
    → 2-Phase Claim & Start Handshake (GridHandshakeController / GridAssignmentController)
    → Worker Execution (RemoteExecutionRunner → FlowExecutionEngine → StepExecutor → BrowserSessionContext → Playwright)
    → Progress & Artifacts:
        - Worker → HTTP reportAssignmentProgress / uploadArtifact → GridArtifactService
        - Control Plane → STOMP /topic/executions/{id} + ActiveExecutionHeartbeatSweeper + ExecutionSnapshotService (Redis 6380)
    → Terminal Finalization:
        - Worker → completeAssignment → CanonicalExecutionCoordinationService.finalizeExecution
        - Updates executions & assignments, decrements worker capacity, unlinks stale Redis snapshot
  ```
*(Verified correction: Workers do **not** consume RabbitMQ directly; they poll Control Plane over HTTP/HTTPS. Control Plane uses RabbitMQ for `transactional_outbox` event delivery and `dlq_archive_records`.)*

### 3. Deployment & Infrastructure Topology (`docker/docker-compose.yml`)
- **Canonical Production Stack**: **19 Docker Compose services / 19 container instances** across **9 bridge networks** (`frontend-net`, `worker-egress-net`, and 7 `internal: true` networks: `execution-net`, `datastore-net`, `telemetry-ingest-net`, `telemetry-storage-net`, `notification-net`, `management-net`, `telemetry-query-net`) and 10 bind volumes under `/data/open-automate/`.
  - **Edge**: `openautomate-nginx` (`80`/`443` TLS, SPA at `/var/www/frontend/current`, `/api/` & `/ws/` → `openautomate-control-plane:8080`, `auth_request /api/v1/auth/verify-dev-admin` gating `/grafana/`, `/rabbitmq/`, `/portainer/`).
  - **Control Plane**: `openautomate-control-plane` (`java -jar /app/openautomate-control-plane.war`, port `8080` app, `8081` Actuator on `management-net` — **not** external Tomcat).
  - **Worker Fleet**: `openautomate-worker-1`, `openautomate-worker-2`, `openautomate-worker-3` (`mcr.microsoft.com/playwright/java:v1.49.0-noble`, `ipc: host`, `shm_size: 2gb`, zero inbound ports).
  - **Data & Messaging**: `openautomate-postgres` (18.3), `openautomate-redis-cache` (6379), `openautomate-redis-state` (6380, `noeviction`), `openautomate-rabbitmq` (3.13).
  - **Observability**: `openautomate-prometheus` (`27` recording rules, `20` alert rules), `openautomate-grafana` (`14` dashboards), `openautomate-loki`, `openautomate-tempo`, `openautomate-alloy` (`4317`/`4318`), `openautomate-alertmanager` (webhook → `/api/v1/incidents/webhook`), Postgres/Redis exporters, and `openautomate-portainer`.
- **Legacy / Proposed (Do Not Present as Current)**: Root `docker-compose*.yml` files are deprecated; `docs/deployment/docker-infrastructure-architecture.md` and `jenkins-pipeline-redesign.md` are marked `PROPOSED`.

### 4. Reconciled Observability Baseline (`Observability-Audit-Report.md` § G — Final Qualification Closure)
**Closure Disposition:** `OBSERVABILITY QUALIFICATIONS — CLOSED WITH EXTERNAL LIMITATIONS`
- **Quota Starvation & Drift Telemetry (`IMPLEMENTED`)**:
  - `PlatformExecutionMetricsService` emits monotonic counters `openautomate_quota_starvation_total{reason}` (`PROJECT_QUOTA_EXCEEDED`, `PROJECT_PERMIT_TIMEOUT`, `GLOBAL_PERMIT_TIMEOUT`) and `openautomate_quota_reconciliation_drift_total`.
  - Wired into `CanonicalExecutionCoordinationService`, `OpenAutomateConcurrencyGatekeeper`, and `ConcurrencyReservationService.reconcileProjectQuotas()` (increments only when `updated > 0` drifted rows are repaired). Verified by `ConcurrencyQuotaMetricsTest` & `PlatformExecutionMetricsServiceTest`.
  - Static `0` placeholders were removed from `publish-host-inventory.sh`; Dashboard 14 Panels `#5`, `#6`, `#11`, `#12` use bounded labels without `project_id`.
- **Single-Source Suite & Execution Reconciliation (`IMPLEMENTED`)**:
  - Duplicate `SUITE_STATS`, `EXEC_STATS`, and `SCHED_STATS` were removed from `publish-host-inventory.sh`. `PlatformExecutionMetricsService` (`/actuator/prometheus`) is the sole authoritative emitter, and Dashboard 13 (`13-suite-reliability-analytics.json`) aggregates via `sum(...)` directly.
- **Missing-Data Semantics (`IMPLEMENTED`)**:
  - Misleading `or vector(0)` fallbacks were removed from primary operational gauges/counters in Dashboards `03` (`#4`, `#5`, `#6`, `#10`), `13` (`#2`, `#3`, `#6`, `#12`, `#13`), and `14` (`#2`–`#6`, `#11`, `#12`) so missing emitters render **No Data** instead of a fake healthy `0`.
- **Distinct Ingestion & Scrape Paths**:
  - **Direct Prometheus Scrapes** (`docker/observability/prometheus/prometheus.yml`): `openautomate-control-plane` (`172.27.0.3:8081/actuator/prometheus`), `openautomate-rabbitmq` (`:15692/metrics/per-object`), `openautomate-postgres-exporter` (`:9187`), `redis-cache` & `redis-state` exporters (`:9121`), `openautomate-node-exporter` (`172.25.0.1:9100`, host textfile collector), `openautomate-alloy` (`:12345`).
  - **OTLP / Alloy Pipelines** (`docker/observability/alloy/config.alloy`): Control Plane & Workers emit OTLP (`4317`/`4318`) → **Alloy** (tail-sampling traces → **Tempo**; OTLP logs → **Loki**; OTLP/worker metrics remote-write → **Prometheus**). **Not every metric passes through Alloy.**
- **Documented External Limitation**: AlmaLinux host-only textfile collector metrics (`openautomate_inventory_*`, `openautomate_storage_authority_up`, `openautomate_worker_container_memory_*`, `openautomate_project_quota_*`, `openautomate_outbox_*`, `openautomate_dlq_*`, `openautomate_inbox_*`) require the AlmaLinux systemd host environment and were not booted on macOS.

### 5. Security Architecture (`SecurityConfig.java`, `ProjectSecurityService.java`)
- Stateful `JSESSIONID` + `BCryptPasswordEncoder(12)` + Cookie CSRF (`XSRF-TOKEN` / `X-XSRF-TOKEN`).
- `ApiTokenAuthenticationFilter` (`Bearer oat_` PATs/Service Accounts) and `GridBootstrapAuthenticationFilter` (`Bearer owk_` Grid Workers); **no JWT**.
- `/api/v1/grid/**` → `ROLE_GRID_WORKER`; `/api/v1/admin/**` & `/actuator/**` → `ROLE_ADMIN` / `ROLE_DEV_ADMIN`; project-level isolation via `ProjectSecurityService`; `ConsoleLogMasker` redacts `Bearer`, `owk_`, `aut_`, query params, and JSON secret fields.

---

## C. Existing Admin Console Assessment & Integration Point

- **Routing (`frontend/src/App.tsx`)**: `AdminRoute` (`ROLE_ADMIN`) and `DevAdminRoute` (`ROLE_DEV_ADMIN`).
- **Sidebar (`frontend/src/components/layout/AppLayout.tsx`)**: Collapsible `Admin Console` and `Dev Admin Console` sections with dynamic breadcrumbs and profile quick-links.
- **Design System (`frontend/src/styles/design-system.tsx`, `index.css`)**: OKLCH dark industrial emerald (`--primary`) + cyan (`--cyan`) tokens, `ds.chrome.*`, `ds.card.*`, `ds.table.*`, `ds.badge.*`, `TopCardHighlight`, `AmbientCanvasBackdrop`.
- **Integration**: Add lazy-loaded `/admin/architecture` (and optional `:section/:slug`) inside **`DevAdminRoute`** in `App.tsx`, linked from `Dev Admin Console` in `AppLayout.tsx` as **"Architecture & Guide"**.

---

## D. Feature Inventory (Status & Bidirectional Baseline)

| Feature | Status | Key Frontend | Key Backend / Core / Worker | DB / Observability |
|---|---|---|---|---|
| **Project & Workspace Mgmt** | `IMPLEMENTED` | `ProjectsListPage`, `ProjectWorkspacePage` | `ProjectController`, `ProjectService`, `WorkspaceController` | `projects`, `project_memberships`, `project_concurrency_quotas` |
| **Object Repository** | `IMPLEMENTED` | `ObjectRepositorySection`, `ObjectModal` | `ObjectRepositoryController`, `TestObjectResolver` | Project Git/FS + `step_locator_attempts` |
| **Web Spy (Extension)** | `IMPLEMENTED` | `WebSpySection`, `extension/spy-agent.ts` | `WebSpyController`, `locator-engine.ts` | Extension pairing + Project objects |
| **Web Recorder (Extension)** | `IMPLEMENTED` | `WebRecorderSection`, `extension/recorder-agent.ts` | `WebRecorderController` | Recorded steps → YAML TestCase |
| **Test Case Authoring & AST** | `IMPLEMENTED` | `TestCaseEditor`, `TestNodeTreeEditor` | `TestCaseController`, `TestNode` (9 subtypes) | Project YAML + `TestCaseEditor*.test.tsx` |
| **Conditional, Loop, Wait, Retry, Try/Catch** | `IMPLEMENTED` | `ConditionalBlockCard`, `LoopNodeCard`, `WaitNodeCard`, `RetryNodeCard`, `TryCatchNodeCard` | `FlowExecutionEngine`, 9 `NodeExecutor`s, `PlaywrightConditionEvaluator` | `PlaywrightStepMetricsService`, `07-playwright-automation-steps.json` |
| **Reusable Components** | `IMPLEMENTED` | `ComponentLibrarySection`, `CallComponentNodeCard` | `FlowComponentController`, `CallComponentNodeExecutor` | Scope isolation + `MAX_COMPONENT_DEPTH=10` |
| **Data Manager & Variables** | `IMPLEMENTED` | `DatasetManagementSection`, `DatasetGridEditor`, `VariableNodeCard` | `DatasetController`, `VariableInterpolator` | `datasets`, `dataset_variable_mappings`, `dataset_execution_snapshots` |
| **Test Suites & Schedules** | `IMPLEMENTED` | `TestSuiteListSection`, `ScheduleManagementModal` | `TestSuiteController`, `ScheduleController` | `suite_executions`, `suite_schedules`, `suite_test_case_executions` |
| **Local & Distributed Grid Execution** | `IMPLEMENTED` | `ExecutionHistorySection`, `ExecutionSettingsModal`, `useExecutionStream` | `ExecutionService`, `ExecutionDispatchService`, `CanonicalExecutionCoordinationService`, `RemoteExecutionRunner` | `executions`, `execution_dispatch_queue`, `execution_worker_assignments`, `concurrency_reservations`, Redis snapshots |
| **Execution Reporting, Video & Traces** | `IMPLEMENTED` | `ExecutionResultsModal`, `ExecutionTreeViewer`, `TraceViewerModal`, `TraceViewerSection` | `ExecutionArtifactQueryController`, `GridArtifactService`, `ImportedTraceController` | `execution_artifacts`, `imported_traces`, `step_execution_results` |
| **Git Collaboration** | `IMPLEMENTED` | `GitCollaborationSection`, `DiffViewer`, `ConflictResolutionModal` | `ProjectGitController` (JGit 7.1) | `project_git_credentials` + local Git repo |
| **Worker Grid & Lease Recovery** | `IMPLEMENTED` | `GridWorkersPage`, `GridQueuePage` | `GridWorkerController`, `GridExecutionRecoveryService`, `WorkerSessionLeaseService`, `GridCancellationWatchdogService` | `execution_workers`, `execution_worker_capabilities`, `worker_session_leases`, `03-worker-grid-fleet.json` |
| **Quota Starvation & Drift Telemetry** | `IMPLEMENTED` | `14-tenant-concurrency-quotas.json` | `PlatformExecutionMetricsService`, `OpenAutomateConcurrencyGatekeeper`, `ConcurrencyReservationService` | `openautomate_quota_starvation_total`, `openautomate_quota_reconciliation_drift_total` |
| **Auth, RBAC, PATs & Service Accounts** | `IMPLEMENTED` | `LoginPage`, `UsersManagementPage`, `PersonalAccessTokensPage`, `ServiceAccountsSection` | `AuthController`, `SecurityConfig`, `ApiTokenController`, `ServiceAccountController`, `ProjectSecurityService` | `users`, `user_platform_roles`, `api_tokens`, `service_accounts`, `ip_lockout_records`, `security_audit_events` |
| **Observability, Logs, Incidents & DLQ** | `IMPLEMENTED` | `AdminLogExplorerPage`, `AdminMetricsPage`, `IncidentsPage`, `DlqRecordsPage`, `Grafana/RabbitMQ/PortainerConsolePage` | `AdminLogController` (SSE), `AdminMetricsController`, `AdminIncidentController`, `AdminDlqController`, `AlertmanagerWebhookController` | `infrastructure_incidents`, `dlq_archive_records`, `transactional_outbox`, 14 Grafana dashboards |
| **Host Inventory Textfile Metrics (AlmaLinux)** | `IMPLEMENTED` *(External Host Env)* | `01`, `06`, `08`, `10`, `14` Dashboards | `deployment/observability/inventory/publish-host-inventory.sh` | Verified via `promtool`; requires AlmaLinux systemd host for live emission |

---

## E. Proposed Information Architecture (13 Connected Sections + Integrated Capabilities)

All five new capabilities (**Dependency Explorer**, **Event & Messaging Explorer**, **Global Technical Search**, **Developer Onboarding Path**, **Impact Analysis Explorer**) are integrated cleanly into the 13-section structure without unnecessary top-level sprawl:

1. **System Overview & Developer Onboarding Path** (`/admin/architecture`) — Executive overview, role/task-based **Developer Onboarding Path** (Backend, Execution Core/Worker, Frontend, SRE/Ops tracks), and quick links to all three architecture views.
2. **Architecture Explorer (3 Views + Dependency & Impact Analysis)** — Navigable views for **(a) System Context Architecture**, **(b) Logical Component Architecture**, and **(c) Deployment & Infrastructure Topology**, explicitly distinguishing *logical modules*, *runtime services*, *Docker Compose services*, *container instances*, *networks*, and *external dependencies*. Selecting any node opens its **Dependency Explorer** (upstream/downstream edges) and **Impact Analysis Explorer** (affected features, services, tests, metrics, configs).
3. **Feature-to-Code Catalog** — Searchable inventory with bidirectional traceability (`Feature ↔ Component ↔ API ↔ DB ↔ Tests ↔ Metrics`) and status badges.
4. **Data Flow, Sequences & Event/Messaging Explorer** — Step-through sequence walkthroughs (Login/CSRF, Project/Git, Web Spy/Record, **Local Execution**, **Grid/Worker Execution**, Alertmanager → Incident) **plus** a dedicated **Event & Messaging Explorer** tab (producers, consumers, `transactional_outbox`, RabbitMQ exchanges/queues, acks, `dlq_archive_records`, and replay/recovery).
5. **Execution Engine Deep Dive & Simulators** — `TestNode` 9-subtype AST, `FlowExecutionEngine`, `ConditionEvaluator`, `LoopNodeExecutor` (`BREAK`/`CONTINUE`), `Try/Catch/Finally`, `Wait`/`Retry`, `CallComponentNodeExecutor` scopes, `ExecutionGuard`, plus **Local vs. Grid Walkthroughs** and the **7-Scenario Failure & Recovery Simulator** (clearly labeled as deterministic explanatory simulations).
6. **Database & Storage Explorer** — Domain-grouped ER diagrams across all 40 tables (`V1__init_openautomate_platform.sql`), 7-tier lock order, Redis Cache/State keyspaces, and `/data/open-automate/{projects,artifacts}`.
7. **Security Architecture** — `JSESSIONID` + CSRF vs `oat_` / `owk_` filter chains, `ProjectSecurityService` isolation, `claimGeneration` fencing, `ConsoleLogMasker`.
8. **Configuration Explorer** — Grouped `application*.properties`, `worker.properties`, `.env`, and Docker env overrides (keys, defaults, consuming classes — **zero secrets**).
9. **Monitoring & Observability Explorer** — Interactive `Metric → Emitter → Tags → Scrape/OTLP Path → Prometheus Rule → Alert → Grafana Panel` tracer reflecting the final closure baseline (`PlatformExecutionMetricsService`, `PlaywrightStepMetricsService`, `WorkerGridMetricsService`, 27 recording rules, 20 alerts, 14 dashboards, explicit scrape vs. Alloy OTLP distinction).
10. **Deployment Explorer** — Local dev, `mac-dev`, and production 19-service / 9-network Compose topology, `Jenkinsfile` (11-stage transactional) vs `Jenkinsfile.deploy` (6-stage SSH), separating implemented from legacy/proposed.
11. **Troubleshooting & Diagnostic Trees** — Interactive decision trees (Queue stall, Worker claim failure, Stale fencing, Browser OOM/crash, Redis snapshot/STOMP lag, Missing artifacts/telemetry, DB deadlock/pool exhaustion).
12. **Architecture Decisions (ADRs) & Glossary** — Documented vs `[INFERRED — Needs Confirmation]` design decisions + OpenAutomate terminology glossary.
13. **Developer Extension Guide** — Step-by-step recipes tied to real extension points (AST node, REST endpoint, Flyway entity, workspace tab, worker capability, Micrometer metric + Grafana panel).

---

## F. UX & Navigation Design

- **Shell**: Mounted inside `AppLayout.tsx` (`Dev Admin Console`), inheriting `ds.chrome.*`, `ds.card.*`, and `AmbientCanvasBackdrop`.
- **Global Technical Search (`Cmd/Ctrl+K`)**: Instant client-side search across features, classes, methods, HTTP routes, DB tables, Micrometer metrics, config properties, architecture concepts, and troubleshooting symptoms.
- **Synchronized Inspector Drawer**: Clicking any diagram node, table, metric, or simulator step opens the Inspector Drawer showing responsibilities, `revision`, `evidence`, upstream/downstream dependencies, **Impact Analysis** ("What breaks if I change this?"), and safe code-navigation actions.
- **Accessible Diagram Equivalents**: Every interactive graph/simulator includes a keyboard-navigable **Textual Outline / Tabular Equivalent** so diagrams are never the sole way to access technical information.

---

## G. Diagram, Visualization & Simulator Catalog

| # | Visualization / Simulator | View / Type | Interaction & Required Fields | Primary Evidence |
|---|---|---|---|---|
| 1 | **System Context Architecture** | React Flow (View 1) | Users, Chrome + MV3 Extension, OpenAutomate Platform, Target Web Apps, Git Remotes, CI/Registry | `pom.xml`, `extension/manifest.json`, `Jenkinsfile` |
| 2 | **Logical Component Architecture** | React Flow (View 2) | Logical modules (`execution-core`, `backend`, `worker`, `frontend`, `extension`) & internal services; links to View 1 & View 3 | `backend/src/main/java/...`, `execution-core/...` |
| 3 | **Deployment & Infrastructure Topology** | React Flow (View 3) | Filter by 9 networks; distinguishes Compose services, 19 container instances, volumes, external AlmaLinux host collectors | `docker/docker-compose.yml`, `docker/nginx/conf.d/default.conf` |
| 4 | **Local vs. Grid Execution Walkthroughs** | Explanatory Step-Through SVG + `motion` | Separate **Local** (`ExecutionService`) and **Grid** (`ExecutionDispatchService` → `WorkerLifecycleManager` → `RemoteExecutionRunner`) flows; play/pause/step | `ExecutionService.java`, `CanonicalExecutionCoordinationService.java` |
| 5 | **Failure & Recovery Simulator (7 Scenarios)** | Explanatory Deterministic Simulator | Covers: *Worker crash, Lease expiration, Stale worker fencing, Cancellation, Retry, Worker recovery, Terminal finalization*. Each step shows: **Initial state, Triggering event, Responsible component, State transition, Persistence impact, Telemetry impact, Final result** | `GridExecutionRecoveryService.java`, `GridCancellationWatchdogService.java`, `CanonicalExecutionCoordinationService.java` |
| 6 | **Event & Messaging Explorer** | `AnimatedBeam` + Sequence | `transactional_outbox` → RabbitMQ → consumers, acks, `dlq_archive_records`, replay (`AdminDlqController`) | `OutboxInboxPersistenceService.java`, `AdminDlqController.java` |
| 7 | **FlowExecutionEngine & AST Visualizer** | Interactive Tree + Flow | 9 `TestNode` subtypes, `Conditional`/`Loop`/`TryCatch`/`CallComponent` branch & scope rules | `TestNode.java`, `FlowExecutionEngine.java`, `ExecutionGuard.java` |
| 8 | **40-Table Domain ER Explorer** | React Flow (Domain-Filtered) | Domain tabs (Identity, Projects/Data, Execution/Suite, Grid/Workers, Observability/Outbox) + Impact links | `V1__init_openautomate_platform.sql`, `repository/entity/*Entity.java` |
| 9 | **Observability Pipeline Tracer** | `AnimatedBeam` + Table | Traces direct Prometheus scrapes vs. Alloy OTLP pipelines → Recording/Alert Rules → 14 Grafana Dashboards | `PlatformExecutionMetricsService`, `prometheus.yml`, `config.alloy` |
| 10 | **Troubleshooting Decision Trees** | Interactive Tree + Table | Symptom → diagnostic steps → logs, PromQL, source files | `ActiveExecutionHeartbeatSweeper`, `GridExecutionRecoveryService` |

---

## H. Technical Implementation Architecture

- **Frontend-Only Structure**:
  - `frontend/src/pages/admin/ArchitectureGuidePage.tsx` (lazy-loaded via `React.lazy`)
  - `frontend/src/components/admin/architecture/` (`GuideShell`, `GlobalTechSearch`, `CodeRefActions`, `InspectorDrawer`, `ArchitectureFlowCanvas`, `ExecutionWalkthrough`, `FailureSimulator`, `EventMessagingExplorer`, `ImpactAnalysisPanel`, `ErDiagramExplorer`, `DiagnosticTree`, `sections/*`)
  - `frontend/src/data/architecture-guide/` (`types.ts`, `modules.ts`, `architectureViews.ts`, `features.ts`, `flows.ts`, `failureScenarios.ts`, `messaging.ts`, `entities.ts`, `configs.ts`, `metrics.ts`, `troubleshooting.ts`, `adrs.ts`, `onboarding.ts`, `searchIndex.ts`)
  - `scripts/docs/verify-architecture-guide.mjs`
- **Dependencies & Bundling**:
  - Add `@xyflow/react` (MIT, subject to Stage 1 React 18 compatibility & bundle verification).
  - Add `manualChunks` in `frontend/vite.config.ts` (`reactflow`, `three`, `motion`) to keep the main app chunk unaffected.
- **Safe Source-Code Navigation**:
  - `CodeRefActions` supports: **Copy Path**, **Copy Symbol**, **GitHub link pinned to `revision`** (e.g., `${VITE_REPO_BLOB_URL}/${ref.revision}/${ref.path}#L${ref.lineHint}`), and **Open in VS Code** (`vscode://file/${VITE_LOCAL_WORKSPACE_ROOT}/${ref.path}`) **only when `import.meta.env.DEV && Boolean(import.meta.env.VITE_LOCAL_WORKSPACE_ROOT)`** (stripped from production builds).

---

## I. Bidirectional Feature-to-Code Traceability Model

```typescript
export interface SourceReference {
  path: string;                 // repo-relative path
  symbol?: string;              // class, interface, method, or React component
  lineHint?: number;
  revision: string;             // pinned git commit / approved baseline SHA
  evidence: string;             // how verified (e.g., "Direct read", "grep + test")
}

export interface TraceableNode {
  id: string;
  kind: 'feature' | 'component' | 'api' | 'entity' | 'metric' | 'config';
  status: 'IMPLEMENTED' | 'PARTIALLY IMPLEMENTED' | 'PLANNED' | 'DEPRECATED' | 'UNVERIFIED';
  sourceRefs: SourceReference[];
  dependsOn: string[];          // upstream node IDs (Dependency Explorer)
  usedBy: string[];             // downstream node IDs (Impact Analysis Explorer)
}
```
- **Forward Lookup**: Select `Feature` (e.g., *Quota Starvation Telemetry*) → see `14-tenant-concurrency-quotas.json` → `PlatformExecutionMetricsService` → `OpenAutomateConcurrencyGatekeeper` / `CanonicalExecutionCoordinationService` → `ConcurrencyQuotaMetricsTest`.
- **Reverse / Impact Lookup**: Select `CanonicalExecutionCoordinationService.java` → see dependent features (*Grid Dispatch*, *Worker Finalization*, *Quota Starvation Telemetry*), related APIs (`GridHandshakeController`), DB tables (`executions`, `concurrency_reservations`, `execution_worker_assignments`), metrics (`openautomate_quota_starvation_total`), diagrams (*Grid Execution*, *Failure Simulator*), and tests.

---

## J. Strengthened Documentation Accuracy & Maintenance Strategy

`scripts/docs/verify-architecture-guide.mjs` will run in CI and validate:
1. **File existence** for every `SourceReference.path`.
2. **Class / interface / React component symbol existence** in the target file.
3. **Method / key symbol references** where specified.
4. **Complete `HTTP_METHOD + route` combinations** against controller `@RequestMapping` / `@GetMapping` / `@PostMapping` / `@PutMapping` / `@DeleteMapping` / `@PatchMapping` annotations.
5. **Database table & FK/relationship references** against `V1__init_openautomate_platform.sql`.
6. **Metric names & actual emitters** in Java Micrometer services / `prometheus.yml` / `recording_rules.yml` / `alert_rules.yml`.
7. **Grafana dashboard filenames & panel IDs/titles** in `docker/observability/grafana/dashboards/*.json`.
8. **Explicit `status` and `revision` fields** on every documented entry.

**Structural vs. Semantic Boundary**: The validator guarantees *structural integrity* (paths, routes, tables, metrics, and symbols exist). It does **not** prove *semantic accuracy* (that a prose explanation or sequence order is conceptually right)—semantic correctness requires engineering review during PRs modifying core subsystems.

---

## K. Security, Accessibility & Performance Acceptance Criteria

- **Security**: `DevAdminRoute` (`ROLE_DEV_ADMIN`), zero secrets/credentials/internal IPs, zero filesystem APIs, no local machine paths in production bundles.
- **Accessibility & Usability**:
  - Full keyboard navigation across section rail, search (`Cmd/Ctrl+K`), tabs, simulator controls, and inspector drawer.
  - Every diagram/simulator provides a **screen-reader-compatible textual outline or structured table equivalent**.
  - Respects `prefers-reduced-motion` (`motion` `useReducedMotion()` / static fallback).
  - Responsive layout across desktop, laptop, tablet, and narrow viewports.
  - Theme compatibility documented accurately: OpenAutomate uses dark-mode OKLCH tokens (`index.css`); components consume semantic CSS variables (`--card`, `--border`, `--primary`, `--cyan`) rather than hard-coded hex/slate colors.
- **Performance**:
  - `@xyflow/react` lazy-loaded only on `/admin/architecture`; zero impact on existing Admin Console or Workspace pages.
  - Domain-filtered ER & architecture graphs (`≤ 25` nodes per view) for smooth pan/zoom.
  - Client-side search responds in `< 50ms`.

---

## L. Revised Implementation Roadmap (Stage 0 + Stages 1–6)

| Stage | Objective | Key Deliverables & Acceptance Criteria |
|---|---|---|
| **Stage 0: Baseline Reconciliation** *(Mandatory Gate)* | Reconcile source tree with inventory before coding | Verify all 40 controllers, 40 tables/entities, exact method signatures, latest `Observability-Audit-Report.md` § G metrics, container/network counts, and pin baseline `revision` SHA. Separate verified facts from items needing developer confirmation. |
| **Stage 1: Foundation & Shell** | Install `@xyflow/react`, configure `manualChunks`, mount `/admin/architecture` | Compatibility & bundle check passed; `GuideShell`, `DevAdminRoute`, `AppLayout` nav link, `types.ts`; existing tests + `tsc` + `vite build` pass. |
| **Stage 2: Core Explorers (MVP)** | System Overview + Onboarding Path, 3-View Architecture Explorer, Dependency & Impact Analysis, Feature Catalog, Global Search | All 3 architecture views navigable; bidirectional inspector + `CodeRefActions` working; accessible textual views present; `< 50ms` search. |
| **Stage 3: Execution, Messaging & Failure Simulators (MVP)** | Local vs. Grid Execution Walkthroughs, 7-Scenario Failure Simulator, Event/Messaging Explorer, AST Deep Dive | Explanatory simulation badge shown; all 7 failure scenarios include all 7 required fields; reduced-motion & keyboard controls verified. |
| **Stage 4: DB, Security & Config** | Domain-filtered 40-table ER Explorer, Security filter chains, Config Explorer | All 40 tables & FKs mapped; zero secrets or prod data exposed. |
| **Stage 5: Observability, Deploy & Ops** | Scrape-vs-OTLP Monitoring Explorer, Deployment Explorer, Troubleshooting Trees, ADRs, Extension Guide | Reflects § G closure metrics & 14 dashboards; diagnostic trees link to logs/PromQL/source. |
| **Stage 6: Validation & Verification** | Strengthened `verify-architecture-guide.mjs`, Vitest suite, Chrome visual & a11y verification | 100% structural validator pass; Vitest + `tsc` + `vite build` pass; Chrome visual & keyboard/responsive check complete. |

---

## M. Remaining Decisions & Technical Assumptions Requiring Confirmation

1. **GitHub Repository Base URL (`VITE_REPO_BLOB_URL`)**: Confirm the canonical GitHub URL (e.g., `https://github.com/shivam2894/open-automate/blob`) so pinned revision links resolve in production builds.
2. **React Flow Compatibility Check**: Confirm `@xyflow/react` install + React 18 / Vite 5 build check in Stage 1 before committing to it for all graphs.
3. **Unverified / Detailed Method-Level Assumptions**:
   - Exact DTO field names and internal method signatures across all 40 controllers and 40 entities will be read and verified during **Stage 0** before populating `features.ts`, `entities.ts`, and `flows.ts`.
   - Any architectural decision rationale not explicitly written in `docs/` will be tagged `[INFERRED — Needs Confirmation]` for developer sign-off.
