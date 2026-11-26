# Wait, Retry & Recovery Authoring Guide (Phase 5)

OpenAutomate Phase 5 introduces three resilience and recovery flow-control nodes inside the canonical `TestNode` AST (`schemaVersion: "2.0"`):

1. **`WAIT` (`WaitNode`)** — Condition-driven polling wait (`WAIT_UNTIL`)
2. **`RETRY` (`RetryNode`)** — Bounded retry container with configurable backoff and reason filtering
3. **`TRY_CATCH` (`TryCatchNode`)** — Scoped `TRY` / `CATCH` / `FINALLY` structured error recovery

---

## 1. Wait Until (`WAIT` / `WaitNode`)

`WaitNode` repeatedly evaluates a compound `ConditionGroup` (`AND` / `OR` / `NOT` and all Phase 2/4 predicates) until it evaluates to `TRUE`, times out, encounters a condition `EVALUATION_ERROR`, or is cancelled/interrupted.

### Configuration Fields

| Field | Default | Bounds | Description |
| --- | --- | --- | --- |
| `condition` | `ELEMENT_VISIBLE` | Required | `ConditionGroup` polled on each iteration |
| `timeoutMs` | `10000` | `1 .. 300000` ms | Maximum wait duration (clamped to enclosing test case deadline) |
| `pollIntervalMs` | `250` | `50 .. 5000` ms | Delay between condition evaluations |

### Tri-State & Failure Semantics

- **`TRUE`**: `WaitNode` completes with `PASSED`.
- **`FALSE` (after timeout)**: `WaitNode` fails with `errorCode = WAIT_TIMEOUT` and `status = FAILED`.
- **`EVALUATION_ERROR`**: `WaitNode` aborts immediately with `status = ERROR` (does not keep polling over broken selectors/expressions).
- **Cancellation / Fencing / Deadline**: `WaitNode` exits promptly without waiting for the full `timeoutMs`.

---

## 2. Bounded Retry (`RETRY` / `RetryNode`)

`RetryNode` executes its child `nodes` list up to `maxAttempts` times until an attempt succeeds without aborting.

### Policy Configuration (`policy`)

| Field | Default | Bounds | Description |
| --- | --- | --- | --- |
| `maxAttempts` | `2` (UI default `3`) | `1 .. 10` | Total execution attempts allowed |
| `backoffMs` | `500` | `0 .. 30000` ms | Base sleep between failed attempt *k* and attempt *k+1* |
| `exponentialBackoff` | `false` | Boolean | When `true`, delay doubles per retry (`backoffMs * 2^(attempt-1)`), capped at `30000` ms |
| `retryOnReasons` | `[]` (all non-fatal) | Optional list | If non-empty, retries only when the failure `errorCode` or `errorMessage` matches an entry |

### Telemetry, Scoping & Fatal Failure Bypass

- Each attempt creates a **child local variable scope** (`FLOW` writes still persist to flow scope; `LOCAL` writes stay isolated to that attempt).
- Every invocation records a distinct `executionSeq`, `invocationId`, and `attemptNumber` (`1..N`) in `step_execution_results` — zero telemetry collisions.
- **Fatal failures bypass retries immediately**: `USER_CANCELLED`, `EXECUTION_CANCELLED`, `WORKER_FENCED`, `LEASE_FENCED`, `DEADLINE_EXCEEDED`, `TEST_CASE_DEADLINE_EXCEEDED`, `BROWSER_CRASHED`, and `TARGET_CRASHED` are never retried.

---

## 3. Structured Error Recovery (`TRY_CATCH` / `TryCatchNode`)

`TryCatchNode` provides `TRY`, `CATCH`, and `FINALLY` child containers.

### Execution Order & Semantics

1. **`TRY` (`tryNodes`)**: Executes sequentially.
   - If `TRY` succeeds, `CATCH` is skipped and `FINALLY` runs.
   - If `TRY` fails with a **non-fatal** failure (`FAILED` / `ERROR`), execution enters `CATCH`.
   - If `TRY` fails with a **fatal** failure (cancellation, worker fencing, deadline exceeded, browser crash), `CATCH` is **bypassed**.
2. **`CATCH` (`catchNodes`)**:
   - Runs in a scoped child variable frame where `${_error}` (or custom `errorVariableName`), `${_error.message}`, and `${_error.code}` are bound to the `TRY` failure details.
   - If `CATCH` succeeds, the `TRY` failure is considered recovered (original `TRY` child failure telemetry remains preserved in the execution tree).
   - If `CATCH` itself fails, `TRY_CATCH` fails with the `CATCH` error after `FINALLY`.
3. **`FINALLY` (`finallyNodes`)**:
   - Always executes **once** (unless a cancellation/fencing guard prevents further execution), regardless of whether `TRY` passed, `TRY` failed and `CATCH` recovered, or `CATCH` failed.
   - If `FINALLY` fails, the `TRY_CATCH` block fails even if `TRY` or `CATCH` had succeeded.

---

## 4. Authoring in the Visual Test Case Editor

- Use **Add Wait**, **Add Retry**, and **Add Try/Catch** in the Test Case Editor toolbar or inside any nested `CONDITIONAL`, `RETRY`, or `TRY_CATCH` container.
- All three nodes support drag-free **Move to Container**, **Reorder (Up/Down)**, **Collapse/Expand** (containers), **Draft Validation**, and **Execution Tree** inspection.
