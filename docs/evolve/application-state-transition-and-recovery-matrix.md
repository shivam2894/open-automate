# OpenAutomate — Application State Transition and Recovery Matrix
## Unified Entity Lifecycles, Concurrency Fencing, Lock Ordering & Crash Reconciliation (Revision 3.4)

> **Document Version**: 3.4.0 (Authoritative Technical Specification)  
> **Status**: APPROVED TECHNICAL SPECIFICATION (STRICT DESIGN-ONLY — PENDING IMPLEMENTATION AUTHORIZATION)  
> **Scope**: Canonical Entity State Machines across 10 Core Tables, PostgreSQL Row-Lock Ordering Verification, Monotonic Fencing Generations, Decoupled Transactional Outbox Publication, Exactly-Once Quota Releases & Crash Recovery Protocols  
> **Author**: OpenAutomate Core Architecture Group  
> **Date**: November 2026  

---

## 1. Global Architectural Invariants & Lock Acquisition Ordering

To eliminate database deadlocks across high-concurrency test executions, worker heartbeats, suite orchestrations, and administrative cancellations, all PostgreSQL transactions touching multiple entities **MUST acquire row locks in this exact global order**:

```
1. users (id ASC)
2. projects (id ASC)
3. project_concurrency_quotas (project_id ASC)
4. test_suites (id ASC)
5. suite_executions (id ASC)
6. executions (id ASC)
7. execution_worker_assignments (id ASC)
8. concurrency_reservations (id ASC)
9. execution_workers (worker_id ASC)
10. scheduler_leases (name ASC)
```

> [!CRITICAL]
> Under no circumstances may a transaction acquire a lock on `test_suites` after acquiring a lock on `executions`, or lock `projects` after `concurrency_reservations`. Any transaction violating this strict ascending order will be rejected at the repository architecture layer.

---

## 2. Canonical Entity-to-Table Mapping Reference

To eliminate naming divergence across all architecture documents, Revision 3.4 defines the canonical mappings:

| Domain Entity Concept | Canonical PostgreSQL Table Name | Subsystem Responsibility |
| :--- | :--- | :--- |
| **Execution** | `executions` | Individual and suite child test case execution state. |
| **Step Execution Result** | `step_execution_results` | 5-state test step lifecycle results and diagnostics. |
| **Worker Assignment** | `execution_worker_assignments` | Task dispatch assignment binding and acknowledgement. |
| **Suite Execution** | `suite_executions` | Test suite orchestration lifecycle and aggregate counters. |
| **Suite Test Case Link** | `suite_test_case_executions` | Ordered link connecting a suite execution to child executions. |
| **Execution Worker** | `execution_workers` | Live and drained worker daemon registry. |
| **Scheduler Lease** | `scheduler_leases` | Clustered scheduler leader election leases. |
| **Concurrency Reservation**| `concurrency_reservations` | Authoritative slot capacity ledger and release tracking. |
| **Infrastructure Incident** | `infrastructure_incidents` | Durable Alertmanager incidents and remediation workflows. |
| **DLQ Archive Record** | `dlq_archive_records` | Encrypted dead-letter message payloads and replay state. |

---

## 3. Comprehensive State Transition Specifications (10 Entities)

### 3.1 Entity 1: Test Execution (`executions`)
Tracks the lifecycle of an individual test case run (standalone or as part of a suite).

| Current State | Target State | Permitted Actor | Preconditions | PostgreSQL Transaction & Locks | Generation / Fencing Check | Outbox Event Published | Quota Impact | Retry & Failure Policy |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **`QUEUED`** | **`DISPATCHED`** | Dispatcher Service | Concurrency slot reserved; assignment created | Lock `executions`, `execution_worker_assignments` row `FOR UPDATE` | Assert current state is `QUEUED` | `TEST_DISPATCHED` | Quota already held (`RESERVED`) | Outbox decoupled: If AMQP broker fails, execution remains `QUEUED` in PostgreSQL and outbox retries. Execution is NEVER rolled back. |
| **`DISPATCHED`** | **`RUNNING`** | Worker Daemon via CP | Worker claims assignment & initializes Playwright context | Lock `executions`, `concurrency_reservations` `FOR UPDATE` | `claim_generation == worker.claim_generation` | `TEST_STARTED` | Transition quota from `RESERVED` to `ACTIVE` | If worker crashes before claiming, timeout sweeper re-queues. |
| **`RUNNING`** | **`COMPLETED`** | Worker Daemon via CP | All steps finished successfully; artifacts uploaded | Lock `executions`, `concurrency_reservations`, `project_concurrency_quotas` `FOR UPDATE` | `claim_generation` match | `TEST_COMPLETED` | Release quota reservation (`RELEASED`) | Terminal state. Idempotent on duplicate delivery. |
| **`RUNNING`** | **`FAILED`** | Worker Daemon via CP | Step assertion failed, Playwright timeout, or unhandled exception | Lock `executions`, `concurrency_reservations`, `project_concurrency_quotas` `FOR UPDATE` | `claim_generation` match | `TEST_FAILED` | Release quota reservation (`RELEASED`) | Terminal state. If suite policy is `STOP_ON_FAILURE`, aborts suite. |
| **`RUNNING`** | **`CANCELLATION_REQUESTED`** | User / DEV_ADMIN | User clicks Cancel Suite/Test | Lock `executions` row `FOR UPDATE` | `cancellation_requested_at IS NULL` | `TEST_CANCELLATION_DISPATCHED` | Quota held until worker acknowledges | Emits AMQP cancellation to dedicated queue. |
| **`CANCELLATION_REQUESTED`** | **`CANCELLED`** | Worker Daemon / CP Sweeper | Worker confirms BrowserContext closed OR sweep timeout (30s) | Lock `executions`, `concurrency_reservations`, `project_concurrency_quotas` `FOR UPDATE` | Assert state == `CANCELLATION_REQUESTED` | `TEST_CANCELLED` | Release quota reservation (`RELEASED`) | Terminal state. Force-terminates worker process via Host Agent if unresponsive. |
| **`RUNNING`** | **`ERROR`** | Sweeper / CP Heartbeat | Worker process crashed or lost connection (> 30s) | Lock `executions`, `execution_workers`, `concurrency_reservations` `FOR UPDATE` | `heartbeat_timestamp < NOW() - INTERVAL '30s'` | `TEST_ABORTED_WORKER_LOST` | Release quota reservation (`RELEASED`) | In-flight step marked `OUTCOME_UNKNOWN`. Sweeper increments failure metric. |

---

### 3.2 Entity 2: Test Step Result (`step_execution_results`)
Preserves the authoritative **6-state step lifecycle** to guarantee crash-safe idempotency (`SKIPPED` for steps bypassed after failure; `OUTCOME_UNKNOWN` for crash during in-flight non-idempotent action).

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> STARTED : Worker initiates Playwright action
    PENDING --> SKIPPED : Prior step failed under abort policy
    STARTED --> COMPLETED : DOM assertion / action confirmed
    STARTED --> FAILED : Timeout / Element not found / Assertion mismatch
    STARTED --> OUTCOME_UNKNOWN : Worker crash / Network loss during in-flight action
    COMPLETED --> [*]
    FAILED --> [*]
    SKIPPED --> [*]
    OUTCOME_UNKNOWN --> [*]
```

| Step State | Description | Retry Safety & Reconciliation Policy |
| :--- | :--- | :--- |
| **`PENDING`** | Step is scheduled but Playwright has not yet evaluated the locator. | **Fully Safe to Retry**: If worker crashes, re-dispatching can safely execute this step. |
| **`STARTED`** | Worker has transmitted the CDP/Playwright command (`click`, `fill`, `goto`), but the browser has not returned completion. | **Non-Idempotent Hazard**: If worker crashes here, external state (e.g. form submission, payment gateway) may have mutated. Never auto-retry without explicit user policy. |
| **`COMPLETED`** | Browser confirmed DOM action executed and assertions passed. | **Idempotent**: Result is recorded in PostgreSQL. Redelivered messages must not repeat action. |
| **`FAILED`** | Browser returned failure, locator timed out, or assertion evaluated false. | **Terminal Failure**: Triggers failure screenshots and traces if configured. |
| **`SKIPPED`** | Step bypassed because an earlier step failed under continue/stop policy. | **Terminal Skip**: Step recorded with 0 duration for complete reporting. |
| **`OUTCOME_UNKNOWN`** | Assigned worker crashed while step was `STARTED`. | **Reconciliation Barrier**: Terminal step state. The Control Plane flags the step as `OUTCOME_UNKNOWN` and marks the execution as `ERROR` (`WORKER_CRASH_OUTCOME_UNKNOWN`). |

---

### 3.3 Entity 3: Worker Assignment (`execution_worker_assignments`)
Binds an execution to a specific worker daemon and concurrency slot.

| Current State | Target State | Permitted Actor | Preconditions & Locks | Fencing Check | Quota / Slot Action |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **`PENDING`** | **`CLAIMED`** | Worker Daemon | Lock `execution_worker_assignments` row `FOR UPDATE` | `assignment_id` matches message; worker is `ONLINE` | Increment worker active slot count in PostgreSQL |
| **`CLAIMED`** | **`EXECUTING`** | Worker Daemon | Lock `execution_worker_assignments` row `FOR UPDATE` | `worker_incarnation_id` matches active container | Active execution confirmed |
| **`EXECUTING`** | **`COMPLETED`** | Worker Daemon | Lock `execution_worker_assignments`, `concurrency_reservations`, `project_concurrency_quotas` `FOR UPDATE` | Generation matches | Decrement worker active slot count; release quota |
| **`EXECUTING`** | **`ABORTED`** | Control Plane Sweeper | Worker heartbeat expired (>30s) or worker disconnected | Lock `execution_worker_assignments`, `execution_workers`, `concurrency_reservations` `FOR UPDATE` | Incarnation fenced; decrement worker active slots; release quota |

---

### 3.4 Entity 4: Test Suite Execution (`suite_executions`)
Coordinates multi-test case execution (Sequential, Parallel, Shared-Session).

| Current State | Target State | Permitted Actor | Conditions & Locks | Outbox Event | Quota Action |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **`PENDING`** | **`RUNNING`** | Suite Orchestration Service | Lock `suite_executions` `FOR UPDATE` | `SUITE_STARTED` | Reserve suite-level capacity quota |
| **`RUNNING`** | **`COMPLETED`** | Suite Orchestration Service | All child cases reached terminal state (`COMPLETED`/`FAILED`) | `SUITE_COMPLETED` | Release all remaining suite reservations |
| **`RUNNING`** | **`FAILED`** | Suite Orchestration Service | Child case failed with policy `STOP_ON_FAILURE` | `SUITE_FAILED` | Cancel all pending child cases; release quota |
| **`RUNNING`** | **`CANCELLING`** | User / DEV_ADMIN | User initiates Cancel Suite | `SUITE_CANCELLATION_INITIATED` | Broadcast cancel to all active child assignments |
| **`CANCELLING`** | **`CANCELLED`** | Suite Orchestration Sweeper | All child cases reached `CANCELLED` or timed out | `SUITE_CANCELLED` | Release all held quotas |

---

### 3.5 Entity 5: Suite Test Case Link (`suite_test_case_executions`)
Links individual test cases within a suite execution.
- States: `QUEUED` -> `DISPATCHED` -> `RUNNING` -> `COMPLETED` / `FAILED` / `SKIPPED` / `CANCELLED`.
- `SKIPPED` occurs when a prior test case fails under `STOP_ON_FAILURE` or suite cancellation is triggered before case start.

---

### 3.6 Entity 6: Execution Worker (`execution_workers`)
Tracks registered browser worker daemons (`openautomate-worker-chromium-01`, etc.).

| Current State | Target State | Permitted Actor | Preconditions & Locks | Action & Telemetry |
| :--- | :--- | :--- | :--- | :--- |
| **`OFFLINE`** | **`ONLINE`** | Worker Daemon Registration | Lock `execution_workers` `FOR UPDATE`. Assert `worker_incarnation_id` is fresh | Reset active slots to 0; record browser capability matrix |
| **`ONLINE`** | **`ONLINE`** | Worker Daemon Heartbeat | Update `last_heartbeat_at = clock_timestamp()`, `active_execution_count` | Heartbeat timestamp refreshed; metric emitted |
| **`ONLINE`** | **`DRAINING`** | DEV_ADMIN via Admin API | Lock `execution_workers` `FOR UPDATE` | Stop dispatching new assignments; finish active runs |
| **`ONLINE`** / **`DRAINING`** | **`UNRESPONSIVE`** | CP Heartbeat Sweeper | `NOW() - last_heartbeat_at > 30s` | Mark active assignments `ABORTED`; fence worker incarnation |
| **`UNRESPONSIVE`** | **`OFFLINE`** | CP Sweeper / Host Agent | Timeout > 60s or Host Agent confirms container dead | Quota released; alert triggered to Alertmanager |

---

### 3.7 Entity 7: Scheduler Leader Lease (`scheduler_leases`)
Coordinates active leader election across Control Plane cluster nodes.
- States: `HELD` -> `RENEWED` -> `EXPIRED` -> `ACQUIRED`.
- Lock ordering: Acquired via PostgreSQL advisory lock `pg_try_advisory_lock(987654321)` or heartbeat update on `scheduler_leases` row with `lease_expiration > clock_timestamp()`.
- Lease duration: 10 seconds; renewal heartbeat every 3 seconds.

---

### 3.8 Entity 8: Concurrency Quota Reservation (`concurrency_reservations`)
Authoritative ledger tracking active slot capacity per project and suite.

```sql
CREATE TABLE concurrency_reservations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    suite_execution_id VARCHAR(64) REFERENCES suite_executions(id) ON DELETE CASCADE,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    worker_assignment_id VARCHAR(64) REFERENCES execution_worker_assignments(id) ON DELETE SET NULL,
    status VARCHAR(32) NOT NULL CHECK (status IN ('RESERVED', 'ACTIVE', 'RELEASED')),
    claim_generation BIGINT NOT NULL DEFAULT 1,
    worker_incarnation VARCHAR(128),
    release_reason VARCHAR(64) CHECK (release_reason IN ('EXECUTION_COMPLETED', 'EXECUTION_FAILED', 'EXECUTION_CANCELLED', 'WORKER_CRASHED', 'ASSIGNMENT_TIMEOUT', 'OPERATOR_OVERRIDE')),
    allocated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    activated_at TIMESTAMPTZ,
    released_at TIMESTAMPTZ,
    CONSTRAINT uq_reservation_execution UNIQUE (execution_id)
);
```

#### Exactly-Once Release Invariant:
A reservation is transitioned to `RELEASED` in the SAME transaction that records the execution terminal state:
```sql
SELECT * FROM project_concurrency_quotas WHERE project_id = :projectId FOR UPDATE;

UPDATE concurrency_reservations 
SET status = 'RELEASED', 
    released_at = clock_timestamp(),
    release_reason = :releaseReason
WHERE execution_id = :executionId AND status = 'ACTIVE';

IF FOUND THEN
    UPDATE project_concurrency_quotas
    SET allocated_executions = allocated_executions - 1,
        updated_at = clock_timestamp()
    WHERE project_id = :projectId;
END IF;
```
If the query updates 1 row, capacity counter is decremented directly without defensive clamping (`allocated_executions - 1`). If 0 rows updated (already released), no decrement occurs. This prevents double-release counter corruption.

---

### 3.9 Entity 9: Infrastructure Incident (`infrastructure_incidents`)
Tracks automated alerting and operational health issues (RMQ alarms, Redis memory, disk thresholds).
- States: `OPEN` -> `INVESTIGATING` -> `MITIGATED` -> `RESOLVED`.
- Permitted actor: Alertmanager webhook (`OPEN`), DEV_ADMIN (`INVESTIGATING`, `RESOLVED`).

---

### 3.10 Entity 10: DLQ Archive Record (`dlq_archive_records`)
Tracks dead-lettered AMQP execution payloads.
- States: `DEAD_LETTERED` -> `ARCHIVED` -> `REPLAY_PENDING` -> `REPLAYED` / `DISCARDED`.
- Emergency purges are completely prohibited. Replays generate fresh message IDs and pass through the Transactional Outbox.

---

## 4. Crash Recovery Protocols & Monotonic Fencing

### 4.1 Worker Process Crash During Non-Idempotent Action
1. Worker terminates abruptly (SIGKILL, OOM, host crash) while step `step_execution_results.status == 'STARTED'`.
2. Control Plane Heartbeat Sweeper detects missing heartbeat after 30 seconds.
3. Sweeper locks rows in strict ascending order: `projects` -> `project_concurrency_quotas` -> `executions` -> `execution_worker_assignments` -> `concurrency_reservations` -> `execution_workers`.
4. Transitions `step_execution_results.status` to **`OUTCOME_UNKNOWN`**.
5. Transitions `executions.status` to **`FAILED`** with diagnostic: `"Worker terminated unexpectedly during in-flight action execution. Outcome unknown."`
6. Decrements worker active slots and releases concurrency quota reservation.
7. Emits `TEST_ABORTED_WORKER_LOST` outbox event to notify UI via Redis Pub/Sub.

### 4.2 Stale Worker Reconnection & Monotonic Fencing
1. If a partitioned worker reconnects after being declared `UNRESPONSIVE`:
2. Worker sends registration payload with its previous `worker_id` and `worker_incarnation_id`.
3. Control Plane detects that the database marked this incarnation fenced (`is_fenced == TRUE`).
4. Control Plane rejects registration with HTTP 409 Conflict (`FENCED_INCARNATION`).
5. Worker daemon receives 409 and executes immediate self-termination (`System.exit(1)`), causing Docker to recreate a fresh container with a new UUID incarnation.
