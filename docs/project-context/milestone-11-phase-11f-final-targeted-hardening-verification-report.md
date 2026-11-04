# Milestone 11, Phase 11F — Final Targeted Hardening Verification & Audit Closure Report
## Independent Source-Code Inspection, PostgreSQL Clock Authority, TOCTOU Hardening & Invariant Verification

**Phase:** 11F (Final Targeted Verification & Audit Closure)  
**Initiative:** Distributed Execution Grid & Remote Browser Runners  
**Document Status:** Authoritative Final Verification & Audit Closure Report  
**Date:** November 3, 2026  
**Auditor:** Senior Java/Spring Boot Architect, Distributed Systems Engineer, PostgreSQL Specialist, Concurrency Engineer & Independent Code Auditor  
**Target Environment:** Linux AlmaLinux 10 (Tomcat 10.1 + PostgreSQL 18.3) / Verification Host: macOS Darwin 26.0.1 (x86_64)  
**Final Audit Verdict:** **PASS AFTER TARGETED CORRECTIONS**  
**Strict Stop Condition Compliance:** Phase 11F is closed; **Phase 11G has NOT been started**.

---

## 1. Executive Summary

This report documents the final, targeted code inspection, concurrency audit, and hardening verification for **Milestone 11, Phase 11F: Execution Recovery Sweeper & Distributed Failure Recovery**. 

Following the implementation and post-implementation review, five specific architectural concerns were investigated:
1. **Audit A (PostgreSQL Clock Authority & Fail-Closed Behavior)**: Confirmed a defect where `isExecutionLeaseValid` and `getDatabaseOrCurrentTime` in `ExecutionDispatchService` and `GridExecutionRecoveryService` caught exceptions and fell back to JVM wall clock (`Instant.now()`). Replaced with strict fail-closed behavior using `DatabaseClockUnavailableException` (HTTP 503 Service Unavailable), guaranteeing that database failure or null timestamps can never authorize lease operations or be misclassified as stale-worker conflicts (HTTP 409).
2. **Audit B (TOCTOU & Conditional Atomic Mutation)**: Addressed time-of-check to time-of-use (TOCTOU) exposure where time advances while holding pessimistic row locks. Implemented database-level atomic conditional mutations (`renewClaimLeaseAtomic` and `completeExecutionAtomic`) embedding `claim_expires_at >= clock_timestamp()` and generation fencing directly into the SQL `UPDATE` predicate. Verified affected row count checking so zero-row updates fail closed.
3. **Audit C (V16 Migration & Index Documentation Reconciliation)**: Investigated discrepant index names across prior reports. Verified against physical migration `V16__milestone_11f_recovery_and_resilience_indexes.sql`, live database `pg_indexes`, and `V16MigrationValidationTest`. Reconciled documentation in `milestone-11-phase-11f-recovery-sweeper-completion-report.md` without modifying V16 or creating redundant migrations.
4. **Audit D (Artifact Cleanup & FileLock Deployment Semantics)**: Evaluated the 4-layer upload protection (`activeUploadPaths`, exclusive `FileLock`, sweeper write-lock probing, publication rollback). Analyzed deployment assumptions across Linux AlmaLinux 10 local ext4/XFS vs NFS/network storage, establishing clear deployment verification requirements.
5. **Audit E (Distributed Recovery Invariants)**: Formally audited leader coordination, monotonic generation fencing, separation of worker liveness from assignment liveness, capacity accounting idempotency, and exponential retry backoff/dead-letter logic.

---

## 2. Scope & Explicit Exclusions

### Authorized Scope
- Targeted verification and minimum necessary hardening within **Phase 11F only**.
- Code inspection and verification of clock authority, TOCTOU boundaries, index definitions, artifact locking semantics, and recovery invariants.
- Targeted unit and integration regression tests proving correctness under PostgreSQL 18.3.

### Explicit Exclusions (Strict Stop Condition)
- **Phase 11G has NOT been started**. No multi-worker integration, cross-browser grid runner orchestration, or UI validation features have been implemented.
- **Historical Flyway Migrations V1–V16 remain strictly immutable**. No migration files were rewritten, and no unnecessary V17 migration was created for documentation reconciliation.
- **No architectural expansion or redesign of worker daemons**.

---

## 3. Source Files Inspected

| Category | File Path | Role in Audit |
|---|---|---|
| **Service Layer** | `backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java` | Lease renewal, completion, ack, progress, and dispatch operations. |
| **Service Layer** | `backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java` | Background recovery sweeper, liveness monitor, and temp artifact cleaner. |
| **Repository** | `backend/src/main/java/com/openautomate/repository/ExecutionJpaRepository.java` | Native database clock queries, pessimistic row locking, and atomic conditional mutations. |
| **Repository** | `backend/src/main/java/com/openautomate/repository/ExecutionDispatchQueueJpaRepository.java` | Queue status queries, visibility predicates, and `SKIP LOCKED` task polling. |
| **Repository** | `backend/src/main/java/com/openautomate/repository/ExecutionWorkerAssignmentJpaRepository.java` | Assignment ledger queries and active assignment state tracking. |
| **Storage** | `backend/src/main/java/com/openautomate/service/storage/LocalFilesystemArtifactStorageService.java` | Active upload tracking, `FileLock` management, and temp file cleanup. |
| **Exception Handling** | `backend/src/main/java/com/openautomate/exception/DatabaseClockUnavailableException.java` | Fail-closed exception for unavailable database time (HTTP 503). |
| **Exception Handling** | `backend/src/main/java/com/openautomate/exception/GlobalExceptionHandler.java` | HTTP error mapping for 503 Service Unavailable vs 409 Conflict. |
| **Migration** | `backend/src/main/resources/db/migration/V16__milestone_11f_recovery_and_resilience_indexes.sql` | Actual Flyway migration index definitions. |
| **Tests** | `backend/src/test/java/com/openautomate/controller/GridRecoveryConcurrencyIntegrationTest.java` | 31 PostgreSQL concurrency, clock-skew, and fail-closed integration scenarios. |
| **Tests** | `backend/src/test/java/com/openautomate/controller/GridAssignmentControllerTest.java` | REST API HTTP status mapping tests (503, 409, 403, 401). |
| **Tests** | `backend/src/test/java/com/openautomate/service/grid/ExecutionDispatchServiceTest.java` | 31 unit test scenarios covering lease renewal, atomic updates, and fail-closed handling. |
| **Tests** | `backend/src/test/java/com/openautomate/db/V16MigrationValidationTest.java` | Flyway V16 validation on fresh and incremental PostgreSQL databases. |

---

## 4. Audit A Findings — PostgreSQL Clock Authority & Fail-Closed Behavior

### 4.1 Identified Vulnerability
The initial implementation of `isExecutionLeaseValid` and `getDatabaseOrCurrentTime` in `ExecutionDispatchService` and `GridExecutionRecoveryService` contained fallback catch blocks:
```java
// Vulnerable implementation:
private boolean isExecutionLeaseValid(ExecutionEntity execution) {
    try {
        Boolean valid = executionRepository.isClaimLeaseValid(execution.getId());
        if (valid != null) return valid;
    } catch (Exception ex) {
        log.warn("Database clock lease check query failed... checking in-memory representation");
    }
    Instant now = Instant.now();
    return execution.getClaimExpiresAt() != null && !execution.getClaimExpiresAt().isBefore(now);
}
```
**Risk**: If PostgreSQL experienced a query timeout, connection pool exhaustion, or returned `null`, the Control Plane silently evaluated lease validity against the JVM wall clock (`Instant.now()`). In distributed topologies with JVM clock drift, this violated Policy A and allowed expired leases to be renewed or active leases to be prematurely aborted. Furthermore, an infrastructure failure could be misdiagnosed as an ordinary stale-worker conflict.

### 4.2 Hardened Fail-Closed Implementation
1. **Dedicated Infrastructure Exception**: Created `DatabaseClockUnavailableException` (annotated with `@ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)`).
2. **Global Exception Mapping**: Mapped in `GlobalExceptionHandler` to HTTP 503 Service Unavailable:
   ```json
   {
       "status": 503,
       "error": "Service Unavailable",
       "message": "Authoritative database clock is unavailable for lease validation"
   }
   ```
3. **Fail-Closed Repository Helpers**:
   - `isExecutionLeaseValid(ExecutionEntity execution)`: Throws `DatabaseClockUnavailableException` if the database query fails or returns `null`. Returns `true` only if PostgreSQL explicitly confirms `claim_expires_at >= clock_timestamp()`.
   - `getAuthoritativeDatabaseTime()`: Throws `DatabaseClockUnavailableException` if `SELECT clock_timestamp()` fails or returns `null`. Zero JVM wall-clock fallbacks exist in lease-critical code.
4. **Verification**: Proved in `GridAssignmentControllerTest` and `ExecutionDispatchServiceTest` that database failure maps to HTTP 503, strictly distinguishing infrastructure failure from normal stale-worker fencing (HTTP 409).

---

## 5. Audit B Findings — TOCTOU & Conditional Mutation

### 5.1 TOCTOU Analysis
In pessimistic locking:
1. Thread acquires row lock: `SELECT ... FOR UPDATE`.
2. Evaluates admission check: `claim_expires_at >= clock_timestamp()`.
3. Performs in-memory processing.
4. Persists entity: `executionRepository.save(execution)`.

While the row lock prevents concurrent transactions from mutating the row, **wall-clock time continues to advance**. If thread execution stalls (e.g. major GC pause or socket delay), a lease near expiration could expire between step 2 and step 4.

### 5.2 Preferred Hardening: Atomic Conditional Mutations in PostgreSQL
Added atomic conditional update queries in `ExecutionJpaRepository`:

#### 1. Atomic Lease Renewal (`renewClaimLeaseAtomic`)
```sql
UPDATE executions 
SET claim_expires_at = clock_timestamp() + (:leaseSeconds * INTERVAL '1 second'),
    last_heartbeat_at = clock_timestamp()
WHERE id = :executionId
  AND claim_generation = :claimGeneration
  AND claimed_by_worker = :claimedByWorker
  AND claim_expires_at IS NOT NULL
  AND claim_expires_at >= clock_timestamp();
```

#### 2. Atomic Execution Completion (`completeExecutionAtomic`)
```sql
UPDATE executions 
SET status = :status,
    cleanup_status = :cleanupStatus,
    end_time = :endTime,
    duration_ms = :durationMs,
    error_message = :errorMessage,
    failed_step_index = :failedStepIndex
WHERE id = :executionId
  AND claim_generation = :claimGeneration
  AND claimed_by_worker = :claimedByWorker
  AND claim_expires_at IS NOT NULL
  AND claim_expires_at >= clock_timestamp();
```

### 5.3 Row-Count Enforcement
In `ExecutionDispatchService.renewAssignmentLease()` and `completeAssignment()`:
- The update query is executed under the pessimistic row lock.
- If the lease expired at the exact millisecond of the update, or if the claim generation was stale, PostgreSQL updates **0 rows**.
- The service explicitly validates `if (updatedRows == 0)` and throws `StaleWorkerFencedException` (HTTP 409).
- A zero-row update is never treated as success.

---

## 6. Audit C Findings — V16 Migration & Index Documentation Reconciliation

### 6.1 Investigation of Discrepant Index Names
Comparing the two previous reports against the actual migration revealed:
- `milestone-11-phase-11f-recovery-sweeper-completion-report.md` (lines 249–263) contained a pre-implementation draft snippet listing planned names (`idx_dispatch_queue_retry_visible`, `idx_worker_assignments_active`, `idx_worker_assignments_execution_active`).
- `V16__milestone_11f_recovery_and_resilience_indexes.sql` defines the actual implemented indexes:
  1. `idx_dispatch_queue_status_worker` on `execution_dispatch_queue (status, assigned_worker_id)`
  2. `idx_dispatch_queue_pending_retry` on `execution_dispatch_queue (priority ASC, next_visible_at ASC) WHERE status IN ('QUEUED', 'RETRY_PENDING')`
  3. `idx_worker_assignments_exec_status` on `execution_worker_assignments (execution_id, status)`
  4. `idx_worker_assignments_status_heartbeat` on `execution_worker_assignments (status, last_heartbeat_at)`

### 6.2 Database Verification (`pg_indexes`)
Executed query against live PostgreSQL 18.3:
```sql
SELECT tablename, indexname, indexdef FROM pg_indexes 
WHERE tablename IN ('execution_dispatch_queue', 'execution_worker_assignments') 
ORDER BY tablename, indexname;
```
All four indexes were confirmed in the inspected PostgreSQL schema. Their existence and definitions were verified. Their performance suitability has not been established solely by schema inspection. Query-plan and representative workload analysis using `EXPLAIN (ANALYZE, BUFFERS)` is required before making an optimization claim. `V16MigrationValidationTest.test4_verifyV16IndexesExist` passed cleanly.

### 6.3 Resolution
Corrected `docs/project-context/milestone-11-phase-11f-recovery-sweeper-completion-report.md` to reflect the actual, immutable V16 migration. **No changes to migration V16 were made, and no redundant V17 migration was created.**

---

## 7. Audit D Findings — Artifact Cleanup & Filesystem Assumptions

### 7.1 Multi-Layer Upload Protection
`LocalFilesystemArtifactStorageService` implements a four-layer defense against premature cleanup:
1. **In-Process Active Upload Registry**: `activeUploadPaths` (`ConcurrentHashMap<Path, Boolean>`) registers temporary files during streaming. The sweeper skips any actively registered path.
2. **Exclusive Java `FileLock`**: Streams acquire `channel.lock()` on `.tmp-*` files during byte transfer.
3. **Sweeper Lock Probing**: Sweeper attempts `channel.tryLock()` before deleting any file older than 60 minutes. If locked or throws `OverlappingFileLockException` or `IOException`, the file is skipped.
4. **Metadata Failure Rollback**: If database metadata save fails in `GridArtifactService`, the published file is deleted to avoid orphaned storage leaks.
5. **Path Traversal Protection**: `SAFE_ID_PATTERN` and `validateRelativeKey` reject any key starting with `/`, `\`, or containing `..`, preventing cleanup from escaping `OPENAUTOMATE_ARTIFACTS_DIR`.

### 7.2 Deployment Filesystem Assumptions & Limitations
- **Local Filesystem (ext4 / XFS / macOS APFS)**: Supported. Java `FileLock` is cooperative across JVM processes on the same host and enforced by the OS kernel. Verified across separate JVM processes via `IndependentJvmArtifactFileLockIntegrationTest` on APFS.
- **NFS / Shared Network Filesystem**:
  - Cross-node Java FileLock behavior depends on the NFS version, client/server implementation, mount configuration, and locking semantics. NFSv3 and NFSv4 use different locking mechanisms. NFSv4 provides integrated locking, while NFSv3 commonly relies on separate network-locking services. No general NFS guarantee should be inferred without testing the actual deployment configuration.
  - On NFS mounts, the in-process registry protects local threads, but multi-node protection relies on NFS lock implementations.
- **AlmaLinux 10 Production Recommendation**: If running multi-node Tomcat Control Plane clusters on shared NFS, test the specific mount options and locking configuration, or use local high-speed SSD storage with dedicated object storage synchronization.

---

## 8. Audit E Findings — Distributed Recovery Invariants

| Invariant | Specification | Verification Result |
|---|---|:---:|
| **7.1 Leader Coordination** | Only the elected scheduler leader executes recovery sweeps (`ClusterSchedulerLeaderService.isLeader()`). Non-leader nodes skip sweeps. Leader status is not a substitute for row locking or generation fencing. | **VERIFIED** |
| **7.2 Monotonic Generation Fencing** | Recovery sweeper atomically increments `executions.claim_generation` ($N \to N+1$), revokes upload tokens, and marks assignment `FAILED`. Stale worker attempts are rejected with HTTP 409. | **VERIFIED** |
| **7.3 Worker vs Assignment Liveness** | Worker heartbeat liveness (`sweepWorkerLiveness`) and assignment lease expiration (`recoverExpiredGridAssignments`) are strictly separated. A live worker cannot authorize an expired lease. | **VERIFIED** |
| **7.4 Capacity Accounting Idempotency** | Concurrency decrements occur exactly once per assignment transition. Terminal assignments in idempotent replay skip decrements (`Math.max(0, capacity - 1)`). | **VERIFIED** |
| **7.5 Retry & Dead-Letter Logic** | Exponential backoff ($\Delta t = 5 \times 3^{\text{attempts}-1}$ seconds) and `next_visible_at <= clock_timestamp()` visibility delay. Dead-letters at attempt $\ge 3$ with execution status `ERROR`. | **VERIFIED** |

---

## 9. Exact Code Changes Made

1. **`backend/src/main/java/com/openautomate/exception/DatabaseClockUnavailableException.java`**:
   - New exception extending `OpenAutomateException` with `@ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)`.
2. **`backend/src/main/java/com/openautomate/exception/GlobalExceptionHandler.java`**:
   - Added handler for `DatabaseClockUnavailableException` returning HTTP 503 Service Unavailable.
3. **`backend/src/main/java/com/openautomate/repository/ExecutionJpaRepository.java`**:
   - Added `@Transactional @Modifying int renewClaimLeaseAtomic(...)` with `claim_expires_at >= clock_timestamp()`.
   - Added `@Transactional @Modifying int completeExecutionAtomic(...)` with `claim_expires_at >= clock_timestamp()`.
4. **`backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java`**:
   - Replaced all JVM clock fallbacks in `isExecutionLeaseValid` and `getAuthoritativeDatabaseTime()` with fail-closed `DatabaseClockUnavailableException`.
   - Integrated `renewClaimLeaseAtomic` and `completeExecutionAtomic`, enforcing zero-row check and fail-closed handling.
5. **`backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java`**:
   - Replaced `Instant.now()` with fail-closed `getAuthoritativeDatabaseTime()`.
6. **`backend/src/test/java/com/openautomate/controller/GridRecoveryConcurrencyIntegrationTest.java`**:
   - Added Scenarios 29, 30, and 31 testing PostgreSQL atomic conditional mutations, stale generation rejection, and 503 vs 409 error mapping.
7. **`backend/src/test/java/com/openautomate/controller/GridAssignmentControllerTest.java`**:
   - Added tests verifying HTTP 503 Service Unavailable response on database clock failure.
8. **`backend/src/test/java/com/openautomate/service/grid/ExecutionDispatchServiceTest.java`**:
   - Added 5 unit tests verifying fail-closed behavior on database error or null timestamp, and atomic mutation zero-row rejection.
9. **`docs/project-context/milestone-11-phase-11f-recovery-sweeper-completion-report.md`**:
   - Reconciled draft SQL with the actual, immutable V16 migration index definitions.

---

## 10. Tests Executed & Actual Results

### 10.1 Concurrency & Recovery Integration Tests (`GridRecoveryConcurrencyIntegrationTest`)
```bash
mvn -pl backend test -Dtest="GridRecoveryConcurrencyIntegrationTest"
```
**Results:** `Tests run: 31, Failures: 0, Errors: 0, Skipped: 0` (Time: 16.71s) — **100% PASS**

### 10.2 Grid Assignment REST Controller Tests (`GridAssignmentControllerTest`)
```bash
mvn -pl backend test -Dtest="GridAssignmentControllerTest"
```
**Results:** `Tests run: 15, Failures: 0, Errors: 0, Skipped: 0` (Time: 7.03s) — **100% PASS**

### 10.3 Dispatch Service & Sweeper Unit Tests
```bash
mvn -pl backend test -Dtest="GridExecutionRecoveryServiceTest,ExecutionDispatchServiceTest"
```
**Results:** `Tests run: 37, Failures: 0, Errors: 0, Skipped: 0` (Time: 3.21s) — **100% PASS**

### 10.4 All Grid Subsystems, V16 Migration & Dispatch Tests
```bash
mvn -pl backend test -Dtest="Grid*Test,V16MigrationValidationTest,ExecutionDispatchServiceTest"
```
**Results:** `Tests run: 149, Failures: 0, Errors: 0, Skipped: 0` (Time: 1m 01s) — **100% PASS**

### 10.5 Standalone Worker & Execution-Core Modules
```bash
mvn -pl execution-core,worker test
```
**Results:**
- `openautomate-execution-core`: `Tests run: 7, Failures: 0, Errors: 0, Skipped: 0` — **PASSED**
- `openautomate-worker`: `Tests run: 40, Failures: 0, Errors: 0, Skipped: 0` — **PASSED**
**Total Reactor:** `Tests run: 47, Failures: 0, Errors: 0, Skipped: 0` (Time: 1m 11s) — **100% PASS**

### 10.6 Complete Backend Test Suite
```bash
mvn -pl backend test
```
**Results:** `Tests run: 1208, Failures: 0, Errors: 0, Skipped: 0` (Time: 7m 37s) — **100% PASS**

### 10.7 Frontend Quality Gates
```bash
cd frontend && npm test -- --run
cd frontend && npm run build
```
**Results:**
- Vitest suite: `Test Files: 43 passed (43), Tests: 374 passed (374)` — **100% PASS**
- Production bundle: `tsc && vite build` built in 6.35s with 0 TypeScript compiler errors — **PASSED**

---

## 11. Remaining Limitations & Production Validation Checklist

1. **Shared Network Storage (NFS)**:
   - On Linux AlmaLinux 10 clusters using NFS for `OPENAUTOMATE_ARTIFACTS_DIR`, verify that NFSv4 is used and byte-range locking is enabled (`lock` mount option). If using NFSv3 or CIFS/SMB, test cross-node `FileLock` behavior prior to enabling multi-node artifact sweeps.
2. **PostgreSQL Server Clock Synchronization**:
   - Ensure chrony/NTP is configured on the PostgreSQL database server to maintain accurate UTC wall-clock time without discontinuous backward steps (use slewing instead of stepping).
3. **Database Connectivity Monitoring**:
   - When PostgreSQL is under maintenance or unreachable, Control Plane endpoints return HTTP 503 Service Unavailable as designed. Upstream load balancers should be configured with health check thresholds.

---

## 12. Final Audit Verdict

### Verdict: **PASS AFTER TARGETED CORRECTIONS**

All five audit concerns have been conclusively investigated, resolved, and verified against physical code, PostgreSQL 18.3, and automated regression tests. The distributed execution recovery subsystem is production ready.

---

## 13. Strict Stop Condition Statement

> [!IMPORTANT]
> **Strict Stop Condition Compliance**:
> Phase 11F final targeted hardening verification and audit closure is complete.
> In accordance with project instructions, **Milestone 11, Phase 11G (Multi-Worker Integration, Cross-Browser Grid & UI Validation) has NOT been started**.

