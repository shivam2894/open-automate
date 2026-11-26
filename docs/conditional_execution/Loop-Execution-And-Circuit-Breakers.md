# Loop Execution & Infinite-Loop Circuit Breakers (Phase 6)

OpenAutomate Phase 6 implements bounded iterative control flow inside the canonical `TestNode` AST (`schemaVersion: "2.0"`):

1. **`LOOP` (`LoopNode`)** — Supports `WHILE`, `REPEAT_UNTIL`, `FOR_EACH`, and `FOR_COUNT`
2. **`LOOP_CONTROL` (`LoopControlNode`)** — Supports `BREAK` and `CONTINUE`

---

## 1. Loop Types & Execution Semantics

### `WHILE` (Pre-Condition)
- Evaluates `condition` (`ConditionGroup`) before each iteration.
- `TRUE`: executes `bodyNodes` (with 1-based `loopIteration`).
- `FALSE`: exits normally with `PASSED`.
- `EVALUATION_ERROR`: aborts immediately with `ERROR`.

### `REPEAT_UNTIL` (Post-Condition)
- Executes `bodyNodes` **at least once** before evaluating `condition`.
- Evaluates `condition` after each iteration:
  - `TRUE`: exits normally with `PASSED`.
  - `FALSE`: continues to the next iteration (up to `maxIterations`).
  - `EVALUATION_ERROR`: aborts immediately with `ERROR`.
- If `BREAK` executes inside the body, the loop exits immediately without evaluating the post-condition. If `CONTINUE` executes, remaining body steps are skipped and the post-condition is still evaluated.

### `FOR_EACH` (Collection Iteration)
- Resolves `collectionVariable` from `ExecutionVariableStack` (supports `Collection<?>`, arrays, JSON array strings such as `["a","b"]`, or comma-separated strings).
- Empty collection completes cleanly with `PASSED` and 0 iterations.
- Null/undefined or invalid non-iterable collection fails deterministically with `INVALID_LOOP_COLLECTION` (`ERROR`).
- Binds `itemVariable` (and optional 0-based `indexVariable`) in a `LOCAL` scope pushed/popped per iteration so loop variables never leak outside the loop.

### `FOR_COUNT` (Fixed Count)
- Executes `bodyNodes` for `0..count-1` (up to `maxIterations`).

---

## 2. Bounded Safety & Infinite-Loop Circuit Breakers

- **Default `maxIterations`:** `100` (when omitted).
- **Hard Maximum (`HARD_MAX_ITERATIONS`):** `1000` (enforced by both `TestCaseValidationService` and `LoopNodeExecutor`).
- Exceeding `maxIterations` aborts deterministically with `FAILED` and `errorCode = MAX_ITERATIONS_EXCEEDED`.
- At every iteration boundary, `LoopNodeExecutor` checks `ExecutionGuard.isCancelled()`, `ExecutionGuard.isFenced()`, and `FlowExecutionContext.isDeadlineExceeded()`.
- Nested loops maintain independent `loopIteration` counters and local variable frames.

---

## 3. `BREAK` & `CONTINUE` (`LOOP_CONTROL`)

- `BREAK` emits `FlowControlSignal.BREAK_LOOP`, marks remaining siblings in the current block as `SKIPPED` (`LOOP_BREAK`), and exits only the **nearest enclosing** `LoopNode`.
- `CONTINUE` emits `FlowControlSignal.CONTINUE_LOOP`, marks remaining siblings in the current iteration as `SKIPPED` (`LOOP_CONTINUE`), and advances to the next iteration of the nearest enclosing `LoopNode`.
- **Static & Runtime Guards:** `TestCaseValidationService` rejects `BREAK`/`CONTINUE` placed outside an enclosing `LoopNode` (`bodyNodes`), and `FlowExecutionEngine` rejects any escaped root loop-control signal with `ERROR`.
- **`TRY / CATCH / FINALLY` & `RETRY` Interaction:** `ConditionalNodeExecutor`, `RetryNodeExecutor`, and `TryCatchNodeExecutor` propagate `BREAK_LOOP` and `CONTINUE_LOOP` cleanly without treating them as failures. `TryCatchNodeExecutor` skips `CATCH` and executes `FINALLY` once before propagating the loop-control signal.
