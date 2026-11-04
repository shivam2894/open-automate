# Milestone 11, Phase 11B — Pre-Implementation Reconciliation Report

**Author**: Antigravity Principal Systems Engineer & Distributed Architect  
**Date**: October 31, 2026  
**Status**: APPROVED & RECONCILED  
**Purpose**: Formal resolution of V13 schema discrepancy, end-to-end verification of Phase 11A bootstrap authentication, and authoritative contract definition for bootstrap-to-session token lifecycle.

---

## 1. Section 1.1: Resolution of the V13 Schema Discrepancy

### 1.1 Discrepancy Analysis
A naming and scope discrepancy was identified between the Milestone 11 architectural planning specifications and the Phase 11A summary notes:
1. **Planning Specifications** (`milestone-11-api-and-data-model-design.md`, `milestone-11-phase-roadmap.md`, `milestone-11-distributed-execution-architecture.md`):
   - `execution_workers`
   - `execution_worker_capabilities`
   - `execution_dispatch_queue`
   - `execution_worker_assignments`
2. **Phase 11A Closure Report Summary Note**:
   - `grid_workers`
   - `grid_worker_capabilities`
   - `grid_worker_heartbeats`

### 1.2 Documentary Audit & Selected Authoritative Schema
Every authoritative architecture document in the repository specifies the `execution_*` taxonomy:
- `docs/project-context/milestone-11-api-and-data-model-design.md` §1.3 (Complete DDL)
- `docs/project-context/milestone-11-phase-roadmap.md` §2 (Phase 11B and 11C Specifications)
- `docs/project-context/milestone-11-distributed-execution-architecture.md` §2.2 (Data Architecture & State Machines)
- `docs/project-context/milestone-11-planning-and-readiness-assessment.md` §2 (Readiness Ledger)

The `grid_*` names appeared solely in a concluding bullet point of the Phase 11A closure report and were never defined in DDL, entity models, or API contracts.

### 1.3 Specific Architectural Determinations
1. **Authoritative Table Names**:
   The authoritative schema is:
   - `execution_workers`
   - `execution_worker_capabilities`
   - `execution_dispatch_queue`
   - `execution_worker_assignments`
2. **Heartbeat Data Storage**:
   Heartbeat data belongs directly in the worker registry table `execution_workers` under column `last_heartbeat_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp()`.  
   *Reasoning*: In Milestone 10, cluster node heartbeats are tracked directly in `cluster_nodes.last_heartbeat_at`. A separate `grid_worker_heartbeats` table would introduce unbounded table growth, unnecessary transaction contention, and high-frequency insert/delete garbage collection cycles. Tracking liveness directly on the worker registry record provides a single source of truth.
3. **Scope of Flyway V13 Migration vs. Operational Services**:
   - **Migration Scope**: Flyway migration `V13__milestone_11_distributed_execution_grid.sql` will create all four tables (`execution_workers`, `execution_worker_capabilities`, `execution_dispatch_queue`, `execution_worker_assignments`) atomically. This ensures database schema coherence and avoids fragmented migrations.
   - **Operational Scope**: In Phase 11B, only `execution_workers` and `execution_worker_capabilities` entities, repositories, and services will be implemented and activated. Operational logic for `execution_dispatch_queue` (lock-free `SKIP LOCKED` claiming) and `execution_worker_assignments` (claim fencing and historical attempts) is strictly deferred to Phase 11C.
4. **Existing Ownership & Fencing Columns in `executions`**:
   The `executions` and `suite_executions` tables **already contain** authoritative ownership and fencing columns introduced in `V5` and `V12`:
   - `claimed_by_worker VARCHAR(128)`
   - `claim_expires_at TIMESTAMP WITH TIME ZONE`
   - `claim_generation BIGINT NOT NULL DEFAULT 1`  
   Flyway V13 **must not** add duplicate or conflicting columns to `executions`. The single source of truth for execution ownership remains `executions(claimed_by_worker, claim_expires_at, claim_generation)`.
5. **Decoupling from Milestone 10 `cluster_nodes`**:
   - `cluster_nodes`: Tracks Control Plane backend nodes (Tomcat instances coordinating HTTP routing, scheduling, and distributed locks).
   - `execution_workers`: Tracks independent execution worker daemons (`openautomate-worker.jar`) executing automated browser workloads.
   - The two registries remain completely decoupled.
6. **Data Types & Session Token Columns in `execution_workers`**:
   To securely support session token verification in PostgreSQL without storing raw tokens, `execution_workers` includes:
   - `session_token_hash VARCHAR(64) NULL` (SHA-256 hex digest)
   - `session_token_expires_at TIMESTAMP WITH TIME ZONE NULL`

---

## 2. Section 1.2: Phase 11A Bootstrap Authentication Verification

### 2.1 Code Inspection Summary
- `GridBootstrapTokenValidator`: Validates candidate token against `openautomate.grid.bootstrap-token` using SHA-256 message digests and `MessageDigest.isEqual` (constant-time verification).
- `GridBootstrapAuthenticationFilter`: Intercepts requests to `/api/v1/grid/**` presenting `Bearer owk_` tokens. Correctly responds with `401 Unauthorized` + `WWW-Authenticate` header or `403 Forbidden` when grid is disabled.
- `SecurityConfig`: Configured with CSRF exemption for machine worker API clients bearing `owk_` tokens; secures `/api/v1/grid/**` endpoints for `ROLE_GRID_WORKER`.
- Handshake Endpoints (`GET /api/v1/grid/handshake` and `POST /api/v1/grid/workers/validate-bootstrap`): Successfully return protocol status, version, and authenticated worker ID.

### 2.2 Live End-to-End Test Execution Evidence
To verify live HTTP socket communication against a running Control Plane (resolving the limitation of MockMvc and mock HTTP servers), a new integration test suite was added and executed:  
[`backend/src/test/java/com/openautomate/controller/GridWorkerHandshakeEndToEndIntegrationTest.java`](file:///Users/shivam/Desktop/open-automate/backend/src/test/java/com/openautomate/controller/GridWorkerHandshakeEndToEndIntegrationTest.java).

**Execution Results** (`mvn test -Dtest=GridWorkerHandshakeEndToEndIntegrationTest`):
```
[INFO] Running com.openautomate.controller.GridWorkerHandshakeEndToEndIntegrationTest
2026-10-31 21:08:07.873 INFO  [main] o.s.b.w.e.t.TomcatWebServer - Tomcat started on port 54929 (http) with context path '/'
2026-10-31 21:08:08.702 WARN  [http-nio-auto-1-exec-1] c.o.s.g.GridBootstrapTokenValidator - Rejected worker authentication attempt: Distributed Grid subsystem is disabled.
2026-10-31 21:08:08.797 WARN  [http-nio-auto-1-exec-2] c.o.s.g.GridBootstrapTokenValidator - Worker bootstrap token validation failed (digest mismatch).
2026-10-31 21:08:08.825 INFO  [http-nio-auto-1-exec-3] c.o.s.g.GridBootstrapTokenValidator - Worker 'worker-e2e-node-02' successfully authenticated via bootstrap credential.
2026-10-31 21:08:08.919 INFO  [http-nio-auto-1-exec-4] c.o.s.g.GridBootstrapTokenValidator - Worker 'worker-e2e-node-01' successfully authenticated via bootstrap credential.
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 12.77 s -- in com.openautomate.controller.GridWorkerHandshakeEndToEndIntegrationTest
[INFO] BUILD SUCCESS
```
All 5 live socket scenarios passed:
1. `GET /api/v1/grid/handshake` with valid token returns `200 OK` and valid JSON payload.
2. `POST /api/v1/grid/workers/validate-bootstrap` with valid token returns `200 OK`.
3. Candidate with wrong digest returns `401 Unauthorized` with `WWW-Authenticate` header.
4. Request missing Authorization header returns `401 Unauthorized`.
5. Request when grid subsystem is disabled returns `403 Forbidden`.

The Phase 11A foundation is verified sound and ready for Phase 11B.

---

## 3. Section 1.3: Definition of the Bootstrap-to-Session Transition

The transition contract between bootstrap authentication and worker session authentication is defined as follows:

1. **How a worker receives its bootstrap credential**:
   - The bootstrap token (`owk_boot_...`) is provisioned by the platform administrator via environment variable (`OPENAUTOMATE_WORKER_BOOTSTRAP_TOKEN`), configuration file (`worker.properties`), or systemd environment.
2. **Whether the bootstrap credential is reusable or single-use**:
   - The bootstrap token is a **reusable shared secret across workers** in a trusted fleet deployment, managed by the Control Plane configuration (`openautomate.grid.bootstrap-token`). It is **strictly limited in scope**: it authorizes ONLY `GET /api/v1/grid/handshake`, `POST /api/v1/grid/workers/validate-bootstrap`, and `POST /api/v1/grid/workers/register`. It cannot poll for tasks, post heartbeats, or update execution results.
3. **How the worker presents the bootstrap credential during registration**:
   - The worker sends an HTTP `POST /api/v1/grid/workers/register` request bearing:
     `Authorization: Bearer owk_boot_<secret>`
     `X-Worker-Id: <workerId>`
     Payload: Worker system metadata, concurrency limits, and detected browser capabilities.
4. **How the Control Plane establishes the worker's identity**:
   - The Control Plane validates the bootstrap token.
   - It extracts `workerId` from the registration payload (validating it matches safe identifier constraints `[a-zA-Z0-9_-]{1,64}`).
   - It generates or accepts `workerIncarnationId` (UUIDv4) uniquely identifying this process instance.
   - The authoritative composite worker identity is `(worker_id, worker_incarnation_id)`.
5. **How the Control Plane issues a session token (`owk_sess_...`)**:
   - Upon successful registration, the Control Plane generates a cryptographically secure random session token:
     `owk_sess_<keyId:12>_<secret:43>` (56 random URL-safe characters, 256 bits of entropy).
   - The Control Plane computes the SHA-256 digest of the token and stores `session_token_hash` and `session_token_expires_at` in `execution_workers`.
   - The raw session token is returned once in the `201 Created` registration response body (`{"sessionToken": "owk_sess_..."}`).
6. **Whether the bootstrap credential is revoked after successful registration**:
   - The bootstrap credential is **not revoked** (it remains active for subsequent worker registrations or restarts). However, the newly registered worker **discards its bootstrap token from memory** for operational traffic and uses **only** its issued session token for all subsequent interactions (`heartbeat`, `assignments/poll`, `assignments/{id}/progress`, `assignments/{id}/complete`, `deregister`).
7. **How the worker stores its session token securely**:
   - The worker stores the session token strictly in an in-memory variable (`volatile String sessionToken` or ephemeral `char[]`), never written to disk, never logged in log files, and never exposed in `toString()` methods.
8. **How session-token renewal or refresh works**:
   - Every successful 5-second heartbeat automatically extends `session_token_expires_at = clock_timestamp() + 30 seconds`.
   - If a worker misses 3 consecutive heartbeats (15 seconds), it is marked `OFFLINE`. If it misses heartbeats for 30 seconds, its session token expires.
9. **How logout, revocation, expiry, and worker restart are handled**:
   - **Controlled Shutdown**: The worker calls `POST /api/v1/grid/workers/{workerId}/deregister` using its session token. The Control Plane sets `status = 'TERMINATED'`, records `terminated_at`, and clears `session_token_hash`.
   - **Administrative Drain**: An administrator calls `POST /api/v1/admin/grid/workers/{workerId}/drain`. Control Plane sets `status = 'DRAINING'`.
   - **Crash / Stale Token**: If a worker crashes and restarts, any subsequent call using the stale session token receives `401 Unauthorized` with error `Worker session expired or terminated`. The worker client detects `401` on session endpoints and triggers clean re-registration with its bootstrap token.
10. **How a new worker incarnation is distinguished from an earlier process**:
    - Every worker process startup creates a new `workerIncarnationId = UUID.randomUUID().toString()`.
    - If a worker with identity `workerId` registers with a new incarnation, the Control Plane marks all previous incarnations of `workerId` with `status = 'TERMINATED'`, sets `terminated_at = clock_timestamp()`, and immediately invalidates their session tokens.
    - An old incarnation process is permanently fenced: any request bearing the old incarnation ID or session token is rejected with `401 Unauthorized`.

---

## 4. Reconciliation Conclusion & Implementation Plan

With the pre-implementation reconciliation complete and verified:
1. **Flyway Migration**: Create `V13__milestone_11_distributed_execution_grid.sql` defining:
   - `execution_workers` (with `session_token_hash` and `session_token_expires_at`)
   - `execution_worker_capabilities`
   - `execution_dispatch_queue`
   - `execution_worker_assignments`
2. **Backend Entity & Repository Layer**:
   - `ExecutionWorkerEntity`, `WorkerCapabilityEntity`, `ExecutionWorkerJpaRepository`, `WorkerCapabilityJpaRepository`.
3. **Session Authentication Filter & Validator**:
   - Unified `GridWorkerAuthenticationFilter` handling both `owk_boot_` (registration/handshake only) and `owk_sess_` (session validation against `execution_workers`).
4. **Service & Controller Layer**:
   - `WorkerRegistryService` implementing registration, session generation, heartbeat updates, capability persistence, and deregistration.
   - `GridWorkerController` implementing:
     - `POST /api/v1/grid/workers/register`
     - `POST /api/v1/grid/workers/{workerId}/heartbeat`
     - `POST /api/v1/grid/workers/{workerId}/deregister`
     - `GET /api/v1/admin/grid/workers`
5. **Standalone Worker Daemon Enhancement**:
   - Implement dynamic capability detection in `WorkerCapabilityDetector` (detecting OS, CPU, memory, Chromium, Firefox, WebKit).
   - Enhance `WorkerControlPlaneClient` and `WorkerLifecycleManager` to execute the full lifecycle:
     Handshake -> Registration -> Capability Submission -> Scheduled Heartbeat -> Graceful Shutdown.

