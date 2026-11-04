# Milestone 11 — Phased Implementation Roadmap
## Sequential Phase Breakdown, Dependency Ledger & Operational Readiness

**Document Status**: Authoritative Implementation Roadmap — Milestone 11 Completed & Closed  
**Milestone**: 11 (Distributed Execution Grid & Remote Browser Runners) — Status: COMPLETED  
**Date**: November 3, 2026  
**Author**: Principal Systems Architect, Senior Distributed Systems Engineer & Verification Lead  

---

## 1. Roadmap Overview & Dependency Sequence

Milestone 11 is structured into **7 sequential, dependency-ordered implementation phases**:

```
+-------------------------------------------------------------------------------------------------------------+
|                                  Milestone 11 Implementation Roadmap                                        |
+-------------------------------------------------------------------------------------------------------------+
| Phase 11A: Distributed Grid Architecture & Worker Foundation (Daemon Runtime, Auth, Security)              |
+-------------------------------------------------------------------------------------------------------------+
                                                      |
                                                      v
+-------------------------------------------------------------------------------------------------------------+
| Phase 11B: Worker Registry, Dynamic Discovery & Capability Management (Flyway V13 Schema Baseline)          |
+-------------------------------------------------------------------------------------------------------------+
                                                      |
                                                      v
+-------------------------------------------------------------------------------------------------------------+
| Phase 11C: Execution Queue, Decentralized Dispatch (`SKIP LOCKED`) & Initial Fencing Foundation             |
+-------------------------------------------------------------------------------------------------------------+
                                                      |
                                                      v
+-------------------------------------------------------------------------------------------------------------+
| Phase 11D: Remote Browser Execution Engine, Payload Packaging & Fenced Step Telemetry                       |
+-------------------------------------------------------------------------------------------------------------+
                                                      |
                                                      v
+-------------------------------------------------------------------------------------------------------------+
| Phase 11D-S: Database-Level Telemetry Idempotency & Schema Hardening (Flyway V14 Unique Constraint)         |
+-------------------------------------------------------------------------------------------------------------+
                                                      |
                                                      v
+-------------------------------------------------------------------------------------------------------------+
| Phase 11E: Remote Artifact Streaming & Multi-Upload Token (Streaming Traces/Screenshots, SHA-256 Checksum) |
+-------------------------------------------------------------------------------------------------------------+
                                                      |
                                                      v
+-------------------------------------------------------------------------------------------------------------+
| Phase 11F: Worker Resilience, Cluster Recovery Sweeper & Stale Zombie Requeuing                             |
+-------------------------------------------------------------------------------------------------------------+
                                                      |
                                                      v
+-------------------------------------------------------------------------------------------------------------+
| Phase 11G: Multi-Worker Integration, Cross-Browser Grid & UI Validation (VAL-D04 Test Suite & React UI)    |
+-------------------------------------------------------------------------------------------------------------+
```

---

## 2. Phase-by-Phase Detailed Specifications

### Phase 11A: Distributed Grid Architecture & Worker Foundation — [COMPLETED & VERIFIED]

- **Status**: **Completed & Verified** (October 31, 2026).
- **Deliverables**:
  - Standalone worker daemon module `worker/` producing executable fat JAR `openautomate-worker.jar` via `spring-boot-maven-plugin` with `<layout>ZIP</layout>` (`PropertiesLauncher`).
  - Worker security token authentication (`ROLE_GRID_WORKER`) in Control Plane via `GridBootstrapAuthenticationFilter`, `GridBootstrapTokenValidator` (constant-time SHA-256 verification), and CSRF exemption for machine worker clients.
  - Endpoints `GET /api/v1/grid/handshake` and `POST /api/v1/grid/workers/validate-bootstrap` secured with `ROLE_GRID_WORKER`.
  - Robust outbound Java 17 `HttpClient` in `WorkerControlPlaneClient` supporting standard TLS, custom truststores, exponential backoff with configurable jitter (`RetryPolicy`), fast fail on 401/403/404, and comprehensive secret masking in logs and `toString()`.
  - Headless lifecycle management (`WorkerLifecycleManager`) with SIGTERM/SIGINT graceful shutdown and configurable `keep-alive`.
  - Configuration templates `worker.properties.example` and `worker.env.example`.
  - 17 automated tests passing in `worker` test suite + Control Plane regression tests verified. Zero database migrations (Flyway V1–V12 intact).
- **Objective**: Establish the standalone worker runtime project structure, worker authentication tokens, and basic communication foundation.
- **Scope**:
  - Standalone worker daemon project layout: `worker/` module producing executable JAR `openautomate-worker.jar`.
  - Worker security token authentication (`ROLE_GRID_WORKER`) in Control Plane using existing `ApiTokenAuthenticationFilter`.
  - Layered worker authentication: Bootstrap Token (`owk_boot_...`) generation, hashing via SHA-256, and validation.
  - HTTP/2 REST client in worker runtime with retry backoff, connection pooling, and timeout handling.
  - Base configuration management (`worker.properties`, `worker.env`).
- **Non-Goals**: Browser launching, task queueing, database schema changes.
- **Architecture Decisions**:
  - Worker uses Spring Boot Minimal Profile without database or web server starters (`openautomate-worker`), allowing 100% reuse of model DTOs and Jackson serialization.
  - Workers connect outbound over HTTPS to Control Plane public URL `https://egov-oam.pune.cdac.in`.
- **Existing Components to Reuse**: `ApiTokenService`, `ApiTokenAuthenticationFilter`, `OpenAutomateProperties`.
- **Backend Changes**: Add `ROLE_GRID_WORKER` authority and worker bootstrap token verification endpoints in `backend/`.
- **Frontend Changes**: None.
- **Database Changes**: None.
- **API Changes**: `POST /api/v1/auth/tokens/worker` (admin generation of worker bootstrap registration tokens).
- **Test Strategy**: MockMvc token authentication tests, unit tests for worker HTTP client with simulated backoff and connection failure.
- **Acceptance Criteria**: Worker daemon boots up, loads configuration, authenticates against Control Plane, and logs successful connection.
- **Operational & Deployment Documentation**:
  - Produce systemd service unit template `/etc/systemd/system/openautomate-worker.service`.
  - Define directory structure (`/opt/openautomate/worker`, `/etc/openautomate/worker`, `/var/log/openautomate/worker`).
  - Document service user creation (`openautomate-worker:openautomate-worker`).
- **Dependencies**: Milestone 10 (Closed).
- **Risks**: Network configuration discrepancies in test environments.
- **Complexity**: Low.

---

### Phase 11B: Worker Registry, Dynamic Discovery & Capability Management — [COMPLETED & AUDITED]

- **Status**: **Completed & Audited** (November 2, 2026).
- **Objective**: Implement the persistent worker registry, browser capability advertisement, dynamic discovery, session token issuance, and periodic heartbeat monitoring.
- **Scope**:
  - Flyway migration `V13__milestone_11_distributed_execution_grid.sql` (creates 4 new tables: `execution_workers`, `execution_worker_capabilities`, `execution_dispatch_queue`, `execution_worker_assignments`; consumes existing `executions` lease/fencing columns from V5/V12 without redundant alterations).
  - `ExecutionWorkerEntity.java`, `ExecutionWorkerJpaRepository.java`, `WorkerCapabilityEntity.java`.
  - `WorkerRegistryService.java`: registration, dynamic Worker Session Token (`owk_sess_...`) issuance, heartbeats, status transitions (`ONLINE`, `BUSY`, `DRAINING`, `OFFLINE`, `TERMINATED`), capacity accounting, and 7-day pruning.
  - Capability detection in worker daemon (detects Chromium, Firefox, WebKit, OS, CPU cores, RAM).
- **Non-Goals**: Task execution, artifact streaming.
- **Architecture Decisions**:
  - Dedicated worker registry table (`execution_workers`) completely decoupled from backend `cluster_nodes`.
- **Existing Components to Reuse**: `ClusterNodeStatus` pattern, `OpenAutomateProperties`.
- **Backend Changes**: Add `GridWorkerController` handling registration, session token exchange, and heartbeat endpoints.
- **Frontend Changes**: Initial TypeScript types for Grid Workers.
- **Database Changes**: Execute Flyway `V13` migration creating 4 new tables and partial indexes.
- **API Changes**:
  - `POST /api/v1/grid/workers/register`
  - `POST /api/v1/grid/workers/{workerId}/heartbeat`
  - `POST /api/v1/grid/workers/{workerId}/deregister`
  - `GET /api/v1/admin/grid/workers`
- **Test Strategy**: Integration tests validating registration, capability queries, heartbeat updates, and eviction sweeps.
- **Acceptance Criteria**: Multiple workers dynamically register with distinct capabilities; Control Plane correctly tracks liveness and detects dead workers after 3 missed intervals (15s).
- **Operational & Deployment Documentation**:
  - AlmaLinux PostgreSQL 18.3 Flyway migration validation runbook.
  - Playwright CLI browser dependency verification on AlmaLinux 10 host.
- **Dependencies**: Phase 11A.
- **Risks**: Capability mismatches across operating systems.
- **Complexity**: Medium.

---

### Phase 11C: Execution Queue, Decentralized Dispatch (`SKIP LOCKED`) & Initial Fencing Foundation — [COMPLETED & AUDITED]

- **Status**: **Completed & Audited** (November 2, 2026).
- **Deliverables**:
  - `ExecutionDispatchQueueEntity.java`, `ExecutionWorkerAssignmentEntity.java`, and JPA repositories.
  - Native PostgreSQL atomic queue claiming using `SELECT ... FOR UPDATE SKIP LOCKED` (`claimNextEligibleTask`), ensuring race-free, lock-free concurrency across all backend nodes without a centralized scheduler bottleneck.
  - Complete decentralized dispatch service `ExecutionDispatchService.java` handling execution enqueuing, priority-based polling, browser capability matching, atomic ownership claiming in `executions(claimed_by_worker, claim_expires_at, claim_generation)`, worker acknowledgment, claim lease renewal/heartbeats, cancellation detection, and exponential retry backoff / dead-lettering.
  - REST API `GridAssignmentController.java` exposing `/api/v1/grid/workers/{workerId}/assignments/poll`, `.../{assignmentId}/ack`, `.../{assignmentId}/heartbeat`, and `.../{assignmentId}/reject`, secured by `ROLE_GRID_WORKER` and strict worker IDOR checks.
  - Integrated `ExecutionService.java` with distributed test execution path (`execRequest.isDistributed()`), serializing self-contained `ExecutionAssignmentPackage` and queuing tasks without local Playwright launch.
  - Standalone worker daemon integration: `WorkerControlPlaneClient` and `WorkerLifecycleManager` running scheduled assignment polling and claim heartbeat threads with active assignment tracking and graceful drain/shutdown.
  - 100% test pass rate across `ExecutionDispatchServiceTest` (13 tests), `GridAssignmentControllerTest` (7 tests), `GridDispatchEndToEndIntegrationTest` (2 tests), and `WorkerLifecycleManagerTest` (6 tests).
- **Objective**: Implement the centralized asynchronous execution dispatch queue in PostgreSQL, decentralized lock-free queue claiming via `SKIP LOCKED`, single authoritative ownership in `executions`, and initial generation fencing tokens.
- **Scope**:
  - `ExecutionDispatchQueueEntity.java`, `ExecutionDispatchQueueJpaRepository.java`.
  - Queue retry model: Single queue row per execution (`uq_dispatch_queue_execution UNIQUE (execution_id)`) updated across attempts with exponential backoff; discrete attempt history logged in `execution_worker_assignments`.
  - Decentralized queue claiming: Worker polling endpoints query `execution_dispatch_queue` using `SELECT ... FOR UPDATE SKIP LOCKED` across all backend nodes, completely eliminating leader bottleneck during task polling.
  - Authoritative ownership & fencing establishment:
    * Dequeuing worker claim updates `executions.claimed_by_worker = :workerId`, `executions.claim_generation = claim_generation + 1`, and `executions.claim_expires_at = clock_timestamp() + 30s`.
    * Creates historical record in `execution_worker_assignments`.
  - Long-poll handling: 20-second asynchronous servlet wait when no matching tasks are available.
- **Non-Goals**: Actual browser step execution on worker (simulated execution for tests).
- **Architecture Decisions**:
  - Polling is fully decentralized; any Control Plane node can safely service worker poll requests via `SKIP LOCKED`.
  - Authoritative ownership is anchored strictly in `executions`, not split across tables.
- **Existing Components to Reuse**: `ExecutionJpaRepository`, `OpenAutomateProperties`.
- **Backend Changes**: Introduce `ExecutionDispatchService.java` and `GridAssignmentController.java`.
- **Frontend Changes**: None.
- **Database Changes**: Consumes tables created in V13.
- **API Changes**:
  - `POST /api/v1/grid/workers/{workerId}/assignments/poll`
  - `POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/ack`
- **Test Strategy**: Concurrency tests with multiple simulated worker pollers claiming queued tasks concurrently via `SKIP LOCKED`; verify zero race conditions or duplicate claims.
- **Acceptance Criteria**: Zero duplicate assignments under 50 concurrent worker polling threads; priority ordering strictly respected; `executions` table accurately reflects single authoritative ownership and claim generation.
- **Operational & Deployment Documentation**:
  - Nginx reverse proxy configuration update: `proxy_read_timeout 120s` and `proxy_http_version 1.1` to support 20s long-polling without premature gateway disconnection.
- **Dependencies**: Phase 11B.
- **Risks**: Database lock contention if `SKIP LOCKED` indexes are missing (mitigated by partial index `idx_dispatch_queue_pending`).
- **Complexity**: High.

---

### Phase 11D: Remote Browser Execution Engine, Payload Packaging & Fenced Step Telemetry [COMPLETED & VERIFIED; FINAL AUDIT COMPLETED]

- **Status**: Completed & Verified (Phase 11D-V, 2026-11-02). Shared `execution-core` module extracted with unified Playwright test runner, `StepExecutor`, locator resolution, and variable interpolation. Standalone worker daemon executes assigned test cases autonomously, streams step progress telemetry via `POST /progress`, enforces monotonic claim-generation fencing, respects cooperative cancellation, and submits completion outcomes to `POST /complete`. Phase 11D-V verified pessimistic row locking across all dispatch paths (`findByIdForUpdate`), corrected worker capacity double-decrement on cancellation/fencing, added active Playwright cancellation interrupts (< 5s latency), and validated local/remote execution parity across 90 backend grid tests, 35 worker tests, and 7 execution-core tests. Documented in `docs/project-context/milestone-11-phase-11d-final-verification-report.md`. AlmaLinux 10 target browser verification remains `NOT VERIFIED` (Mac test environment; target host unavailable); proposed Flyway V14 unique index on `step_execution_results` documented and awaiting approval.
- **Objective**: Enable the execution worker to receive a self-contained test execution package, launch Playwright, execute steps, enforce generation fencing on progress updates, and submit final results.
- **Scope**:
  - Payload serialization: Control Plane packages TestCase steps, resolved TestObjects, and data iteration variables into `ExecutionAssignmentPackage`. Zero database credentials or project filesystem paths in payload.
  - Worker execution engine: Worker launches local Playwright browser (`CHROMIUM`, `FIREFOX`, `WEBKIT`, `CHROME`, `EDGE`), instantiates `StepExecutor` (using in-memory `ObjectResolver`) and `PlaywrightLocatorResolver`, and executes steps sequentially.
  - Progress reporting: Worker streams step status (`PASSED`, `FAILED`, `SKIPPED`) to Control Plane.
  - Immediate generation fencing: Every progress update and completion request executes `WHERE id = :id AND claim_generation = :claimGeneration`. If generation has changed, return `409 Conflict (StaleWorkerFencedException)` and abort worker execution.
  - Cancellation: Control Plane flags cancellation in heartbeat responses; worker aborts browser context immediately.
- **Non-Goals**: Artifact streaming (trace.zip/screenshots stored locally until Phase 11E).
- **Architecture Decisions**:
  - Remote worker requires zero filesystem access to Control Plane workspace. All locators, steps, and variables are self-contained in the assignment JSON.
- **Existing Components to Reuse**: `StepExecutor`, `PlaywrightLocatorResolver`, `NetworkSafetyValidator`, `ResolvedLocator`.
- **Backend Changes**: Wire `ExecutionService` and `SuiteExecutionService` to dispatch remote assignments when grid mode is enabled.
- **Frontend Changes**: None.
- **Database Changes**: None.
- **API Changes**:
  - `POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/progress`
  - `POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/complete`
- **Test Strategy**: Integration test running headless Chromium on a separate worker process executing real Web steps against local mock HTTP endpoints. Test generation mismatch to verify immediate 409 fencing.
- **Acceptance Criteria**: Test steps execute faithfully on remote worker; results populate PostgreSQL `executions` and `step_execution_results`; stale generation progress calls are rejected with 409 Conflict.
- **Operational & Deployment Documentation**:
  - Playwright CLI browser installation for Spring Boot fat JAR: `java -Dloader.main=com.microsoft.playwright.CLI -jar openautomate-worker.jar install`.
  - Browser binary path configuration (`PLAYWRIGHT_BROWSERS_PATH=/data/open-automate/worker/playwright-browsers`).
  - Playwright process isolation and OS resource limits (`LimitNOFILE=65536`).
- **Dependencies**: Phase 11C.
- **Risks**: Browser driver startup latency on cold hosts.
- **Complexity**: High.

---

### Phase 11D-S: Database-Level Telemetry Idempotency & Schema Hardening — [COMPLETED & VERIFIED]

- **Status**: Completed & Verified (2026-11-02).
- **Objective**: Implement database-level hardening for remote execution step telemetry idempotency, providing defense-in-depth behind pessimistic row locking and application validation.
- **Scope**:
  - Pre-implementation investigation: Audited active PostgreSQL databases (`openautomate_test` and `openautomate`), confirming 0 duplicates and 0 NULL values in candidate unique columns.
  - Flyway migration `V14__step_results_event_identity_unique_constraint.sql`: Created unique index and table constraint `uq_step_results_event_identity` on `step_execution_results (execution_id, claim_generation, data_iteration_index, step_index)` using schema-safe `conrelid = 'step_execution_results'::regclass`.
  - JPA entity alignment: Annotated `StepExecutionResultEntity` with `@UniqueConstraint(name = "uq_step_results_event_identity", ...)` guaranteeing Hibernate validation parity under `spring.jpa.hibernate.ddl-auto=validate`.
  - Exception translation: Configured `GlobalExceptionHandler` to intercept `DataIntegrityViolationException` and translate storage constraint conflicts into HTTP 409 Conflict.
  - Comprehensive verification testing (Tests A through H):
    * Test A: First insertion of step telemetry succeeds and persists single row.
    * Test B: Identical retry preserves single row (HTTP 200 `{"accepted": true}`).
    * Test C: Conflicting duplicate payload rejected with HTTP 409 Conflict.
    * Test D: 10 concurrent requests serialized via pessimistic locking (`findByIdForUpdate`), returning HTTP 200 with 0 errors and exactly 1 persisted row.
    * Test E: Same step index across different data iterations results in distinct rows.
    * Test F: Same step index across different claim generations results in distinct rows.
    * Test G: Direct SQL duplicate insertion bypassing application logic throws PostgreSQL unique violation (SQLState 23505) and `DataIntegrityViolationException`.
    * Test H: Incremental migration V14 applies cleanly on top of V13 schema without data loss.
  - Historical migration immutability: Validated SHA-256 hashes and lengths for all previous migrations (V1–V13) without altering existing files.
  - Documented in `docs/project-context/milestone-11-phase-11d-schema-idempotency-hardening-report.md`. AlmaLinux 10 target browser verification remains `NOT VERIFIED` (macOS Darwin test host).
- **Dependencies**: Phase 11D.
- **Complexity**: Low.

---

### Phase 11E: Remote Artifact Streaming & Multi-Upload Token — [COMPLETED & AUDITED]

- **Status**: Completed & Audited (2026-11-03).
- **Objective**: Stream screenshots, Playwright traces, and console logs from remote workers to the Control Plane's centralized artifact storage using a bounded, assignment-bound upload token with database-enforced idempotency.
- **Scope & Deliverables**:
  - Flyway migration `V15__milestone_11e_artifact_streaming_and_upload_tokens.sql`:
    * Altered `execution_worker_assignments` with `upload_token_hash VARCHAR(64)`, `upload_token_expires_at TIMESTAMP WITH TIME ZONE`, `upload_token_revoked BOOLEAN NOT NULL DEFAULT FALSE`.
    * Altered `execution_artifacts` with `assignment_id UUID REFERENCES execution_worker_assignments(id) ON DELETE SET NULL`, `worker_id VARCHAR(100)`, `worker_incarnation_id UUID`, `data_iteration_index INTEGER`, `idempotency_key VARCHAR(128)`, `upload_status VARCHAR(32) NOT NULL DEFAULT 'COMPLETED'`, `uploaded_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp()`.
    * Added table unique constraint `uq_artifacts_idempotency UNIQUE (execution_id, claim_generation, idempotency_key)` and index `idx_artifacts_assignment ON execution_artifacts (assignment_id)`.
  - Assignment-bound upload token lifecycle:
    * High-entropy `aut_...` token generated at assignment dispatch, hashed via SHA-256 for secure storage.
    * Lifetime bound to assignment lease, extended automatically during progress/heartbeats, granted a **5-minute post-completion grace period**, and revoked immediately upon task rejection or failure.
  - Streaming multipart upload endpoint:
    * `POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts`.
    * Validates upload token against constant-time SHA-256 hash, verifies worker identity and active claim generation, enforces strict path traversal defense (`SAFE_FILENAME_PATTERN`).
    * Implements zero-heap-buffering streaming directly to `ArtifactStorageService` via `BoundedInputStream` with type-specific size caps (Playwright trace: 100MB, failure screenshots: 10MB, console logs: 10MB).
    * Calculates streaming SHA-256 checksum on the fly, validating against optional worker-provided checksum (HTTP 422 on mismatch).
    * Idempotency handling: Identical retries return HTTP 200 with existing metadata; conflicting retries return HTTP 409 Conflict.
  - Query & Download endpoints:
    * `GET /api/v1/executions/{executionId}/artifacts`: Retrieves metadata with project RBAC (`ProjectPermission.ARTIFACT_READ`).
    * `GET /api/v1/executions/{executionId}/artifacts/{artifactId}/download`: Streams binary artifact with safe `Content-Disposition` header.
  - Standalone worker daemon integration:
    * `WorkerControlPlaneClient.uploadArtifact`: Non-blocking, zero-heap NIO streaming multipart client using `HttpRequest.BodyPublishers.concat(..., BodyPublishers.ofFile(file), ...)`.
    * `RemoteExecutionRunner`: Automatic Playwright tracing (`trace.zip`), full-page failure screenshot capture on step error (`step_{index}_failure.png`), and memory-bounded console log collection (1,000 lines) with sensitive token/password redaction via `ConsoleLogSanitizer`.
  - Empirical Quality Gates & Verification:
    * `ConsoleLogSanitizerTest`: 5/5 passed (100%).
    * `V15MigrationValidationTest`: 6/6 passed (100%).
    * `GridArtifactStreamingIntegrationTest`: 12/12 passed (100%).
    * Standalone worker test suite: 40/40 passed (100%).
    * Core execution test suite: 7/7 passed (100%).
    * Backend test suite: 403/403 passed (100%).
    * Frontend Vitest suite: 43 test suites (374/374 tests) passed (100%).
    * Frontend Vite build: 0 compilation errors.
- **Dependencies**: Phase 11D-S.
- **Complexity**: Medium.
- **Completion Reference**: Documented in `docs/project-context/milestone-11-phase-11e-artifact-streaming-completion-report.md`.

---

### Phase 11F: Worker Resilience, Cluster Recovery Sweeper & Stale Zombie Requeuing — [COMPLETED & AUDITED]

- **Status**: **Completed & Audited** (November 3, 2026).
- **Deliverables**:
  - Flyway migration `V16__milestone_11f_recovery_and_resilience_indexes.sql`:
    * Covering indexes on `execution_dispatch_queue(status, assigned_worker_id)`.
    * Partial index covering `(priority ASC, next_visible_at ASC)` for `status IN ('QUEUED', 'RETRY_PENDING')`.
    * Active assignment lookup indexes on `execution_worker_assignments`.
  - Cluster-Safe Recovery Sweeper (`GridExecutionRecoveryService.java`):
    * Leader-election-aware singleton execution via `ClusterSchedulerLeaderService.isLeader()`.
    * Monotonic Policy A lease expiration checking using PostgreSQL `executions.claim_expires_at < clock_timestamp()`.
    * Bounded-batch processing (50 tasks/sweep) with individual transaction isolation via `TransactionTemplate` (`Propagation.REQUIRES_NEW`).
    * Pessimistic row locking (`findByIdForUpdate`) preventing concurrency races during recovery.
    * Monotonic generation advance ($N \to N+1$), upload token revocation, prior assignment marked `FAILED`, and worker capacity decremented.
    * Exponential retry backoff ($5 \times 3^{\text{attempts}-1}$ seconds) with deferred queue visibility (`next_visible_at`).
    * Dead-lettering exhausted tasks (`attempts >= max_attempts`) to queue status `DEAD_LETTER` and execution status `ERROR`.
    * Clean termination of cancelled executions (`CANCELLED`), preventing ghost restarts.
  - Worker Liveness Sweeper (`sweepWorkerLiveness`):
    * Transitions workers missing heartbeats for $> 15$ seconds to `OFFLINE`.
    * Prunes terminated workers older than 7 days from the database.
  - Orphaned Artifact Sweeper (`sweepIncompleteArtifacts`):
    * Safely removes orphaned `.tmp-*` multipart files older than 60 minutes from centralized artifact storage.
  - Standalone Worker Daemon Resilience:
    * `WorkerLifecycleManager.ActiveAssignmentContext.markFenced()` executes cancellation listeners immediately, interrupting active Playwright contexts in $< 1.2$ seconds.
  - Verification & Test Quality Gates:
    * `V16MigrationValidationTest`: 4/4 passed (clean baseline, incremental V15->V16, index verification, V1–V15 immutability).
    * `GridExecutionRecoveryServiceTest`: 6/6 unit tests passed.
    * `GridRecoveryConcurrencyIntegrationTest`: 15/15 integration tests passed across all failure, retry, backoff, dead-letter, fencing, and cleanup scenarios.
    * Full Grid & Database test suite: 101/101 passed.
    * Full Worker test suite: 40/40 passed.
    * Execution-Core test suite: 7/7 passed.
    * Frontend Vitest test suite: 374/374 passed.
    * Frontend Vite build: 0 errors.
- **Completion Reference**: Documented in `docs/project-context/milestone-11-phase-11f-recovery-sweeper-completion-report.md`.
- **Objective**: Harden the distributed grid against worker crashes, network partitions, and zombie worker writes using Milestone 10's leader-elected lease and recovery foundation.
- **Scope**:
  - Worker heartbeats renew assignment leases: `UPDATE executions SET claim_expires_at = clock_timestamp() + 30s`.
  - Control Plane recovery sweeper (`ExecutionRecoveryService`) running on the elected scheduler leader node:
    * Detects abandoned tasks (`claim_expires_at < clock_timestamp()`).
    * Advances `claim_generation` ($N \to N+1$).
    * Re-enqueues tasks into `execution_dispatch_queue` (`status = 'RETRY_PENDING'`) if `attempts < max_attempts`.
    * Routes permanently failed tasks to `DEAD_LETTER` if `attempts >= max_attempts`, marking execution `ERROR`.
  - Stale worker fencing: When a recovered or partitioned worker reconnects and attempts to submit results or artifacts, the update query evaluates `WHERE claim_generation = :expectedGeneration`, matches 0 rows, rolls back, and returns `409 Conflict (StaleWorkerFencedException)`.
  - Worker deregistration & offline detection: Cleans up worker status when 3 consecutive heartbeats are missed.
- **Non-Goals**: Frontend UI.
- **Architecture Decisions**:
  - Strictly enforce Milestone 10's Policy A monotonic `clock_timestamp()` lease invariant.
  - Recovery sweeper runs exclusively on the elected scheduler leader node via `ClusterSchedulerLeaderService`.
- **Existing Components to Reuse**: `ExecutionRecoveryService`, `ExecutionHeartbeatService`, `ClusterSchedulerLeaderService`, `StaleWorkerFencedException`, `LeaseExpiredFencedException`.
- **Backend Changes**: Integrate grid assignment lease checking and requeuing into `ExecutionRecoveryService`.
- **Frontend Changes**: None.
- **Database Changes**: None.
- **API Changes**: None.
- **Test Strategy**: Automated failure injection tests simulating hard `kill -9` of worker processes, network packet drops, and concurrent recovery races.
- **Acceptance Criteria**: Crashed worker tasks are automatically recovered and re-dispatched within SLA (< 45s); zombie writes are 100% fenced.
- **Operational & Deployment Documentation**:
  - Runbook for operational worker recovery, dead-letter queue inspection, and disaster recovery.
- **Dependencies**: Phase 11E.
- **Risks**: Edge cases in clock skew between nodes (mitigated by using PostgreSQL `clock_timestamp()` exclusively).
- **Complexity**: High.

---

### Phase 11G: Multi-Worker Integration, Cross-Browser Grid & UI Validation (VAL-D04) — [COMPLETED & VERIFIED]

- **Status**: **Completed & Verified** (November 3, 2026).
- **Deliverables**:
  - Multi-worker integration test suite (`VAL-D04` in `GridMultiWorkerCrossBrowserIntegrationTest.java`) with 7 passing end-to-end integration scenarios (multi-worker registration, capability dispatch, real Playwright Chromium/Firefox/WebKit execution, capacity saturation, draining/resumption, failure recovery with peer reassignment, and concurrent artifact streaming).
  - Control Plane Administration APIs:
    * `GET /api/v1/admin/grid/workers?includeTerminated={bool}`
    * `GET /api/v1/admin/grid/workers/{workerId}`
    * `POST /api/v1/admin/grid/workers/{workerId}/drain`
    * `POST /api/v1/admin/grid/workers/{workerId}/resume`
    * `POST /api/v1/admin/grid/workers/{workerId}/terminate`
    * `GET /api/v1/admin/grid/queue`
    * `DELETE /api/v1/admin/grid/queue/{executionId}`
  - React Admin Console:
    * Grid Worker Management Dashboard (`/admin/grid/workers`) with live stats, status badges, slot utilization, drain/resume/terminate actions, and slide-out details drawer.
    * Queue Visibility Dashboard (`/admin/grid/queue`) with queued/in-flight metrics, attempts, duration, and dequeue cancellation.
    * Execution History attribution: remote worker identity badge and browser engine badge.
  - AlmaLinux 10 deployment guide (`docs/deployment/almalinux-10-grid-worker-setup.md`) with instantiated systemd service template (`openautomate-worker@.service`).
  - Automated Tests: 11/11 in `GridWorkerAdminControllerTest`, 4/4 in `GridQueueAdminControllerTest`, 7/7 in `GridMultiWorkerCrossBrowserIntegrationTest`, 7/7 in `GridQueueCancellationIntegrationTest`, 31/31 in `ExecutionDispatchServiceTest`, 5/5 in `GridWorkersPage.test.tsx`, 4/4 in `GridQueuePage.test.tsx`, 7/7 in `AppLayout.test.tsx`, 383/383 frontend Vitest passing, 0 Vite build errors.
- **Completion Reference**: Initial report documented in `docs/project-context/milestone-11-phase-11g-multi-worker-cross-browser-grid-completion-report.md`; independent closure audit in `docs/project-context/milestone-11-phase-11g-final-closure-audit.md`; authoritative final closure and corrective verification in `docs/project-context/milestone-11-phase-11g-final-corrective-verification-report.md`.
- **Objective**: Deliver the end-to-end multi-worker integration test suite (`VAL-D04`) and the React Admin Grid Management Console.
- **Scope**:
  - Multi-worker integration test suite (`VAL-D04`): Runs 3 independent worker processes (Chromium, Firefox, WebKit) concurrently against multi-node Control Plane.
  - Cross-browser test suite execution: Verifies distributed suite running across multiple workers in parallel.
  - React Admin Console:
    * Grid Worker Management Dashboard (`/admin/grid/workers`): Live worker status, CPU/RAM telemetry, active executions, drain button.
    * Queue Visibility Dashboard (`/admin/grid/queue`): Pending execution tasks, browser constraints, priority.
    * Execution Details enhancement: Badge showing which remote worker executed each test step.
- **Non-Goals**: External third-party cloud grids (SauceLabs/BrowserStack bridges).
- **Architecture Decisions**:
  - Glassmorphic UI adhering strictly to OpenAutomate V0 design language (dark mode, Tailwind, Lucide icons, Framer Motion).
- **Existing Components to Reuse**: `AppLayout`, Admin Console navigation, `StatusBadge`, `Table`, `MetricsCard`.
- **Backend Changes**: Final production tuning and metrics endpoints.
- **Frontend Changes**: Add `GridWorkersPage.tsx`, `GridQueuePage.tsx`, `WorkerDetailsDrawer.tsx`, and navigation items.
- **Database Changes**: None.
- **API Changes**: None.
- **Test Strategy**: Full backend regression suite, Vitest frontend tests, and live Playwright grid integration tests.
- **Acceptance Criteria**:
  - 100% passing tests across backend and frontend.
  - Production build succeeds with 0 TypeScript compiler errors.
  - Full milestone closeout report produced.
- **Operational & Deployment Documentation**:
  - Finalized production deployment runbook for AlmaLinux 10 single-VM and multi-VM grid architectures.
- **Dependencies**: Phase 11F.
- **Risks**: UI performance with high worker counts (100+).
- **Complexity**: Medium.

---

## 3. Complexity & Operational Ledger Summary

| Phase | Title | Key Subsystems & Deliverables | Operational Readiness Impact | Complexity |
| :--- | :--- | :--- | :--- | :---: |
| **11A** | Worker Foundation & Security | `openautomate-worker.jar`, Bootstrap Tokens, HTTP/2 Client | Systemd service unit, user `openautomate-worker` | Low |
| **11B** | Worker Registry & Discovery | Flyway V13 Schema, Capability Detection, Session Tokens | DB migration runbook, Playwright host libs | Medium |
| **11C** | Execution Queue & Dispatch | PostgreSQL `SKIP LOCKED` Queue, Single Ownership | Nginx `proxy_read_timeout 120s` | High |
| **11D** | Remote Browser Execution | `ExecutionAssignmentPackage`, Fenced Step Telemetry | Playwright browser cache, resource limits | High |
| **11E** | Remote Artifact Streaming | Streaming Upload Handler, Trace Zip Validation | Nginx `client_max_body_size 100M` | Medium |
| **11F** | Resilience & Lease Fencing | ClockTimestamp Recovery Sweeper, Zombie Requeuing | Dead-letter queue runbook, failover testing | High |
| **11G** | Integration & UI Validation | VAL-D04 Suite, React Admin Grid Management | Complete production deployment sign-off | Medium |
