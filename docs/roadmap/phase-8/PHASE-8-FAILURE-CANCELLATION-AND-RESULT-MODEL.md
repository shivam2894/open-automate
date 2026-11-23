# OpenAutomate — Phase 8 Failure, Cancellation, and Result Aggregation Model

**Milestone:** Phase 8 — Data Provider Full Integration Testing  
**Document Type:** Failure Semantics & Aggregation Architecture Specification  
**Status:** CANONICAL SPECIFICATION (RECONCILED)  
**Scope:** Defines the iteration failure policies, distributed race condition handling, canonical parent aggregation decision table, cancellation propagation, and terminal result commitment.

---

## 1. Iteration Failure Policies

Data Provider execution supports two canonical failure policies specified via `DataProviderConfig.iterationFailurePolicy`:

### 1.1 CONTINUE_ON_FAILURE (Default Policy)
- **Semantic**: Each iteration executes independently to completion.
- **Sequential Execution**: If iteration $k$ fails, remaining steps of iteration $k$ are skipped; iteration $k+1$ begins immediately.
- **Distributed Execution**: All $N$ iterations are enqueued and claimed by workers. If any worker reports a failure, other workers continue executing their assigned iterations unaffected.
- **Parent Outcome**: Execution completes after all $N$ iterations reach terminal states. Parent status is determined by the Canonical Parent Aggregation Function.

### 1.2 STOP_ON_FAILURE (Fail-Fast Policy)
- **Semantic**: The earliest authoritative iteration failure terminates the entire execution run.
- **Sequential Execution**: If iteration $k$ fails, iteration $k$ is marked `FAILED` (or `ERROR`), subsequent iterations ($k+1 \dots N$) are immediately marked `SKIPPED` without initializing browser sessions, and the parent execution terminates immediately.
- **Distributed Execution (Race Resolution)**:
  Because multiple workers may already have leased assignments when iteration $k$ fails, OpenAutomate enforces the following deterministic 10-point race resolution:

```
Time   Worker 1 (Iter 1)         Control Plane                  Worker 2 (Iter 2)
 |
10.0s  Step 4 Fails! ---------> POST /assignments/.../complete
                                  (Status: FAILED)
10.0s                             │
                                  ├─ 1. Authoritative DB Commit (Row Lock on Execution)
                                  ├─ 2. Parent Status -> FAILED
                                  ├─ 3. Unclaimed Queue Iterations -> SKIPPED
                                  └─ 4. Set cancellation_requested = true
                                        on in-flight assignments
10.1s                                                           Heartbeat Polled
                                <-----------------------------  Response: cancellationRequested=true
10.2s                                                           │
                                                                ├─ Abort active step
                                                                ├─ Close BrowserContext
                                                                └─ Submit Status: CANCELLED
```

#### Canonical 10-Point Distributed Resolution Contract:
1. **Authoritative Failure Commit**: The first reported iteration failure acquires a row lock on the parent `executions` record. If the parent status is non-terminal, its status transitions to `FAILED` (or `ERROR`), and `stop_reason` is recorded.
2. **Stopping New Dispatches**: All unleased assignments in `execution_dispatch_queue` (`status = 'QUEUED'`) are immediately updated to `status = 'SKIPPED'`.
3. **Unclaimed Iteration Persistence**: Unclaimed iterations are persisted in `step_execution_results` with `status = 'SKIPPED'`, zero duration, and null worker assignments.
4. **Already Leased In-Flight Iterations**: In-flight assignments cannot be retroactively erased because workers are running. The Control Plane sets `cancellation_requested = true` in `execution_worker_assignments`.
5. **Worker Cancellation Check**: In-flight workers receive `cancellationRequested: true` on their next 5-second HTTP heartbeat or pre-step checkpoint.
6. **In-Flight Iteration Abort**: Workers receiving the cancellation signal immediately interrupt the active step, close Playwright `BrowserContext`, and submit completion with status `CANCELLED`.
7. **Handling Late Results**: If a worker finishes successfully before receiving the cancellation signal, its result is recorded as `PASSED` for that iteration. The parent execution remains `FAILED` because the earlier failure was authoritative.
8. **Stale Worker Fencing**: Any worker whose lease expired is rejected with HTTP 409 `fenced: true` via `claim_generation` check.
9. **Simultaneous Failure Reports**: If two workers report failures at the exact same millisecond, the first committed transaction sets the primary parent failure message. The second failure updates its iteration to `FAILED` without overwriting the parent's primary diagnostic.
10. **Parent Aggregation Commitment**: Once the parent execution is committed to a terminal state (`FAILED` or `ERROR`), subsequent worker completions cannot change the parent's terminal status.

---

## 2. Iteration Status Lifecycle

```
                  ┌──────────────┐
                  │    QUEUED    │
                  └──────┬───────┘
                         │ Worker leases assignment via HTTP Poll
                         ▼
                  ┌──────────────┐
                  │   RUNNING    │
                  └──────┬───────┘
                         │
         ┌───────────────┼───────────────┬───────────────┐
         │ All steps pass│ Step assertion│ Locator crash/│ Cancellation
         │               │ fails         │ timeout/error │ requested
         ▼               ▼               ▼               ▼
   ┌───────────┐   ┌───────────┐   ┌───────────┐   ┌───────────┐
   │  PASSED   │   │  FAILED   │   │   ERROR   │   │ CANCELLED │
   └───────────┘   └───────────┘   └───────────┘   └───────────┘
```

---

## 3. Canonical Parent Aggregation Decision Table

The parent execution aggregates the outcomes of its $N$ child iterations using a strict, non-overlapping priority hierarchy:

$$\text{Parent Status} = \mathcal{A}(\text{status}_1, \dots, \text{status}_N)$$

### 3.1 Evaluation Priority Hierarchy
1. **Pre-Execution Rejection**: Zero-row dataset or invalid parameters $\implies$ **`ERROR`** immediately.
2. **In-Flight State**: If any iteration is `QUEUED` or `RUNNING` (and parent not yet cancelled) $\implies$ **`RUNNING`**.
3. **Terminal Evaluation Priority**:
   $$\mathbf{ERROR} \succ \mathbf{FAILED} \succ \mathbf{CANCELLED} \succ \mathbf{SKIPPED} \succ \mathbf{PASSED}$$

### 3.2 Exhaustive Decision Table

| # | Condition / Set of Child Iteration Outcomes | Failure Policy | Parent Status | Primary Diagnostic & Behavior |
| :- | :--- | :--- | :--- | :--- |
| 1 | Dataset contains 0 rows ($N=0$) | Any | **`ERROR`** | `DATASET_EMPTY: Dataset contains 0 rows`. Aborts before queueing. |
| 2 | Any iteration currently `QUEUED` or `RUNNING` | Any | **`RUNNING`** | In-flight execution active. |
| 3 | Cancellation requested while iterations in-flight | Any | **`CANCEL_PENDING`** | Workers aborting; awaiting terminal transitions. |
| 4 | All iterations terminal; at least one `ERROR` | Any | **`ERROR`** | Platform / locator / infrastructure error takes top priority. |
| 5 | All iterations terminal; at least one `FAILED`, zero `ERROR` | `CONTINUE_ON_FAILURE` | **`FAILED`** | Functional assertion failures recorded. |
| 6 | Iteration $k$ `FAILED`, iterations $k+1 \dots N$ `SKIPPED` | `STOP_ON_FAILURE` | **`FAILED`** | Fail-fast triggered by assertion failure on iteration $k$. |
| 7 | Iteration $k$ `ERROR`, iterations $k+1 \dots N$ `SKIPPED` | `STOP_ON_FAILURE` | **`ERROR`** | Fail-fast triggered by system/locator error on iteration $k$. |
| 8 | All iterations terminal; at least one `CANCELLED`, zero `FAILED`, zero `ERROR` | Any | **`CANCELLED`** | Execution was explicitly aborted before completion. |
| 9 | Failure occurred, then user cancelled in-flight remainder | Any | **`FAILED`** | Initial functional failure was authoritative prior to cancel. |
| 10| System error occurred, then user cancelled in-flight remainder | Any | **`ERROR`** | Initial system error was authoritative prior to cancel. |
| 11| All iterations terminal; all $N$ iterations `SKIPPED` | Any | **`SKIPPED`** | Execution skipped before starting any steps. |
| 12| All iterations terminal; all $N$ iterations `PASSED` | Any | **`PASSED`** | 100% clean complete execution. |

### 3.3 Quantitative Summary Metrics
The parent execution maintains exact counters:
- `totalIterations`: $N$
- `completedIterations`: $\text{count}(\text{PASSED} + \text{FAILED} + \text{ERROR} + \text{CANCELLED})$
- `passedCount`: $\text{count}(\text{PASSED})$
- `failedCount`: $\text{count}(\text{FAILED})$
- `errorCount`: $\text{count}(\text{ERROR})$
- `skippedCount`: $\text{count}(\text{SKIPPED})$
- `durationMs`: Wall-clock duration from first iteration start to last iteration end.

---

## 4. Terminal Result Commitment & Overwrite Protection

Once the parent execution transitions to a terminal state (`PASSED`, `FAILED`, `ERROR`, `CANCELLED`, `SKIPPED`):
1. **Immutability of Terminal Outcome**: The database row in `executions` is locked with `status = <terminal_status>` and `end_time = clock_timestamp()`.
2. **Rejection of Overwrites**:
   - Any late worker completion report arriving after parent terminal commitment updates only the child iteration's telemetry in `step_execution_results` and `execution_worker_assignments`.
   - The parent execution status, primary error message, and completion timestamp **cannot be overwritten**.
3. **Stale Worker Guard**: If a worker reporting a result was fenced out (`claim_generation < current`), the entire report is rejected with HTTP 409 Conflict.
