# Stage 4 — Event, Messaging & Database Flow Verification

**Stage:** Stage 4  
**Generated Counts (Verified via `validate:guide`):**
- Messaging Endpoints: **13**, Relationships: **11**, Event Definitions: **6**
- Database Interaction Workflows: **9**, Transaction Boundaries: **11**
- Execution Lifecycle States: **9**, Transitions: **10**

---

## 1. Event & Messaging Verification

| Component / Queue / Topic | Verified Configuration | Source File | Evidence Status |
|---|---|---|---|
| `transactional_outbox` | `PENDING`, `IN_FLIGHT`, `PUBLISHED`, `FAILED`, `DEAD_LETTER` | `backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql` | Verified |
| `OutboxRelayService` | `@Scheduled(5000ms)`, batch 50, 60s lease, Publisher Confirms 5000ms | `backend/src/main/java/com/openautomate/service/messaging/OutboxRelayService.java` | Verified |
| `ControlPlaneInboxConsumer` | `ackMode=MANUAL`, `basicAck`/`basicReject`/`basicNack`, 7d retention | `backend/src/main/java/com/openautomate/service/messaging/ControlPlaneInboxConsumer.java` | Verified |
| `RabbitMqTopologyConfiguration` | Quorum queues (`delivery-limit=5`), DLX `openautomate.dead-letter.direct` | `backend/src/main/java/com/openautomate/config/messaging/RabbitMqTopologyConfiguration.java` | Verified |
| `WebSocketConfig` & `useExecutionStream` | `/ws/executions`, `/topic/executions/{executionId}`, 800ms HTTP poll fallback | `frontend/src/hooks/useExecutionStream.ts` | Verified |
| `execution_dispatch_queue` | Worker HTTP `/assignments/poll` + `FOR UPDATE SKIP LOCKED` | `backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java` | Verified |

---

## 2. Database Transaction & Lifecycle Verification

- **Single-TX vs Independent-TX**: No PostgreSQL transaction spans Playwright browser execution. Creation, claiming (`SKIP LOCKED`), start handshake (7-tier lock order), step upserts (`invocationId` + `invocationRevision` + `lifecycleRank`), artifact metadata (`execution_artifacts`), finalization (`completeExecutionAtomic`), and recovery/outbox all execute as bounded independent transactions using DB `clock_timestamp()`.
- **Local vs Grid Lifecycle**: Local runs enter `RUNNING` directly via `ExecutionService.runExecution()`. Grid runs enter `QUEUED` -> `DISPATCHED` (`/ack`) -> `RUNNING` (`/start`), with unstarted `DISPATCHED` reclaimable to `QUEUED` and started `RUNNING` (>30s silent) transitioning to `ERROR` (`OUTCOME_UNKNOWN`).
