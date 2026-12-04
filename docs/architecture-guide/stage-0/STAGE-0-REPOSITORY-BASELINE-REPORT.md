# Stage 0 — Repository Baseline Report

**Stage:** Stage 0 (Repository & Metadata Baseline Reconciliation)  
**Working Directory:** `/Users/shivam/Desktop/open-automate`  
**Git Branch:** `conditional_execution`  
**Baseline HEAD Commit SHA:** `23d14c8727fa0b3611dfa4efe021241befb4f086`  
**Git Remote (`origin`):** `https://github.com/shivam2894/open-automate.git` (GitHub)  
**Canonical GitHub Blob Base URL:** `https://github.com/shivam2894/open-automate/blob`  
**Pinned Baseline Blob URL:** `https://github.com/shivam2894/open-automate/blob/23d14c8727fa0b3611dfa4efe021241befb4f086`

### Working-Tree Status (Preserved)
- Untracked: `?? docs/architecture-guide/` (Stage 0/planning docs only) and `?? research/` (pre-existing user directory).
- Ignored build/OS artifacts (`backend/target/`, `execution-core/target/`, `worker/target/`, `frontend/dist/`, `frontend/node_modules/`, `extension/dist/`, `extension/node_modules/`, `.DS_Store`) preserved untouched.
- Zero application source files, configs, or dependencies modified during Stage 0.

---

## 1. Five Top-Level Product Areas

> **Important Distinction:** Only the first **3** (`execution-core`, `backend`, `worker`) are Maven reactor modules in root `pom.xml`. `frontend` and `extension` are separate npm/Vite build systems.

| Area | Build System | Technology | Responsibility | Entry Point | Internal / External Deps | Tests (Verified Files) | Runtime Role |
|---|---|---|---|---|---|---|---|
| `execution-core` | Maven (`jar`) | Java 21, Playwright `1.49.0`, Jackson, Spring Context | Canonical `TestNode` AST, `FlowExecutionEngine`, Playwright `StepExecutor`, `BrowserSessionContext`, assertions, waits, `ConsoleLogMasker` | `FlowExecutionEngine.java` (`com.openautomate.service.execution.flow`) | No internal module deps; used by `backend` & `worker` | **48** `.java` (38 unit, 10 `*IntegrationTest`) | Embedded library inside Control Plane & Workers |
| `backend` | Maven (`war`, `finalName=ROOT`) | Java 21, Spring Boot `4.1.2`, JPA/Flyway, PostgreSQL, Redis, RabbitMQ, JGit `7.1.0`, POI `5.4.0`, Micrometer/OTLP | Control Plane: REST APIs (40 controllers), Auth/RBAC/CSRF, Grid dispatch & 7-tier locking, STOMP WebSockets, Git, local execution fallback, telemetry | `OpenAutomateApplication.java` (`extends SpringBootServletInitializer`) | Depends on `execution-core`; Testcontainers `1.20.4` | **230** `.java` (138 unit, 92 `*IntegrationTest`) | Executable WAR (`java -jar /app/openautomate-control-plane.war`, **not** external Tomcat) |
| `worker` | Maven (`jar`) | Java 21, Spring Boot (`WebApplicationType.NONE`), Playwright `1.49.0`, OTLP | Headless browser execution daemon; outbound HTTP/HTTPS polling to Control Plane; zero inbound ports; `RabbitAutoConfiguration` excluded | `WorkerApplication.java` + `WorkerLifecycleManager.java` | Depends on `execution-core`; zero DB/Redis/RabbitMQ runtime deps | **16** `.java` (16 unit, 0 IT) | `openautomate-worker-1..3` containers |
| `frontend` | npm / Vite `5.4.11` | React `18.3.1`, TypeScript `5.6.3`, Tailwind `3.4.15`, `@base-ui/react`, `motion` `14.6.0`, `three` `0.187.0` | SPA: Projects, Object Repo, Spy/Recorder UI, Test Editor, Suites, Data Manager, Executions, Analytics, Trace Viewer, Admin & Dev Admin Consoles | `frontend/src/main.tsx` → `App.tsx` | Proxies `/api` & `/ws` via Vite/Nginx; no third-party charting lib | **63** Vitest files + `setup.ts` | Static bundle served by `openautomate-nginx` |
| `extension` | npm / Vite | Chrome Manifest V3 (`v1.0.0`), TypeScript | Live DOM Web Spy & Web Recorder (`locator-engine.ts` 8-strategy locator builder, HUDs, origin-verified pairing) | `extension/src/background/service-worker.ts` + `webapp-bridge.ts` | Communicates with `frontend` via `window.postMessage` bridge | **11** Vitest files | Browser Extension loaded in Chromium |

---

## 2. Control Plane & Controller Inventory (`backend/src/main/java/com/openautomate/controller/`)

**Verified Count:** **40** `*Controller.java` files (all paths verified via `@RequestMapping` + method-level annotations):
- **Auth & Tokens**: `AuthController` (`/api/v1/auth` — 7 endpoints), `ApiTokenController` (`/api/v1/auth/tokens` — 1), `ServiceAccountController` (`/api/v1/projects/{projectId}/service-accounts` — 7)
- **Projects & Workspace**: `ProjectController` (`/api/v1/projects` — 7), `WorkspaceController` (`/api/v1/workspace` — 1), `ProjectMembershipController` (`/api/v1/projects/{projectId}` — 5), `ProjectGitController` (`/api/v1/projects/{projectId}/git` — 24), `ProjectResourceController` (`/api/v1/projects/{projectId}/resources` — 2), `ProjectLogController` (`/api/v1/projects/{projectId}/logs` — 1)
- **Authoring & Data**: `ObjectRepositoryController` (`/api/v1/projects/{projectId}/objects` — 3), `TestCaseController` (`/api/v1/projects/{projectId}/test-cases` — 7), `FlowComponentController` (`/api/v1/projects/{projectId}/components` — 3), `DatasetController` (`/api/v1/projects/{projectId}/datasets` — 11), `WebSpyController` (`/api/v1/projects/{projectId}/spy` — 8), `WebRecorderController` (`/api/v1/projects/{projectId}/recorder` — 11), `ExtensionDownloadController` (`/api/v1/downloads` — 1)
- **Execution, Suites & Analytics**: `ExecutionController` (`/api/v1/projects/{projectId}` — 11), `TestSuiteController` (`/api/v1/projects/{projectId}` — 15), `ScheduleController` (`/api/v1/projects/{projectId}/schedules` — 5), `ExecutionArtifactQueryController` (`/api/v1/executions/{executionId}/artifacts` — 1), `ImportedTraceController` (`/api/v1/projects/{projectId}/traces/imported` — 5), `ExecutionAnalyticsController` (`/api/v1/projects/{projectId}/analytics` — 3)
- **Grid & Worker Protocol (`ROLE_GRID_WORKER`)**: `GridHandshakeController` (`/api/v1/grid` — 2), `GridWorkerController` (`/api/v1/grid/workers` — 3), `GridAssignmentController` (`/api/v1/grid/workers/{workerId}/assignments` — 9)
- **Admin (`ROLE_ADMIN`)**: `AdminUserController` (`/api/v1/admin/users` — 7), `AdminProjectController` (`/api/v1/admin/projects` — 3), `GridWorkerAdminController` (`/api/v1/admin/grid/workers` — 4), `GridQueueAdminController` (`/api/v1/admin/grid/queue` — 1), `AdminAuditController` (`/api/v1/admin/audit-events` — 1), `AdminMaintenanceController` (`/api/v1/admin/maintenance` — 8)
- **Dev Admin & Ops (`ROLE_DEV_ADMIN` / `ROLE_ADMIN`)**: `AdminLogController` (`/api/v1/admin/logs` — 6, incl. SSE `/stream`), `AdminMetricsController` (`/api/v1/admin/metrics` — 2), `AdminIncidentController` (`/api/v1/admin/incidents` — 5), `AdminDlqController` (`/api/v1/admin/dlq/records` — 4), `AdminWorkerController` (`/api/v1/admin/workers` — 3), `AdminQueueController` (`/api/v1/admin/queues` — 2), `AlertmanagerWebhookController` (`/api/v1/incidents/webhook` — 1), `ActuatorHealthBridgeController` (`/actuator/health` — 2)
- **SPA Fallback**: `SpaForwardController` (no class `@RequestMapping`; forwards `/`, `/login`, `/workspace/**`, `/settings/**`, `/admin/**`, `/projects/**`).

---

## 3. Execution Core (`execution-core/`) & Worker (`worker/`)

- **Canonical AST (`TestNode.java`)**: Polymorphic `@JsonTypeInfo(property="nodeType")` with **9 subtypes**: `ActionNode`, `ConditionalNode`, `VariableNode`, `WaitNode`, `RetryNode`, `TryCatchNode`, `LoopNode`, `LoopControlNode`, `CallComponentNode`.
- **Engine (`FlowExecutionEngine.java`)**: Executes `List<TestNode>` via 9 `NodeExecutor`s (`MAX_NESTING_DEPTH=5` for conditionals, `HARD_MAX_ITERATIONS=1000` for loops, `MAX_ATTEMPTS_LIMIT=10` for retries, `MAX_COMPONENT_DEPTH=10` with cycle detection & isolated scopes for components).
- **Guards & Browser**: `ExecutionGuard` (`isCancelled()`, `isFenced()`, `isDeadlineExceeded()`), `BrowserSessionContext` (`AutoCloseable` managing `BrowserContext`, tabs, dialogs, frames, downloads, video, routes, console), `ConsoleLogMasker` (`Bearer`, `owk_`, `aut_`, query/JSON redaction, `4096`-char cap).
- **Worker Runtime (`worker/`)**: `WorkerApplication` excludes `RabbitAutoConfiguration`. `WorkerLifecycleManager` runs registration, heartbeats, assignment polling (`WorkerControlPlaneClient` → HTTP/HTTPS), 2-phase claim/start handshake, `RemoteExecutionRunner` (via `execution-core`), and streaming artifact upload (`GridArtifactService`). Zero inbound ports; zero direct DB/Redis/RabbitMQ connections.

---

## 4. Independent Execution Flows (Local vs. Grid)

- **Local Execution**: `ExecutionSettingsModal` → `POST /api/v1/projects/{projectId}/test-cases/{testCaseId}/executions` (`ExecutionController`) → `ExecutionService` → `FlowExecutionEngine` → `StepExecutor` → `BrowserSessionContext` → Playwright (in-process on Control Plane) → PostgreSQL (`executions`, `step_execution_results`, `execution_artifacts`) + STOMP `/topic/executions/{id}`.
- **Grid Execution**: `ExecutionSettingsModal` → `ExecutionController` → `ExecutionDispatchService` + `CanonicalExecutionCoordinationService` (7-tier lock order: `projects` → `project_concurrency_quotas` → `suite_executions` → `executions` → `concurrency_reservations` → `execution_worker_assignments` → `execution_workers`) → `execution_dispatch_queue` → Worker `WorkerControlPlaneClient.pollAssignment` → `GridAssignmentController` (`ack` → `start` → `heartbeat` → `progress` → `complete`) → `RemoteExecutionRunner` → `CanonicalExecutionCoordinationService.finalizeExecution` (releases capacity, updates DB, calls `executionSnapshotService.unlinkSnapshot(executionId)`).
- **Recovery & Cancellation**: `GridExecutionRecoveryService` (`@Scheduled` lease expiry, `claimGeneration` fencing, `.tmp-*` cleanup), `GridCancellationWatchdogService` (`CANCEL_PENDING` escalation), `WorkerSessionLeaseService` (shared-session affinity), `ActiveExecutionHeartbeatSweeper` (3s STOMP heartbeat + Redis `ExecutionSnapshotService` + PostgreSQL fallback).

---

## 5. Security Architecture

- **Browser Users**: `DaoAuthenticationProvider` (`BCryptPasswordEncoder(12)`) → stateful `JSESSIONID` + `CookieCsrfTokenRepository.withHttpOnlyFalse()` (`XSRF-TOKEN` / `X-XSRF-TOKEN`) + `SessionLifetimeFilter` + `AccountStatusFilter` + `MustChangePasswordFilter`.
- **API Tokens / Service Accounts**: `ApiTokenAuthenticationFilter` (`Bearer oat_...`), CSRF-exempt.
- **Grid Workers**: `GridBootstrapAuthenticationFilter` (`Bearer owk_...` / `/api/v1/grid`), assigns `ROLE_GRID_WORKER`, CSRF-exempt.
- **No JWT**: Verified absent from `backend/pom.xml` and `backend/src/main/java`.
- **Isolation**: `ProjectSecurityService` enforces project membership/roles; Nginx `auth_request /api/v1/auth/verify-dev-admin` gates `/grafana/`, `/rabbitmq/`, `/portainer/`.

---

## 6. Frontend & Admin Console Baseline

- **Guards (`frontend/src/App.tsx`)**: `ProtectedRoute`, `AdminRoute` (`ROLE_ADMIN`), `DevAdminRoute` (`ROLE_DEV_ADMIN`).
- **Integration Point**: `/admin/architecture` inside **`DevAdminRoute`**, linked from `Dev Admin Console` in `AppLayout.tsx`.
- **`@xyflow/react` Compatibility**: `npm view @xyflow/react peerDependencies` confirms `react >=18`, `react-dom >=18` — compatible with React `18.3.1` + Vite `5.4.11`. Not installed in Stage 0.
- **Mandatory Skills Recorded for Stage 1+**: `ui-constructor` (`~/.gemini/antigravity/skills/ui-constructor/SKILL.md` + 4 references) and `reactbits` (`/Users/shivam/.gemini/config/skills/reactbits/SKILL.md`) are installed, read, and recorded for Stage 1+ UI work.

---

## 7. Deployment Topology (`docker/docker-compose.yml`)

- **Docker Compose Services**: **19** services (Compose `name: openautomate`) → **19 container instances** (no `replicas`/`scale` keys).
- **Networks**: **9** bridge networks (**2** external/egress: `frontend-net`, `worker-egress-net`; **7** `internal: true`: `execution-net`, `datastore-net`, `telemetry-ingest-net`, `telemetry-storage-net`, `notification-net`, `management-net`, `telemetry-query-net`).
- **Volumes**: **10** named bind volumes under `/data/open-automate/`.
- **Published Host Ports**: `openautomate-nginx` (`80`, `443`) and `openautomate-portainer` (`9000`) only. Control Plane (`8080`, `8081`) and Workers (0 ports) expose no host ports.
- **Legacy / Proposed**: Root `docker-compose.yml`, `docker-compose.prod.yml`, `docker-compose.all-in-one.yml` are deprecated; `docs/deployment/docker-infrastructure-architecture.md` and `jenkins-pipeline-redesign.md` are marked `PROPOSED`.

---

## 8. Feature-to-Code Status Summary

All 16 product features in `ARCHITECTURE-ENGINEERING-GUIDE-IMPLEMENTATION-PLAN.md` § D are `IMPLEMENTED` except **Host Inventory Textfile Metrics (AlmaLinux)** (`IMPLEMENTED` scripts/rules, **external AlmaLinux host execution unverified on macOS**). The 5 new Guide capabilities (*Dependency Explorer, Event & Messaging Explorer, Global Technical Search, Developer Onboarding Path, Impact Analysis Explorer*) are `PLANNED` as part of Stages 1–6.
