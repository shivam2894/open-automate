# Milestone 11, Phase 11F — Baseline Architecture Assessment
## Execution Recovery Sweeper & Distributed Failure Recovery

**Date**: November 3, 2026  
**Author**: Antigravity Principal Systems Architect & Senior Distributed Systems Engineer  
**Milestone**: Milestone 11 (Distributed Execution Grid & Remote Browser Runners)  
**Phase**: Phase 11F (Execution Recovery Sweeper & Distributed Failure Recovery)  

---

### 1. Existing Recovery Mechanisms

The active codebase contains several pre-existing recovery mechanisms from Milestones 9C, 10C, and 11B/11C:

1. **Local Node Startup Orphan Sweeper (`ExecutionRecoveryService.recoverOrphanedOnStartup`)**:
   - Executes upon `ApplicationReadyEvent`.
   - Sweeps in-flight executions left in `RUNNING` or `CANCEL_PENDING` by prior local server crashes.
   - Leverages `ClusterNodeRegistryService` to isolate sweeps strictly to prior local node incarnations (`localNodeId:localIncarnationId:*`), leaving healthy peer node runs intact in a cluster.
2. **Local Monolithic Execution Lease Recovery (`ExecutionRecoveryService.recoverExpiredExecutions`)**:
   - Runs periodically via `@Scheduled` every 30 seconds.
   - Finds executions where `claim_expires_at < clock_timestamp()` and status in (`RUNNING`, `CANCEL_PENDING`).
   - Directly transitions `executions` row to `ERROR` (`UNCONFIRMED_TIMEOUT`) and advances `claim_generation` ($N \to N+1$).
   - Designed for local Control Plane workers; does **not** understand distributed queue items, retry policies, backoff timers, or remote worker assignment ledgers.
3. **Clustered Suite Recovery Lifecycle (`ExecutionRecoveryService.recoverExpiredSuiteExecutions`)**:
   - Executes a 5-phase parent-first, child-second locking protocol for expired suite coordinator leases with anti-resurrection guards.
4. **Worker Incarnation Fencing on Re-registration (`WorkerRegistryService.registerWorker`)**:
   - When a worker restarts and registers with a new `workerIncarnationId`, all prior incarnations of that `workerId` are atomically transitioned to `TERMINATED` (`terminatePriorIncarnations`).
5. **Explicit Assignment Rejection with Backoff (`ExecutionDispatchService.rejectAssignment`)**:
   - When a worker explicitly rejects an assignment, it evaluates retryability: if `attempts < maxAttempts`, it requeues with exponential backoff (5s, 15s, 45s); if `attempts >= maxAttempts`, it transitions the queue row to `DEAD_LETTER` and the execution to `ERROR`.
6. **PostgreSQL Clustered Advisory Lock Leader Election (`ClusterSchedulerLeaderService`)**:
   - Establishes a singleton cluster leader node among Control Plane instances using dedicated physical JDBC connection session-level advisory locks.

---

### 2. Missing Recovery Mechanisms in Milestone 11

Despite the foundations above, critical failure modes in the distributed execution grid currently lack automated recovery:

1. **No Distributed Grid Execution Lease Recovery**:
   - If an execution worker crashes, loses power, drops network connectivity, or is killed via `SIGKILL` (`kill -9`), its heartbeat stops and its assignment lease expires (`claim_expires_at < clock_timestamp()`).
   - The current `ExecutionRecoveryService.recoverExpiredExecutions()` blindly marks the `executions` row as `ERROR` on the first lease expiration.
   - It fails to:
     * Check if the task belongs to `execution_dispatch_queue`.
     * Requeue the task when `attempts < max_attempts` using exponential backoff (5s, 15s, 45s).
     * Update `execution_dispatch_queue` status from `CLAIMED`/`ASSIGNED` to `RETRY_PENDING`/`QUEUED` or `DEAD_LETTER`.
     * Update `execution_worker_assignments` from `ASSIGNED`/`RUNNING` to `FAILED` (timed out).
     * Revoke the assignment's artifact upload token (`upload_token_revoked = true`).
     * Decrement the crashed worker's active concurrency slot.
2. **No Recovery for Unacknowledged Assignments**:
   - If a worker claims an assignment via `pollAndClaimAssignment` (`queue.status = CLAIMED`, `assignment.status = ASSIGNED`) but crashes before calling `acknowledgeAssignment`, the task sits indefinitely in `CLAIMED` status without active progress.
3. **No Worker Liveness & Offline Detection Sweeper**:
   - In `WorkerRegistryService`, worker status is only updated on inbound requests (`recordHeartbeat`, `registerWorker`, `deregisterWorker`).
   - If a worker dies silently without deregistering, its status in `execution_workers` remains `ONLINE` or `BUSY` indefinitely. No background sweeper marks stale workers as `OFFLINE` after $3 \times \text{heartbeatInterval}$ (15s).
4. **No In-Flight Assignment Sweep on Worker Termination**:
   - When a worker restarts and registers a new incarnation (terminating the old one), any in-flight assignments held by the old incarnation are not immediately reclaimed; they wait until lease expiry or are orphaned.
5. **No Cleanup of Interrupted / Abandoned Artifact Streams**:
   - If a worker crashes mid-upload during streaming, temporary files (`.tmp-*`) on disk or incomplete upload states are not swept by any periodic maintenance task.

---

### 3. Existing Ownership and Fencing Guarantees

1. **Authoritative Ownership Anchor**:
   - Ownership is anchored strictly in `executions`:
     * `claimed_by_worker`: formatted as `${workerId}:${workerIncarnationId}`.
     * `claim_generation`: strictly monotonic 64-bit integer, initialized to 1.
     * `claim_expires_at`: `TIMESTAMP WITH TIME ZONE` enforced under Policy A against database `clock_timestamp()`.
2. **Pessimistic Concurrency Control**:
   - All dispatch, acknowledge, heartbeat, progress, complete, reject, and artifact upload operations acquire a row-level lock on the parent execution via `executionRepository.findByIdForUpdate(executionId)`.
3. **Immediate Generation Fencing**:
   - Every mutation verifies `execution.getClaimGeneration() == request.getClaimGeneration()`.
   - Any advancement of `claim_generation` ($N \to N+1$) by the Control Plane immediately fences and invalidates all operations from stale workers, throwing `StaleWorkerFencedException` (HTTP 409 Conflict).
4. **Database-Level Idempotency Constraints**:
   - `step_execution_results`: `uq_step_results_event_identity (execution_id, claim_generation, data_iteration_index, step_index)` prevents duplicate step telemetry.
   - `execution_artifacts`: `uq_artifacts_idempotency (execution_id, claim_generation, idempotency_key)` prevents duplicate artifact uploads.
   - `execution_dispatch_queue`: `uq_dispatch_queue_execution (execution_id)` guarantees exactly one queue entry per execution.

---

### 4. Existing Retry and Dead-Letter Behavior

1. **Queue Lifecycle States (`DispatchQueueStatus`)**:
   - `QUEUED`: Waiting for an eligible worker.
   - `CLAIMED`: Claimed by a worker; awaiting acknowledgment.
   - `ASSIGNED`: Acknowledged by worker; actively executing.
   - `RETRY_PENDING`: Awaiting exponential backoff timer visibility.
   - `DEAD_LETTER`: Exceeded maximum retry attempts (3).
   - `COMPLETED`: Successfully executed.
   - `CANCELLED`: Aborted before or during execution.
2. **Exponential Backoff Formula**:
   - `delaySeconds = 5 * Math.pow(3, Math.max(0, queue.getAttempts() - 1))`:
     * Attempt 1: 5 seconds.
     * Attempt 2: 15 seconds.
     * Attempt 3: 45 seconds.
   - Visibility controlled by `next_visible_at = clock_timestamp() + delaySeconds`.
3. **Dead-Letter Threshold**:
   - Configured via `queue.getMaxAttempts()` (default: 3).
   - Once `attempts >= max_attempts`, queue transitions to `DEAD_LETTER` and execution to `ERROR`.

---

### 5. Potential Race Conditions & Mitigation Strategy

| Race Scenario | Description | Mitigation Strategy |
| :--- | :--- | :--- |
| **Worker Heartbeat vs. Lease Recovery** | Worker attempts lease renewal at the exact moment recovery sweeper evaluates the expired lease. | Both operations synchronize on `executionRepository.findByIdForUpdate(executionId)`. If heartbeat commits first, `claim_expires_at` is extended into future; sweeper observes extended lease and skips recovery. If sweeper commits first, `claim_generation` is advanced and `claimed_by_worker` is cleared; heartbeat generation check fails, returning HTTP 409 `StaleWorkerFencedException`. |
| **Worker Completion vs. Lease Recovery** | Worker completes final step and calls `/complete` right as lease expires. | Synchronized on `findByIdForUpdate(executionId)`. If worker commits first, execution is terminal (`COMPLETED` or `FAILED`); sweeper observes terminal status and skips. If sweeper commits first, execution is requeued or dead-lettered with advanced generation; worker's `/complete` call is fenced with HTTP 409. |
| **Worker Progress Telemetry vs. Lease Recovery** | Worker reports step progress while recovery sweeper processes lease expiration. | Synchronized on `findByIdForUpdate(executionId)`. Sweeper's generation bump invalidates worker's progress call, returning HTTP 409 and aborting the worker. |
| **Concurrent Sweepers on Multiple Control Plane Nodes** | Multiple Control Plane instances run recovery sweeps simultaneously. | Two-tier defense: (1) Periodic sweeper runs exclusively on the elected scheduler leader node via `ClusterSchedulerLeaderService.isLeader()`. (2) Recovery query uses pessimistic row locking (`findByIdForUpdate`) and verifies generation matching; even during leader failover, only one node can execute the state transition. |
| **Duplicate Retry Sweeps / Runaway Attempt Counts** | Sweeper runs repeatedly during backoff window, incrementing attempts multiple times. | When an execution is recovered for retry, `executions.status = QUEUED`, `claimed_by_worker = null`, and `claim_expires_at = null`. Because `claim_expires_at` is `NULL` and status is `QUEUED` (not `RUNNING`), subsequent sweeper runs ignore the execution until a worker claims it again. |
| **Worker Active Capacity Double-Decrement** | Sweeper decrements crashed worker's active concurrency; stale worker later calls `/complete` or `/reject`. | Sweeper decrements `active_concurrency` (clamped $\ge 0$). Fenced calls to `/complete` check if assignment status is already terminal (`FAILED`/`COMPLETED`); if already terminal, they return without re-decrementing. |
| **Stale Artifact Upload vs. Lease Recovery** | Stale worker uploads artifacts after recovery sweeper has re-assigned execution. | Sweeper sets `assignment.upload_token_revoked = true` and bumps `claim_generation`. `GridArtifactService` checks `isUploadTokenRevoked()` and generation match under `findByIdForUpdate`, rejecting upload with HTTP 403 / 409. |

---

### 6. Exact Files and Components Requiring Changes

1. **Configuration**:
   - `backend/src/main/java/com/openautomate/config/OpenAutomateProperties.java`:
     Add recovery configuration parameters (`recoveryIntervalMs`, `recoveryBatchSize`, `leaseGracePeriodSeconds`, `tempArtifactRetentionMinutes`, `maxRetryAttempts`).
2. **Database Migration**:
   - `backend/src/main/resources/db/migration/V16__milestone_11f_recovery_and_resilience_indexes.sql`:
     Create performance indexes for queue status/worker lookups, retry scheduling (`QUEUED`, `RETRY_PENDING`), and assignment status.
3. **Repository Extensions**:
   - `backend/src/main/java/com/openautomate/repository/ExecutionDispatchQueueJpaRepository.java`:
     Add queries for finding expired in-flight queue items and support `RETRY_PENDING` in `claimNextEligibleTask`.
   - `backend/src/main/java/com/openautomate/repository/ExecutionWorkerAssignmentJpaRepository.java`:
     Add queries for active assignments by execution, worker, and lease expiration.
   - `backend/src/main/java/com/openautomate/repository/ExecutionWorkerJpaRepository.java`:
     Add query/update for detecting offline workers past heartbeat threshold and pruning expired terminated workers.
4. **Grid Execution Recovery Subsystem**:
   - `backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java`:
     New standalone, cluster-safe recovery service running periodic background sweeps:
     * `recoverExpiredGridAssignments()`: Identifies expired leases, increments attempts, applies backoff requeue or dead-letter, advances `claim_generation`, revokes upload tokens, decrements worker capacity.
     * `sweepWorkerLiveness()`: Transitions stale workers to `OFFLINE` and prunes 7-day-old terminated workers.
     * `sweepIncompleteArtifacts()`: Cleans up orphaned `.tmp-*` files from interrupted uploads.
     * Micrometer metrics and structured audit logging.
5. **Execution Dispatch & Recovery Integration**:
   - `backend/src/main/java/com/openautomate/service/execution/ExecutionRecoveryService.java`:
     Update existing `recoverExpiredExecutions()` so grid-managed executions delegate to grid recovery rather than being blindly aborted on first timeout.
   - `backend/src/main/java/com/openautomate/service/storage/LocalFilesystemArtifactStorageService.java`:
     Add safe cleanup for orphaned temporary files older than configurable retention threshold.
6. **Worker Daemon Safety**:
   - `worker/src/main/java/com/openautomate/worker/WorkerLifecycleManager.java`:
     Ensure restarted workers start with fresh incarnation, zero stale assignments, and clean process tables.
7. **Comprehensive Test Suite**:
   - `backend/src/test/java/com/openautomate/service/grid/GridExecutionRecoveryServiceTest.java`: Unit tests.
   - `backend/src/test/java/com/openautomate/controller/GridRecoveryConcurrencyIntegrationTest.java`: Integration tests for Scenarios A through E (30+ test cases).
   - `backend/src/test/java/com/openautomate/db/V16MigrationValidationTest.java`: Migration validation test.

