# OpenAutomate — Stage 9C: Worker Heartbeats and Lease Recovery Implementation Report

**Status:** Completed & Verified  
**Date:** 2026-10-24  
**Author:** Antigravity Agent  
**Verdict:** **PASS**

---

## 1. Executive Summary & Verdict

Stage 9C implements worker heartbeats, execution lease expiration detection, automated recovery of abandoned or crashed executions, and mandatory transactional claim-generation fencing across all protected write paths.

### Verdict
**PASS**
- All 673 backend tests passing (including targeted unit and PostgreSQL integration tests for heartbeats, lease expiration, compare-and-set recovery, hung-worker permit quarantine, and transactional claim-generation fencing).
- All 159 frontend tests passing across 23 test suites.
- Production backend jar packaged successfully (`openautomate-backend-0.1.0-SNAPSHOT.jar`).
- Frontend production bundle built successfully with zero TypeScript or Vite errors.
- Forward-only Flyway migration `V5__stage_9c_heartbeats_and_lease_recovery.sql` applied and validated against PostgreSQL 18.
- Pre-existing Stage 0–9B functionality (cancellation, parallel execution, Git persistence, artifact storage, RBAC, IDOR prevention) strictly preserved.

---

## 2. Original Stage 9 Analysis and Design Files Reviewed

In accordance with Section 2 of the directive, the following original analysis, planning, and design documents were located and reviewed in full before coding:

1. `docs/project-context/stage-9-planning-and-readiness-assessment.md`:
   - Detailed Phase 3 (Stage 9C) requirements: heartbeat interval, 5-minute lease TTL, sweeper intervals, CAS recovery state machine, startup sweep, and permit quarantine.
2. `docs/architecture.md`:
   - Core architecture specifications, Section 13 (Execution Lifecycle), Section 14 (Persistence Architecture), Section 15 (Security), and Section 16 (Parallel Execution Architecture).
3. `docs/project-context/openautomate-project-context.md`:
   - Lifecycle invariants, execution states (`PENDING`, `RUNNING`, `CANCEL_PENDING`, `CANCELLED`, `COMPLETED`, `FAILED`, `ERROR`), and artifact integrity rules.
4. `docs/project-context/stage-9a-cancellation-implementation-report.md`:
   - Stage 9A accepted baseline for cancellation lifecycle (`CANCEL_PENDING` -> `CANCELLED`), cleanup status (`CLEAN_EXIT`, `BROWSER_LEAK_WARNING`, `UNCONFIRMED_TIMEOUT`), and immutable terminal states.
5. `docs/project-context/stage-9b-parallel-execution-implementation-report.md`:
   - Stage 9B multi-worker parallel execution, two-tier `OpenAutomateConcurrencyGatekeeper` (global=16, project=8), Playwright thread confinement, and result aggregation precedence (`ERROR > CANCELLED > FAILED > PASSED`).

---

## 3. Authoritative Requirements and Accepted Decisions

The authoritative specifications governing Stage 9C are defined in `stage-9-planning-and-readiness-assessment.md` §3.3 ("Phase 3 — Stage 9C: Worker Heartbeats and Lease Recovery"):

1. **5-Minute Lease TTL (`claim_expires_at`)**: Executions are granted a 300-second lease from start or last heartbeat.
2. **Heartbeat Scheduler (`ExecutionHeartbeatService`)**: Periodic renewal every 20 seconds (`openautomate.execution.heartbeat-interval-ms=20000`) conditional on current `claim_generation`.
3. **Claim-Generation Fencing Invariant**: Any recovery or cancellation commits `claim_generation = claim_generation + 1`. A worker holding an older generation must be fenced from committing step results, artifacts, or completion updates.
4. **Automated Recovery Sweeper (`ExecutionRecoveryService`)**: Periodic scan (30s) recovering expired in-flight executions (`status IN ('RUNNING', 'CANCEL_PENDING') AND claim_expires_at < NOW()`) via atomic CAS to `ERROR` (`cleanup_status = 'UNCONFIRMED_TIMEOUT'`).
5. **Application Startup Recovery Sweeper**: Recovers orphaned in-flight executions and suites left by server restarts on `ApplicationReadyEvent`.
6. **Thread and Permit Quarantine**: Withholds concurrency permits from being reused if a worker thread remains active/hung, releasing permits only after confirmed thread death.
7. **Thread Confinement**: Playwright objects remain strictly confined to worker threads; watchdog threads never touch Playwright instances.

---

## 4. Implementation Summary

### 4.1 Schema Migration (`V5__stage_9c_heartbeats_and_lease_recovery.sql`)
- Added to `executions`:
  - `claimed_by_worker VARCHAR(128)`: Identifier of worker thread/host.
  - `claim_expires_at TIMESTAMPTZ`: Lease expiration timestamp.
  - `claim_generation BIGINT NOT NULL DEFAULT 1`: Monotonically increasing fencing counter.
  - `last_heartbeat_at TIMESTAMPTZ`: Timestamp of last successful heartbeat.
- Added to `step_execution_results`:
  - `claim_generation BIGINT NOT NULL DEFAULT 1`: Generation under which step was recorded.
- Added to `execution_artifacts`:
  - `claim_generation BIGINT NOT NULL DEFAULT 1`: Generation under which artifact was recorded.
- Added partial B-tree indexes for high-throughput lease sweepers:
  - `idx_executions_active_lease`: ON `executions (claim_expires_at)` WHERE `status IN ('RUNNING', 'CANCEL_PENDING')`.
  - `idx_executions_claim_gen`: ON `executions (id, claim_generation)`.

### 4.2 Worker Heartbeat Service (`ExecutionHeartbeatService`)
- Manages in-flight execution registrations: `registerExecution(executionId, claimGeneration)`.
- Scheduled fixed-rate task (every 20s) extends `claim_expires_at = NOW() + INTERVAL '300 seconds'` via atomic database update matching `claim_generation = :generation`.
- Detects fencing or external cancellation when update returns 0 affected rows. Immediately unregisters the execution and flags `isFenced(executionId) == true`.
- Workers check `isFenced()` before executing each test step and abort promptly if fenced.

### 4.3 Claim-Generation Fencing Enforcement
- **Transactional Row Lock**: `ExecutionReportFilesystemService.saveExecutionReport` executes within `@Transactional` and calls `executionJpaRepository.findByIdForShare(id)` (`SELECT ... FOR SHARE`).
- **Generation Check**: If `entity.getClaimGeneration() > result.getClaimGeneration()`, it throws `StaleWorkerFencedException` with message `"Worker with generation X is fenced out by newer generation Y"`.
- **Atomic Rollback**: The transaction rolls back, preventing stale steps or artifacts from being inserted.
- **Conditional Completion**: `finalizeExecutionFenced` and `finalizeCancellationFenced` update `executions` where `claim_generation = :generation`. If 0 rows are updated, the stale worker's completion update is rejected.

### 4.4 Automated Recovery Service (`ExecutionRecoveryService`)
- **Periodic Sweeper (`sweepExpiredExecutions`)**:
  - Finds executions where `status IN ('RUNNING', 'CANCEL_PENDING') AND claim_expires_at < NOW()`.
  - Atomically updates row: `SET status = 'ERROR', cleanup_status = 'UNCONFIRMED_TIMEOUT', claim_generation = claim_generation + 1`.
  - Atomic compare-and-set prevents recovery races between concurrent sweeper threads.
  - Logs structured project security audit event `EXECUTION_RECOVERY`.
- **Application Startup Sweeper (`recoverOrphanedExecutionsOnStartup`)**:
  - Listens for `ApplicationReadyEvent`.
  - Recovers any orphaned `RUNNING` or `CANCEL_PENDING` executions and suites left by previous application restarts.

### 4.5 Hung-Worker Permit Quarantine (`OpenAutomateConcurrencyGatekeeper`)
- Enhanced `WorkerPermit`:
  - Implements `quarantine(Thread workerThread)`.
  - If a worker lease expires or cleanup fails while the worker thread is still alive, the permit is not immediately returned to the free semaphore pool.
  - Background `quarantine-monitor` thread monitors the thread and releases the permit back to the global and project semaphores only when `workerThread.isAlive() == false`.

### 4.6 Frontend Status Visibility (`ExecutionResultsModal.tsx`)
- Displays `Gen #<claimGeneration>` badge in the modal header.
- Displays `Worker: <claimedByWorker>` badge.
- Displays `Cleanup: <cleanupStatus>` badge.
- When `cleanupStatus === 'UNCONFIRMED_TIMEOUT'`, renders an alert banner:
  > **Warning: Unconfirmed Worker Cleanup**: Browser or worker process termination could not be verified. The execution was recovered after lease expiration.

---

## 5. Recovery State Machine Transitions

| Current Status | Event / Condition | Action / CAS Update | Target Status | Cleanup Status | Generation |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `RUNNING` | Lease expired (`claim_expires_at < NOW()`) | Sweeper atomic CAS | `ERROR` | `UNCONFIRMED_TIMEOUT` | Incremented (`G + 1`) |
| `CANCEL_PENDING` | Lease expired (`claim_expires_at < NOW()`) | Sweeper atomic CAS | `ERROR` | `UNCONFIRMED_TIMEOUT` | Incremented (`G + 1`) |
| `RUNNING` | Startup recovery sweep | ApplicationReadyEvent CAS | `ERROR` | `UNCONFIRMED_TIMEOUT` | Incremented (`G + 1`) |
| `CANCEL_PENDING` | Startup recovery sweep | ApplicationReadyEvent CAS | `ERROR` | `UNCONFIRMED_TIMEOUT` | Incremented (`G + 1`) |
| `PASSED` / `FAILED` | Any recovery sweep | Ineligible (ignored by query) | *Unchanged* | *Unchanged* | *Unchanged* |
| `ERROR` / `CANCELLED` | Any recovery sweep | Ineligible (ignored by query) | *Unchanged* | *Unchanged* | *Unchanged* |

---

## 6. Concurrency and Fencing Invariant Verification Matrix

| Protected Write Path | Mechanism | Test Coverage | Result |
| :--- | :--- | :--- | :--- |
| **Heartbeat Lease Renewal** | Conditional update on `claim_generation = :gen` | `ExecutionHeartbeatServiceTest.shouldRenewHeartbeatForValidGeneration`<br/>`ExecutionFencingIntegrationTest.testHeartbeatGenerationValidation` | **PASS** (Zero rows affected if fenced) |
| **Step Execution Results** | `SELECT FOR SHARE` on parent execution row + generation check before insert | `ExecutionFencingIntegrationTest.testLeaseExpirationAndStaleWorkerFencing` | **PASS** (Throws `StaleWorkerFencedException`, rolls back) |
| **Execution Artifacts** | Carries `claim_generation` + parent generation check | `ExecutionFencingIntegrationTest.testLeaseExpirationAndStaleWorkerFencing` | **PASS** (Stale artifacts rejected) |
| **Terminal Completion** | `finalizeExecutionFenced(..., claimGeneration)` | `ExecutionFencingIntegrationTest.testLeaseExpirationAndStaleWorkerFencing` | **PASS** (0 rows updated if fenced) |
| **Cancellation Finalization**| `finalizeCancellationFenced(..., claimGeneration)` | `ExecutionCancellationLifecycleTest` | **PASS** (Atomic fenced transition) |
| **Recovery CAS Race** | Atomic single-statement update advancing `claim_generation` | `ExecutionRecoveryServiceTest.testRecoverExpiredExecutionCasRaceSafety` | **PASS** (Only one winner, idempotent) |
| **Hung-Worker Quarantine** | Semaphore permit withheld until thread termination | `OpenAutomateConcurrencyGatekeeperTest.testQuarantinePermitWithheldUntilThreadDeath` | **PASS** (Capacity protected from hung threads) |

---

## 7. Frontend Completeness Matrix

| Requirement / View | Expected Behavior | Status | Evidence |
| :--- | :--- | :--- | :--- |
| **Claim Generation Display** | Header displays badge `Gen #<N>` | **PASS** | `ExecutionResultsModal.tsx` line 160 |
| **Worker Identity Display** | Header displays badge `Worker: <workerId>` | **PASS** | `ExecutionResultsModal.tsx` line 166 |
| **Cleanup Status Display** | Header displays badge `Cleanup: <status>` | **PASS** | `ExecutionResultsModal.tsx` line 172 |
| **Unconfirmed Cleanup Alert** | Amber warning banner rendered when `cleanupStatus === 'UNCONFIRMED_TIMEOUT'` | **PASS** | `ExecutionResultsModal.tsx` lines 180–186 |
| **TypeScript Definitions** | Types include `claimGeneration`, `claimedByWorker`, `claimExpiresAt`, `lastHeartbeatAt` | **PASS** | `frontend/src/types/index.ts` |
| **Frontend Production Build** | Zero TypeScript compiler errors or Vite build failures | **PASS** | `npm run build` completed in 3.75s |
| **Frontend Test Suite** | 159 tests passing across 23 test suites | **PASS** | `npm test -- --run` (159 passed) |

---

## 8. Test Execution Evidence

### 8.1 Targeted Stage 9C Tests
Command: `mvn test -Dtest=ExecutionHeartbeatServiceTest,ExecutionRecoveryServiceTest,OpenAutomateConcurrencyGatekeeperTest,ExecutionFencingIntegrationTest`
```
[INFO] Running com.openautomate.persistence.ExecutionFencingIntegrationTest
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 10.36 s
[INFO] Running com.openautomate.service.execution.ExecutionRecoveryServiceTest
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.945 s
[INFO] Running com.openautomate.service.execution.OpenAutomateConcurrencyGatekeeperTest
[INFO] Tests run: 7, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.854 s
[INFO] Running com.openautomate.service.execution.ExecutionHeartbeatServiceTest
[INFO] Tests run: 4, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.027 s
[INFO] 
[INFO] Results:
[INFO] Tests run: 16, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

### 8.2 Execution and Parallel Suite Tests
Command: `mvn test -Dtest='*Execution*Test'`
```
[INFO] Results:
[INFO] Tests run: 94, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

### 8.3 Full Backend Test Suite
Command: `mvn test`
```
[INFO] Results:
[INFO] Tests run: 673, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
[INFO] Total time: 04:41 min
```

### 8.4 Backend Production Packaging
Command: `mvn package -DskipTests`
```
[INFO] Building jar: /Users/shivam/Desktop/open-automate/backend/target/openautomate-backend-0.1.0-SNAPSHOT.jar
[INFO] BUILD SUCCESS
```

### 8.5 Full Frontend Test Suite
Command: `npm test -- --run`
```
Test Files  23 passed (23)
     Tests  159 passed (159)
  Duration  10.82s
```

### 8.6 Frontend Production Build
Command: `npm run build`
```
✓ 1622 modules transformed.
dist/index.html                   0.85 kB │ gzip:   0.48 kB
dist/assets/index-D0eX4Mq6.css   65.81 kB │ gzip:  11.08 kB
dist/assets/index-CWvwS9yr.js   743.72 kB │ gzip: 157.22 kB
✓ built in 3.75s
```

---

## 9. Files Changed

### Backend Files Added
- `backend/src/main/resources/db/migration/V5__stage_9c_heartbeats_and_lease_recovery.sql`: Flyway migration for lease and fencing schema.
- `backend/src/main/java/com/openautomate/exception/StaleWorkerFencedException.java`: Exception thrown when a stale worker attempts protected writes.
- `backend/src/main/java/com/openautomate/service/execution/ExecutionHeartbeatService.java`: Periodic worker heartbeat renewal daemon.
- `backend/src/main/java/com/openautomate/service/execution/ExecutionRecoveryService.java`: Expired lease detector, sweeper, and startup recovery service.
- `backend/src/test/java/com/openautomate/service/execution/ExecutionHeartbeatServiceTest.java`: Unit tests for heartbeat daemon.
- `backend/src/test/java/com/openautomate/service/execution/ExecutionRecoveryServiceTest.java`: Unit tests for expired lease recovery and CAS race handling.
- `backend/src/test/java/com/openautomate/persistence/ExecutionFencingIntegrationTest.java`: PostgreSQL integration tests proving generation fencing on step results, artifacts, and heartbeats.

### Backend Files Modified
- `backend/src/main/java/com/openautomate/config/OpenAutomateProperties.java`: Added lease TTL (300s), heartbeat interval (20s), recovery interval (30s).
- `backend/src/main/java/com/openautomate/model/execution/ExecutionResult.java`: Added lease and claim generation fields.
- `backend/src/main/java/com/openautomate/model/execution/StepExecutionResult.java`: Added claim generation field.
- `backend/src/main/java/com/openautomate/dto/execution/ExecutionResponse.java`: Added lease and generation fields to API response DTO.
- `backend/src/main/java/com/openautomate/repository/entity/ExecutionEntity.java`: Added JPA columns and model mappings.
- `backend/src/main/java/com/openautomate/repository/entity/StepExecutionResultEntity.java`: Added `claim_generation` column.
- `backend/src/main/java/com/openautomate/repository/entity/ExecutionArtifactEntity.java`: Added `claim_generation` column.
- `backend/src/main/java/com/openautomate/repository/ExecutionJpaRepository.java`: Added `findByIdForShare`, `updateHeartbeat`, `finalizeExecutionFenced`, `finalizeCancellationFenced`, `findExpiredExecutions`, `recoverExpiredExecution`, `recoverOrphanedOnStartup` with `clearAutomatically = true`.
- `backend/src/main/java/com/openautomate/repository/SuiteExecutionJpaRepository.java`: Added `recoverOrphanedSuitesOnStartup` with `clearAutomatically = true`.
- `backend/src/main/java/com/openautomate/service/execution/OpenAutomateConcurrencyGatekeeper.java`: Added permit quarantine logic withholding capacity for active hung threads.
- `backend/src/main/java/com/openautomate/service/execution/ExecutionReportFilesystemService.java`: Enforced generation check under parent row lock (`SELECT FOR SHARE`).
- `backend/src/main/java/com/openautomate/service/execution/ExecutionService.java`: Integrated heartbeat registration/unregistration, pre-step fencing checks, and conditional completion updates.
- `backend/src/test/java/com/openautomate/persistence/DevDatabaseMigrationVerificationTest.java`: Updated migration count verification to 5.
- `backend/src/test/java/com/openautomate/service/execution/OpenAutomateConcurrencyGatekeeperTest.java`: Added permit quarantine test.

### Frontend Files Modified
- `frontend/src/types/index.ts`: Added `claimGeneration`, `claimedByWorker`, `claimExpiresAt`, `lastHeartbeatAt` to `ExecutionResult` and `StepExecutionResult`.
- `frontend/src/components/execution/ExecutionResultsModal.tsx`: Added badges for claim generation, worker id, cleanup status, and unconfirmed timeout alert.

### Documentation Files Modified
- `docs/architecture.md`: Updated Stage 9 roadmap; added Section 17 documenting Worker Heartbeats, Lease Recovery & Claim-Generation Fencing Architecture.

---

## 10. Repository and Operational Safety

- **Working Tree Preservation**: All pre-existing modified, staged, and untracked files from Stages 9A and 9B were strictly preserved.
- **Prohibited Operations**: Zero `git reset --hard`, zero `git clean`, zero branch switching, zero commits or pushes.
- **Database Safety**: Zero drops, truncations, or schema resets. All changes were applied through forward-only migration `V5`.
- **Phase Boundary Guarantee**: Stages 9D, 9E, and 9F remain completely untouched.
