# Milestone 11, Phase 11F — Final State-Machine, Capacity Accounting & Regression Verification Report

**Phase:** 11F (Final State-Machine, Capacity Accounting & Regression Verification)  
**Initiative:** Distributed Execution Grid & Remote Browser Runners  
**Document Status:** Authoritative Final Verification Deliverable  
**Date:** November 3, 2026  
**Auditor / Architect:** Senior Java/Spring Boot Architect, PostgreSQL Specialist, Concurrency Engineer & Systems Auditor  
**Local Host Environment:** macOS Darwin 26.0.1 (x86_64), Apple APFS, PostgreSQL 18.3, OpenJDK 17.0.16  
**Target Production Environment:** AlmaLinux 10 (Tomcat 10.1 + PostgreSQL 18.3)  
**Overall Verdict:** **PASS AFTER TARGETED CORRECTIONS**  
**Strict Stop Condition Statement:** Milestone 11, Phase 11F is closed; **Milestone 11 Phase 11G has NOT been started**.

---

## 1. Executive Summary

This deliverable provides the authoritative source-code inspection, architectural analysis, defect corrections, and full backend regression verification for **Milestone 11, Phase 11F: Execution Recovery Sweeper & Distributed Failure Recovery**.

Three specific architectural questions raised following prior audits were investigated against actual source implementations, PostgreSQL 18.3 transactional mechanics, and executable integration suites:

1. **Audit A (Cancellation State-Machine and Atomic SQL Update Predicates)** — **DEFECT CONFIRMED AND CORRECTED**:
   - `renewClaimLeaseAtomic()` and `completeExecutionAtomic()` previously included `'CANCELLED'` in their allowed status predicate: `status IN ('RUNNING', 'CANCEL_PENDING', 'CANCELLED')`.
   - Inspection of OpenAutomate domain rules confirmed that `CANCELLED` is explicitly a terminal state (`ExecutionStatus.isTerminal() == true`).
   - Permitting `CANCELLED` in `completeExecutionAtomic()` created a race window where a delayed worker completion could execute an update against an already-cancelled execution, overwriting its final duration, end time, and terminal status.
   - Removed `'CANCELLED'` from both atomic update queries in `ExecutionJpaRepository`. Both queries now strictly enforce `status IN ('RUNNING', 'CANCEL_PENDING')`.
   - In `ExecutionDispatchService.renewAssignmentLease()`, when an execution is already `CANCELLED`, the control plane acknowledges cancellation to the worker (`cancellationRequested = true`) without executing a database update or extending the claim lease.
   - In `ExecutionDispatchService.completeAssignment()`, when an execution is already `CANCELLED`, the terminal execution record in PostgreSQL is protected from modification; the assignment is transitioned to `CANCELLED`, worker capacity is released exactly once, and an idempotent cancellation response is returned.

2. **Audit B (Capacity Release for Multiple Finalized Assignments)** — **DEFECT CONFIRMED AND CORRECTED**:
   - In `GridExecutionRecoveryService`, `decrementWorkerActiveConcurrency()` decremented `activeConcurrency` by exactly 1 (`Math.max(0, w.getActiveConcurrency() - 1)`).
   - When `finalizeActiveAssignments()` transitioned multiple active assignments for an execution (e.g. 3 active attempts), the recovery sweeper only invoked `decrementWorkerActiveConcurrency()` once, releasing only 1 capacity slot instead of 3.
   - Refactored `finalizeActiveAssignments()` so that capacity is decremented for the assigned worker of each individual assignment that actually transitions from active (`ASSIGNED`, `RUNNING`) to a terminal state (`FAILED`, `CANCELLED`).
   - Removed redundant external decrement calls in requeue, dead-letter, and cancellation flows. If an assignment was already terminal or if zero active assignments were transitioned, zero capacity is released.
   - Added PostgreSQL-backed concurrency tests proving that 3 finalized active assignments release exactly 3 capacity slots, replay releases zero slots, and transactional rollback restores consistent capacity and assignment records.

3. **Audit C (Full Backend Regression Test Suite)** — **PASS**:
   - Executed the complete backend Maven test suite (`mvn -pl backend test`).
   - **1,218 tests executed: 1,218 passed, 0 failures, 0 errors, 0 skipped** (Execution time: 07:38 min).
   - Executed the shared reactor test suite (`mvn test -pl execution-core,worker`).
   - **47 tests executed: 47 passed, 0 failures, 0 errors, 0 skipped** (`execution-core`: 7, `worker`: 40).
   - Total regression test count: **1,265 tests passed across the platform with zero failures**.

---

## 2. Scope & Prohibitions Enforced

### Authorized Scope
- Source-level inspection, defect correction, and verification within **Phase 11F only**.
- State-machine status predicates in `ExecutionJpaRepository` and `ExecutionDispatchService`.
- Multi-assignment capacity accounting in `GridExecutionRecoveryService`.
- PostgreSQL-backed integration testing and full backend regression execution.
- Documentation of findings and deployment limitations.

### Strict Prohibitions Enforced
- **Milestone 11 Phase 11G has NOT been started.**
- **No multi-worker integration or cross-browser grid runner orchestration.**
- **No modification of historical Flyway migrations V1–V16; zero new migrations created.**
- **No weakening of existing test assertions.**
- **Zero fabricated filesystem or performance evidence.**

---

## 3. Audit A — Cancellation State-Machine and Atomic SQL Update Predicates

### 3.1 State-Machine Semantics & Investigation

Inspection of `ExecutionStatus.java`, `ExecutionService.java`, and `ExecutionDispatchService.java` revealed the authoritative lifecycle rules:

```java
public enum ExecutionStatus {
    QUEUED,
    RUNNING,
    PASSED,
    FAILED,
    ERROR,
    CANCEL_PENDING,
    CANCELLED;

    public boolean isTerminal() {
        return this == PASSED || this == FAILED || this == ERROR || this == CANCELLED;
    }
}
```

1. **User Cancellation While Running**:
   - `ExecutionService.cancelExecution()` transitions `RUNNING -> CANCEL_PENDING` (and sets `cancellationRequestedAt = now`).
   - `CANCEL_PENDING` is an **active, non-terminal** state indicating cancellation has been requested but teardown/accounting is incomplete.
2. **Worker Lease Heartbeat During Cancellation**:
   - Worker calls `POST /heartbeat` (`ExecutionDispatchService.renewAssignmentLease()`).
   - When status is `CANCEL_PENDING`, `renewClaimLeaseAtomic()` extends the lease window (allowing time for graceful Playwright teardown, log flushing, and artifact upload) and returns `cancellationRequested = true`.
   - The worker receives `cancellationRequested = true`, aborts step execution, marks remaining steps `SKIPPED`, and sends `POST /complete`.
3. **Execution Completion Transition**:
   - When worker calls `completeAssignment()` on an execution in `CANCEL_PENDING`:
     `finalStatus` is strictly forced to `ExecutionStatus.CANCELLED`.
     `completeExecutionAtomic()` transitions `CANCEL_PENDING -> CANCELLED`.
     Once status is `CANCELLED`, the execution has reached its permanent terminal state.

### 3.2 Defect Confirmation: Status Predicates in Native SQL

In the previous audit, `renewClaimLeaseAtomic()` and `completeExecutionAtomic()` were modified to include `'CANCELLED'`:
```sql
AND status IN ('RUNNING', 'CANCEL_PENDING', 'CANCELLED')
```

#### Why is `CANCELLED` problematic in `renewClaimLeaseAtomic()`?
A cancelled execution is terminal. Extending its claim lease (`claim_expires_at`) in PostgreSQL contradicts terminal immutability. While the worker needs to be notified that cancellation occurred (`cancellationRequested = true`), the database claim lease should not be extended.

#### Why is `CANCELLED` problematic in `completeExecutionAtomic()`?
`completeExecutionAtomic()` updates `status, cleanup_status, end_time, duration_ms, error_message, failed_step_index`. If `CANCELLED` is allowed in the `WHERE` clause, a delayed worker request arriving after cancellation completed could overwrite the execution record.

### 3.3 Source Changes Made

1. **`ExecutionJpaRepository.java`**:
   Updated both `renewClaimLeaseAtomic()` and `completeExecutionAtomic()` to strictly allow only active, non-terminal statuses:
   ```sql
   AND status IN ('RUNNING', 'CANCEL_PENDING')
   ```
   No terminal state (`PASSED`, `FAILED`, `ERROR`, `CANCELLED`) can be matched or updated by either native query.

2. **`ExecutionDispatchService.java` (`renewAssignmentLease`)**:
   Added explicit check when `execution.getStatus() == ExecutionStatus.CANCELLED`:
   ```java
   if (execution.getStatus() == ExecutionStatus.CANCELLED) {
       log.info("Heartbeat on cancelled execution [{}]: acknowledging cancellation to worker [{}] without lease renewal.",
               execution.getId(), expectedWorkerIdentity);
       Instant dbNow = getAuthoritativeDatabaseTime();
       assignment.setLastHeartbeatAt(dbNow);
       assignmentRepository.save(assignment);
       return new AssignmentHeartbeatResponseDto(true, execution.getClaimExpiresAt(), true);
   }
   ```
   Acknowledges cancellation to the worker without updating the database lease on a terminal execution.

3. **`ExecutionDispatchService.java` (`completeAssignment`)**:
   Added explicit check when `execution.getStatus() == ExecutionStatus.CANCELLED`:
   ```java
   if (execution.getStatus() == ExecutionStatus.CANCELLED) {
       log.info("Execution [{}] is already CANCELLED. Finalizing assignment [{}] and preserving cancellation.",
               execution.getId(), assignmentId);
       assignment.setStatus(AssignmentStatus.CANCELLED);
       assignment.setCompletedAt(now);
       assignment.setErrorSummary(request.getErrorMessage());
       int graceSeconds = properties.getGrid() != null ? properties.getGrid().getUploadGracePeriodSeconds() : 300;
       assignment.setUploadTokenExpiresAt(now.plusSeconds(graceSeconds));
       assignmentRepository.save(assignment);

       workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId).ifPresent(w -> {
           w.setActiveConcurrency(Math.max(0, w.getActiveConcurrency() - 1));
           if (w.getStatus() == WorkerStatus.BUSY && w.getActiveConcurrency() < w.getMaxConcurrency()) {
               w.setStatus(WorkerStatus.ONLINE);
           }
           workerRepository.save(w);
       });

       queueRepository.findByExecutionId(execution.getId()).ifPresent(q -> {
           q.setStatus(DispatchQueueStatus.CANCELLED);
           queueRepository.save(q);
       });

       return new AssignmentCompleteResponseDto(true, execution.getId(), ExecutionStatus.CANCELLED.name());
   }
   ```
   Protects the PostgreSQL `executions` table from dirty-check or SQL overwrites, finalizes the assignment, decrements capacity once, and returns `status: CANCELLED`.

---

## 4. Audit B — Capacity Release for Multiple Finalized Assignments

### 4.1 Capacity Model Representation

Worker capacity in OpenAutomate is modeled as follows:
- **`ExecutionWorkerEntity.maxConcurrency`**: Total task slots provisioned on the worker daemon (e.g. 5).
- **`ExecutionWorkerEntity.activeConcurrency`**: Current reserved task slots held by in-flight assignments (e.g. 3).
- **Available capacity**: `maxConcurrency - activeConcurrency` (e.g. 5 - 3 = 2).
- When `activeConcurrency >= maxConcurrency`, worker status is `WorkerStatus.BUSY`.
- When `activeConcurrency < maxConcurrency`, worker status is `WorkerStatus.ONLINE`.

### 4.2 Defect Confirmation: Multi-Assignment Decrement Accounting

Previously, `finalizeActiveAssignments()` returned the count of active assignments found:
```java
int finalizedCount = finalizeActiveAssignments(executionId, ...);
if (finalizedCount > 0) {
    decrementWorkerActiveConcurrency(staleWorkerIdentity, queue.getAssignedWorkerId(), queue.getAssignedWorkerIncarnationId());
}
```
Inside `decrementWorkerActiveConcurrency()`:
```java
w.setActiveConcurrency(Math.max(0, w.getActiveConcurrency() - 1));
```
**Consequence**: If an execution had 3 active assignments (e.g. previous attempts or parallel retries), `finalizedCount` was 3, but `decrementWorkerActiveConcurrency()` was only called once, decrementing `activeConcurrency` by only 1 (3 -> 2) instead of 3 (3 -> 0).

### 4.3 Source Changes Made

In `GridExecutionRecoveryService.java`:
1. Updated `finalizeActiveAssignments()` to release exactly 1 capacity slot for each active assignment transitioned to terminal:
   ```java
   private int finalizeActiveAssignments(String executionId, AssignmentStatus terminalStatus,
                                          String errorSummary, Instant now, boolean revokeUploadToken) {
       List<ExecutionWorkerAssignmentEntity> activeAssignments = assignmentRepository.findActiveByExecutionId(executionId);
       int count = 0;
       for (ExecutionWorkerAssignmentEntity assignment : activeAssignments) {
           assignment.setStatus(terminalStatus);
           assignment.setErrorSummary(errorSummary);
           assignment.setCompletedAt(now);
           if (revokeUploadToken) {
               assignment.setUploadTokenRevoked(true);
           }
           assignmentRepository.save(assignment);

           // Exactly-once capacity accounting: release exactly 1 capacity slot for each active assignment transitioned to terminal
           decrementWorkerActiveConcurrency(null, assignment.getWorkerId(), assignment.getWorkerIncarnationId());
           count++;
       }
       return count;
   }
   ```
2. Removed redundant external calls to `decrementWorkerActiveConcurrency()` at lines 378, 419, and 473.
3. Because `decrementWorkerActiveConcurrency()` is now invoked per transitioned active assignment:
   - 1 active assignment finalized -> releases 1 capacity slot.
   - 3 active assignments finalized -> releases 3 capacity slots.
   - 0 active assignments finalized -> releases 0 capacity slots.
   - Replay recovery -> `findActiveByExecutionId()` returns empty -> releases 0 slots.
   - Completion racing with recovery -> whichever runs first under lock finalizes the assignment; the second sees 0 active assignments -> releases capacity once.

---

## 5. PostgreSQL-Backed Concurrency & Invariant Verification

Four dedicated integration test scenarios were added to `GridRecoveryConcurrencyIntegrationTest.java`:

| Scenario | Objective | Initial State | Transition / Action | Expected Final State | Actual Result |
|---|---|---|---|---|---|
| **Scenario 36** | Lease renewal state transitions (`RUNNING`, `CANCEL_PENDING`, `CANCELLED`) | `RUNNING`: 1<br/>`CANCEL_PENDING`: 1<br/>`CANCELLED`: 1 | Heartbeat sent to all three executions | `RUNNING`: lease renewed, cancel=false<br/>`CANCEL_PENDING`: lease renewed, cancel=true<br/>`CANCELLED`: 0 atomic rows updated, cancel=true acknowledged without extending lease | **PASS** |
| **Scenario 37** | Completion during `CANCEL_PENDING` and delayed completion on `CANCELLED` | `CANCEL_PENDING`: 1<br/>`CANCELLED`: 1 (duration: 400ms) | Worker reports `status: PASSED` | `CANCEL_PENDING` -> `CANCELLED`<br/>`CANCELLED` preserved, duration untouched at 400ms | **PASS** |
| **Scenario 38** | Multi-assignment exact capacity release | Worker max: 5, active: 3.<br/>3 active assignments in DB | Recovery sweep executed on execution | All 3 assignments -> `FAILED`.<br/>Worker activeConcurrency: 3 -> 0.<br/>Available capacity: 5.<br/>Replay sweep: 0 slots released (stays 0). | **PASS** |
| **Scenario 39** | Transaction rollback preserves capacity and assignment consistency | Worker active: 2.<br/>Assignment: `RUNNING` | Transaction Template mutates worker (2 -> 1) and assignment (`COMPLETED`), then throws exception | Worker activeConcurrency rolled back to 2.<br/>Assignment rolled back to `RUNNING`. | **PASS** |

### Execution Command & Result:
```bash
mvn -pl backend test -Dtest="GridRecoveryConcurrencyIntegrationTest"
```
**Results:** `Tests run: 39, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 17.17 s` — **100% PASS**

---

## 6. Audit C — Full Backend & Reactor Regression Results

### 6.1 Full Backend Test Suite
```bash
mvn -pl backend test
```
- **Tests run**: **1,218**
- **Passed**: **1,218**
- **Failures**: **0**
- **Errors**: **0**
- **Skipped**: **0**
- **Build Result**: **BUILD SUCCESS**
- **Execution Time**: **07:38 min**

### 6.2 Execution-Core & Worker Reactor Test Suite
```bash
mvn test -pl execution-core,worker
```
- **openautomate-execution-core**: 7 tests run, 0 failures, 0 errors, 0 skipped (Time: 11.046 s)
- **openautomate-worker**: 40 tests run, 0 failures, 0 errors, 0 skipped (Time: 59.314 s)
- **Reactor Total**: **47 tests run, 47 passed, 0 failures**
- **Build Result**: **BUILD SUCCESS**

---

## 7. Remaining Filesystem Deployment Limitations (Documented Only)

As required by Section 6:
- **Local Host Tested**: macOS Darwin 26.0.1 on Apple APFS (`apfs, sealed, local, read-only, journaled` root with read-write `/System/Volumes/Data`).
- **Physical AlmaLinux 10 Validation**: Real AlmaLinux 10 deployment with ext4/XFS local filesystem and Tomcat 10.1 must be validated during staging deployment.
- **Shared Network Storage (NFS)**: Cross-node locking on shared NFS requires staging validation on the specific target NFS server and mount configuration (evaluating NFSv4 integrated locking vs. NFSv3 `statd`/`lockd`).

---

## 8. Exact Files Changed

1. **[`backend/src/main/java/com/openautomate/repository/ExecutionJpaRepository.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/ExecutionJpaRepository.java)**
   - Removed `'CANCELLED'` from `renewClaimLeaseAtomic()` (`status IN ('RUNNING', 'CANCEL_PENDING')`).
   - Removed `'CANCELLED'` from `completeExecutionAtomic()` (`status IN ('RUNNING', 'CANCEL_PENDING')`).
2. **[`backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java)**
   - Updated `renewAssignmentLease()` to acknowledge cancellation on `CANCELLED` executions without updating the database claim lease.
   - Updated `completeAssignment()` to safely handle `CANCELLED` executions without calling `completeExecutionAtomic()`, protecting the PostgreSQL record from overwrite while releasing worker capacity.
3. **[`backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java)**
   - Refactored `finalizeActiveAssignments()` to decrement capacity for each transitioned active assignment.
   - Removed redundant external decrement calls in requeue, dead-letter, and cancellation flows.
4. **[`backend/src/test/java/com/openautomate/controller/GridRecoveryConcurrencyIntegrationTest.java`](file:///Users/shivam/Desktop/open-automate/backend/src/test/java/com/openautomate/controller/GridRecoveryConcurrencyIntegrationTest.java)**
   - Added Scenario 36 (Lease renewal status transitions).
   - Added Scenario 37 (Completion during `CANCEL_PENDING` and delayed completion on `CANCELLED`).
   - Added Scenario 38 (Multi-assignment exact capacity release: 3 finalized -> 3 released).
   - Added Scenario 39 (Transaction rollback restores consistent capacity and assignment state).
5. **[`docs/project-context/milestone-11-phase-11f-final-state-machine-and-capacity-verification.md`](file:///Users/shivam/Desktop/open-automate/docs/project-context/milestone-11-phase-11f-final-state-machine-and-capacity-verification.md)** *(New deliverable)*

---

## 9. Final Verdict

### **PASS AFTER TARGETED CORRECTIONS**

All state-machine status predicates and multi-assignment capacity accounting defects have been conclusively identified, corrected with surgical modifications, and verified across 1,265 automated tests against live PostgreSQL 18.3.

---

## 10. Strict Stop Condition Statement

> [!IMPORTANT]
> **Strict Stop Condition Compliance**:
> Phase 11F state-machine, capacity accounting, and full regression verification is complete.
> **Milestone 11, Phase 11G (Multi-Worker Integration, Cross-Browser Grid & UI Validation) has NOT been started.** Execution is halted.

