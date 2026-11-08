# OpenAutomate — Concurrency Reservation and Quota Integrity Design
## Transactional Reservation Ledger, Exactly-Once Release Invariants & Global Lock Ordering (Revision 3.5, Step 1A)

> **Document Version**: 3.5.1 (Step 1A Corrective Specification)  
> **Status**: APPROVED TECHNICAL SPECIFICATION (STRICT DESIGN-ONLY — PENDING IMPLEMENTATION AUTHORIZATION)  
> **Scope**: Transactional Concurrency Quota Allocation, Authoritative Reservation Ledger (`concurrency_reservations`), Exactly-Once Capacity Release Semantics, Global Row-Lock Order Analysis, Deadlock Elimination & Quota Reconciliation  
> **Author**: OpenAutomate Core Architecture Group  
> **Date**: November 2026  

---

## 1. Problem Statement & Historical Flaws

In early milestones, execution concurrency was controlled exclusively via an in-memory JVM semaphore (`OpenAutomateConcurrencyGatekeeper.java`). As OpenAutomate transitioned to a clustered Control Plane and distributed worker grid, concurrency management required a durable PostgreSQL-backed foundation.

However, audits of earlier designs revealed critical flaws:
1. **Missing Reservation Table in DDL**: While the state matrix referred to `concurrency_reservations`, the table was completely omitted from the clean-start DDL.
2. **Defensive Decrement Fallacy**: Decrementing via `allocated_executions = GREATEST(0, allocated_executions - 1)` was improperly treated as a guarantee of exactly-once release. Under race conditions or duplicate terminal events (e.g. worker completion callback colliding with a sweeper timeout), a quota permit could be decremented twice or masked by the `GREATEST(0, ...)` clamp, concealing state corruption.
3. **Flawed Quota Reconciler**: The previous reconciliation query grouped solely on `concurrency_reservations WHERE status = 'ACTIVE'`. Projects with zero active reservations were omitted from the aggregation, preventing drifted counters from ever being reset to 0.
4. **Unqualified Lock-Order Claims**: Previous revisions claimed "mathematically proven zero deadlock hazard" without detailing the impact of foreign-key checks, lock acquisition ordering across multi-entity transactions, or shared-record contention.

Revision 3.5 Step 1A establishes a rigorous, transaction-validated **Transactional Quota Reservation Ledger**.

---

## 2. The Authoritative Reservation Model (`concurrency_reservations`)

### 2.1 Table Schema Specification
```sql
CREATE TABLE concurrency_reservations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    suite_execution_id VARCHAR(64) REFERENCES suite_executions(id) ON DELETE CASCADE,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    worker_assignment_id VARCHAR(64) REFERENCES execution_worker_assignments(assignment_id) ON DELETE SET NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    claim_generation BIGINT NOT NULL DEFAULT 1,
    worker_incarnation_id VARCHAR(36),
    release_reason VARCHAR(64),
    allocated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    released_at TIMESTAMPTZ,
    CONSTRAINT uq_concurrency_reservations_execution UNIQUE (execution_id),
    CONSTRAINT ck_concurrency_reservations_status CHECK (status IN ('ACTIVE', 'RELEASED')),
    CONSTRAINT ck_concurrency_reservations_reason CHECK (
        release_reason IS NULL OR release_reason IN (
            'EXECUTION_PASSED',
            'EXECUTION_FAILED',
            'EXECUTION_ERROR',
            'EXECUTION_CANCELLED',
            'WORKER_CRASHED',
            'LEASE_TIMEOUT',
            'OPERATOR_RELEASE'
        )
    )
);

CREATE INDEX idx_concurrency_reservations_project_status ON concurrency_reservations (project_id, status);
CREATE INDEX idx_concurrency_reservations_suite_status ON concurrency_reservations (suite_execution_id, status);
```

### 2.2 Core Invariants
1. **Single Reservation Per Execution**: Enforced by unique constraint `uq_concurrency_reservations_execution (execution_id)`. An individual test execution can never hold more than one quota reservation row.
2. **Authoritative Ledger vs. Materialized Counter**: The integer counter `project_concurrency_quotas.allocated_executions` is strictly an accelerated operational view of the count of active rows in `concurrency_reservations` (`WHERE status = 'ACTIVE'`).
3. **Zero Counter Drift**: The counter is decremented **if and only if** an `ACTIVE` reservation row successfully transitions to `RELEASED`.

---

## 3. Exactly-Once Quota Release Architecture

### 3.1 Authoritative Quota Release Transaction
The authoritative capacity release workflow runs in a single database transaction under `READ COMMITTED` isolation, following strict global lock ordering:

```sql
BEGIN;

-- Step 1: Lock the project quota row (Order Position 3)
SELECT project_id, max_concurrent_executions, allocated_executions
FROM project_concurrency_quotas
WHERE project_id = :projectId
FOR UPDATE;

-- Step 2: Lock the execution row (Order Position 6)
SELECT id, status, suite_execution_id
FROM executions
WHERE id = :executionId
FOR UPDATE;

-- Step 3: Lock the reservation row (Order Position 8)
SELECT id, status, claim_generation, worker_incarnation_id
FROM concurrency_reservations
WHERE execution_id = :executionId
FOR UPDATE;

-- Step 4: Validate current execution state and incoming event (Application Service Logic)
-- (Evaluates event status, duplicates, conflicts, and anomalies per Section 3.2)

-- Step 5: Atomically and conditionally transition reservation from ACTIVE to RELEASED
UPDATE concurrency_reservations
SET status = 'RELEASED',
    released_at = clock_timestamp(),
    release_reason = :releaseReason
WHERE execution_id = :executionId AND status = 'ACTIVE';
-- In application code: int rowsUpdated = statement.executeUpdate();

-- Step 6: Decrement quota counter ONLY if reservation transitioned (rowsUpdated == 1)
-- Absolute, non-defensive decrement: NO GREATEST(0, ...)
IF rowsUpdated == 1 THEN
    UPDATE project_concurrency_quotas
    SET allocated_executions = allocated_executions - 1,
        updated_at = clock_timestamp()
    WHERE project_id = :projectId;
END IF;

-- Step 7: Transition execution to terminal status ONLY if currently non-terminal
UPDATE executions
SET status = :terminalStatus,
    end_time = clock_timestamp(),
    error_message = COALESCE(:errorMessage, error_message)
WHERE id = :executionId AND status NOT IN ('PASSED', 'FAILED', 'ERROR', 'CANCELLED');

COMMIT;
```

```mermaid
sequenceDiagram
    autonumber
    participant Svc as ExecutionTerminationService
    participant DB as PostgreSQL 18

    Note over Svc,DB: BEGIN TRANSACTION (READ COMMITTED)
    
    Svc->>DB: SELECT * FROM project_concurrency_quotas WHERE project_id = :projectId FOR UPDATE;
    Svc->>DB: SELECT * FROM executions WHERE id = :executionId FOR UPDATE;
    Svc->>DB: SELECT * FROM concurrency_reservations WHERE execution_id = :executionId FOR UPDATE;

    Note over Svc,DB: Atomic Conditional State Transition
    Svc->>DB: UPDATE concurrency_reservations<br/>SET status = 'RELEASED', released_at = clock_timestamp(), release_reason = :reason<br/>WHERE execution_id = :executionId AND status = 'ACTIVE';

    alt 1 Row Updated (First and Only Release)
        Svc->>DB: UPDATE project_concurrency_quotas<br/>SET allocated_executions = allocated_executions - 1, updated_at = clock_timestamp()<br/>WHERE project_id = :projectId;
        Svc->>DB: UPDATE executions SET status = :terminalStatus, end_time = clock_timestamp()<br/>WHERE id = :executionId AND status NOT IN ('PASSED', 'FAILED', 'ERROR', 'CANCELLED');
        Svc->>DB: COMMIT TRANSACTION;
        Note over Svc: Exactly-once capacity successfully released
    else 0 Rows Updated (Reservation Already RELEASED)
        Note over Svc: Counter decrement SKIPPED. Execution NOT updated if already terminal.
        Svc->>DB: COMMIT TRANSACTION;
        Note over Svc: Duplicate or stale release handled idempotently
    end
```

### 3.2 Duplicate, Conflicting, and Inconsistent Event Matrix

The termination service distinguishes all incoming event conditions explicitly:

| Inbound Event Scenario | Execution State in DB | Reservation State in DB | Action Taken | Quota Counter Effect | Returned Response / Result |
| :--- | :--- | :--- | :--- | :---: | :--- |
| **1. Normal First Terminal Event** | `RUNNING` or `CANCEL_PENDING` | `ACTIVE` | Reservation transitions `ACTIVE -> RELEASED`; execution transitions to terminal status (`PASSED`, `FAILED`, `ERROR`, `CANCELLED`). | Decremented by 1 (`allocated_executions - 1`) | `200 OK` (Terminal transition recorded). |
| **2. Duplicate Equivalent Event** | Terminal (`PASSED`, `FAILED`, etc.) matching inbound event | `RELEASED` | Conditional update finds `status = 'ACTIVE'` false (0 rows updated). Execution update touches 0 rows. | Unchanged (No decrement) | `200 OK` (Idempotent success; duplicate acknowledged). |
| **3. Stale Conflicting Event** (e.g. Worker reports `FAILED` after sweeper already marked `ERROR`) | Terminal (`ERROR` or `CANCELLED`) | `RELEASED` | Inbound event conflicts with already-committed terminal state. Conditional reservation update touches 0 rows. Execution update touches 0 rows. | Unchanged (No decrement) | `409 Conflict` logged. Existing terminal execution state is strictly preserved; stale event discarded. |
| **4. Late Event for Terminal Execution** | Terminal (`PASSED`, `FAILED`, `ERROR`, `CANCELLED`) | `RELEASED` | Conditional update touches 0 rows. Inbound event rejected. | Unchanged (No decrement) | Ignored / Logged as stale callback. |
| **5. Anomaly: Terminal Execution with ACTIVE Reservation** | Terminal | `ACTIVE` | Reservation failed to release earlier due to partial crash. Service transitions reservation `ACTIVE -> RELEASED` and decrements counter to heal leak. | Decremented by 1 (`allocated_executions - 1`) | High-severity reconciliation audit log generated. |
| **6. Anomaly: Non-Terminal Execution with RELEASED Reservation** | `RUNNING` or `CANCEL_PENDING` | `RELEASED` | Inconsistent state. Service transitions execution to `:terminalStatus` to close execution, but counter decrement is **omitted** (was already released). | Unchanged (No decrement, preventing negative counter drift) | High-severity anomaly alert logged for scheduled reconciliation audit. |

---

## 4. Canonical Global Row-Lock Order & Deadlock Analysis

To prevent database deadlocks under high concurrency across distributed workers and Control Plane instances, all transactions touching multiple database entities MUST acquire row locks in this strict ascending order:

```
1. users (id ASC)
2. projects (id ASC)
3. project_concurrency_quotas (project_id ASC)
4. test_suites (id ASC)
5. suite_executions (id ASC)
6. executions (id ASC)
7. execution_worker_assignments (assignment_id ASC)
8. concurrency_reservations (id ASC)
9. execution_workers (worker_id, worker_incarnation_id ASC)
10. scheduler_leases (name ASC)
```

### 4.1 Transaction Lock Analysis & Potential Cycle Evaluation

| Transaction Operation | Tables Locked (in Exact Order) | Lock Mode | Shared Records Between Transactions | Foreign-Key & Cascade Impact | Deadlock Assessment & Safeguards |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Reservation Allocation (Task Dispatch)** | 1. `project_concurrency_quotas` (3)<br/>2. `executions` (6)<br/>3. `execution_worker_assignments` (7)<br/>4. `concurrency_reservations` (8) | `FOR UPDATE` on quota and execution; `INSERT` on assignment and reservation | Serializes per project on `project_concurrency_quotas(project_id)`. | `INSERT` on reservation takes `FOR KEY SHARE` on `projects(id)` and `executions(id)`. | **Deadlock-Free within Order**: Follows 3 -> 6 -> 7 -> 8. Any concurrent dispatch for the same project queues on lock 3. |
| **Execution Completion & Release** | 1. `project_concurrency_quotas` (3)<br/>2. `executions` (6)<br/>3. `concurrency_reservations` (8) | `FOR UPDATE` | Competes with concurrent allocations for the same project. | Updates reservation; foreign keys remain intact. | **Deadlock-Free**: Identical order (3 -> 6 -> 8) as allocation. Concurrent dispatch and completion on the same project serialize cleanly on quota row 3. |
| **Execution Cancellation** | 1. `project_concurrency_quotas` (3)<br/>2. `executions` (6)<br/>3. `execution_worker_assignments` (7)<br/>4. `concurrency_reservations` (8) | `FOR UPDATE` | Competes with worker completion or heartbeat sweeper. | No cascades triggered during state updates. | **Deadlock-Free**: Identical lock sequence (3 -> 6 -> 7 -> 8). If queued, assignment (7) is skipped; sequence remains 3 -> 6 -> 8. |
| **Suite Orchestration Start** | 1. `project_concurrency_quotas` (3)<br/>2. `test_suites` (4)<br/>3. `suite_executions` (5) | `FOR UPDATE` | Competes with other suite launches in the same project. | Foreign keys to `projects(id)` take key-share locks. | **Deadlock-Free**: Follows 3 -> 4 -> 5. |
| **Suite Child Completion** | 1. `project_concurrency_quotas` (3)<br/>2. `suite_executions` (5)<br/>3. `executions` (6)<br/>4. `concurrency_reservations` (8) | `FOR UPDATE` | Multiple children of the same suite completing simultaneously share locks 3 and 5. | Updates child link in `suite_test_case_executions`. | **Deadlock Hazard Mitigated**: Parallel child completions serialize on lock 3 (quota) and lock 5 (`suite_executions`). Because lock 5 is acquired before child execution (6), children never interleave. |
| **Suite Multi-Child Abort (`STOP_ON_FAILURE` / Cancel)** | 1. `project_concurrency_quotas` (3)<br/>2. `suite_executions` (5)<br/>3. `executions` (6) (`ORDER BY id ASC`)<br/>4. `concurrency_reservations` (8) (`ORDER BY id ASC`) | `FOR UPDATE` | Multiple children locked simultaneously in a single transaction. | Multiple child execution rows touched. | **Deadlock Hazard Mitigated by Sorting**: When locking multiple child executions, the transaction MUST fetch rows sorted by `executions.id ASC`. Without sorting, concurrent suite cancellation and sweeper sweeps could deadlock. |
| **Worker Sweeper / Lease Recovery** | 1. `project_concurrency_quotas` (3)<br/>2. `executions` (6)<br/>3. `execution_worker_assignments` (7)<br/>4. `concurrency_reservations` (8)<br/>5. `execution_workers` (9) | `FOR UPDATE` | Touches lost executions and marks worker incarnation fenced. | Updates `execution_workers.is_fenced`. | **Deadlock-Free**: Follows 3 -> 6 -> 7 -> 8 -> 9. |
| **DEV_ADMIN Ownership Transfer** | 1. `users` (1) (`ORDER BY id ASC`)<br/>2. `user_platform_roles` | `FOR UPDATE` | Touches dual user accounts. | Cascades checked on `user_platform_roles`. | **Deadlock-Free**: Dual user rows locked in strict `id ASC` order. Eliminates reciprocal transfer deadlock. |

> [!IMPORTANT]
> **Qualification on Deadlock Freedom**:
> Transaction sequences are provably deadlock-free **only if all participating services strictly adhere to the global acquisition hierarchy and sort multi-record updates by primary key ascending (`ORDER BY id ASC`)**. Any external query or unmanaged transaction that acquires locks out of order (e.g. locking `executions` before `project_concurrency_quotas`) breaks this contract and introduces deadlock risk.

---

## 5. Transactional Quota Reconciler (Zero-Active & Non-Zero Safe)

Even with strict transactional release, severe unexpected events (such as database engine crash midway through uncommitted transaction blocks or manual operator modifications) could theoretically cause counter drift.

To self-heal any drift, OpenAutomate defines a scheduled **Transactional Quota Reconciler** running every 15 minutes or triggered on-demand by `ROLE_DEV_ADMIN`.

### 5.1 Reconciler Query Specification
The reconciler MUST evaluate **every project** in the platform, correctly resetting projects with zero active reservations to 0 while updating projects with active reservations:

```sql
BEGIN;

-- Step 1: Lock all project quota rows in deterministic ascending order
-- This prevents race conditions or deadlocks with concurrent dispatch and release operations
SELECT project_id 
FROM project_concurrency_quotas 
ORDER BY project_id ASC 
FOR UPDATE;

-- Step 2: Synchronize allocated_executions against the true count of ACTIVE reservations
UPDATE project_concurrency_quotas q
SET allocated_executions = sub.actual_active,
    updated_at = clock_timestamp()
FROM (
    SELECT p.id AS project_id,
           COALESCE(COUNT(r.id), 0)::INTEGER AS actual_active
    FROM projects p
    LEFT JOIN concurrency_reservations r 
           ON r.project_id = p.id AND r.status = 'ACTIVE'
    GROUP BY p.id
) sub
WHERE q.project_id = sub.project_id
  AND q.allocated_executions != sub.actual_active;

COMMIT;
```

### 5.2 Why This Handles Zero and Non-Zero Reservations Safely
1. **Handling Projects with Zero Active Reservations**:
   - The query performs a `LEFT JOIN` from `projects p` to `concurrency_reservations r ON r.project_id = p.id AND r.status = 'ACTIVE'`.
   - If a project has **no reservations** or **only RELEASED reservations**, the `LEFT JOIN` produces `NULL` for `r.id`.
   - `COUNT(r.id)` evaluates to `0`. `COALESCE(0, 0)` produces an exact integer `0`.
   - If that project previously had `allocated_executions = 2` due to an unhandled crash, the `WHERE q.allocated_executions != sub.actual_active` predicate evaluates to `2 != 0` (TRUE), and the counter is immediately updated to `0`.
2. **Handling Projects with Active Reservations**:
   - For projects with active executions, `COUNT(r.id)` returns the exact active count (e.g. 3). If `allocated_executions` drifted to 4, it is updated to 3.
   - If `allocated_executions` is already 3, the `WHERE` clause excludes the row, generating zero disk writes.
3. **Concurrency Isolation**:
   - By locking `project_concurrency_quotas` rows in `ORDER BY project_id ASC FOR UPDATE`, any live dispatch or release transactions queue cleanly behind the reconciler without deadlocking or producing dirty read phantoms.
4. **Defense-in-Depth Guarantee**:
   - The reconciler is strictly an operational recovery mechanism. It does **not** replace or relax the transactional exactly-once release logic in Section 3.
