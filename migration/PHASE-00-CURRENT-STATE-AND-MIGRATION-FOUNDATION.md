# OpenAutomate — Migration Phase 00
## Current-State Assessment, Codebase Inventory & Migration Foundation (Revision 00B)

> **Phase**: 00  
> **Status**: AUTHORITATIVE AUDIT & CODEBASE INVENTORY (STRICT DESIGN-ONLY — PREREQUISITE TO PHASE 01)  
> **Target Scope**: Verified Source Inspection, Multi-Module Inventory, Asynchronous Mechanisms Audit, Complete Scheduler Classification, Application-Wide Workflow Matrix, Distinct Data Authorities, RabbitMQ Durability Boundaries, Redis Session Semantics, Atomic Worker Fencing, Cancellation Guarantees, Deployment Evidence Delineation, Historical Lessons & Unresolved Dependencies  
> **Author**: OpenAutomate Architecture Group  
> **Date**: November 2026  

---

## 1. Executive Summary & Audit Mandate

Phase 00 establishes the verified empirical baseline for the entire OpenAutomate infrastructure transformation. Before upgrading Java versions, modernizing frameworks, introducing message brokers, or containerizing workloads, this audit inspects the actual repository codebase, configuration files, database migrations, tests, and deployment documentation.

Every factual assertion regarding current execution behavior, thread pooling, database polling, and scheduler coordination in this document is traced directly to exact source files, classes, methods, and line numbers.

---

## 2. Comprehensive Current Codebase & Maven Module Inventory

OpenAutomate is structured as a Maven multi-module project targeting Java 17 LTS and Spring Boot 3.3.5:

```
openautomate (Root Aggregator: pom.xml)
├── execution-core/   (Playwright Automation Engine, Locator Resolution & Domain Models)
├── backend/          (Spring Boot 3 Control Plane Monolith: ROOT.war / Tomcat 10)
├── worker/           (Standalone Grid Execution Daemon: openautomate-worker.jar)
└── frontend/         (React 18 / TypeScript SPA: Vite 5, Tailwind CSS, Vitest)
```

### Module Verification Ledger

| Module | Artifact ID | Packaging | Primary Technologies | Key Source Locations | Primary Responsibilities |
| :--- | :--- | :---: | :--- | :--- | :--- |
| **Root** | `openautomate-parent` | `pom` | Maven 3.8+, Java 17 | `pom.xml:1-125` | Aggregates child modules, defines dependency management (`playwright:1.48.0`, `spring-boot:3.3.5`, `jgit:6.9.0.202403050737-r`). |
| **Execution Core** | `execution-core` | `jar` | Playwright Java 1.48.0, Jackson YAML | `execution-core/src/main/java/` | Shared browser engine models (`BrowserEngine`), locator strategies (`LocatorStrategy`), execution results (`StepExecutionResult`), failure models (`StepFailureDetails`), and action types (`ActionType`). |
| **Control Plane** | `openautomate-backend` | `war` | Spring Boot 3.3.5, Spring Security, Flyway, PostgreSQL JDBC, JGit 6.9, Tomcat 10 embed | `backend/src/main/java/` | Authoritative Control Plane monolith. Manages REST APIs (`/api/v1/*`), authentication/sessions, Git workspaces, project memberships, Flyway migrations (`V1`–`V16`), and distributed grid coordination. |
| **Grid Worker** | `openautomate-worker` | `jar` | Spring Boot 3.3.5, Playwright Java 1.48.0, JCommander | `worker/src/main/java/` | Headless, standalone execution daemon (`WorkerApplication`). Initiates outbound HTTPS connections to Control Plane, polls assignments, spawns Playwright Chromium/Firefox/WebKit browsers, and streams artifacts. |
| **Frontend UI** | `openautomate-frontend` | SPA | React 18, TypeScript, Vite 5, Tailwind CSS, Lucide React, Vitest | `frontend/src/` | Single-page developer console. Interacts with Control Plane via relative URLs (`/api/v1`), manages Object Repository, Test Cases, Suites, Git sync, Web Spy, Web Recorder, and displays execution timelines. |

---

## 3. Evidence-Based Execution, Concurrency & Asynchronous Processing Audit

A thorough inspection of `backend/` and `worker/` reveals the exact concurrency, execution, and polling mechanisms currently active.

### 3.1 Local In-Process Thread Pools & Executors

| Source File | Instantiated Field / Method | Type & Sizing | Calling Workflow | Database / State Interaction | Existing Tests | Evidence-Based Conclusion |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `backend/.../service/execution/ExecutionService.java:89` | `private final ExecutorService executorService = Executors.newCachedThreadPool();` | Unbounded `CachedThreadPool` | Standalone test case execution (`runTestCaseLocally`) | Inserts `executions`, writes `execution_steps`, updates project active count | `PlaywrightBrowserExecutionIntegrationTest`, `ExecutionCancellationLifecycleTest` | **Requires Redesign**: Local to Tomcat. Unbounded thread creation risks memory exhaustion under high concurrency. Cannot survive server restart. |
| `backend/.../service/execution/ExecutionService.java:90` | `private final ScheduledExecutorService cleanupWatchdogExecutor = Executors.newSingleThreadScheduledExecutor(...)` | Single-thread daemon executor | Watchdog timing out dangling browser cleanup after test completion | None (pure in-memory watchdog monitoring thread) | `ExecutionServiceSecurityTest` | **Requires Redesign**: Coupled to in-process browser processes. Obsolete once browsers run exclusively in external workers. |
| `backend/.../service/suite/SuiteExecutionService.java:100` | `private final ExecutorService suiteExecutor = Executors.newCachedThreadPool();` | Unbounded `CachedThreadPool` | Test suite execution coordinator (`executeSuite`) | Inserts `suite_executions`, updates status transitions | `SuiteExecutionIntegrationTest`, `ScheduleExecutionIntegrationTest` | **Requires Redesign**: Process-local suite orchestration cannot distribute child test cases across multi-node clusters. |
| `backend/.../service/execution/OpenAutomateConcurrencyGatekeeper.java:34, 57-63` | `private final ExecutorService workerPool;` | `ThreadPoolExecutor` (maxGlobalWorkers, queue size 100) | Local worker task submission in Gatekeeper | Tracks memory atomic counters `activeProjectWorkers` | `OpenAutomateConcurrencyGatekeeperTest` | **Requires Redesign**: In-memory worker queue unable to coordinate across multiple Control Plane nodes. |
| `backend/.../service/execution/OpenAutomateConcurrencyGatekeeper.java:132-140` | `private final ScheduledExecutorService quarantineMonitor;` | Single-thread scheduled executor (500ms fixed delay) | Sweeps quarantined permits when threads are terminated | None (monitors `ConcurrentLinkedQueue<QuarantinedPermit>`) | `OpenAutomateConcurrencyGatekeeperTest` | **Requires Redesign**: Complex in-memory thread quarantine workaround for local thread interruptions. |
| `backend/.../service/recorder/WebRecorderSessionWorker.java:50` | `private final ScheduledExecutorService workerExecutor;` | Single-thread scheduled executor per active recorder session | In-page event capturing & debounced text coalescing | None (in-memory event queue) | `PlaywrightWebRecorderIntegrationTest` | **Requires Redesign**: Binds Playwright browser instance directly to Tomcat JVM. |
| `backend/.../service/admin/LogExplorerService.java:99` | `private final ScheduledExecutorService liveTailExecutor;` | Single-thread scheduled executor | Streaming server log tailing via SSE (`/api/v1/admin/logs/stream`) | Direct disk file read (`openautomate.log`) | `AdminLogControllerTest` | **Requires Redesign**: Single-node disk coupling. Replaced by centralized Loki log aggregation. |
| `backend/.../service/cluster/ClusterSchedulerLeaderService.java:72` | `private ScheduledExecutorService electionExecutor;` | Single-thread scheduled executor (5s poll) | Clustered leader election probing | PostgreSQL session advisory locks (`pg_try_advisory_lock`) | `MultiNodeSchedulerLeaderElectionTest`, `ClusterSchedulerLeaderServiceTest` | **RETAIN**: Correctly coordinates singleton scheduler leadership via PostgreSQL advisory lock. |

### 3.2 In-Memory Concurrency Management

- **Location**: `backend/src/main/java/com/openautomate/service/execution/OpenAutomateConcurrencyGatekeeper.java:32-33, 45, 108`
- **Fields**:
  - `private final Semaphore globalSemaphore;` (initialized with `maxGlobalWorkers`, default 16)
  - `private final ConcurrentHashMap<String, AtomicInteger> activeProjectWorkers;`
- **Current Behavior**: Before running a test, `acquirePermit(projectId)` acquires a global permit from `globalSemaphore` and increments the project's `AtomicInteger` counter in memory. If project permits exceed `maxProjectWorkers`, it blocks or rejects.
- **Calling Workflow**: `ExecutionService.runTestCase` and `SuiteExecutionService.executeSuite`.
- **Existing Failure Handling**: `QuarantinedPermit` thread monitors interrupted threads and restores permits after 500ms delay.
- **Existing Tests**: `OpenAutomateConcurrencyGatekeeperTest.java`.
- **Conclusion**: **Requires Redesign**. Because permits exist solely in JVM memory, running multiple Control Plane replicas results in each replica maintaining its own isolated semaphore, multiplying allowed concurrency and causing database/host CPU overload. If Tomcat restarts, permit counts reset while orphaned jobs may still run.

---

### 3.3 Reproducible Scheduler Inventory & Complete Task Classification

#### 3.3.1 Inventory Verification Methodology
To eliminate ambiguity and ensure 100% reproducibility, the scheduler audit was executed using the following verified methods:
1. **Declarative Annotation Scan**:
   - Command: `grep -rn "@Scheduled" backend/src/ worker/src/ execution-core/src/`
   - Target Directories: `backend/src/main/java`, `worker/src/main/java`, `execution-core/src/main/java`.
   - Result: Exactly **12 methods** annotated with `@Scheduled` across 7 classes in `backend/src/main/java/`. Zero annotated methods found in `worker/` or `execution-core/`.
2. **Custom / Meta-Annotation Scan**:
   - Inspected `@EnableScheduling` in `backend/src/main/java/com/openautomate/OpenAutomateApplication.java:12`.
   - Searched for any custom composed annotations extending `@Scheduled`. Result: Zero custom scheduling annotations exist.
3. **Programmatically Registered Scheduled Tasks Scan**:
   - Command: `grep -rn "scheduleWithFixedDelay\|scheduleAtFixedRate" backend/src/ worker/src/ execution-core/src/`
   - Result: Identified **4 programmatic executors in `backend/`** (`LogExplorerService.java:113`, `OpenAutomateConcurrencyGatekeeper.java:139`, `WebRecorderSessionWorker.java:178`, `ClusterSchedulerLeaderService.java:114`) and **3 programmatic scheduling loops in `worker/`** (`WorkerLifecycleManager.java:177, 335, 348`).

```
                                  ALL 12 @Scheduled TASKS
                                             │
      ┌──────────────────┬───────────────────┼───────────────────┬──────────────────┐
      ▼                  ▼                   ▼                   ▼                  ▼
Cluster Leader-     Distributed-Lock/    Safe-to-Run-on-     Local-Only         Task Requiring
Elected Tasks       Atomic CAS Tasks     Multiple-Nodes      Scheduled Tasks    Redesign
(Postgres Advisory) (Conditional SQL)    (Node-Isolated)     (In-Memory/Local)  (Telemetry/JVM)
• SuiteScheduler    • ExecRecovery:      • ClusterNode:      • WebSpySession:   • SystemTelemetry:
  Manager (pollDue)   recoverExecutions    publishHeartbeat    cleanupAbandoned   captureTelemetry
• GridRecovery:     • ExecRecovery:      • ClusterNode:      • WebRecorder:       (Ad-hoc ring
  recoverAssignments  recoverSuites        purgeExpired        cleanExpired         buffer -> OTel)
• GridRecovery:                                              • Execution
  sweepWorkers                                                 Heartbeat:
• GridRecovery:                                                renewHeartbeats
  sweepArtifacts
```

#### 3.3.2 Detailed Scheduler Audit Ledger

| # | Exact Source File & Line | Method & Schedule Annotation | Current Implementation & State Interaction | Classification | Cluster Safety Evaluation |
| :-: | :--- | :--- | :--- | :---: | :--- |
| **1** | `service/schedule/SuiteSchedulerManager.java:99` | `pollDueSchedules()`<br/>`@Scheduled(fixedDelay = 5000)` | Queries `SuiteScheduleEntity` where `next_run_at <= now`. Guarded by: `if (leaderService != null && !leaderService.isLeader()) return;` | **Cluster Leader-Elected** | **Cluster-Safe**: Executes exclusively on the single elected cluster leader holding the PostgreSQL session advisory lock. Standby nodes skip execution. Database polling is inherently required for time-based cron scheduling. |
| **2** | `service/grid/GridExecutionRecoveryService.java:166` | `recoverExpiredGridAssignments()`<br/>`@Scheduled(fixedDelay = 10000)` | Scans dispatch queue for expired worker leases, increments generation, applies retry/backoff. Guarded by: `if (!isLeaderNode()) return;` | **Cluster Leader-Elected** | **Cluster-Safe**: Executes strictly on the cluster leader node. Safely recovers assignments abandoned by dead workers without race conditions. |
| **3** | `service/grid/GridExecutionRecoveryService.java:515` | `sweepWorkerLiveness()`<br/>`@Scheduled(fixedDelay = 15000)` | Queries `ExecutionWorkerEntity` missing heartbeats past threshold and transitions them to `OFFLINE`. Guarded by: `if (!isLeaderNode()) return;` | **Merely Idempotent (Known Limitation)** | **Merely Idempotent (Known Limitation)**: Setting status to `OFFLINE` is idempotent, but not fenced against stale leaders with clock skew or network lag. Full generation fencing deferred to Phase 05/06. |
| **4** | `service/grid/GridExecutionRecoveryService.java:585` | `sweepIncompleteArtifacts()`<br/>`@Scheduled(fixedDelay = 60000)` | Deletes orphaned temporary upload files (`.tmp-*`) older than retention. Guarded by: `if (!isLeaderNode()) return;` | **Retention Heuristic (Not Fenced)** | **Retention Heuristic (Not Fenced)**: File deletion older than 24h is idempotent (`deleteIfExists`), but a 24h threshold is a retention heuristic, not proof that no active process owns the file. Clustered lock deferred to Phase 08. |
| **5** | `service/execution/ExecutionRecoveryService.java:212` | `recoverExpiredExecutions()`<br/>`@Scheduled(fixedDelay = 30000)` | Scans `executions` in `RUNNING`/`CANCEL_PENDING` with `claim_expires_at < now`. Executes atomic SQL: `recoverExpiredExecution(...)` with conditional `WHERE` clause. | **Distributed-Lock / Atomic CAS** | **Cluster-Safe**: Atomic SQL update (`WHERE id = :id AND claim_expires_at < :now`) guarantees that only one node succeeds in recovering an execution; losing nodes receive `updated == 0` and log "lost race; already recovered". |
| **6** | `service/execution/ExecutionRecoveryService.java:288` | `recoverExpiredSuiteExecutions()`<br/>`@Scheduled(fixedDelay = 30000)` | Scans `suite_executions` for expired coordinator leases using parent-first, child-second transactional updates. | **Distributed-Lock / Atomic CAS** | **Cluster-Safe**: Enforces hierarchical lock ordering to prevent deadlock during concurrent multi-node suite recovery. |
| **7** | `service/cluster/ClusterNodeRegistryService.java:121` | `publishHeartbeat()`<br/>`@Scheduled(fixedDelay = 10000)` | Updates the node's own record in `cluster_nodes` (`findByNodeIdAndIncarnationId`). | **Safe-to-Run-on-Multiple-Nodes** | **Cluster-Safe**: Each node exclusively touches its own unique `(nodeId, incarnationId)` row. No multi-node conflict possible. |
| **8** | `service/cluster/ClusterNodeRegistryService.java:181` | `purgeExpiredNodes()`<br/>`@Scheduled(cron = "0 0 2 * * ?")` | Executes idempotent bulk delete: `deleteByLastHeartbeatAtBefore(cutoff)`. | **Merely Idempotent** | **Merely Idempotent**: Bulk delete by timestamp is idempotent across nodes, not fenced. Even if executed concurrently by multiple nodes, identical criteria produce zero conflict. |
| **9** | `service/execution/ExecutionHeartbeatService.java:307` | `renewAllHeartbeats()`<br/>`@Scheduled(fixedDelay = 20000)` | Iterates in-memory map `activeRegistrations` and extends lease in `executions.claim_expires_at`. | **Local-Only Scheduled Task** | **Cluster-Safe (Local Scope)**: Only renews leases for test runs currently executing on this specific node's local threads. |
| **10** | `service/spy/WebSpySessionService.java:405` | `cleanupAbandonedSessions()`<br/>`@Scheduled(fixedRate = 60000)` | Iterates in-memory map `activeSessions`, closes idle Playwright browser instances after 15m inactivity. | **Local-Only Scheduled Task** | **Cluster-Safe (Local Scope)**: Cleans up in-process browser processes hosted locally on this Tomcat instance. Safe across nodes because each node manages its own local memory map. |
| **11** | `service/recorder/WebRecorderSessionService.java:860`| `cleanExpiredSessions()`<br/>`@Scheduled(fixedRate = 60000)` | Iterates in-memory map `activeSessions` and discards idle recorder workers after 20m inactivity. | **Local-Only Scheduled Task** | **Cluster-Safe (Local Scope)**: Cleans up local in-process recorder browser processes. |
| **12** | `service/admin/SystemTelemetryService.java:84` | `captureTelemetrySnapshot()`<br/>`@Scheduled(fixedRate = 5000)` | Samples JVM CPU, heap memory, thread counts, and DB pool connections into an in-memory deque (`historyBuffer`). | **Task Requiring Redesign** | **Unsafe for Clustered Observability**: Telemetry is isolated to this single JVM node, non-persistent, and cannot provide cluster-wide visibility. Must be replaced with Prometheus / Grafana Alloy OTLP telemetry. |

---

### 3.4 Outbound HTTP REST Worker Polling

- **Worker Source**: `worker/.../WorkerLifecycleManager.java:328-339, 358-378`
  - `startAssignmentPoller(int intervalSeconds)` schedules `this::pollOnce` with fixed delay (default 2s).
  - `pollOnce()` calls `WorkerControlPlaneClient.pollAssignment(WorkerAssignmentPollRequest)`.
- **Control Plane Source**: `backend/.../controller/GridAssignmentController.java:43-70`
  - Endpoint: `POST /api/v1/grid/assignments/poll`
  - Calls `ExecutionDispatchService.pollAndClaimAssignment(workerId, incarnationId, request)`.
- **Database Interaction**:
  - `ExecutionDispatchService.java:231`: Calls `ExecutionDispatchQueueJpaRepository.claimNextEligibleTask(supportedEngines)` which executes `SELECT ... FOR UPDATE SKIP LOCKED` on `execution_dispatch_queue`.
  - `ExecutionDispatchService.java:241`: Locks `ExecutionEntity` via `findByIdForUpdate(executionId)`.
- **Existing Tests**: `GridDispatchEndToEndIntegrationTest`, `GridMultiWorkerCrossBrowserIntegrationTest`.
- **Evaluation**: While PostgreSQL `SKIP LOCKED` is semantically correct, HTTP polling from workers at 1–2 second intervals generates unnecessary network chatter, constant HTTP connection overhead, and repetitive database query execution even when queues are idle.
- **Conclusion**: **Replace with RabbitMQ Direct Work Queue**. Outbound AMQP connection allows instant task push via `basic.consume` with zero idle network polling and automatic flow control via channel prefetch (`basic.qos`).

---

### 3.5 High-Frequency Frontend HTTP Polling

- **Execution Results Modal**: `frontend/src/components/execution/ExecutionResultsModal.tsx:194, 204`
  - Sets `pollTimer = setTimeout(fetchStatus, 800);` polling `/api/v1/projects/:id/executions/:execId` every 800ms during live test runs.
- **Execution History Section**: `frontend/src/components/execution/ExecutionHistorySection.tsx:53`
  - Uses `setInterval` polling every 3–5 seconds to refresh execution lists.
- **Web Spy Live Inspector**: `frontend/src/components/spy/WebSpySection.tsx:486`
  - Uses `setInterval` polling every 1000ms for active element metadata.
- **Grid Queue & Workers Admin Pages**: `frontend/src/pages/admin/GridQueuePage.tsx:60`, `GridWorkersPage.tsx:76`
  - Polling every 2000ms for queue depth and worker heartbeat tables.
- **Conclusion**: **Replace with WebSocket STOMP + Redis Pub/Sub**. High-frequency HTTP polling wastes server CPU and network bandwidth. Live progress events must be published to Redis and fanned out over WebSocket STOMP.

---

## 4. Complete Application-Wide Workflow Classification Matrix

Every application workflow has been verified against the codebase and classified into one of six architectural decisions:
1. **RETAIN**: Existing implementation is sound, robust, and correctly placed in PostgreSQL, JGit, or filesystem storage.
2. **REDESIGN**: Logic remains in PostgreSQL or Java but requires transactional or state restructuring (e.g. outbox pattern, atomic quota release).
3. **RABBITMQ**: Asynchronous messaging, decoupled worker task distribution, or reliable event delivery.
4. **REDIS**: High-speed caching, ephemeral state, distributed rate limiting, or real-time pub/sub fan-out.
5. **HYBRID**: Structured coordination combining PostgreSQL authority, RabbitMQ messaging, and Redis caching.
6. **NOT APPLICABLE (UNIMPLEMENTED)**: Subsystem does not exist in the current codebase.

| # | Subsystem / Workflow | Current Implementation & Source Evidence | Proposed Target Architecture | Decision | Detailed Architectural Justification |
| :-: | :--- | :--- | :--- | :---: | :--- |
| **1** | **User Registration & Login** | `AuthController.java:45`<br/>`AuthenticationService.java:59` | PostgreSQL stores credentials; Redis handles cluster IP rate limits | **HYBRID (DB + REDIS)** | PostgreSQL is authoritative for BCrypt credentials and user state. Current `LoginAttemptService` uses an in-memory Guava cache; Redis cluster-wide IP rate limiting (`openautomate:ratelimit:ip:<ip>`) prevents distributed brute-force attacks across multi-node Control Planes. |
| **2** | **Role & Permission Evaluation** | `ProjectSecurityService.java:55-96`<br/>`ProjectMembershipJpaRepository.java` | Synchronous PostgreSQL relational queries with optional Redis L2 cache | **RETAIN (DB)** | RBAC and project isolation checks enforce cross-project IDOR security synchronously in PostgreSQL. Caching user role sets in Redis reduces DB query load on high-throughput APIs. |
| **3** | **API Token Validation** | `ApiTokenAuthenticationFilter.java:45`<br/>`ApiTokenService.java:45-60` | PostgreSQL SHA-256 token verification + Redis fast hash lookup | **HYBRID (DB + REDIS)** | Token creation, rotation, and revocation remain durably in PostgreSQL `api_tokens`. Valid token hashes cached in Redis (`openautomate:cache:token:<hash>`) provide sub-millisecond API request authentication. |
| **4** | **Immediate Session Revocation** | `AccountStatusFilter.java:45-53` (executes DB query on EVERY request) | PostgreSQL authoritative epoch model + Redis fast cache with reliable invalidation | **HYBRID (DB + REDIS)** | PostgreSQL maintains authoritative `session_revocation_epoch`. Session cookie carries issued epoch; validation compares session epoch against current authoritative epoch. Redis caches authoritative security state. Invalidation race (DB commit -> crash before Redis eviction -> other nodes hold stale cache) addressed via reliable invalidation (Transactional Outbox event) and bounded cache validity. (See Section 5.3 for failover requirements). |
| **5** | **Browser Extension Pairing & Comm** | `ExtensionDownloadController.java:45`<br/>`useExtensionBridge.ts:1-60` | Client-side DOM `window.postMessage` + REST artifact download | **RETAIN** | The extension pairs directly with the React SPA in the user's browser via DOM messaging; extension ZIP is distributed via authenticated streaming REST. No message broker or distributed cache is needed. |
| **6** | **Web Spy Element Inspection** | `WebSpySessionService.java:46`<br/>`WebSpyController.java:35` | Decoupled execution on grid worker + WebSocket live element streaming | **REDESIGN** | Control Plane must NEVER run Chromium browsers in production. Web Spy sessions must be dispatched to dedicated worker nodes, streaming inspection coordinates over WebSocket STOMP. |
| **7** | **Web Recorder Action Capture** | `WebRecorderSessionService.java:52`<br/>`WebRecorderSessionWorker.java:50` | Decoupled worker execution + Redis ephemeral step streaming | **REDESIGN** | Spawns local Playwright instances directly inside Tomcat. Must be offloaded to worker nodes with live timeline events streamed through Redis Pub/Sub to the frontend. |
| **8** | **Recorder Session Persistence & Recovery** | `WebRecorderSessionService.java:832` (pure in-memory maps) | Ephemeral session state in Redis (`openautomate:recorder:session:<id>`) | **REDIS** | Current recorder sessions vanish if Tomcat restarts. Storing active recording draft steps in Redis allows session recovery after network blips without polluting PostgreSQL with transient drafts. |
| **9** | **Object Repository Management** | `ObjectRepositoryFilesystemService.java:40`<br/>`ObjectRepositoryController.java:30` | Git-backed YAML definitions + multi-tier Redis object cache | **HYBRID (GIT + REDIS)** | YAML files under `<projectId>/objects/` in Git-backed workspace remain authoritative; caching parsed `TestObject` trees in Redis (`openautomate:cache:object:<id>`) eliminates disk I/O bottlenecks during execution. |
| **10** | **Test Case & Suite Definition Storage** | `TestCaseFilesystemService.java:30`<br/>`TestSuiteFilesystemService.java:30` | Git-backed YAML on filesystem + ETag optimistic locking | **RETAIN (GIT)** | Declarative YAML files under `<projectId>/tests/` and `<projectId>/suites/` are version-controlled via embedded JGit. This clean-room design is authoritative for definitions. |
| **11** | **Project Git Collaboration & Credentials** | `GitRepositoryService.java:40`<br/>`ProjectGitCredentialService.java:35` | Embedded Eclipse JGit 6.9 engine + AES-GCM-256 PostgreSQL credentials | **RETAIN (JGIT + DB)** | Full Git branching, merging, conflict detection, remote synchronization, and immutable commit tree resolution (`GitRevisionDefinitionResolver`). Authoritative for version history. |
| **12** | **Workspace Orphan Reconciliation** | `WorkspaceReconciliationService.java:26`<br/>`AdminMaintenanceController.java:63` | Scheduled filesystem scan + PostgreSQL project registry validation | **RETAIN (DB + FS)** | Scans `/data/open-automate/workspaces` for directories without corresponding DB project records, quarantines orphans safely, and prevents symlink traversal attacks. |
| **13** | **Dataset Upload, Parsing & Snapshots** | `ProjectDatasetService.java:42`<br/>`DatasetJpaRepository.java` | Synchronous for small files (<5MB); RabbitMQ background processing for large files | **HYBRID (RABBITMQ + DB)** | Files stored in workspace filesystem (`/data/open-automate/workspaces/<id>/data/`); metadata and execution snapshots stored in PostgreSQL `datasets` and `dataset_execution_snapshots`. Parsing large files (>20MB) dispatches to RabbitMQ. |
| **14** | **Artifact Ingestion (Traces/Videos)**| `GridArtifactService.java:50`<br/>`LocalFilesystemArtifactStorageService.java:40` | Streaming HTTPS upload directly to persistent storage + PostgreSQL sync | **RETAIN (STREAMING HTTP + DB)** | Large multi-gigabyte binary files (videos, zip traces) stream directly to persistent disk with streaming SHA-256 calculation and DB metadata tracking in `execution_artifacts`. Message brokers must never carry multi-gigabyte binary payloads. |
| **15** | **Execution Report Generation** | `ExecutionReportExporter.java:20`<br/>`ExecutionReportFilesystemService.java:30` | Synchronous JSON/HTML report generation; RabbitMQ for heavy batch suite exports | **HYBRID (RABBITMQ + DB)** | Single execution reports serialize instantly in memory. Mass suite reports (thousands of steps) dispatch to a background RabbitMQ queue to prevent memory spikes in Control Plane. |
| **16** | **Notification Subsystem** | *None found in repository* | **NOT APPLICABLE (UNIMPLEMENTED)** | **NOT APPLICABLE** | No notification entity, service, or controller exists in backend or frontend. Must not be invented in Phase 00. |
| **17** | **Scheduler Leader Election & Locks** | `ClusterSchedulerLeaderService.java:42`<br/>`DistributedProjectLockService.java:35` | PostgreSQL session-level advisory locks (`pg_advisory_lock`) | **RETAIN (DB ADVISORY LOCKS)** | PostgreSQL advisory locks on dedicated pinned JDBC connections provide proven, partition-resistant leader election and project mutation locks across nodes. |
| **18** | **Persistent Suite Scheduling** | `SuiteSchedulerManager.java:99`<br/>`SuiteScheduleService.java:549` | Leader polls PostgreSQL due schedules; publishes triggers to RabbitMQ | **HYBRID (RABBITMQ + DB)** | Elected leader continues polling PostgreSQL for time-based cron triggers (inherently required for scheduling), but dispatches execution events to RabbitMQ rather than spawning local threads. |
| **19** | **Administrative Operations Center** | `AdminUserController.java:30`<br/>`AdminMaintenanceController.java:30` | React Operations Center restricted strictly to `ROLE_DEV_ADMIN` | **REDESIGN (AUTH)** | Centralize administrative controls, DLQ inspection, node management, and ownership transfer into a unified DEV_ADMIN Operations Center. |
| **20** | **Security Audit Events** | `SecurityAuditService.java:25`<br/>`SecurityAuditEventJpaRepository.java` | PostgreSQL synchronous audit log via `Propagation.REQUIRES_NEW` | **RETAIN (DB)** | Critical security audit events (login failures, lockouts, permission violations) must commit durably even if calling transactions abort. |
| **21** | **Standalone Test Case Dispatch** | `ExecutionService.java:89` (CachedThreadPool) | Transactional Outbox -> RabbitMQ direct queue -> Worker | **RABBITMQ + DB** | Eliminates local browser execution and worker HTTP polling. Tasks are pushed instantly to eligible workers via AMQP with channel prefetch. |
| **22** | **Suite Child Execution Dispatch** | `SuiteExecutionService.java:100` (CachedThreadPool) | Unified with individual dispatch queue via RabbitMQ | **RABBITMQ + DB** | Unifies execution pipeline. Every child test case runs through the exact same distributed worker grid contracts as standalone tests. |
| **23** | **Worker Registration & Heartbeats** | `GridAssignmentController.java:85`<br/>`ExecutionWorkerJpaRepository.java` | RabbitMQ heartbeat events + Redis ephemeral liveness TTL + PostgreSQL registry | **HYBRID (RMQ + REDIS + DB)** | Workers push heartbeats over AMQP; Redis maintains fast liveness TTL keys (`worker:live:<id>`); PostgreSQL persists authoritative worker metadata and capabilities. |
| **24** | **Worker Capacity Tracking** | `active_concurrency` column polled in DB | PostgreSQL authoritative reservation + RabbitMQ prefetch flow control | **HYBRID (DB + RMQ + REDIS)** | PostgreSQL `concurrency_reservations` remains the authoritative capacity ledger. RabbitMQ prefetch limits active delivery. Redis holds a rebuildable capacity projection. |
| **25** | **Execution Progress Updates** | HTTP polling (800ms) from React UI | Worker -> RMQ -> Control Plane -> Redis Pub/Sub -> WebSocket/STOMP | **HYBRID (RMQ + REDIS + WS)** | Replaces 800ms client polling with real-time push. Redis snapshots provide sub-millisecond state reconstruction for new client connections. |
| **26** | **Execution Cancellation** | DB flag update + worker polling check | 6-Stage Lifecycle: DB update -> RMQ fanout -> Worker ack -> Browser stop -> Cleanup -> DB terminal | **HYBRID (DB + RMQ)** | AMQP fanout broadcasts cancellation immediately; worker explicitly interrupts browser; DB lease recovery handles disconnected workers. |
| **27** | **Worker Fencing & Lease Recovery** | `@Scheduled` DB queries in `ExecutionRecoveryService` | Monotonic `lease_generation` in DB + Redis fast failure detection | **HYBRID (DB + REDIS)** | Monotonic generation fencing in PostgreSQL prevents zombie worker writes. Redis TTL expiration triggers faster lease sweep initiation. |
| **28** | **Shared Browser Session Affinity** | `SharedBrowserSession.java` (local memory) | PostgreSQL session lease + RabbitMQ worker-specific routing key | **HYBRID (DB + RMQ)** | Directs consecutive suite test cases to the specific worker node holding the active browser context via pinned AMQP routing keys. |
| **29** | **Concurrency Quota & Permits** | `OpenAutomateConcurrencyGatekeeper` (Semaphore) | PostgreSQL `concurrency_reservations` ledger (zero defensive decrement) | **REDESIGN (DB)** | Relational reservation ledger with conditional CAS updates guarantees exact quota tracking across multi-node Control Planes. |
| **30** | **System Telemetry & Health** | `SystemTelemetryService.java:84` (in-memory buffer) | OpenTelemetry SDK -> Grafana Alloy -> Prometheus & Tempo | **REPLACE (OTEL / PROMETHEUS)** | Industry-standard time-series metrics replace ad-hoc in-memory Java ring buffers. |
| **31** | **Application Log Exploration** | `LogExplorerService.java:99` (disk SSE tailing) | Logback ECS JSON -> Alloy -> Loki structured logging | **REPLACE (LOKI)** | Multi-node, cluster-wide log aggregation with full-text search replaces single-file disk tailing. |

---

## 5. Distinct Data Authorities & Decoupled Responsibilities

A foundational architectural requirement is that authority and responsibility must not be conflated across storage systems or infrastructure components:

```
┌─────────────────────────────────┐
│       POSTGRESQL 18             │  • AUTHORITATIVE RELATIONAL OPERATIONAL STATE
│   (Relational Database)         │  • Users, Roles, Memberships, Project Metadata
│                                 │  • Execution Lifecycle, Steps, and Error Details
│                                 │  • Concurrency Quotas & Reservations (Zero Defensive Decrements)
│                                 │  • Dispatch Queue Assignments & Worker Node Registrations
│                                 │  • Monotonic Generation & Incarnation Fencing (Atomic CAS)
│                                 │  • Transactional Outbox/Inbox & Security Audit Ledger
└─────────────────────────────────┘
┌─────────────────────────────────┐
│     GIT-BACKED PROJECT REPO     │  • AUTHORITATIVE VERSION-CONTROLLED DEFINITIONS
│   (Embedded Eclipse JGit 6.9)   │  • automate.yaml, objects/*.yaml, tests/*.yaml, suites/*.yaml
│                                 │  • Git Branches, Commits, Merges, and Immutable Revision Trees
└─────────────────────────────────┘
┌─────────────────────────────────┐
│   FILESYSTEM / OBJECT STORAGE   │  • LARGE BINARY FILES & ARTIFACT PAYLOADS
│   (/data/open-automate/...)     │  • Playwright Traces, Screenshots, Videos, Extension Packages
│                                 │  • Metadata, Hashes, and Paths tracked in PostgreSQL
└─────────────────────────────────┘
```

### 5.1 Distinct Data Authorities & Worker Fencing Invariants

#### 1. Separation of Platform Data Authorities
- **PostgreSQL**: The authoritative system of record for all **relational operational state**. This includes user accounts, authentication credentials, project memberships, concurrency quotas, active reservations (`concurrency_reservations`), execution and suite lifecycles, dispatch assignments, worker node registrations, scheduler cron metadata, and security audit logs.
- **Git-Backed Project Storage**: The authoritative store for **version-controlled test definitions**. Managed by embedded Eclipse JGit, it stores project descriptors (`automate.yaml`), Object Repository YAML (`objects/*.yaml`), Test Case YAML (`tests/*.yaml`), and Test Suite YAML (`suites/*.yaml`). Version history, branching, and deterministic execution pinning (`GitRevisionDefinitionResolver`) derive strictly from Git commit trees.
- **Persistent Filesystem / Object Storage**: The authoritative repository for **large binary payloads**. Test execution artifacts (Playwright traces, full-page screenshots, video recordings, extension distribution packages) are stored under `/data/open-automate/artifacts/` or `/data/open-automate/downloads/`. PostgreSQL stores only the metadata, SHA-256 hashes, MIME types, and storage references in `execution_artifacts`.

#### 2. Atomic Worker Fencing Guarantee
PostgreSQL does not automatically reject stale worker operations without an application-enforced database mechanism. Generation and incarnation checks must be enforced **atomically with every state-changing database operation**:

$$\text{Target Invariant: } \text{A stale generation cannot commit a state-changing operation after a newer generation has been established.}$$

**Explicitly Rejected Unsafe Anti-Pattern**:
```java
// UNSAFE ANTI-PATTERN: Prone to Time-of-Check to Time-of-Use (TOCTOU) race condition!
long currentGen = executionRepo.findGenerationById(executionId); // Step 1: Read generation
if (currentGen == workerGeneration) {
    performUnrelatedLongRunningWork();                          // Step 2: Unrelated work (recovery sweeper advances generation here!)
    executionRepo.updateStatus(executionId, ExecutionStatus.COMPLETED); // Step 3: Unconditional update overwrites recovery!
}
```

**Mandated Atomic CAS Pattern**:
Every state mutation submitted by a worker must evaluate the generation inside the atomic SQL `UPDATE` statement:
```sql
UPDATE executions 
SET status = :status, completed_at = :now, updated_at = :now 
WHERE id = :executionId AND claim_generation = :workerGeneration;
```
If the recovery sweeper has advanced `claim_generation` in the interim, the update returns `0 rows affected`, causing the stale worker's commit to fail immediately and safely. Detailed DDL and query specifications belong to Phase 03.

---

### 5.2 RabbitMQ Flow Control, Delivery Semantics & Failure Modes

RabbitMQ acts as the distributed work distribution and messaging engine. However, **Quorum Queues alone do NOT guarantee end-to-end exactly-once execution or permanent message retention**. The messaging layer must be understood through its concrete protocol responsibilities and failure modes:

1. **Durable Queue Declaration**: Queues are declared as Quorum Queues (`durable = true`, `x-queue-type: quorum`). Messages survive individual broker node restarts via Raft consensus replication.
2. **Persistent Message Delivery**: Producers declare messages with `deliveryMode = MessageDeliveryMode.PERSISTENT` (delivery mode 2), ensuring messages are committed to the on-disk Raft write-ahead log before broker acknowledgement.
3. **Publisher Confirms**: The Control Plane Transactional Outbox publisher awaits an explicit publisher confirm from RabbitMQ before marking an outbox row as published, preventing message loss during Control Plane crashes.
4. **Manual Consumer Acknowledgements (`channel.basicAck`)**: Workers do not use auto-ACK. A task is acknowledged only after the worker daemon has successfully parsed the task, initialized the execution context, and begun tracking it locally.
5. **Distinct Failure Scenarios & Recovery Boundaries**:
   - **A. Failure Before AMQP Acknowledgement**:
     - If the worker crashes, loses its connection, or closes its channel before delivering `channel.basicAck`, RabbitMQ detects connection termination and redelivers the unacknowledged message to an available worker (or requeues it with `redelivered = true`).
     - Because AMQP 0-9-1 is inherently an **at-least-once** delivery protocol, workers must handle duplicate deliveries idempotently, deduplicating on `execution_id` and `claim_generation`.
   - **B. Failure After AMQP Acknowledgement but Before Execution Completion**:
     - Once `channel.basicAck` has been delivered, **RabbitMQ will never redeliver that message**. AMQP has completed its responsibility.
     - Instead, **PostgreSQL lease recovery** (`GridExecutionRecoveryService`) must detect the expired assignment lease (`claim_expires_at < clock_timestamp()`).
     - Recovery must durably create a new dispatch event for reassignment.
     - The database state transition and dispatch event creation must be coordinated atomically using a **Transactional Outbox** or equivalent durable mechanism to eliminate split-brain races.
     - The reassigned task is dispatched with the **new, advanced claim generation** (`claim_generation = old_generation + 1`).
     - Late-arriving results or heartbeats from the previous crashed or zombie worker are rejected via atomic generation fencing in PostgreSQL.
   - **C. Failure After Browser Completion but Before Result Persistence**:
     - If the browser completes automation steps, but the worker crashes or partitions before the result is committed to PostgreSQL, **re-execution cannot be assumed to be safe**.
     - Automated test steps may have triggered non-idempotent side effects against external systems under test (e.g. database mutations, payment submissions, third-party API calls).
     - The architecture must explicitly account for the possibility of an unknown external outcome (`OUTCOME_UNKNOWN`).
     - Defining `OUTCOME_UNKNOWN` handling, reconciliation policies, and distinguishing retryable idempotent steps from non-retryable steps is an explicit design consideration for Phase 04 and Phase 06.
     - The platform **must never promise exactly-once browser execution** over a distributed network.
6. **Durable Authority Boundary**: PostgreSQL remains the authoritative anchor for execution state. Once an execution reaches a terminal status (`COMPLETED`, `FAILED`, `CANCELLED`) in PostgreSQL, any duplicate or redelivered AMQP message is safely discarded. Detailed exchange/queue topology belongs to Phase 04.

---

### 5.3 Redis Scope, Ephemeral State & Session Revocation Semantics

Redis operates strictly as an in-memory cache, ephemeral state projection, and real-time notification engine. **Redis is never an independent authorization authority, and Redis counters must never independently authorize durable quotas.**

#### Dual-Instance Redis Role Separation
- **`openautomate-redis-cache` (Port 6379)**: Volatile L2 query cache with `allkeys-lru` eviction policy. Caches parsed Object Repository descriptors and frequently read project definitions.
- **`openautomate-redis-state` (Port 6380)**: Dedicated state store with `noeviction` policy and Append-Only File (`appendfsync everysec`) persistence. Holds ephemeral worker liveness TTL keys, progress snapshots, and rate-limiting token buckets.

#### Detailed Session Revocation Semantics (Matrix Entry 4 & Section 8)
Currently, `AccountStatusFilter.java:48` queries `userRepository.findById()` on every single incoming HTTP request. To eliminate this database bottleneck while preserving PostgreSQL authority:
1. **Authoritative Session Epoch Model**:
   - PostgreSQL `users.session_revocation_epoch` (BIGINT or TIMESTAMP) and `users.status` maintain the authoritative platform security state.
   - When a user authenticates, the issued session cookie/token records the account's current `issued_session_epoch` at issuance.
   - **Exact Epoch Equality Requirement**: Authoritative session validation enforces strict equality: `issued_session_epoch == current_epoch`. If `issued_session_epoch != current_epoch` (whether smaller or larger), the session is invalid and must be rejected or trigger revalidation. A future session epoch must never be accepted merely because it is greater.
   - Role transfers, account suspensions, password changes, and deactivations increment the authoritative `session_revocation_epoch` transactionally in PostgreSQL.
2. **Redis as a Subordinate Cache**:
   - Redis stores only an ephemeral cache of the authoritative security state (`openautomate:session:valid:<userId>` -> `{ status: "ACTIVE", current_epoch: <epoch> }`).
   - Redis is strictly a performance acceleration cache; it is never an independent authorization authority.
3. **Cache Hit & Validation**:
   - The filter compares the session's `issued_session_epoch` with the cached `current_epoch`.
   - **Validation Rule**: Exact equality (`issued_session_epoch == current_epoch`) AND cached status `ACTIVE` are both required. If matched, the request proceeds with zero database queries. If mismatched, the session is immediately rejected or falls back to authoritative PostgreSQL verification.
4. **Cache Miss**:
   - If the key is absent in Redis (initial request, key evicted, or cache flushed), the filter reads `session_revocation_epoch` and `status` from PostgreSQL and populates the Redis key with a bounded TTL.
5. **Key Expiration & Bounded Revalidation**:
   - Keys in Redis carry a bounded TTL (e.g. 30–60 seconds). Once expired, the next request triggers a cache miss, re-synchronizing with PostgreSQL. Bounded TTL ensures that even in worst-case invalidation drops, stale cached states cannot persist indefinitely.
6. **Redis Restart, Data Loss & Fallback Behavior**:
   - If Redis restarts, flushes memory, or loses data, all cached session keys vanish. Subsequent requests transparently fall back to PostgreSQL queries, lazily repopulating Redis. Zero privilege elevation or session corruption can occur.
   - If Redis is completely unreachable (connection failure / timeout), the filter falls back to direct PostgreSQL query execution.
   - *Design Requirement for Later Phases (Phase 05/08)*: Later phases must define an explicit fail-open vs fail-closed policy (e.g. fail-closed for DEV_ADMIN/administrative endpoints if neither Redis nor DB can verify active status; fallback to PostgreSQL for standard user requests; HTTP 503 if both Redis and DB are down).
7. **The Invalidation Race & Bounded Stale Authorization Window**:
   - When an administrator suspends a user, changes a password, or transfers the DEV_ADMIN role, PostgreSQL commits the update and advances `session_revocation_epoch`.
   - **Distributed Failure Scenarios**:
     a. **Application Crash**: The application commits the DB transaction but crashes before sending a Redis eviction (`DEL`).
     b. **Redis Network/Connection Failure**: The eviction command fails due to temporary network partition or Redis timeout.
     c. **Delayed Outbox Processing**: In a multi-node cluster, outbox relay lag or worker delay may defer publishing eviction events to peer nodes.
     d. **Multi-Node Inconsistency**: Control Plane Node A executes the revocation, but Node B serves an incoming request using its local or cached Redis entry before the invalidation frame arrives.
   - **Guaranteed Bounded Stale Window**: In a distributed system without two-phase commit across database and cache, instantaneous global revocation cannot be guaranteed. Instead, the architecture guarantees a **strictly bounded stale window**:
     - Fast path: Transactional Outbox broadcasts eviction frames across nodes immediately upon commit.
     - Hard upper bound: Redis keys enforce a short, bounded TTL (30–60s). Even if outbox processing, message brokers, or eviction commands completely fail, the maximum duration of any stale authorization is strictly bounded by the cache TTL.
     - Fallback: Any detected network or cache anomaly falls back to immediate PostgreSQL verification. Zero unbounded stale authorizations are permitted.

---

### 5.4 Execution Progress Pipeline & Failure-Recovery Requirements

To replace the 800ms frontend HTTP polling loop, execution progress flows through a decoupled 4-tier pipeline:

$$\text{Worker} \xrightarrow{\text{AMQP Result}} \text{RabbitMQ} \xrightarrow{\text{Outbox Ingest}} \text{Control Plane} \xrightarrow{\text{Commit \& Project}} \text{PostgreSQL (Durable) + Redis (Projection \& Pub/Sub)} \xrightarrow{\text{STOMP}} \text{Browser UI}$$

#### Recovery Invariants & Failure Guarantees
1. **Durable Monotonic Sequence Numbers**: Every step event carries a strictly monotonic `step_index` (1, 2, 3...) assigned during execution. PostgreSQL persists this index in `execution_steps`.
2. **Snapshot Reconstruction from PostgreSQL**: Redis progress snapshots (`openautomate:progress:exec:<id>`) are ephemeral projections. If Redis crashes or experiences key eviction, the Control Plane reconstructs the complete snapshot by executing a single query against PostgreSQL:
   ```sql
   SELECT step_index, action_type, status, duration_ms, error_message 
   FROM execution_steps 
   WHERE execution_id = :id 
   ORDER BY step_index ASC;
   ```
3. **Missed-Event Detection & Client Reconnection**: Redis Pub/Sub provides "at most once" delivery without buffering. When a React client reconnects following a network drop, it compares its local `last_received_step_index` with the latest index in the snapshot. If a gap is detected, the client issues a single REST call to `/api/v1/projects/:id/executions/:execId` to synchronize missed steps.
4. **Stale Snapshot Invalidation**: Redis progress keys carry an explicit `claim_generation` field. If a task is recovered by a new worker lease, the old projection is invalidated (`DEL openautomate:progress:exec:<id>`), preventing stale data from overwriting live execution state.

---

### 5.5 Execution Cancellation: 6-Stage Lifecycle & Disconnected Worker Recovery

Publishing a cancel command to RabbitMQ **does NOT guarantee immediate browser interruption**. Playwright browser automation is synchronous at the CDP socket layer, and a volatile Java boolean flag cannot interrupt a thread blocked inside a native JNI call or hung OS socket. Cancellation must be designed as a 6-stage distributed state machine:

```
┌──────────────────┐     ┌──────────────────┐     ┌──────────────────┐
│ 1. Cancellation  │ ──> │ 2. Cancel Command│ ──> │ 3. Worker        │
│    Requested     │     │    Delivered     │     │    Acknowledge   │
│ (DB: CANCEL_PEND)│     │ (AMQP Fanout)    │     │ (basicAck)       │
└──────────────────┘     └──────────────────┘     └──────────────────┘
                                                           │
┌──────────────────┐     ┌──────────────────┐     ┌────────┴─────────┐
│ 6. Durable Cancel│ <── │ 5. Cleanup       │ <── │ 4. Browser Stop  │
│    Committed     │     │    Completed     │     │    & Context Cls │
│ (DB: CANCELLED)  │     │ (Flushed Traces) │     │ (Bounded Timeout)│
└──────────────────┘     └──────────────────┘     └──────────────────┘
```

#### Detailed Cancellation Stages
1. **Stage 1 (Cancellation Requested)**: User or scheduler clicks Cancel. Control Plane updates PostgreSQL `executions.status = 'CANCEL_PENDING'`, records `cancellation_requested_at`, and publishes a cancel event to RabbitMQ fanout exchange `openautomate.control.cancel`.
2. **Stage 2 (Cancel Command Delivered)**: Active worker daemon receives the cancellation message via its exclusive queue.
3. **Stage 3 (Worker Acknowledgement)**: Worker acknowledges the AMQP message (`basicAck`) and signals its execution coordinator.
4. **Stage 4 (Browser Operation Stopped)**: Because a volatile Java flag cannot interrupt native socket waits or hung JNI/CDP calls, the worker execution coordinator attempts cancellation by invoking `context.close()` and interrupting the test execution thread. A watchdog monitors the cancellation deadline. However, a timeout does NOT guarantee that an unresponsive browser process actually terminates (e.g. OS-level process hangs, frozen renderers, or unkillable zombie processes). Phase 06 must define a tested escalation mechanism capable of forcibly terminating an unresponsive browser process (such as OS-level process tree kill) and handling orphaned processes. The worker daemon must not report successful browser cancellation until actual process termination is established. If the worker cannot establish termination, durable recovery and generation fencing in PostgreSQL remain necessary to safely recover the execution.
5. **Stage 5 (Cleanup Completed)**: Worker flushes any partial traces or videos collected up to the cancellation point.
6. **Stage 6 (Durable Cancellation Committed)**: Worker sends a final terminal event (`CANCELLED`) to RabbitMQ; Control Plane transitions PostgreSQL status to `CANCELLED`, records completion timestamps, and conditionally releases the project's concurrency reservation.

#### Disconnected-Worker Recovery Protocol
If a worker crashes, loses network connectivity, or becomes unresponsive (`kill -9` or kernel OOM) during execution, it will never receive or acknowledge the cancel command.
- **Recovery Sweeper**: The Control Plane cluster leader's scheduled recovery task (`GridExecutionRecoveryService`) queries for executions in `CANCEL_PENDING` or `RUNNING` whose `claim_expires_at < clock_timestamp()`.
- **Generation Fencing**: The recovery sweeper advances `claim_generation = claim_generation + 1`, marks the execution `CANCELLED` (or `ERROR (TIMEOUT)`), and atomically releases the reserved concurrency quota.
- **Fenced Zombie Rejection**: If the disconnected worker subsequently reconnects and attempts to report execution results, PostgreSQL rejects the update because the worker presents a stale `claim_generation`. Implementation details belong to Phase 06.

---

### 5.6 Separate Distributed Execution Responsibilities Summary

To prevent cross-system ambiguity, execution responsibilities are strictly partitioned:

| Distributed Execution Dimension | Authoritative Infrastructure Component | Mechanism / Contract |
| :--- | :--- | :--- |
| **Worker Identity & Incarnation** | **PostgreSQL** | `worker_nodes` table (`worker_id`, `worker_incarnation_id`). |
| **Worker Liveness Projection** | **Redis (Ephemeral)** | `worker:live:<workerId>` TTL keys (accelerates failure detection). |
| **Authoritative Worker Failure Recovery** | **PostgreSQL (Scheduled Sweeper)** | `GridExecutionRecoveryService` marking stale workers `OFFLINE`. |
| **Work Dispatch & Delivery** | **RabbitMQ** | Direct Quorum Queues (`openautomate.tasks.*`). |
| **Durable Task Assignment & Generation** | **PostgreSQL** | `executions` (`assigned_worker_id`, monotonic `claim_generation`). |
| **Consumer Delivery Flow Control** | **RabbitMQ Prefetch** | `channel.basicQos(prefetchCount)` limiting unacknowledged messages. |
| **Concurrency Quota & Slot Reservation** | **PostgreSQL** | `concurrency_reservations` ledger (zero defensive decrement). |
| **Live UI Progress Notifications** | **Redis Pub/Sub + WebSocket** | Transient timeline event push to connected React clients. |
| **Durable Execution Progress & Results** | **PostgreSQL** | `execution_steps` table with monotonic `step_index`. |
| **Shared Browser Session Ownership** | **PostgreSQL Lease** | Authoritative worker session lease pinning child runs to worker incarnation. |

---

## 6. Current Deployment Baseline & Host Topology

The production deployment environment is documented in `docs/deployment/almalinux10-tomcat10-deployment-guide.md`. To maintain strict empirical accuracy, deployment values are explicitly classified by their evidence category:

| Attribute | Documented Production Value | Evidence Category | Documentation / Configuration Source |
| :--- | :--- | :---: | :--- |
| **Operating System** | **AlmaLinux 10** (Kernel 6.12+, x86_64) | **Documented Baseline** | `docs/deployment/almalinux10-tomcat10-deployment-guide.md:4, 115` |
| **SELinux Mode** | **`Enforcing`** | **Documented Requirement** | Guide specifies mandatory `setsebool` and `chcon` rules (lines 381-388). *(Live host status open for Phase 11 validation)*. |
| **Firewall** | **`firewalld` Active** | **Documented Requirement** | Guide specifies ports 80/443 open; 8080/5432 internal only (lines 370-379). *(Live host status open for Phase 11 validation)*. |
| **Application Server** | **Apache Tomcat 10.1** (Jakarta EE 10 / Servlet 6.0) | **Documented Baseline** | Guide specifies package install, `ROOT.war` in `/var/lib/tomcat/webapps/`, port 8080 loopback (lines 170-180). |
| **Database Engine** | **PostgreSQL 18.3** | **Documented Baseline** | Guide specifies PGDG EL-10 repo install, loopback `127.0.0.1:5432`, SCRAM-SHA-256 (lines 122-168). |
| **Reverse Proxy** | **Nginx** (Package-installed) | **Documented Baseline** | Guide specifies Nginx reverse proxy config for domain `egov-oam.pune.cdac.in` (lines 288-360). |
| **Public Domain & TLS** | `https://egov-oam.pune.cdac.in` (Port 443) | **Documented / Previously Observed** | Configured in Nginx server block; TLS certificates documented under `/etc/nginx/certs/`. |
| **Base Storage Root** | `/data/open-automate/` | **Documented / Codebase Property** | Configured in `openautomate.base-dir=/data/open-automate` with subdirectories `workspaces`, `artifacts`, `logs`, `data`, `playwright-browsers`, `downloads` (lines 182-191). |
| **Grid Worker Daemon** | Standalone `openautomate-worker.jar` | **Documented Architecture** | Milestone 11 systemd service `openautomate-worker.service` under user `openautomate-worker` (lines 392-450). |

> **Verification Notice**: The values above represent the documented and historically observed production topology. Live host runtime inspection (e.g. inspecting physical kernel parameters or active firewall tables) has not been performed, as direct production server access is prohibited during this design phase. Live environment validation is scheduled as a formal prerequisite of Phase 11 cutover staging.

---

## 7. Codified Historical Architectural Lessons (The 7 Anti-Patterns from `evolve/`)

A review of historical design iterations in `evolve/` identified seven critical anti-patterns that failed under testing and are permanently rejected in this architecture:

1. **Defensive Decrement Anti-Pattern (`GREATEST(0, active_concurrency - 1)`)**:
   - *Failure Mechanism*: Masked duplicate release bugs, race conditions, and reservation leaks by silently clamping negative numbers to zero.
   - *Mandated Rule*: Slot release must be conditional on transitioning exactly one reservation row (`WHERE id = :id AND status = 'ACTIVE'`). Quota counter decrement is executed only if exactly 1 reservation row was updated.
2. **Reconciler Blind Reset Anti-Pattern**:
   - *Failure Mechanism*: Sweeper scripts periodically reset `active_concurrency = 0` whenever active runs were not detected, terminating valid in-flight worker executions.
   - *Mandated Rule*: Reconciler uses `LEFT JOIN concurrency_reservations` under row lock to prove zero active reservations exist before zeroing quota balances.
3. **Redis Pub/Sub for Critical State Anti-Pattern**:
   - *Failure Mechanism*: Redis Pub/Sub has zero persistence or buffering. If a subscriber is disconnected during publication, messages are permanently lost.
   - *Mandated Rule*: RabbitMQ Quorum Queues must be used for all critical state, tasks, heartbeats, and audit events. Redis Pub/Sub is restricted exclusively to transient UI notifications.
4. **Single-Instance Redis Eviction Collision Anti-Pattern**:
   - *Failure Mechanism*: Placing transient query cache and critical session state in a single Redis instance with `maxmemory-policy allkeys-lru` caused memory pressure from cache queries to evict session revocation epochs and rate limits.
   - *Mandated Rule*: Dual-Instance Redis Topology: Cache instance (Port 6379, `allkeys-lru`) and dedicated State instance (Port 6380, `noeviction` + AOF).
5. **Worker Inbound Port & Docker Socket Anti-Pattern**:
   - *Failure Mechanism*: Exposing HTTP metrics or status endpoints on workers required inbound firewall rules and exposed browser nodes to SSRF attacks. Mounting the Docker socket gave workers root-equivalent host access.
   - *Mandated Rule*: Workers initiate strictly outbound connections over AMQP/HTTPS. Zero inbound ports, zero Docker socket access.
6. **Out-of-Order Multi-Row Database Deadlock Anti-Pattern**:
   - *Failure Mechanism*: Concurrent tasks locking reservations, project quotas, and dispatch queues in differing order caused PostgreSQL deadlocks (`40P01`).
   - *Mandated Rule*: Global lock acquisition hierarchy: Quotas -> Reservations -> Executions -> Steps, with multi-row locks always ordered ascending by primary key (`ORDER BY id ASC`).
7. **Role Transfer Primary Key Collision Anti-Pattern**:
   - *Failure Mechanism*: Reassigning `ROLE_DEV_ADMIN` by updating role records caused primary key collisions (`(user_id, role)`) if the target user already possessed an administrative role.
   - *Mandated Rule*: Explicit 5-case role transfer state machine handling existing roles cleanly within a single transaction.

---

## 8. Unverified Assumptions, Gaps & Open Questions

During this codebase audit, the following findings and architectural boundaries were verified or noted as gaps:

1. **Browser Extension Pairing Model (Verified Fact)**:
   - *Evidence*: The extension does not communicate with RabbitMQ or Redis. It pairs directly with the React frontend via DOM messaging (`useExtensionBridge.ts`) and downloads its distribution package via REST (`ExtensionDownloadController.java`).
2. **Notification Subsystem Absence (Verified Gap)**:
   - *Evidence*: There is zero implementation of email, SMS, or webhook notification infrastructure in the codebase. Any notification references in earlier designs are marked **NOT APPLICABLE (UNIMPLEMENTED)**.
3. **In-Process Web Spy & Recorder Browser Spawning (Verified Defect)**:
   - *Evidence*: `WebSpySessionService.java` and `WebRecorderSessionWorker.java` directly invoke `Playwright.create()` and `browserType.launch()` inside Tomcat. Decoupling browser execution to the worker grid is a mandatory Phase 06 prerequisite.
4. **Session Revocation Per-Request DB Query (Verified Bottleneck)**:
   - *Evidence*: `AccountStatusFilter.java:48` queries `userRepository.findById()` on every single HTTP request. Replacing this with an O(1) Redis session cache check with fail-closed/fail-open fallback is an essential Phase 05 design requirement.
5. **Production Host Live Runtime Parameters (Open Verification Item)**:
   - *Status*: Operating system, Tomcat version, and Nginx configurations are verified from documentation and codebase configurations. Live host parameters (e.g. firewalld runtime tables, active SELinux booleans) require verification during Phase 11 staging.

---

## 9. Inter-Phase Dependencies & Prerequisites for Phase 01+

Phase 00 defines the requirements and constraints that subsequent phases must implement without prematurely specifying their internal implementation details:

- **Phase 01 Prerequisite**: Multi-module Maven POM refactoring must preserve the clean separation between `execution-core` (Spring-aware shared automation models and components), `backend` (Spring Boot Control Plane), and `worker` (headless daemon) while upgrading to Java 21 LTS and Spring Boot 4.1.2 GA (Spring Framework 7.1, Jakarta EE 11, Servlet 6.1, Jackson 3), upgrading host external Tomcat to Tomcat 11, and maintaining dual-executable WAR packaging during transitional development until Phase 09 containerization.
- **Phase 02 Dependency**: Platform governance and DEV_ADMIN ownership model depends on the 5-case role transfer state machine identified in Section 7.
- **Phase 03 Dependency**: Flyway `V1` consolidated schema must implement the 33-table inventory, the zero-defensive decrement quota reservation ledger, and atomic generation-fenced SQL mutations (`claim_generation`) identified in Sections 3.2 and 5.1.
- **Phase 04 Dependency**: RabbitMQ topology must implement Quorum Queues, publisher confirms, and consumer prefetch to replace the worker HTTP polling loops audited in Section 3.4, accommodating AMQP at-least-once delivery.
- **Phase 05 Dependency**: Redis architecture must implement the dual-instance topology (Cache vs. State) and specify session revocation fallback semantics (fail-open vs fail-closed) identified in Sections 5.3 and 8.
- **Phase 06 Dependency**: Worker grid unification must eliminate in-process Tomcat browser execution identified in Section 3.1 and implement the 6-stage cancellation model defined in Section 5.5.
- **Phase 07 Dependency**: Observability pipeline must replace the ad-hoc in-memory telemetry ring buffer identified in Section 3.3 (Task #12).

---

## 10. Phase 00 Exit Criteria & Verification Sign-Off

Phase 00 is complete and verified against actual repository evidence when all twelve exit criteria are met:

- [x] **1. Verified Maven Module & Component Inventory**: Exact modules, packagings, and technology baselines documented from root and child POMs.
- [x] **2. Evidence-Based Current Execution Architecture**: In-process cached thread pools, local Playwright browser execution, and in-memory execution state documented with exact source lines.
- [x] **3. Reproducible Scheduler Inventory**: Search methodology, module paths, composed annotation scan, programmatic executor audit, and classification of all 12 `@Scheduled` methods documented.
- [x] **4. Polling & Asynchronous Processing Inventory**: Worker HTTP polling, frontend 800ms polling, and SSE disk tailing documented with exact line ranges.
- [x] **5. Application-Wide Workflow Classification Matrix**: 31 workflows audited across all subsystems, with exact source citations and architectural justifications.
- [x] **6. Formal Architectural Decisions**: Every workflow assigned a concrete target decision (RETAIN, REDESIGN, RABBITMQ, REDIS, HYBRID, or NOT APPLICABLE).
- [x] **7. Distinct Data Authorities**: Explicit separation between PostgreSQL (operational state), Git-backed storage (versioned definitions), and filesystem/object storage (binary artifacts).
- [x] **8. Accurate Messaging & Cancellation Guarantees**: RabbitMQ delivery and failure semantics (at-least-once, prefetch, worker crash handling), atomic SQL generation fencing, and 6-stage cancellation lifecycle defined.
- [x] **9. Redis Session Semantics & Failover**: Full lifecycle (cache hit, miss, expiration, restart, failover, fail-open/closed requirement) defined without claiming independent authorization.
- [x] **10. Current Deployment Baseline**: Documented AlmaLinux 10, Tomcat 10 `ROOT.war`, Nginx reverse proxy, PostgreSQL 18.3, SELinux, and firewalld clearly categorized by evidence level.
- [x] **11. Historical Architectural Lessons**: The 7 fatal anti-patterns from `evolve/` codified and permanently rejected.
- [x] **12. Strictly Design-Only Compliance**: Zero application code, database DDL, Docker manifests, or Jenkins pipelines modified or executed.
