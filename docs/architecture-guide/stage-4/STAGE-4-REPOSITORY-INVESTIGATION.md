# Stage 4 — Repository Investigation Report

**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution`  
**Baseline SHA:** `23d14c8727fa0b3611dfa4efe021241befb4f086`  
**Status:** Verified via direct source inspection across `backend/`, `worker/`, `execution-core/`, `frontend/`, `docker/`

---

## 1. Verified Runtime Findings (20 Investigated Behaviors)

1. **Local Execution**: `ExecutionService.startExecution()` (`backend/src/main/java/com/openautomate/service/execution/ExecutionService.java:406-599`) branches on `isDistributed` (line 454). When false, `ActiveExecutionContext` runs `FlowExecutionEngine.execute()` in-process on the calling thread (`sync=true`) or `executorService` (`Executors.newCachedThreadPool()`) with `SecurityContext` and `LoggingContext` propagation.
2. **Grid Execution**: Sets `ExecutionStatus.QUEUED`, builds an inline `ExecutionAssignmentPackage`, and calls `ExecutionDispatchService.enqueueExecution()`.
3. **Test Execution Creation**: `ExecutionController.startExecution()` (`POST /api/v1/projects/{projectId}/test-cases/{testCaseId}/executions`) enforces `ProjectPermission.TEST_EXECUTE`.
4. **Assignment & Claiming**: `ExecutionDispatchService.pollAndClaimAssignment()` (`191-367`) uses PostgreSQL `FOR UPDATE SKIP LOCKED` (`queueRepository.claimNextEligibleTask`), increments `claimGeneration`, creates `ExecutionWorkerAssignmentEntity`, and issues `aut_*` upload token.
5. **Worker Polling**: `WorkerApplication` (`WebApplicationType.NONE`, `RabbitAutoConfiguration` excluded) runs `WorkerLifecycleManager.pollOnce()` every `2s` (`pollIntervalSeconds=2`) outbound to `POST /api/v1/grid/workers/{workerId}/assignments/poll`.
6. **Worker Authentication**: `GridBootstrapAuthenticationFilter` validates `owk_boot_*` (handshake/register), ephemeral `owk_sess_*` (heartbeat/poll/ack/start/progress/complete), and `aut_*` (`X-Artifact-Upload-Token`, SHA-256 `MessageDigest.isEqual`).
7. **Start Handshake**: `RemoteExecutionRunner.executeAssignmentInternal()` (`383-523`) loops up to 3 attempts within 10s calling `POST .../start` (`CanonicalExecutionCoordinationService.confirmExecutionStart()`), rejecting via `POST .../reject` (`START_CONFIRMATION_TIMEOUT`, `requeue=true`) on timeout.
8. **Playwright Execution**: `execution-core` (`FlowExecutionEngine`, `ActionNodeExecutor`, `StepExecutor`, `BrowserSessionContext`) does not invoke `Playwright.create()` itself; callers (`RemoteExecutionRunner` / `ExecutionService`) create Playwright and pass `BrowserSessionContext`.
9. **Progress & Telemetry**: `FlowTelemetrySink` reports `RUNNING` (rev 1) and terminal (rev 2) via `POST .../progress`. `WorkerTelemetryExportService` exports OTLP spans asynchronously on a bounded queue (`256`).
10. **Step-Result Persistence**: `ExecutionDispatchService.recordAssignmentProgress()` (`619-886`) deduplicates via `invocationId` / `(executionId, claimGeneration, dataIterationIndex, executionSeq)` + monotonic `invocationRevision` & `lifecycleRank` (`409 CONFLICT` on conflicting duplicate).
11. **Artifact Handling**: `GridArtifactService.uploadArtifact()` validates `aut_*` token (+300s post-completion grace), deduplicates on `(executionId, claimGeneration, idempotencyKey)`, verifies SHA-256, stores bytes via `ArtifactStorageService`, and inserts `execution_artifacts` (rolling back file on DB failure). Downloads enforce `ProjectPermission.ARTIFACT_READ`.
12. **Completion & Failure**: `ExecutionDispatchService.completeAssignment()` (`892-1114`) atomically finalizes `executions`, `execution_worker_assignments`, `execution_dispatch_queue`, and decrements worker `activeConcurrency`. Video finalization/upload failure on `recordVideo=true` marks `FAILED` (`ARTIFACT_FINALIZATION_FAILURE`) unless steps already failed.
13. **Cancellation**: `ExecutionService.cancelExecution()` (`1408-1559`) transitions `QUEUED -> CANCELLED` immediately or `RUNNING -> CANCEL_PENDING` (`202 ACCEPTED`) with a `10000ms` watchdog (`GridCancellationWatchdogService` -> `ERROR` `UNCONFIRMED_TIMEOUT` + worker `isFenced=true`).
14. **Retry & Recovery**: `rejectAssignment()` and `GridExecutionRecoveryService` requeue retryable failures with `5 * 3^(attempts-1)`s backoff (`5s`, `15s`, `45s`) up to 3 attempts, then `DEAD_LETTER` + `ERROR`.
15. **Lease & Fencing**: `WorkerLifecycleManager.performAssignmentHeartbeatTick()` renews leases every `5s` (`/assignments/{id}/heartbeat`). `StaleExecutionAssignmentSweeperTask` (`5s`) marks silent workers (`>30s`) `OFFLINE`, reclaims unstarted `DISPATCHED` to `QUEUED`, and transitions started `RUNNING` (`>30s` silent) to `ERROR` (`OUTCOME_UNKNOWN`) with zero blind redispatch.
16. **Outbox & Messaging**: `OutboxRelayService` (`5000ms`, batch `50`, lease `60s`) relays `transactional_outbox` rows via `FOR UPDATE SKIP LOCKED` with RabbitMQ Publisher Confirms (`5000ms`), archiving to `DEAD_LETTER` + `dlq_archive_records` + `infrastructure_incidents` after 5 failures.
17. **WebSocket Updates**: `WebSocketConfig` (`/ws/executions`) + `ExecutionPubSubBridge` (Redis State Pub/Sub `openautomate:pubsub:execution:*` -> STOMP `/topic/executions/{executionId}`). `useExecutionStream` runs concurrent `800ms` HTTP polling and `/sync?since_sequence=...` catch-up. `SuiteExecutionModal` uses `600ms` HTTP polling directly.
18. **Database Transactions**: `CanonicalExecutionCoordinationService` enforces a strict 7-tier lock order (`projects FOR KEY SHARE` -> `project_concurrency_quotas` -> `suite_executions` -> `executions` -> `concurrency_reservations` -> `execution_worker_assignments` -> `execution_workers`). Consolidated schema in `V1__init_openautomate_platform.sql`.
19. **Redis Usage**: `RedisDualInstanceConfiguration` separates Cache (`6379`, `allkeys-lru`) from State & Pub/Sub (`6380`, `noeviction`, AOF). Distributed project locks use PostgreSQL `pg_advisory_lock` (`DistributedProjectLockService`), **not** Redis locks.
20. **RabbitMQ Usage**: `RabbitMqTopologyConfiguration` declares durable exchanges (`openautomate.execution.events`, `openautomate.worker.registration`, `openautomate.worker.dispatch`, `openautomate.execution.control`, `openautomate.dead-letter.direct`, etc.) and quorum queues (`delivery-limit=5`, `dlq.poison`). `ControlPlaneInboxConsumer` uses `ackMode=MANUAL` with `inbox_consumed_events` (`ON CONFLICT DO NOTHING`, 7-day retention). Note: live worker assignment polling uses HTTP + PostgreSQL `SKIP LOCKED`, not RabbitMQ.

---

## 2. Classification of Evidence

- **Verified implementation behavior:** All 20 items above were directly observed in source files and tests.
- **Unverified / Not Applicable at runtime:** Live multi-container execution of Docker/RabbitMQ/Redis was not executed in this workspace (`NOT VERIFIED` dynamically; verified statically from source, migrations, and unit/integration tests).
