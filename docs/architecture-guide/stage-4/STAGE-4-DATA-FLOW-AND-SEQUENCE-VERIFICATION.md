# Stage 4 — Data Flow and Sequence Verification

**Stage:** Stage 4  
**Generated Counts (Verified via `validate:guide`):**
- Data Flows: **5** (`22` nodes, `18` edges)
- Sequence Diagrams: **10** (`37` participants, `44` messages)

---

## 1. Data Flow & Sequence Evidence Table

| Diagram/Flow | Step | Source File | Class/Method | Evidence Status |
|---|---|---|---|---|
| `df-local-execution` | 1 | `frontend/src/api/client.ts` | `startExecution` | Verified |
| `df-local-execution` | 2 | `backend/src/main/java/com/openautomate/service/execution/ExecutionService.java` | `ExecutionService.startExecution` | Verified |
| `df-local-execution` | 3 | `execution-core/src/main/java/com/openautomate/service/execution/flow/FlowExecutionEngine.java` | `FlowExecutionEngine.execute` | Verified |
| `df-local-execution` | 4 | `backend/src/main/java/com/openautomate/config/WebSocketConfig.java` | `WebSocketConfig` | Verified |
| `df-grid-execution` | 1 | `backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java` | `pollAndClaimAssignment` | Verified |
| `df-grid-execution` | 2 | `worker/src/main/java/com/openautomate/worker/net/WorkerControlPlaneClient.java` | `pollAssignment` | Verified |
| `df-grid-execution` | 3 | `worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java` | `executeAssignmentInternal` | Verified |
| `df-grid-execution` | 4 | `worker/src/main/java/com/openautomate/worker/net/WorkerControlPlaneClient.java` | `uploadArtifact` | Verified |
| `df-grid-execution` | 5 | `frontend/src/hooks/useExecutionStream.ts` | `processIncomingEvent` | Verified |
| `df-auth-rbac` | 1 | `frontend/src/api/client.ts` | `authFetch` | Verified |
| `df-auth-rbac` | 2 | `backend/src/main/java/com/openautomate/config/SecurityConfig.java` | `SecurityConfig` | Verified |
| `df-auth-rbac` | 3 | `backend/src/main/java/com/openautomate/controller/GridHandshakeController.java` | `GridHandshakeController` | Verified |
| `df-artifact-flow` | 1-2 | `backend/src/main/java/com/openautomate/service/grid/GridArtifactService.java` | `GridArtifactService.uploadArtifact` | Verified |
| `df-artifact-flow` | 3 | `frontend/src/api/client.ts` | `getExecutionTraceUrl` | Verified |
| `df-realtime-updates` | 1 | `backend/src/main/java/com/openautomate/config/redis/RedisDualInstanceConfiguration.java` | `RedisDualInstanceConfiguration` | Verified |
| `df-realtime-updates` | 2-3 | `frontend/src/hooks/useExecutionStream.ts` | `startStreaming` / `syncExecutionSteps` | Verified |
| `seq-worker-poll-claim` | 1-4 | `worker/src/main/java/com/openautomate/worker/WorkerLifecycleManager.java` | `pollOnce` | Verified |
| `seq-worker-start-handshake` | 2 | `backend/src/main/java/com/openautomate/service/grid/CanonicalExecutionCoordinationService.java` | `confirmExecutionStart` | Verified |
| `seq-playwright-telemetry` | 1-4 | `execution-core/src/main/java/com/openautomate/service/execution/flow/ActionNodeExecutor.java` | `ActionNodeExecutor.execute` | Verified |
| `seq-execution-finalization` | 3-4 | `backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java` | `completeAssignment` | Verified |
| `seq-execution-cancellation` | 2,5 | `backend/src/main/java/com/openautomate/service/execution/ExecutionService.java` | `cancelExecution` | Verified |
| `seq-worker-crash-recovery` | 2-4 | `backend/src/main/java/com/openautomate/service/grid/StaleExecutionAssignmentSweeperTask.java` | `StaleExecutionAssignmentSweeperTask` | Verified |
| `seq-retry-reassignment` | 1-3 | `backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java` | `GridExecutionRecoveryService` | Verified |
