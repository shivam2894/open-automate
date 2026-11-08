# OpenAutomate — Canonical Application State Transition Matrix
## Authoritative Multi-Entity Lifecycles, State Validations & Terminal State Derivations (Revision 3.5, Step 1A)

> **Document Version**: 3.5.1 (Step 1A Corrective Specification)  
> **Status**: APPROVED TECHNICAL SPECIFICATION (STRICT DESIGN-ONLY — PENDING IMPLEMENTATION AUTHORIZATION)  
> **Scope**: Complete Reconciled State Machines across 7 Core Application Entities, Explicit Transition Triggers, Transaction Boundaries, Lock Ordering, Terminal State Rules, Suite Orchestration Invariants & Semantic Distinctions (`NOT_RUN` vs `SKIPPED`, `OUTCOME_UNKNOWN` -> `ERROR`)  
> **Author**: OpenAutomate Core Architecture Group  
> **Date**: November 2026  

---

## 1. Executive Summary & Semantic Clarifications

Step 1A of Revision 3.5 resolves all historical divergence between database check constraints, Java enums, REST responses, and documentation text.

### Key Lifecycle Decisions:
1. **Execution Lifecycle (`executions.status`)**:
   - **Canonical States**: `QUEUED`, `RUNNING`, `PASSED`, `FAILED`, `ERROR`, `CANCEL_PENDING`, `CANCELLED`.
   - **`DISPATCHED` Semantic Decision**: `DISPATCHED` is **NOT** a persisted state on `executions`. It is strictly an assignment status (`ASSIGNED`) in `execution_worker_assignments`. The execution remains in `QUEUED` until the assigned worker successfully initializes the browser context and transitions the execution to `RUNNING`.
   - **Terminal States**: `PASSED` (all assertions passed), `FAILED` (test assertion failure or locator timeout), `ERROR` (system exception / worker crash / infrastructure fault), `CANCELLED` (user abort confirmed). There is **no generic `COMPLETED` state** on `executions`.
   - **Cancellation Representation**: Standardized on **`CANCEL_PENDING`** (matching the Java codebase and Flyway migrations V3/V5/V12) rather than the text phrase `CANCELLATION_REQUESTED`.
2. **Suite Execution Lifecycle (`suite_executions.status`)**:
   - **Canonical States**: `QUEUED`, `RUNNING`, `PASSED`, `FAILED`, `ERROR`, `CANCEL_PENDING`, `CANCELLED`.
   - **Non-Negotiable Derivation Invariant**: A suite execution can **NEVER** transition to a terminal state (`PASSED`, `FAILED`, `ERROR`, `CANCELLED`) while **ANY** child test case execution in `suite_test_case_executions` remains in a non-terminal status (`QUEUED`, `RUNNING`, `CANCEL_PENDING`).
3. **Domain Semantic Distinction: `NOT_RUN` vs. `SKIPPED`**:
   - **`NOT_RUN` (Suite Test Case Level)**: Defined in `suite_test_case_executions.status` and `TestCaseExecutionSummaryStatus.java`. Represents a test case in a suite that was **never dispatched or started** because a preceding test case failed under `STOP_ON_FAILURE` policy or the suite was cancelled before launch.
   - **`SKIPPED` (Test Step Level)**: Defined in `step_execution_results.status` and `StepExecutionStatus.java`. Represents an individual step within an executing test case that was bypassed because an earlier step failed.
   - These are distinct, complementary domain concepts and are **not** interchangeable.
4. **Step Execution Lifecycle & `OUTCOME_UNKNOWN` Persistence Semantics**:
   - **Canonical 6-State Model**: `PENDING`, `STARTED`, `COMPLETED`, `FAILED`, `SKIPPED`, `OUTCOME_UNKNOWN`.
   - **`OUTCOME_UNKNOWN` Semantics**: Indicates an in-flight non-idempotent Playwright browser action (`STARTED`) was interrupted by a worker crash, network partition, or ungraceful disconnection.
   - **Mapping to Execution State**: The step is permanently recorded as `OUTCOME_UNKNOWN`. Because this reflects an infrastructure/worker fault rather than a test assertion mismatch, the enclosing execution MUST be marked **`ERROR`** (with `failure_category = 'WORKER_CRASH_OUTCOME_UNKNOWN'`), never `FAILED`.
5. **Concurrency Reservation Lifecycle (`concurrency_reservations.status`)**:
   - **Canonical States**: `ACTIVE`, `RELEASED`.
   - Slot capacity decrement is strictly bound to the atomic transition from `ACTIVE` to `RELEASED`.

---

## 2. Global State Transition Matrix

### 2.1 Entity 1: Individual Test Execution (`executions`)

| Current State | Target State | Trigger / Event | Permitted Actor | Transaction Boundary & Locks Acquired | Terminal? | Related Records Updated | Invalid Transition Defense |
| :--- | :--- | :--- | :--- | :--- | :---: | :--- | :--- |
| **`QUEUED`** | **`RUNNING`** | Worker claims assignment & initializes browser page | Worker Daemon via Control Plane | Lock `project_concurrency_quotas` (3), `executions` (6), `execution_worker_assignments` (7), `concurrency_reservations` (8) | NO | Sets `executions.start_time = clock_timestamp()`, `claimed_by_worker = workerId`; transitions assignment to `RUNNING` | Attempting transition directly to `PASSED` or `COMPLETED` without running is rejected |
| **`QUEUED`** | **`CANCELLED`** | User cancels execution while waiting in queue | User / REST API | Lock `project_concurrency_quotas` (3), `executions` (6), `concurrency_reservations` (8) | **YES** | Sets `executions.end_time = clock_timestamp()`; transitions reservation to `RELEASED`; decrements quota counter | Valid only from `QUEUED` or `CANCEL_PENDING` |
| **`RUNNING`** | **`PASSED`** | All test steps executed successfully | Worker Daemon via Control Plane | Lock `project_concurrency_quotas` (3), `executions` (6), `concurrency_reservations` (8) | **YES** | Sets `executions.end_time`, `duration_ms`; transitions assignment to `COMPLETED`; transitions reservation to `RELEASED`; decrements quota | Cannot transition to `PASSED` if any step failed |
| **`RUNNING`** | **`FAILED`** | Step assertion failed or locator timed out | Worker Daemon via Control Plane | Lock `project_concurrency_quotas` (3), `executions` (6), `concurrency_reservations` (8) | **YES** | Records `failed_step_index`, `error_message`; transitions assignment to `FAILED`; transitions reservation to `RELEASED`; decrements quota | Cannot transition to `FAILED` if already terminal |
| **`RUNNING`** | **`ERROR`** | Worker heartbeat expired (>30s), crash, or step `OUTCOME_UNKNOWN` | Sweeper / Control Plane Heartbeat | Lock `project_concurrency_quotas` (3), `executions` (6), `execution_worker_assignments` (7), `concurrency_reservations` (8), `execution_workers` (9) | **YES** | Sets `error_message = 'Worker unresponsive / crash'`; in-flight step marked `OUTCOME_UNKNOWN`; reservation `RELEASED`; quota decremented | Cannot enter `ERROR` from terminal states |
| **`RUNNING`** | **`CANCEL_PENDING`** | User clicks Cancel Test/Suite | User / REST API | Lock `executions` (6) row `FOR UPDATE` | NO | Sets `cancellation_requested_at = clock_timestamp()`; publishes cancel frame to AMQP cancellation exchange | Invalid if execution is already terminal (`PASSED`/`FAILED`) |
| **`CANCEL_PENDING`** | **`CANCELLED`** | Worker closes BrowserContext OR sweeper timeout (30s) | Worker Daemon / CP Sweeper | Lock `project_concurrency_quotas` (3), `executions` (6), `execution_worker_assignments` (7), `concurrency_reservations` (8) | **YES** | Sets `end_time = clock_timestamp()`; transitions reservation to `RELEASED`; decrements quota | Cannot transition back to `RUNNING` or `PASSED` |

---

## 2.2 Entity 2: Test Suite Execution (`suite_executions`)

### Orchestration Invariants & State Derivation

A suite execution coordinates multiple child test cases (`suite_test_case_executions`). The orchestrator evaluates child transitions according to the suite's `failure_policy`:

```mermaid
stateDiagram-v2
    [*] --> QUEUED
    QUEUED --> RUNNING : First child execution launched
    RUNNING --> CANCEL_PENDING : User cancels suite
    RUNNING --> RUNNING : Child completes (others still running)
    RUNNING --> PASSED : 100% children terminal & ALL PASSED
    RUNNING --> FAILED : 100% children terminal & at least one FAILED/ERROR/NOT_RUN
    RUNNING --> ERROR : Cluster/orchestrator crash (after children fenced)
    CANCEL_PENDING --> CANCELLED : 100% children reach terminal status
    CANCEL_PENDING --> ERROR : Fencing sweeper terminates orphaned suite
    PASSED --> [*]
    FAILED --> [*]
    ERROR --> [*]
    CANCELLED --> [*]
```

### Complete Suite Transition Matrix

| Current State | Target State | Trigger / Condition | Permitted Actor | Transaction Boundary & Locks Acquired | Terminal? | Orchestration & Child State Actions |
| :--- | :--- | :--- | :--- | :--- | :---: | :--- |
| **`QUEUED`** | **`RUNNING`** | Suite coordinator launches first child execution | Suite Orchestration Service | Lock `test_suites` (4), `suite_executions` (5) row `FOR UPDATE` | NO | Sets `start_time = clock_timestamp()`. |
| **`RUNNING`** | **`RUNNING`** | One child completes (`PASSED`, `FAILED`, or `ERROR`) while other children are still `QUEUED` or `RUNNING` | Suite Child Completion Event | Lock `project_concurrency_quotas` (3), `suite_executions` (5), `executions` (6), `concurrency_reservations` (8) | NO | **Under `CONTINUE_ON_FAILURE`**: Remaining queued children continue to launch.<br/>**Under `STOP_ON_FAILURE`**: If child failed/error, remaining `QUEUED` children are transitioned to `NOT_RUN`, and active `RUNNING` children are sent `CANCEL_PENDING`. Suite remains `RUNNING` until active children terminate. |
| **`RUNNING`** | **`PASSED`** | 100% of child test cases have reached terminal state, and **all** child test cases finished with status `PASSED` | Suite Coordinator / Sweeper | Lock `suite_executions` (5) row `FOR UPDATE` | **YES** | Sets `end_time = clock_timestamp()`, calculates total `duration_ms`. |
| **`RUNNING`** | **`FAILED`** | 100% of child test cases have reached terminal state, and at least one child is `FAILED`, `ERROR`, or `NOT_RUN` (due to abort policy) | Suite Coordinator / Sweeper | Lock `suite_executions` (5) row `FOR UPDATE` | **YES** | Sets `end_time = clock_timestamp()`. Permitted **only** when count of non-terminal children (`QUEUED`, `RUNNING`, `CANCEL_PENDING`) is exactly **0**. |
| **`RUNNING`** | **`CANCEL_PENDING`** | User cancels suite execution | User / REST API | Lock `suite_executions` (5) row `FOR UPDATE` | NO | Transitions all `QUEUED` children to `NOT_RUN`. Issues `CANCEL_PENDING` and AMQP cancel frames to all `RUNNING` children. Suite waits for active children. |
| **`CANCEL_PENDING`** | **`CANCELLED`** | 100% of child test cases have reached terminal states (`CANCELLED`, `NOT_RUN`, `PASSED`, `FAILED`, `ERROR`) | Suite Coordinator / Sweeper | Lock `suite_executions` (5) row `FOR UPDATE` | **YES** | Sets `end_time = clock_timestamp()`. Suite status is `CANCELLED`. Summary report indicates which children passed, failed, or were cancelled. |
| **`RUNNING`** / **`CANCEL_PENDING`** | **`ERROR`** | Orchestrator node crash, lost scheduler lease, or fatal infrastructure failure | Clustered Recovery Sweeper | Lock `suite_executions` (5), `executions` (6) (`ORDER BY id ASC`), `concurrency_reservations` (8) | **YES** | Sweeper fences active worker assignments, releases reservations, marks orphaned child executions `ERROR`, and transitions suite to `ERROR`. |

### Child-State to Suite-State Derivation Rules

| Child States Configuration (When All Children Terminal) | Failure Policy | Resulting `suite_executions.status` |
| :--- | :--- | :---: |
| 100% `PASSED` | `CONTINUE_ON_FAILURE` or `STOP_ON_FAILURE` | **`PASSED`** |
| Mix of `PASSED` and `FAILED` | `CONTINUE_ON_FAILURE` | **`FAILED`** |
| One `FAILED`, remaining `NOT_RUN` | `STOP_ON_FAILURE` | **`FAILED`** |
| One `ERROR` (Worker crash), remaining `NOT_RUN` | `STOP_ON_FAILURE` | **`FAILED`** (Suite failed; summary highlights child `ERROR`) |
| All children `CANCELLED` or `NOT_RUN` | Any policy | **`CANCELLED`** |
| Mix of `PASSED`, `FAILED`, and `CANCELLED` | User cancelled in-flight | **`CANCELLED`** |
| Orchestrator node died; child workers lost/fenced | Clustered sweeper recovery | **`ERROR`** |

---

## 2.3 Entity 3: Test Step Execution Result (`step_execution_results`)

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> STARTED : Worker initiates Playwright action
    PENDING --> SKIPPED : Prior step failed under abort policy
    STARTED --> COMPLETED : Browser DOM action & assertion confirmed
    STARTED --> FAILED : Timeout / Assertion mismatch
    STARTED --> OUTCOME_UNKNOWN : Worker crash during in-flight action
    COMPLETED --> [*]
    FAILED --> [*]
    SKIPPED --> [*]
    OUTCOME_UNKNOWN --> [*]
```

| Step State | Semantic Definition | Retry Safety & Concurrency Behavior | Enclosing Execution Status |
| :--- | :--- | :--- | :---: |
| **`PENDING`** | Step is queued in test plan; Playwright locator not yet evaluated. | **Safe to Retry**: No browser side-effects have occurred. | Non-terminal (`RUNNING`) |
| **`STARTED`** | Worker has dispatched the CDP/Playwright command (`click`, `fill`, `goto`), but the browser has not returned completion. | **Non-Idempotent Hazard**: If worker crashes, browser application state may have been mutated. | Non-terminal (`RUNNING`) |
| **`COMPLETED`** | Browser confirmed DOM action executed and assertions evaluated true. | **Idempotent**: Persisted in PostgreSQL. Duplicate worker messages discarded. | `PASSED` (if final step) |
| **`FAILED`** | Locator timed out, assertion failed, or application error. | **Terminal Failure**: Test assertion failure. | **`FAILED`** |
| **`SKIPPED`** | Step bypassed because a preceding step failed under continue/stop policy. | **Terminal Skip**: Step recorded with 0 duration for complete audit reporting. | Dependent on failing step |
| **`OUTCOME_UNKNOWN`** | Worker disconnected or crashed while step was `STARTED`. | **Reconciliation Barrier**: Terminal step state. Action outcome cannot be confirmed without risking duplicate mutation. | **`ERROR`** (`WORKER_CRASH_OUTCOME_UNKNOWN`) |

---

## 2.4 Entity 4: Worker Assignment (`execution_worker_assignments`)

| Current State | Target State | Trigger / Event | Permitted Actor | Locks Acquired | Terminal? |
| :--- | :--- | :--- | :--- | :--- | :---: |
| **`ASSIGNED`** | **`RUNNING`** | Worker acknowledges task assignment | Worker Daemon | Lock `execution_worker_assignments` (7) `FOR UPDATE` | NO |
| **`RUNNING`** | **`COMPLETED`** | Worker finishes Playwright test execution | Worker Daemon | Lock `execution_worker_assignments` (7) `FOR UPDATE` | **YES** |
| **`RUNNING`** | **`FAILED`** | Worker encounters step error or unhandled failure | Worker Daemon | Lock `execution_worker_assignments` (7) `FOR UPDATE` | **YES** |
| **`RUNNING`** / **`ASSIGNED`**| **`FENCED`** | Stale generation detected; superseding assignment | Control Plane Dispatcher | Lock `execution_worker_assignments` (7) `FOR UPDATE` | **YES** |
| **`RUNNING`** / **`ASSIGNED`**| **`CANCELLED`** | Execution cancelled by user | Control Plane Sweeper | Lock `execution_worker_assignments` (7) `FOR UPDATE` | **YES** |

---

## 2.5 Entity 5: Execution Worker Daemon (`execution_workers`)

| Current State | Target State | Trigger | Permitted Actor | Terminal? |
| :--- | :--- | :--- | :--- | :---: |
| **`REGISTERED`** | **`ONLINE`** | First heartbeat received with capability payload | Worker Daemon | NO |
| **`ONLINE`** | **`BUSY`** | Active concurrency reaches `max_concurrency` | Worker Daemon / CP | NO |
| **`BUSY`** | **`ONLINE`** | Active concurrency drops below `max_concurrency` | Worker Daemon / CP | NO |
| **`ONLINE`** / **`BUSY`** | **`DRAINING`** | DEV_ADMIN initiates drain; worker finishes active tasks | DEV_ADMIN API | NO |
| **`ONLINE`** / **`BUSY`** | **`OFFLINE`** | Heartbeat missed for > 30 seconds | Heartbeat Sweeper | NO |
| **`DRAINING`** / **`OFFLINE`**| **`TERMINATED`**| Container destroyed or superseded by new incarnation | Host Ops Agent / CP | **YES** |

---

## 2.6 Entity 6: Concurrency Reservation (`concurrency_reservations`)

| Current State | Target State | Trigger | Transaction Boundary & Invariants | Terminal? |
| :--- | :--- | :--- | :--- | :---: |
| **`ACTIVE`** | **`RELEASED`** | Execution reaches terminal state (`PASSED`, `FAILED`, `ERROR`, `CANCELLED`) | Lock `project_concurrency_quotas` (3), `executions` (6), `concurrency_reservations` (8). Updates reservation status to `RELEASED`; if 1 row updated, decrements `project_concurrency_quotas.allocated_executions` | **YES** |

*Note: Repeated release attempts find `status = 'RELEASED'` (0 rows updated), preventing double-decrements.*

---

## 2.7 Entity 7: Infrastructure Incident (`infrastructure_incidents`) & DLQ Records (`dlq_archive_records`)

- **Incident States**: `OPEN` -> `ACKNOWLEDGED` -> `INVESTIGATING` -> `RESOLVED` -> `CLOSED`.
- **DLQ Archive States**: `ARCHIVED` -> `REPLAY_QUEUED` -> `REPLAYED` / `DISCARDED`.
