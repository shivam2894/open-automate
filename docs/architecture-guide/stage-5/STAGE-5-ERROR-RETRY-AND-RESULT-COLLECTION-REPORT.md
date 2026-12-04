# Stage 5 — Error, Retry, and Result Collection Report

**Counts:** `4` retry policy layers, `5` error categories (`executionErrorCatalog.ts`)

---

## 1. 4-Layer Retry Distinction

1. **Browser Action / Locator**: `PlaywrightLocatorResolver` priority fallback (`perLocatorTimeoutMs` 1000–4000ms).
2. **Step / Block (`RetryNodeExecutor`)**: `MAX_ATTEMPTS_LIMIT = 10`, `MAX_BACKOFF_MS = 30,000ms`, bypassed immediately on `FatalFailureClassifier.isFatal()`.
3. **Execution (Local)**: 0 automatic execution-level retries (`ExecutionRecoveryService` transitions expired local runs to `ERROR` / `UNCONFIRMED_TIMEOUT`).
4. **Grid Assignment**: `rejectAssignment()` and `GridExecutionRecoveryService` requeue up to 3 attempts with `5 * 3^(attempts-1)`s backoff (`5s`, `15s`, `45s`) before `DEAD_LETTER` + `ERROR`. Started `RUNNING` runs silent >30s transition to `ERROR` (`OUTCOME_UNKNOWN`) with zero blind redispatch.

---

## 2. Result Collection & Video Failure Precedence

- `StepExecutionResult` carries `invocationId`, `invocationRevision` (1 = `RUNNING`, 2 = terminal), `lifecycleRank` (`StepExecutionStatus`), `uncertain` (when `isNonIdempotent(step)` fails during `DISPATCHED_IN_FLIGHT`), and `consoleErrors`.
- Video finalization failure (`RemoteExecutionRunner` L1091–1129): Rule 1 preserves existing step failures; Rule 2 transitions an otherwise `PASSED` run to `FAILED` (`ARTIFACT_FINALIZATION_FAILURE`).
