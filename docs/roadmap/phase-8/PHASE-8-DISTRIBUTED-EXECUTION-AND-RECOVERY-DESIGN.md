# OpenAutomate — Phase 8 Distributed Execution and Recovery Design

**Milestone:** Phase 8 — Data Provider Full Integration Testing  
**Document Type:** Distributed Architecture & Fault-Tolerance Specification  
**Status:** CANONICAL SPECIFICATION (RECONCILED)  
**Scope:** Defines the distributed dispatch of Data Provider iterations across the OpenAutomate Worker Grid, PostgreSQL durable queue authority, HTTP worker polling via `FOR UPDATE SKIP LOCKED`, lease heartbeating, optimistic fencing via `claim_generation`, and fault recovery.

---

## 1. Architectural Topology & Authority Model

In OpenAutomate, the distributed execution model adheres strictly to the canonical Phase 6 and Phase 11 architecture:

- **PostgreSQL is the Sole Durable Dispatch Authority**:
  All execution tasks and iteration assignments are staged in the `execution_dispatch_queue` and `execution_worker_assignments` tables.
- **HTTP Worker Polling via `FOR UPDATE SKIP LOCKED`**:
  Stateless, long-running Worker daemons poll for tasks via authenticated HTTP requests (`POST /api/v1/grid/workers/{workerId}/assignments/poll`). Claims are acquired atomically using PostgreSQL `SELECT ... FOR UPDATE SKIP LOCKED`.
- **Durable Lease & Generation-Based Fencing**:
  Lease acquisition and renewals occur via periodic HTTP heartbeats (`POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/heartbeat`). Stale workers are fenced out deterministically using atomic `claim_generation` counters.
- **RabbitMQ Responsibility**:
  RabbitMQ serves strictly as the transactional outbox relay, asynchronous lifecycle-event broadcaster (`execution.lifecycle`), and cluster drain coordinator. **RabbitMQ is NOT an iteration task queue**, and workers do NOT consume execution assignments directly from AMQP brokers.
- **Redis Separation of Concerns**:
  - `Redis Cache` (Port 6379): Read-through caching for project configurations, user roles, and static definitions.
  - `Redis State` (Port 6380): Distributed mutex locks (`redisLockService`) and volatile node incarnation registries.

```
       ┌──────────────────────────────────────────────────────────────────┐
       │                     Control Plane (Backend)                      │
       │                                                                  │
       │  1. Expand Data Provider -> N Iterations                         │
       │  2. Create Immutable Dataset Snapshot in PostgreSQL             │
       │  3. Insert N Rows into execution_dispatch_queue (Status: QUEUED) │
       │  4. Emit Outbox Lifecycle Event to RabbitMQ (Non-blocking)       │
       └───────────────────────────────┬──────────────────────────────────┘
                                       │
                HTTP Polling (SELECT ... FOR UPDATE SKIP LOCKED)
                                       │
                 ┌─────────────────────┴─────────────────────┐
                 ▼                                           ▼
       ┌───────────────────┐                       ┌───────────────────┐
       │   Worker Node 1   │                       │   Worker Node 2   │
       │ (Daemon Process)  │                       │ (Daemon Process)  │
       │                   │                       │                   │
       │ - Polls & Claims  │                       │ - Polls & Claims  │
       │ - Fresh Context   │                       │ - Fresh Context   │
       │ - Heartbeats (5s) │                       │ - Heartbeats (5s) │
       │ - Runs Steps      │                       │ - Runs Steps      │
       │ - Streams Results │                       │ - Streams Results │
       └─────────┬─────────┘                       └─────────┬─────────┘
                 │                                           │
                 └─────────────────────┬─────────────────────┘
                                       │
                 HTTP Telemetry & Artifact Streaming (REST API)
                                       │
                                       ▼
       ┌──────────────────────────────────────────────────────────────────┐
       │                Control Plane Ingestion & State Guard             │
       │                                                                  │
       │  - Step Results Ingestion: Key = (execId, claimGen, iter, step)  │
       │  - Fencing Guard: Rejects stale claims (request.gen < current)   │
       │  - Failure Policy Guard: STOP_ON_FAILURE stops further claims    │
       │  - Parent Rollup: Aggregates terminal outcome when all complete  │
       └──────────────────────────────────────────────────────────────────┘
```

---

## 2. Iteration Assignment & HTTP Polling Lifecycle

### 2.1 Assignment Packaging (`ExecutionAssignmentPackage`)

When dispatching iteration $k$ of a test case:
1. Control Plane generates a unique `assignmentId` (`UUID`).
2. Constructs `ExecutionAssignmentPackage`:
   - `assignmentId`: Unique identifier for the dispatch task.
   - `executionId`: Root execution identifier.
   - `suiteExecutionId`: Parent suite identifier (if part of a suite run; `null` for standalone test runs).
   - `dataIterationIndex`: 1-based index $k$ ($1 \le k \le N$).
   - `totalIterations`: Total iterations $N$.
   - `iterationVariables`: Mapped key-value dictionary for row $k$.
   - `iterationDataSummary`: Pre-masked JSON summary of row variables.
   - `artifactUploadToken`: Cryptographic HMAC token authorizing worker artifact uploads for this iteration.
   - `testCase`: Serialized test steps with sensitive parameter flags.
   - `testObjects`: Object repository definitions for locator resolution.
   - `executionConfiguration`: Browser engine, channel, headless mode, timeouts, trace mode.

### 2.2 Atomic Claim via `FOR UPDATE SKIP LOCKED`

Workers run as standalone daemon services. Each worker periodically polls the Control Plane:

```http
POST /api/v1/grid/workers/{workerId}/assignments/poll HTTP/1.1
Content-Type: application/json
Authorization: Bearer <worker-token>

{
  "workerIncarnationId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "supportedEngines": ["CHROMIUM", "FIREFOX"],
  "labels": ["linux", "high-cpu"]
}
```

On the Control Plane, `ExecutionDispatchService` queries `execution_dispatch_queue`:
```sql
SELECT q.* 
FROM execution_dispatch_queue q
JOIN execution_worker_assignments a ON a.id = q.assignment_id
WHERE q.status = 'QUEUED'
  AND q.browser_engine IN (:supportedEngines)
ORDER BY q.priority DESC, q.created_at ASC
LIMIT 1
FOR UPDATE SKIP LOCKED;
```

Upon acquiring the row lock:
1. `execution_dispatch_queue.status` is set to `CLAIMED`.
2. `execution_worker_assignments` is updated with `claimed_by_worker = :workerId`, `worker_incarnation_id = :incarnationId`, `claim_generation = 1`, and `claim_expires_at = clock_timestamp() + interval '30 seconds'`.
3. The `ExecutionAssignmentPackage` payload is returned in `WorkerAssignmentPollResponseDto` to the worker.

---

## 3. Worker Lifecycle & In-Process Browser Isolation

### 3.1 Long-Running Worker Daemon Architecture
Workers are **persistent OS daemons** managing a pool of Playwright driver instances. **A new OS process is NOT spawned per iteration**.

### 3.2 Per-Iteration In-Process Browser Isolation
For each claimed iteration:
1. The worker acquires or reuses the local Playwright `Browser` process matching the requested engine.
2. The worker creates a **completely fresh, isolated `BrowserContext` and `Page`**:
   ```java
   BrowserContext context = browser.newContext(contextOptions);
   Page page = context.newPage();
   ```
3. Zero cookies, session storage, local storage, HTTP caches, or permissions persist from previous iterations.
4. Upon iteration completion (success, failure, or cancellation), `page.close()` and `context.close()` are executed in a deterministic `finally` block before acknowledging completion.

---

## 4. Lease Maintenance, Heartbeats & Fencing

### 4.1 Periodic Lease Renewal
While executing an iteration, the worker thread emits heartbeats every 5 seconds:

```http
POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/heartbeat HTTP/1.1
Content-Type: application/json

{
  "workerIncarnationId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "claimGeneration": 1
}
```

The Control Plane verifies:
1. `assignment.claimed_by_worker == workerId`
2. `assignment.worker_incarnation_id == workerIncarnationId`
3. `assignment.claim_generation == request.claimGeneration`

If valid, `claim_expires_at` is extended by 30 seconds. The response returns:
```json
{
  "renewed": true,
  "newLeaseExpiresAt": "2026-11-20T11:45:30.000Z",
  "cancellationRequested": false,
  "fenced": false,
  "currentGeneration": 1
}
```

### 4.2 Stale Worker Fencing Guard
If a worker stalls (GC pause, VM suspension, or network cut) for $> 30\text{ seconds}$:
1. The Control Plane `GridRecoveryService` detects that `claim_expires_at < clock_timestamp()`.
2. The Control Plane reclaims the assignment, incrementing `claim_generation = claim_generation + 1`.
3. If the stale worker revives and sends a heartbeat or step result with the old `claim_generation`:
   - Control Plane detects `request.claimGeneration < assignment.claimGeneration`.
   - Rejects the request with HTTP 409 Conflict (`fenced: true`).
   - The worker immediately halts execution, terminates its browser context, and releases local resources.

---

## 5. Distributed Failure Policy Semantics (STOP_ON_FAILURE Race Resolution)

When multiple iterations $1 \dots N$ are sharded across workers under `STOP_ON_FAILURE`:

### 5.1 The Concurrent Execution Race
Suppose Iterations 1, 2, and 3 are executing concurrently on Workers $W_1, W_2, W_3$. At $t = 10\text{s}$, Iteration 1 fails.

```
Time   Worker 1 (Iter 1)         Control Plane                  Worker 2 (Iter 2)
 |
10.0s  Step 4 Fails! ---------> POST /assignments/.../complete
                                  (Status: FAILED)
10.0s                             │
                                  ├─ 1. Authoritative DB Commit (Row Lock)
                                  ├─ 2. Parent Status -> FAILED
                                  ├─ 3. Unclaimed Iterations 4..N -> SKIPPED
                                  └─ 4. Set cancellation_requested = true
                                        on in-flight assignments (Iter 2 & 3)
10.1s                                                           Heartbeat Polled
                                <-----------------------------  Response: cancellationRequested=true
10.2s                                                           │
                                                                ├─ Abort active step
                                                                ├─ Close BrowserContext
                                                                └─ Submit Status: CANCELLED
```

### 5.2 Canonical 10-Point Resolution Contract
1. **Authoritative Failure Commit**: The first reported iteration failure acquires a pessimistic row lock on the parent `executions` row and updates its status to `FAILED`.
2. **Stopping New Dispatches**: All unclaimed iteration records in `execution_dispatch_queue` (`status = 'QUEUED'`) are atomically updated to `status = 'SKIPPED'`.
3. **Unclaimed Iteration Persistence**: Unclaimed iterations are persisted as `SKIPPED` in `step_execution_results` with 0 duration and no worker assignment.
4. **Already Leased Iteration Notification**: For iterations already leased by workers, the Control Plane sets `cancellation_requested = true` in `execution_worker_assignments`.
5. **Worker Cancellation Check**: In-flight workers receive `cancellationRequested: true` on their next 5-second heartbeat or pre-step handshake.
6. **In-Flight Iteration Abort**: Workers receiving `cancellationRequested: true` immediately interrupt the current step, close the browser context, and report `CANCELLED`.
7. **Handling Late Results**: If a concurrent worker ($W_2$) successfully finishes its iteration at $t=10.05\text{s}$ before receiving the cancellation notice, its result is recorded as `PASSED` for Iteration 2. However, the parent execution remains `FAILED` due to Iteration 1.
8. **Stale Worker Fencing**: Any worker whose lease expired before submitting results is rejected with HTTP 409 `WORKER_FENCED_OUT` via `claim_generation` check.
9. **Simultaneous Failure Reports**: If $W_1$ and $W_2$ fail simultaneously, the first committed transaction sets the parent execution's primary failure message. The second failure updates Iteration 2 to `FAILED` without corrupting the parent execution's primary diagnostic.
10. **Parent Aggregation Commitment**: Once the parent execution is committed to `FAILED`, no subsequent worker report can overturn the terminal failure state.

---

## 6. Telemetry & Artifact Streaming

### 6.1 Progress Telemetry Ingestion
As steps complete, workers post telemetry to `POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/steps/{stepIndex}`:
- Persisted to `step_execution_results` using the unique constraint:
  `uq_step_results_event_identity (execution_id, claim_generation, data_iteration_index, step_index)`

### 6.2 Artifact Uploads
Workers stream screenshots and traces via `POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts`:
- Authorized using `artifactUploadToken`.
- Tagged with `data_iteration_index` and stored under `/artifacts/<projectId>/<executionId>/iter-<dataIterationIndex>/<filename>`.
