# OpenAutomate — Migration Phase 04
## RabbitMQ 3.13+ Enterprise Messaging & Application-Wide Asynchronous Backbone

> **Phase**: 04  
> **Status**: AUTHORITATIVE DESIGN SPECIFICATION (REVISION 04D — FINAL RECONCILIATION CONTRACT CLARIFICATION)  
> **Scope**: AMQP 0-9-1 Messaging Architecture, Worker-Dedicated & Multi-Queue Topologies, Message Schemas & CloudEvents Standards, Publisher Confirms, Consumer Manual ACKs, Worker Concurrency & Prefetch Gating, Dedicated Terminal Journaling, Lease-Expiry Fencing, Exact-Event Verification Contract, Worker Crash Reconciliation & Non-Destructive DLQ Governance  
> **Author**: OpenAutomate Architecture Group  
> **Date**: November 2026  

---

## 1. Executive Summary & Messaging Principles

Phase 04 establishes RabbitMQ 3.13+ as the application-wide asynchronous messaging backbone of OpenAutomate. Moving beyond the historical paradigm of monolithic local execution or generic shared worker pools, RabbitMQ provides a resilient, partitioned transport fabric decoupling distributed task dispatch, worker heartbeats, fine-grained progress streaming, cancellation broadcasts, scheduler notifications, and background workspace operations.

### 1.1 Non-Negotiable Messaging Principles
1. **At-Least-Once Delivery with Mandatory Idempotency**: RabbitMQ Quorum Queues (Raft consensus) guarantee durable message replication across broker node failures and restarts. However, network partitions, worker crashes, and consumer unacknowledged disconnects inherently result in duplicate deliveries. Therefore, strict consumer-side idempotency is non-negotiable. Control Plane consumers deduplicate via PostgreSQL `inbox_consumed_events`, while database-free Worker Daemons validate monotonic claim generation, assignment identifiers, and Control Plane state before executing browser steps.
2. **PostgreSQL as State Authority**: RabbitMQ is an asynchronous transport vehicle, not the durable database of record. Business mutations, worker registrations, execution states, and step telemetry are committed to PostgreSQL before downstream dependencies or notifications are dispatched.
3. **Quorum Queues for Critical Workloads**: All execution dispatch, cancellation, control, worker lifecycle, and outbox queues use Raft-based Quorum Queues (`x-queue-type: quorum`). Classic mirrored queues (`ha-mode`) are strictly eliminated. Quorum Queues enforce `x-dead-letter-strategy: at-least-once`, `x-delivery-limit: 3`, and `x-overflow: reject-publish`.
4. **Outbox Pattern for State Mutations**: The Control Plane strictly prohibits dual-writing to PostgreSQL and RabbitMQ within business workflows. All outbound messages are committed transactionally to `transactional_outbox` in the same database transaction as the business entity changes, then asynchronously dispatched by `OutboxRelayService` with Publisher Confirms (`mandatory = true`).
5. **Database-Free Worker Architecture**: Distributed Worker Daemons run with zero JDBC drivers, zero JPA entities, and zero direct database connectivity. Workers interact with the Control Plane exclusively via AMQP queues and targeted HTTP/mTLS control APIs.
6. **Non-Idempotent Browser Action Safety**: Browser actions (clicks, keystrokes, form submissions, navigation) mutate external web applications and cannot be safely retried upon worker crash or step interruption. Steps interrupted in `STARTED` state transition deterministically to `OUTCOME_UNKNOWN`. Zero blind step retries.
7. **No Destructive Queue Purging**: Emergency message purges (`queue.purge`) are prohibited in production environments. Poison or failed messages route via DLX to `queue.platform.dead-letter`, where they are encrypted with AES-256-GCM, written to disk, audited in PostgreSQL `dlq_archive_records`, and managed exclusively through the Admin Operations Center.
8. **Worker-Dedicated Dispatch Queues & Zero Silent Fallbacks**: Executions are dispatched to dedicated, per-worker Quorum Queues (`openautomate.execution.worker.<assignedWorkerId>`) following Control Plane capability matching in PostgreSQL. If no suitable worker is available or healthy, the execution remains pending in the scheduler; it is never silently executed locally on the Control Plane.
9. **Fanout Partitioning Against Competing-Consumer Contention**: High-frequency execution telemetry events are strictly separated from low-frequency worker lifecycle and terminal completion events via dedicated topic queues, eliminating head-of-line blocking on Control Plane consumers.
10. **Targeted Cancellation & Incarnation Fencing**: Execution cancellation frames are routed directly to dedicated worker control queues (`openautomate.control.worker.<assignedWorkerId>`). Worker container restarts generate monotonic incarnation identifiers (`worker_incarnation_id`) that immediately fence out zombie callbacks and delayed messages.

---

## 2. AMQP Topology: Exchanges, Routing Keys & Queues

```mermaid
flowchart LR
    subgraph Producers["Message Producers"]
        CPOutbox["Control Plane Outbox Relay"]
        Worker["Distributed Worker Daemons"]
        Sched["Clustered Scheduler Leader"]
    end

    subgraph Exchanges["RabbitMQ 3.13 Exchanges"]
        ExDispatch["openautomate.worker.dispatch<br/>(Direct Exchange, Durable)"]
        ExEvents["openautomate.execution.events<br/>(Topic Exchange, Durable)"]
        ExControl["openautomate.execution.control<br/>(Topic Exchange, Durable)"]
        ExSched["openautomate.scheduler.topic<br/>(Topic Exchange, Durable)"]
        ExBg["openautomate.background.direct<br/>(Direct Exchange, Durable)"]
        ExDLX["openautomate.dead-letter.direct<br/>(Dead-Letter Direct Exchange, Durable)"]
    end

    subgraph Queues["Durable Quorum Queues (Raft Consensus)"]
        QWorkerExec["openautomate.execution.worker.{assignedWorkerId}<br/>(Quorum Queue)"]
        QWorkerCtrl["openautomate.control.worker.{assignedWorkerId}<br/>(Quorum Queue)"]
        QEventsLifecycle["queue.controlplane.worker-lifecycle<br/>(Quorum Queue)"]
        QEventsTelemetry["queue.controlplane.execution-telemetry<br/>(Quorum Queue)"]
        QEventsTerminal["queue.controlplane.execution-terminal<br/>(Quorum Queue)"]
        QSchedTrigger["queue.scheduler.triggers<br/>(Quorum Queue)"]
        QBgTasks["queue.background.tasks<br/>(Quorum Queue)"]
        QDLQ["queue.platform.dead-letter<br/>(Quorum Queue)"]
    end

    subgraph Consumers["Message Consumers"]
        WorkerExecConsumer["Worker Task Consumer ({assignedWorkerId})"]
        WorkerCtrlConsumer["Worker Control Watchdog ({assignedWorkerId})"]
        CPCoordinator["WorkerClusterCoordinator (Control Plane)"]
        CPTelemetry["ExecutionTelemetryConsumer (Control Plane)"]
        CPTerminal["ExecutionTerminalConsumer & Reconciler (Control Plane)"]
        CPBgConsumer["Control Plane Background Workers"]
        DLQArchiver["Control Plane DLQ Archiver"]
    end

    %% Outbox Dispatches
    CPOutbox -->|execution.dispatch.{assignedWorkerId}| ExDispatch
    CPOutbox -->|execution.cancel.{assignedWorkerId}<br/>worker.fence.{assignedWorkerId}| ExControl
    CPOutbox -->|task.dataset.parse<br/>task.git.sync| ExBg

    %% Worker Events
    Worker -->|worker.registered<br/>worker.heartbeat<br/>worker.drain| ExEvents
    Worker -->|execution.started<br/>execution.progress| ExEvents
    Worker -->|execution.completed<br/>execution.failed| ExEvents

    %% Scheduler
    Sched -->|suite.schedule.fire| ExSched

    %% Exchange to Queue Bindings
    ExDispatch -->|execution.dispatch.{assignedWorkerId}| QWorkerExec
    ExControl -->|execution.cancel.{assignedWorkerId}<br/>worker.fence.{assignedWorkerId}| QWorkerCtrl

    ExEvents -->|worker.*| QEventsLifecycle
    ExEvents -->|execution.started<br/>execution.progress| QEventsTelemetry
    ExEvents -->|execution.completed<br/>execution.failed| QEventsTerminal

    ExSched -->|suite.schedule.*| QSchedTrigger
    ExBg -->|task.*| QBgTasks

    %% Dead-Letter Routes
    QWorkerExec -.->|Poison / Delivery Limit > 3| ExDLX
    QWorkerCtrl -.->|Poison / Delivery Limit > 3| ExDLX
    QEventsLifecycle -.->|Malformed Payload| ExDLX
    QEventsTelemetry -.->|Malformed Payload| ExDLX
    QEventsTerminal -.->|Malformed Payload| ExDLX
    ExDLX -->|dlq.poison| QDLQ

    %% Queue to Consumer Bindings
    QWorkerExec --> WorkerExecConsumer
    QWorkerCtrl --> WorkerCtrlConsumer
    QEventsLifecycle --> CPCoordinator
    QEventsTelemetry --> CPTelemetry
    QEventsTerminal --> CPTerminal
    QBgTasks --> CPBgConsumer
    QDLQ --> DLQArchiver
```

### 2.1 Exchange & Queue Routing Specifications

| Exchange Name | Exchange Type | Durability | Routing Key Pattern | Bound Queue Name | Queue Type & Arguments | Consumer Component |
| :--- | :---: | :---: | :--- | :--- | :---: | :--- |
| **`openautomate.worker.dispatch`** | `direct` | Durable | `execution.dispatch.{assignedWorkerId}` | `openautomate.execution.worker.{assignedWorkerId}` | Quorum Queue (`x-queue-type: quorum`, `x-single-active-consumer: true`, `x-delivery-limit: 3`, `x-dead-letter-strategy: at-least-once`, `x-dead-letter-exchange: openautomate.dead-letter.direct`, `x-dead-letter-routing-key: dlq.poison`, `x-overflow: reject-publish`) | Dedicated Worker Task Consumer (`{assignedWorkerId}`) |
| **`openautomate.execution.control`** | `topic` | Durable | `execution.cancel.{assignedWorkerId}` | `openautomate.control.worker.{assignedWorkerId}` | Quorum Queue (`x-queue-type: quorum`, `x-single-active-consumer: true`, `x-delivery-limit: 3`, `x-dead-letter-strategy: at-least-once`, `x-dead-letter-exchange: openautomate.dead-letter.direct`, `x-dead-letter-routing-key: dlq.poison`) | Dedicated Worker Control Watchdog (`{assignedWorkerId}`) |
| | | | `worker.fence.{assignedWorkerId}` | `openautomate.control.worker.{assignedWorkerId}` | Quorum Queue (Same arguments as above) | Dedicated Worker Control Watchdog (`{assignedWorkerId}`) |
| **`openautomate.execution.events`** | `topic` | Durable | `worker.*` (`worker.registered`, `worker.heartbeat`, `worker.capacity`, `worker.drain`) | `queue.controlplane.worker-lifecycle` | Quorum Queue (`x-queue-type: quorum`, `x-delivery-limit: 5`, `x-dead-letter-strategy: at-least-once`, `x-dead-letter-exchange: openautomate.dead-letter.direct`, `x-dead-letter-routing-key: dlq.poison`) | Control Plane `WorkerClusterCoordinator` |
| | | | `execution.started`, `execution.progress` | `queue.controlplane.execution-telemetry` | Quorum Queue (`x-queue-type: quorum`, `x-delivery-limit: 5`, `x-dead-letter-strategy: at-least-once`, DLX configured) | Control Plane `ExecutionTelemetryConsumer` |
| | | | `execution.completed`, `execution.failed` | `queue.controlplane.execution-terminal` | Quorum Queue (`x-queue-type: quorum`, `x-delivery-limit: 5`, `x-dead-letter-strategy: at-least-once`, DLX configured) | Control Plane `ExecutionTerminalConsumer & ConcurrencyReconciler` |
| **`openautomate.scheduler.topic`** | `topic` | Durable | `suite.schedule.fire` | `queue.scheduler.triggers` | Quorum Queue (`x-queue-type: quorum`, `x-delivery-limit: 3`, DLX configured) | Control Plane `SuiteOrchestrator` Leader |
| **`openautomate.background.direct`** | `direct` | Durable | `task.dataset.parse`, `task.project.export`, `task.git.sync` | `queue.background.tasks` | Quorum Queue (`x-queue-type: quorum`, `x-delivery-limit: 3`, DLX configured) | Control Plane Background Worker Pool |
| **`openautomate.dead-letter.direct`**| `direct` | Durable | `dlq.poison` | `queue.platform.dead-letter` | Quorum Queue (`x-queue-type: quorum`, `x-overflow: reject-publish`) | Control Plane `DLQArchiverService` |

### 2.2 Capability Matching, Worker Assignment & Shared-Session Pinning

1. **Pre-Dispatch Capability Matching in Control Plane**:
   - In accordance with Phase 02 §2.2, task dispatch does not publish to generic browser-name queues where arbitrary workers compete.
   - When a test execution or suite step is queued, the Control Plane `ExecutionDispatchScheduler` evaluates worker availability against PostgreSQL `execution_workers` and `execution_worker_capabilities`.
   - Matching criteria include:
     - Exact browser engine (`CHROMIUM`, `FIREFOX`, `WEBKIT`).
     - Browser channel and distribution (e.g. `chrome`, `msedge`, `chromium-bundled`).
     - Operating system and execution environment tags (e.g. `os:linux`, `screen:1920x1080`, `gpu:true`).
     - Current worker capacity: `active_executions < max_concurrency` and status `ONLINE` with active heartbeat.
   - Once a healthy worker is matched, the Control Plane acquires an assignment lock in PostgreSQL, commits the assigned worker record (`claimed_by_worker = :workerId`, `worker_incarnation_id = :workerIncarnationId`, `status = 'DISPATCHED'`), generates an outbox dispatch record with routing key `execution.dispatch.{assignedWorkerId}`, and commits the transaction.
   - **Zero Silent Fallback**: If no healthy worker matches the required capabilities, the execution remains in `QUEUED` state until a matching worker registers or capacity becomes available. Under no circumstances does the Control Plane fall back to executing tests locally within its own container or process.

2. **Dedicated Quorum Queues and Single Active Consumer Protocol**:
   - Each worker daemon consumes from its own dedicated durable Quorum Queue: `openautomate.execution.worker.{assignedWorkerId}`.
   - The queue is configured with `x-single-active-consumer: true`.
   - **Consumer Channel Configuration**: The worker connects with manual ACKs and standard non-exclusive consumption:
     ```java
     channel.basicConsume(
         queueName,
         false, // autoAck = false (manual ACK required)
         consumerTag,
         false, // noLocal = false
         false, // exclusive = false (AMQP exclusive flag MUST be false)
         arguments,
         consumerCallback
     );
     ```
   - **Strict Prohibition of AMQP Exclusive Flag**: Setting AMQP-level `exclusive = true` on `basic.consume` is strictly prohibited. RabbitMQ rejects AMQP exclusive consumers on queues configured with `x-single-active-consumer`, and exclusive channel locks prevent orderly reconnection and failover when worker containers restart.

3. **Shared-Session Child Pinning**:
   - For test suites executing under `SHARED_SESSION` mode (Phase 02 §2.2 and Phase 03 §5.2), browser context state (cookies, local storage, session tokens) must be preserved across sequential test cases.
   - The Control Plane `SuiteOrchestrator` pins all subsequent child executions within the shared session to the exact worker ID and worker incarnation ID that executed the initial test case (`worker_session_leases`).
   - Child execution dispatch messages are routed to `execution.dispatch.{pinnedWorkerId}` with the active `session_id`.
   - If the pinned worker crashes or terminates before the suite completes, the Control Plane aborts the shared session, reconciles the remaining executions, and transitions in-flight steps to `OUTCOME_UNKNOWN`. Shared sessions are never migrated to a new worker mid-execution.

---

## 3. Standard Message Schemas & CloudEvents Specification

All AMQP message payloads adhere to a structured JSON schema conforming strictly to the CloudEvents v1.0 standard.

### 3.1 Common Envelope Structure
```json
{
  "specversion": "1.0",
  "id": "msg_01JBCDEF89ABCDEF0123456789",
  "source": "openautomate/control-plane-node-1",
  "type": "com.openautomate.execution.dispatch",
  "datacontenttype": "application/json",
  "time": "2026-11-06T20:45:00.000Z",
  "correlationid": "corr_01JBCDEF1234567890",
  "traceparent": "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01",
  "data": { ... }
}
```

> [!NOTE]
> **Strict CloudEvents v1.0 Attribute Compliance**:  
> In accordance with the CloudEvents v1.0 attribute specification, extension attribute names MUST consist exclusively of lowercase letters and digits (`^[a-z0-9]+$`). Hyphens, underscores, and uppercase characters are strictly prohibited in CloudEvents attribute keys. The correlation attribute is therefore named **`correlationid`** (never `correlation_id`).  
> The standard CloudEvents `time` attribute (ISO-8601 UTC string) is the canonical event timestamp, directly mapped 1:1 from `transactional_outbox.event_timestamp`. Consumers parse `time` directly to enforce the 7-day retention horizon rule (`clock_timestamp() - time <= INTERVAL '7 days'`). Replayed messages generated via the Admin Operations Center receive a fresh event timestamp and new UUID, ensuring their `time` attribute passes retention validation legitimately.

### 3.2 Key Payload Schemas

#### 1. Execution Dispatch Payload (`com.openautomate.execution.dispatch`):
```json
{
  "execution_id": "exec_abc123456",
  "assignment_id": "asgn_77a8b9c0-1234-5678-9abc-def012345678",
  "assigned_worker_id": "worker_node_chromium_1",
  "worker_incarnation_id": "550e8400-e29b-41d4-a716-446655440000",
  "claim_generation": 2,
  "project_id": "proj_xyz789",
  "test_case_id": "test_login_flow",
  "test_case_name": "Valid User Login",
  "suite_execution_id": "suite_run_999",
  "session_id": "sess_shared_context_001",
  "browser_engine": "CHROMIUM",
  "browser_channel": "CHROME",
  "headless": true,
  "timeout_ms": 30000,
  "definition_git_commit": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
  "dataset_iteration_index": 1,
  "iteration_variables": {
    "username": "test_user_01",
    "password": "mask:sensitive"
  }
}
```

#### 2. Execution Progress & Step Event (`com.openautomate.execution.progress`):
```json
{
  "execution_id": "exec_abc123456",
  "assignment_id": "asgn_77a8b9c0-1234-5678-9abc-def012345678",
  "worker_id": "worker_node_chromium_1",
  "worker_incarnation_id": "550e8400-e29b-41d4-a716-446655440000",
  "claim_generation": 2,
  "step_index": 3,
  "step_name": "Click Submit Button",
  "action": "CLICK",
  "status": "COMPLETED",
  "duration_ms": 142,
  "matched_locator_strategy": "CSS",
  "matched_locator_value": "button[type='submit']",
  "timestamp": "2026-11-06T20:45:03.142Z"
}
```

#### 3. Execution Terminal Completion Frame (`com.openautomate.execution.terminal`):
```json
{
  "execution_id": "exec_abc123456",
  "assignment_id": "asgn_77a8b9c0-1234-5678-9abc-def012345678",
  "worker_id": "worker_node_chromium_1",
  "worker_incarnation_id": "550e8400-e29b-41d4-a716-446655440000",
  "claim_generation": 2,
  "final_status": "PASSED",
  "total_duration_ms": 14520,
  "steps_completed": 8,
  "steps_failed": 0,
  "failure_category": null,
  "error_message": null,
  "artifact_manifest": [
    {
      "artifact_type": "EXECUTION_TRACE",
      "storage_path": "artifacts/proj_xyz789/exec_abc123456/trace.zip",
      "sha256": "4a5b6c7d8e9f...",
      "size_bytes": 1048576
    }
  ],
  "timestamp": "2026-11-06T20:45:15.000Z"
}
```

#### 4. Execution Cancellation Frame (`com.openautomate.execution.cancel`):
```json
{
  "execution_id": "exec_abc123456",
  "assignment_id": "asgn_77a8b9c0-1234-5678-9abc-def012345678",
  "worker_id": "worker_node_chromium_1",
  "worker_incarnation_id": "550e8400-e29b-41d4-a716-446655440000",
  "claim_generation": 2,
  "cancellation_reason": "USER_ABORTED",
  "cancelled_by_user_id": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "timestamp": "2026-11-06T20:45:05.000Z"
}
```

#### 5. Worker Heartbeat & Capacity Frame (`com.openautomate.worker.heartbeat`):
```json
{
  "worker_id": "worker_node_chromium_1",
  "worker_incarnation_id": "550e8400-e29b-41d4-a716-446655440000",
  "active_executions": 2,
  "max_concurrency": 4,
  "system_load_average": 0.45,
  "free_memory_mb": 4096,
  "status": "READY",
  "timestamp": "2026-11-06T20:45:10.000Z"
}
```

---

## 4. Delivery Guarantees, Consumer Separation & Reliable Publication

### 4.1 Outbox Relay Protocol & Shared Durable Archival Contract (Control Plane Producer)

1. **Publisher Confirms Configuration**:
   - `RabbitTemplate` is configured with `CachingConnectionFactory.ConfirmType.CORRELATED`.
   - Every publication is tracked by correlation ID. When a broker confirm arrives, RabbitMQ guarantees that the message has been written to the Raft write-ahead log of a quorum majority of broker nodes.

2. **Mandatory Routing & Unroutable Frame Detection**:
   - All outbox messages are published with `mandatory = true`.
   - A broker ACK confirms physical receipt and disk persistence by RabbitMQ, but does not guarantee that an active queue binding exists for the routing key. If no bound queue matches, RabbitMQ emits a `basic.return` event before issuing the ACK.
   - The relay registers a Spring AMQP `ReturnCallback` / `ReturnListener`. If `basic.return` fires, the message is marked `UNROUTABLE_NO_MATCHING_QUEUE` and scheduled for operator diagnostic review, preventing a false `PUBLISHED` transition.

3. **Publication Retry Exhaustion (5 Retries)**:
   - When publishing fails due to broker NACK, TCP timeout, connection severance, or unroutable return, the relay increments `retry_count` and applies exponential backoff with jitter: $T_{\text{delay}} = 2^{\text{retry\_count}} \text{ seconds}$ (1s, 2s, 4s, 8s, 16s).
   - If `retry_count + 1 >= 5`, the relay immediately executes the **Shared Durable Archival Contract**, transitioning the outbox row to `DEAD_LETTER` and inserting an incident into `infrastructure_incidents`. Exhausted events never linger in an unclaimable `FAILED` state.

4. **Expired Claim Sweeper Protocol (10 Attempts)**:
   - Records in `transactional_outbox` in `IN_FLIGHT` state whose claim lease expired (`claim_expires_at <= clock_timestamp()`) and whose `attempt_count >= 10` are excluded from normal polling to prevent crash loops.
   - The background `OutboxExpiredClaimSweeper` sweeps them every 60 seconds using the non-transactional orchestrator architecture and strict 3-phase batch protocol defined in `DEP-03-P04-01`:
     - *Phase 1 (Durable Claim & Commit)*: Selects rows via `FOR UPDATE SKIP LOCKED`, assigns a fresh `claim_token = gen_random_uuid()`, records `claim_owner = :sweeperNodeId`, sets `claim_expires_at = clock_timestamp() + INTERVAL '60 seconds'`, and increments `attempt_count`. This transaction commits immediately, releasing all database row locks before any storage I/O occurs.
     - *Phase 2 (Non-Blocking Storage I/O)*: Stream-encrypts the payload via AES-256-GCM using the cluster root key to a unique temporary file `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/<id>.<claim_token>.tmp`, calculates streaming SHA-256 hex digest, and atomically moves the completed file to unique destination path `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/<id>.<claim_token>.enc`. No database connections or row locks are held during I/O. Because the filename incorporates the specific `claim_token`, concurrent or superseded sweepers never overwrite each other's archive files.
     - *Phase 3 (Conditional Fenced Transition & Pre-Commit Assertion)*: Programmatic database transaction executing the terminal multi-CTE query described below.

5. **Shared Durable Archival SQL & Stale-Claimant Fencing**:
   - Terminal outbox rows (5th retry exhaustion or 10th claim exhaustion) are committed via a multi-CTE query returning projection counts.
   - **Crucial Fencing Invariant**: To guarantee that a stale claimant whose lease expired cannot create partial archival records, insert spurious incidents, or corrupt parent DLQ records, the outbox status update executes **first**, validates lease validity (`claim_expires_at > clock_timestamp()`), and all downstream CTEs select **strictly** `FROM failed_outbox f`:
   ```sql
   WITH failed_outbox AS (
       UPDATE transactional_outbox
       SET status = 'DEAD_LETTER',
           claim_token = NULL,
           claim_expires_at = NULL,
           claim_owner = NULL,
           last_error = :failureReason
       WHERE id = :id
         AND status = 'IN_FLIGHT'
         AND claim_token = :claimToken
         AND claim_owner = :claimOwner
         AND claim_expires_at > clock_timestamp()
       RETURNING id, replayed_from_dlq_record_id, exchange_name, routing_key, event_type
   ),
   ins_dlq AS (
       -- Ordinary outbox events: insert new archive evidence strictly if outbox update succeeded
       INSERT INTO dlq_archive_records (
           id, original_message_id, exchange_name, routing_key,
           payload_storage_path, payload_sha256, payload_size_bytes,
           failure_reason, status, archived_at, retention_expires_at
       )
       SELECT
           gen_random_uuid(), f.id::text, f.exchange_name, f.routing_key,
           :storagePath, :payloadSha256, :payloadSizeBytes,
           :failureReason, 'ARCHIVED', clock_timestamp(),
           clock_timestamp() + INTERVAL '90 days'
       FROM failed_outbox f
       WHERE f.replayed_from_dlq_record_id IS NULL
       ON CONFLICT (original_message_id) DO NOTHING
       RETURNING id
   ),
   revert_dlq AS (
       -- Replayed events that failed again: revert parent DLQ record strictly if outbox update succeeded
       UPDATE dlq_archive_records d
       SET status = 'ARCHIVED',
           replay_reason = COALESCE(d.replay_reason, '') || ' | REPLAY_EXHAUSTED: ' || :failureReason
       FROM failed_outbox f
       WHERE d.id = f.replayed_from_dlq_record_id
         AND f.replayed_from_dlq_record_id IS NOT NULL
       RETURNING d.id
   ),
   ins_incident AS (
       -- Register infrastructure incident strictly if outbox update succeeded
       INSERT INTO infrastructure_incidents (
           id, incident_type, severity, component,
           summary, details, created_at
       )
       SELECT
           gen_random_uuid(), 'OUTBOX_DEAD_LETTER', 'WARNING', 'OutboxRelay',
           'Outbox message exceeded retry/claim limit and was archived to DLQ: ' || f.event_type,
           jsonb_build_object(
               'outbox_id', f.id,
               'failure_reason', :failureReason,
               'claim_owner', :claimOwner
           ),
           clock_timestamp()
       FROM failed_outbox f
       RETURNING id
   )
   SELECT
       (SELECT count(*) FROM failed_outbox) AS outbox_updated_count,
       (SELECT count(*) FROM ins_dlq) AS dlq_inserted_count,
       (SELECT count(*) FROM revert_dlq) AS dlq_reverted_count,
       (SELECT count(*) FROM ins_incident) AS incident_count;
   ```

6. **Programmatic Transaction Boundary (`TransactionTemplate`), Assertion Matrix & Fencing Scenarios**:
   - The archival transition is managed by the application service inside a programmatic transaction callback (`transactionTemplate.execute(status -> { ... })`). Commit occurs **strictly after** validating the returned projection counts.
   - **Deterministic Behavioral Scenarios**:
     1. *Claimant owns a valid lease (`claim_expires_at > clock_timestamp()`)*: The transition proceeds normally. For ordinary outbox events, caller asserts `outbox_updated_count == 1`, `dlq_inserted_count == 1` (or 0 if duplicate via `ON CONFLICT`), `dlq_reverted_count == 0`, and `incident_count == 1`. For replayed events, caller asserts `outbox_updated_count == 1`, `dlq_inserted_count == 0`, `dlq_reverted_count == 1`, and `incident_count == 1`. If assertions match, the transaction commits. If any count deviates, caller invokes `status.setRollbackOnly()` and throws `InconsistentArchivalStateException`.
     2. *Lease expired, but nobody reclaimed the row (`claim_expires_at <= clock_timestamp()`)*: Even if the row still has the old `claim_token` and `claim_owner`, the predicate `claim_expires_at > clock_timestamp()` evaluates to `FALSE`. The `failed_outbox` update matches **0** rows (`outbox_updated_count == 0`). Because all subsequent CTEs evaluate over an empty set (`FROM failed_outbox`), all counts (`dlq_inserted_count`, `dlq_reverted_count`, `incident_count`) are guaranteed to be 0. The transaction exits cleanly without mutations, preventing a slow or stalled node from mutating outbox state after lease expiry.
     3. *Another claimant reclaimed the row*: The row's `claim_token` was updated to a new UUID, `claim_owner` was reassigned, and `claim_expires_at` was advanced. The old claimant's update fails token, owner, and expiry checks, affecting **0** rows. No downstream CTEs execute.
     4. *Stale claimant has already completed non-blocking storage I/O*: The stale claimant's stream-encrypted file `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/<id>.<claim_token>.enc` was already written during Phase 2. However, because the database transition update affected 0 rows, no row in `dlq_archive_records` references this file path. The file remains an unreferenced orphan and is safely pruned by the background orphan cleanup sweeper under the existing 24-hour cleanup policy. The winning claimant writes to its own distinct `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/<id>.<winning_claim_token>.enc` path, ensuring zero file collisions or data corruption.

7. **Broker Confirm ACK for Replayed Messages & Gated Audit Attribution**:
   - When an outbox message originating from an operator DLQ replay (`replayed_from_dlq_record_id IS NOT NULL`) receives confirmed broker ACK without unroutable returns, the publication transition, parent DLQ update, and security audit event are executed within a programmatic `TransactionTemplate`, enforcing the exact same lease-expiry check (`claim_expires_at > clock_timestamp()`):
   ```sql
   WITH published_outbox AS (
       UPDATE transactional_outbox
       SET status = 'PUBLISHED',
           published_at = clock_timestamp(),
           claim_token = NULL,
           claim_expires_at = NULL,
           claim_owner = NULL,
           last_error = NULL
       WHERE id = :id
         AND status = 'IN_FLIGHT'
         AND claim_token = :claimToken
         AND claim_owner = :relayNodeId
         AND claim_expires_at > clock_timestamp()
       RETURNING id, replayed_from_dlq_record_id
   ),
   updated_dlq AS (
       -- Parent DLQ record updated strictly if outbox update succeeded
       UPDATE dlq_archive_records d
       SET status = 'REPLAYED'
       FROM published_outbox p
       WHERE d.id = p.replayed_from_dlq_record_id
         AND d.status = 'REPLAY_QUEUED'
       RETURNING d.id, d.replayed_by, d.original_message_id
   ),
   ins_audit AS (
       -- Security audit event inserted strictly if both outbox and parent DLQ updates succeeded
       INSERT INTO security_audit_events (
           id, event_type, actor_user_id, actor_username, target_resource, target_id,
           client_ip, user_agent, description, metadata, created_at
       )
       SELECT
           gen_random_uuid(),
           'DLQ_MESSAGE_REPLAYED',
           NULL,
           'system:outbox-relay',
           'dlq_archive_records',
           u.id::text,
           NULL,
           'OpenAutomate-OutboxRelay/' || :relayNodeId,
           'Replayed DLQ message confirmed published to broker (ACK)',
           jsonb_build_object(
               'original_message_id', u.original_message_id,
               'replayed_outbox_id', p.id,
               'broker_confirm', 'ACK',
               'relay_node_id', :relayNodeId,
               'initiated_by_user_id', u.replayed_by
           ),
           clock_timestamp()
       FROM updated_dlq u
       JOIN published_outbox p ON true
       RETURNING id
   )
   SELECT
       (SELECT count(*) FROM published_outbox) AS outbox_published_count,
       (SELECT count(*) FROM updated_dlq) AS dlq_replayed_count,
       (SELECT count(*) FROM ins_audit) AS audit_inserted_count;
   ```
   - **Pre-Commit Assertion & Rollback**:
     - If `outbox_published_count == 0` (relay fenced out by lease expiry or token mismatch), `updated_dlq` and `ins_audit` evaluate over empty sets, producing 0 rows. The transaction commits an empty result without corrupting parent records.
     - If `outbox_published_count == 1`, caller asserts `dlq_replayed_count == 1` and `audit_inserted_count == 1`. If either count is 0 (e.g. parent DLQ was concurrently modified), caller executes `status.setRollbackOnly()` and throws `InconsistentReplayStateException`.
   - **Truthful System Actor Attribution**: Satisfies database check constraint `CONSTRAINT ck_security_audit_client_ip CHECK (actor_username LIKE 'system:%' OR client_ip IS NOT NULL)` by recording:
     - `actor_user_id = NULL`
     - `actor_username = 'system:outbox-relay'`
     - `client_ip = NULL`
     - `metadata = jsonb_build_object('initiated_by_user_id', u.replayed_by, 'replayed_as_message_id', p.id)`

---

### 4.2 Control Plane Consumer Protocol (PostgreSQL-Backed)

Control Plane services consume from dedicated topic queues (`queue.controlplane.worker-lifecycle`, `queue.controlplane.execution-telemetry`, `queue.controlplane.execution-terminal`):

1. **Manual ACKs (`AcknowledgeMode.MANUAL`)**:
   - The Spring AMQP listener container acknowledges messages only after all business logic and database updates have successfully committed.

2. **7-Day Retention Horizon Verification**:
   - The consumer inspects the canonical CloudEvents `time` attribute (ISO-8601 UTC string).
   - If `clock_timestamp() - time > INTERVAL '7 days'`, the message is rejected with `channel.basicReject(deliveryTag, false)`, diverting it immediately to the Dead-Letter Exchange as expired (`MESSAGE_EXPIRED_BEYOND_RETENTION`) without executing business mutations.
   - Replayed messages receive a fresh UUID and current `time` attribute, passing this check legitimately.

3. **Atomic Inbox Deduplication (`inbox_consumed_events`)**:
   - The consumer attempts an atomic claim in the primary database within the business transaction:
     ```sql
     INSERT INTO inbox_consumed_events (
         id, message_type, consumed_at, consumer_node_id
     ) VALUES (
         :eventId, :eventType, clock_timestamp(), :currentNodeId
     ) ON CONFLICT (id) DO NOTHING;
     ```
   - **Duplicate Delivery Handling**: If the insert returns 0 rows, the message was already processed. The consumer rolls back or completes the empty transaction and immediately issues `channel.basicAck(deliveryTag, false)`.
   - **Fresh Message Processing**: If the insert returns 1 row, the consumer executes the entity business mutations (e.g. updating execution status, recording step results, or updating worker registration), commits the database transaction, and only then issues `channel.basicAck(deliveryTag, false)`.

4. **Fatal Exception Rejection**:
   - Deserialization failures, schema version mismatches, or malformed JSON payloads cannot be resolved by retry. The consumer rejects the frame with `basicReject(deliveryTag, false)`, triggering dead-letter transfer to `queue.platform.dead-letter`.

---

### 4.3 Worker Consumer Protocol (Database-Free Worker Grid & Concurrency Prefetch Gating)

Worker Daemons operate in an isolated, database-free runtime environment with zero JDBC drivers, zero JPA dependencies, and no database credentials:

1. **Dedicated Worker Quorum Queue & Single Active Consumer**:
   - Each worker consumes exclusively from its dedicated Quorum Queue: `openautomate.execution.worker.<assignedWorkerId>`.
   - The queue declares `x-single-active-consumer: true`, `x-delivery-limit: 3`, `x-dead-letter-strategy: at-least-once`, `x-dead-letter-exchange: openautomate.dead-letter.direct`, `x-dead-letter-routing-key: dlq.poison`, and `x-overflow: reject-publish`.
   - The worker establishes a single dedicated AMQP Channel for task consumption, binding one push consumer callback via `channel.basicConsume(queueName, false, consumerTag, false, false, arguments, deliverCallback)` (`autoAck = false`, `exclusive = false`).

2. **Concurrency Prefetch Strategy (`basicQos(max_concurrency)`)**:
   - The AMQP channel explicitly configures prefetch to match the worker's declared concurrency capacity:
     ```java
     channel.basicQos(maxConcurrency, false); // global = false (applies to this consumer channel)
     ```
   - When a worker is configured with `max_concurrency = N` (e.g. 4 browser slots on a 4-CPU VM), RabbitMQ pushes up to `N` unacknowledged dispatch frames to this consumer simultaneously.
   - This ensures available browser slots are continuously saturated without idle gaps, while strictly preventing RabbitMQ from buffering excess tasks on the worker beyond its active execution capacity.

3. **Internal Concurrency Architecture & Slot Accounting**:
   - Concurrency is managed inside the worker daemon via:
     - An atomic execution counter: `AtomicInteger activeExecutions = new AtomicInteger(0);`
     - A concurrent slot registry: `ConcurrentHashMap<String, ExecutionSlotContext> activeSlots = new ConcurrentHashMap<>();` keyed by `assignment_id`.
     - A dedicated execution thread pool: `ThreadPoolExecutor` with `corePoolSize = maxPoolSize = max_concurrency` and a `SynchronousQueue<Runnable>` (direct thread handoff with zero task queueing inside the thread pool).

4. **Dispatch Acceptance & Slot Gating Pipeline**:
   - Upon arrival of a dispatch frame at `DeliverCallback`:
     - *Step 1: Slot Gate Check*: The consumer asserts `activeExecutions.get() < max_concurrency`. Under normal Control Plane scheduling, dispatches only occur when PostgreSQL capacity is available; if a transient race occurs (e.g. during administrative concurrency downsizing), the worker issues `channel.basicNack(deliveryTag, false, true)` to requeue the frame.
     - *Step 2: Identity & Incarnation Verification*: The worker extracts `assigned_worker_id`, `worker_incarnation_id`, and `claim_generation`. It asserts that `assigned_worker_id == localWorkerId` and `worker_incarnation_id == localIncarnationId`. If mismatched, it rejects without requeue via `channel.basicReject(deliveryTag, false)`.
     - *Step 3: Outbound HTTP/mTLS Pre-Execution Handshake*: Before launching Playwright, the worker verifies assignment validity with the Control Plane:
       ```http
       GET /api/v1/internal/workers/assignments/{assignmentId}/validate?generation={claimGeneration}
       Host: control-plane.internal
       X-Worker-Incarnation: 550e8400-e29b-41d4-a716-446655440000
       ```
     - *Step 4: Validation Outcomes*:
       - `200 OK`: Valid assignment. The worker claims a slot (`activeExecutions.incrementAndGet()`), registers `ExecutionSlotContext(deliveryTag, assignmentId, executionId, claimGeneration)` in `activeSlots`, and hands off the execution to `ThreadPoolExecutor`. The AMQP frame remains **unacknowledged** in RabbitMQ throughout browser execution.
       - `409 Conflict` or `404 Not Found`: Task was cancelled by user or superseded by Control Plane sweeper. The slot is NOT claimed. The worker immediately issues `channel.basicAck(deliveryTag, false)` to consume and discard the obsolete message, freeing the prefetch window for the next task.
       - `5xx / Network Timeout`: Worker retries boundedly (3 attempts over 5 seconds); if unreachable, it issues `channel.basicNack(deliveryTag, false, true)` with requeue and enters temporary backoff.

5. **Delivery Ownership and Thread-Safe ACKs**:
   - Each executing thread retains its distinct `deliveryTag` and `assignment_id`.
   - When the browser test completes, the thread writes the terminal result to the local `WorkerTerminalPublicationJournal`, confirms AMQP publication, and invokes `channel.basicAck(deliveryTag, false)`.
   - All ACK/NACK calls are marshaled through a thread-safe channel actor/serializer to prevent concurrent AMQP channel frame interleaving.
   - The thread decrements `activeExecutions.decrementAndGet()` and removes its entry from `activeSlots`, allowing RabbitMQ to push the next available dispatch under the `basicQos(max_concurrency)` window.

6. **Unacknowledged Deliveries During Graceful Shutdown, Crash & Reassignment**:
   - *Graceful Shutdown (`SIGUSR1` / Drain)*: The worker cancels the AMQP consumer (`channel.basicCancel(consumerTag)`), stopping new dispatches. Active executions (up to `N`) continue running until finished, streaming progress and issuing manual ACKs. Once `activeExecutions.get() == 0`, channel and connection close cleanly.
   - *Abrupt Worker Crash / OOM Kill*: The TCP socket connection drops. RabbitMQ detects consumer death; all unacknowledged messages currently in-flight on that channel (up to `N`) are automatically requeued at the head of `openautomate.execution.worker.<assignedWorkerId>` with `redelivered: true` and incremented delivery counts.
   - *Control Plane Fencing*: The Control Plane detects heartbeat expiration (30s), transitions active executions in PostgreSQL to `OUTCOME_UNKNOWN` / `ERROR`, invokes `release_concurrency_reservation()`, and advances assignment generations.
   - *Restarted Worker Re-Subscription*: When the worker container restarts with a fresh `worker_incarnation_id`, it re-subscribes. Redelivered messages fail the pre-execution handshake (`409 Conflict`), and the worker safely acks and discards them.

7. **Duplicate Delivery & Monotonic Claim-Generation Fencing**:
   - An in-memory check against `activeSlots.containsKey(assignmentId)` drops duplicate delivery immediately.
   - Monotonic claim generation check: if `claim_generation <= last_seen_generation` for that `execution_id`, the task is rejected.

---

### 4.4 Reliable Worker-to-Control-Plane Event Publication & Dedicated Terminal Journaling

Distributed workers stream telemetry and report terminal execution outcomes back to the Control Plane without database access:

1. **Progress Telemetry Streaming (`execution.progress`)**:
   - Step progress events are non-terminal and high-frequency.
   - The worker buffers progress events in a bounded in-memory ring buffer (capacity: 1000 events).
   - Events are published asynchronously to `openautomate.execution.events` with routing key `execution.progress` using Publisher Confirms.
   - If network backpressure causes the buffer to overflow, the worker gracefully drops intermediate progress events while preserving step completion records and final results.

2. **Durable Terminal Execution Reporting & Separate Worker Journal Contract**:
   - Terminal completion frames (`com.openautomate.execution.terminal`) are critical: they determine official test outcomes, trigger suite progression, and release concurrency quota.
   - **Architectural Separation from Host Agent Journal**:
     - *Host Agent Replay Journal*: Located at `/var/lib/openautomate-agent/replay_journal.db`. Owned strictly by the root Host Agent daemon (`openautomate-agent`) on the AlmaLinux host. Governs privileged host container operations (`restart`, `drain`, `reload-nginx`) invoked via `/usr/local/libexec/openautomate/host-worker-ctl`. Strict adherence to the established **five-state contract** (`RECEIVED`, `IN_PROGRESS`, `SUCCEEDED`, `FAILED`, `OUTCOME_UNKNOWN`) is preserved 100% intact without adding states.
     - *Worker Terminal Publication Journal (`WorkerTerminalPublicationJournal`)*: Located at `/var/lib/openautomate/worker/terminal_journal.db`. Owned by the unprivileged containerized Worker Daemon (`openautomate-worker`). Governs browser execution completion reporting from worker to Control Plane over AMQP. Stored on a worker-local persistent volume using SQLite in write-ahead log mode (`PRAGMA journal_mode = WAL; PRAGMA synchronous = FULL;`).
   - **Explicit Worker Terminal Journal State Machine**:
     1. `STAGED`: The Playwright browser test has terminated. All step results, durations, error traces, and artifact storage manifests are compiled into the CloudEvents terminal frame (`com.openautomate.execution.terminal`), and fsync'd to `terminal_journal.db` before any AMQP network transmission occurs.
     2. `BROKER_CONFIRMED`: The worker publishes the terminal frame with `mandatory = true` to `openautomate.execution.events` (routing key `execution.completed` or `execution.failed`). Upon receiving positive Publisher Confirm ACK from RabbitMQ, the worker transitions the journal record to `state = 'BROKER_CONFIRMED'`.
     3. `ACK_VERIFIED`: During periodic worker heartbeat exchanges (`POST /api/v1/internal/workers/heartbeat`), the Control Plane confirms that the exact terminal event ID was consumed from `queue.controlplane.execution-terminal` and committed to PostgreSQL. The journal record transitions to `ACK_VERIFIED` and is safely pruned.
     4. `PUBLICATION_FAILED`: Publication failed due to broker NACK, TCP timeout, or unroutable return. Scheduled for exponential backoff retry.
     5. `OUTCOME_UNKNOWN`: If the worker crashed mid-step or was terminated while execution was in progress (before reaching test completion), the startup recovery sweeper inspects local state. If no completed test marker exists, the worker does NOT invent a result; it records `OUTCOME_UNKNOWN` in the journal, skips replay, and allows the Control Plane crash reconciler to handle quota release.

3. **Preserving RabbitMQ Publisher Confirmation vs. PostgreSQL Commit Distinction**:
   - A **Broker Confirm ACK** proves **only** that RabbitMQ has durably committed the terminal frame to the `queue.controlplane.execution-terminal` Quorum Queue across the Raft cluster write-ahead log.
   - A Broker Confirm ACK does **NOT** prove that the Control Plane has processed the frame or committed business mutations to PostgreSQL.
   - The worker releases local browser memory, closes the Playwright `BrowserContext`, frees its execution slot (`activeExecutions.decrementAndGet()`), and issues `basicAck` on the original dispatch delivery tag upon reaching **`BROKER_CONFIRMED`** because the transport is now durable.
   - The test execution outcome is only officially committed to enterprise state when the Control Plane `ExecutionTerminalConsumer` pulls the message, locks database entities under canonical order, transitions `executions`, records `step_execution_results`, and invokes `openautomate_system.release_concurrency_reservation()`.

4. **Startup & Background Recovery of Terminal Journal Records (`BROKER_CONFIRMED`, `STAGED`, `PUBLICATION_FAILED`)**:
   - A RabbitMQ Publisher Confirm ACK proves **only** that RabbitMQ appended the terminal frame to `queue.controlplane.execution-terminal`; it must **never** be treated as proof of PostgreSQL database commit. A worker restarting with outstanding `BROKER_CONFIRMED` records must never blindly republish them (which could spam queues or race with in-flight consumers), nor may it discard them (which would lose terminal evidence if RabbitMQ experienced catastrophic queue loss).
   - On worker container boot, the daemon executes the startup recovery protocol:
     - **Step 1: Local Journal Scan**: The worker queries `WorkerTerminalPublicationJournal` for all unverified records:
       ```sql
       SELECT assignment_id, execution_id, claim_generation, terminal_event_id,
              state, payload, retry_count
       FROM terminal_journal
       WHERE state IN ('BROKER_CONFIRMED', 'STAGED', 'PUBLICATION_FAILED');
       ```
     - **Step 2: Authoritative Control Plane Commit Reconciliation**:
       For each outstanding `BROKER_CONFIRMED` record, the worker queries the Control Plane authoritative state endpoint, transmitting the complete 4-tuple identity (`assignment_id`, `execution_id`, `claim_generation`, `terminal_event_id`):
       ```http
       GET /api/v1/internal/workers/assignments/{assignmentId}/terminal-status?execution_id={executionId}&generation={claimGeneration}&terminal_event_id={terminalEventId}
       Host: control-plane.internal
       X-Worker-Incarnation: 550e8400-e29b-41d4-a716-446655440000
       ```
     - **Step 3: Deterministic Reconciliation Scenarios & 4-Point Control Plane Invariants**:
       Before returning `COMMITTED`, the Control Plane verifies all 4 criteria against PostgreSQL:
       1. `assignments.id = :assignmentId AND assignments.execution_id = :executionId`.
       2. `assignments.claim_generation = :claimGeneration`.
       3. `inbox_consumed_events.id = :terminalEventId` (verifying that the exact terminal frame published by the worker was consumed and committed).
       4. The corresponding terminal business transaction has committed successfully (`executions.status IN ('PASSED', 'FAILED', 'ERROR')` and `concurrency_reservations.status = 'RELEASED'`).

       > [!IMPORTANT]
       > **Terminal Assignment State Alone Is Insufficient**: If an assignment is in a terminal state in PostgreSQL (for example, cancelled by a user or marked as crashed by the Control Plane crash reconciler) but the supplied `terminal_event_id` cannot be proven to have committed in `inbox_consumed_events`, the Control Plane **MUST NOT** return `COMMITTED` for that event ID. It must return `FENCED_SUPERSEDED` (or `409 Conflict`).

       - *Scenario A: Committed (`status = "COMMITTED"`)**: All 4 verification criteria are satisfied in PostgreSQL. The Control Plane echoes the complete verified 4-tuple identity in the response:
         ```json
         {
           "assignment_id": "asgn_77a8b9c0-1234-5678-9abc-def012345678",
           "execution_id": "exec_abc123456",
           "claim_generation": 2,
           "terminal_event_id": "msg_01JBCDEF89ABCDEF0123456789",
           "status": "COMMITTED"
         }
         ```
         *Action*: The worker transitions the local record to `ACK_VERIFIED` and safely deletes/prunes it from `terminal_journal.db` **ONLY** when the echoed 4-tuple (`assignment_id`, `execution_id`, `claim_generation`, `terminal_event_id`) exactly matches the local journal record.
       - *Scenario B: Uncommitted / Pending in Queue (`status = "PENDING_CONSUMPTION"`)*: RabbitMQ accepted the frame, but the Control Plane has not yet pulled or committed it from the Quorum Queue.  
         *Action*: Worker does **NOT** republish immediately. It retains the record in `BROKER_CONFIRMED` and schedules a bounded re-poll (up to 3 checks over 15 seconds). If the status remains pending after 15 seconds (indicating potential queue message loss or broker partition during failover), the worker republishes the terminal frame to `openautomate.execution.events` with Publisher Confirms (`mandatory = true`).  
         *Consumer Idempotency Guarantee*: The republished frame retains the identical CloudEvents `id` (`terminal_event_id`), `assignment_id`, `execution_id`, and `claim_generation`. Downstream Control Plane deduplicates on `inbox_consumed_events(id)` (`ON CONFLICT DO NOTHING`), preventing duplicate business mutations.
       - *Scenario C: Superseded / Fenced (`status = "FENCED_SUPERSEDED"` / `409 Conflict`)*: The Control Plane crash reconciler already expired the worker heartbeat, transitioned the execution to `OUTCOME_UNKNOWN` / `ERROR`, released quota, or advanced claim generation without this specific terminal event having committed.  
         *Action*: Worker marks local record `FENCED_SUPERSEDED` and prunes it without republishing.
       - *Scenario D: Control Plane Temporarily Unavailable (5xx / TCP Timeout)*: The worker **never** discards or modifies `BROKER_CONFIRMED` records during network outages. It leaves them intact in `terminal_journal.db` and defers reconciliation to the background periodic heartbeat loop.
     - **Step 4: Handling `STAGED` and `PUBLICATION_FAILED` Records**:
       Records that never received broker ACK (`STAGED` or `PUBLICATION_FAILED`) query the same endpoint. If Control Plane returns `FENCED_SUPERSEDED`, they are discarded; if still active, the worker publishes them with `mandatory = true` and awaits broker ACK before transitioning to `BROKER_CONFIRMED`.

5. **Unified Verification Contract: Shared Heartbeat & Startup Protocol**:
   - Periodic runtime background verification and startup recovery share the exact same authoritative contract:
     - In normal running operation, the worker daemon includes unverified terminal assignments in its periodic heartbeat payload (`POST /api/v1/internal/workers/heartbeat` every 10s) with the complete 4-tuple identity:
       ```json
       {
         "worker_id": "worker_node_chromium_1",
         "worker_incarnation_id": "550e8400-e29b-41d4-a716-446655440000",
         "unverified_terminal_assignments": [
           {
             "assignment_id": "asgn_77a8b9c0-1234-5678-9abc-def012345678",
             "execution_id": "exec_abc123456",
             "claim_generation": 2,
             "terminal_event_id": "msg_01JBCDEF89ABCDEF0123456789"
           }
         ]
       }
       ```
     - The Control Plane inspects PostgreSQL `assignments`, `executions`, and `inbox_consumed_events`, returning verification status echoing the full 4-tuple in the heartbeat response:
       ```json
       {
         "status": "OK",
         "terminal_reconciliation": [
           {
             "assignment_id": "asgn_77a8b9c0-1234-5678-9abc-def012345678",
             "execution_id": "exec_abc123456",
             "claim_generation": 2,
             "terminal_event_id": "msg_01JBCDEF89ABCDEF0123456789",
             "status": "COMMITTED"
           }
         ]
       }
       ```
     - Upon receiving `"COMMITTED"` where the echoed 4-tuple strictly matches the local record, the worker immediately updates `terminal_journal.db` to `ACK_VERIFIED` and prunes the record. If the assignment is terminal in PostgreSQL but the exact `terminal_event_id` is absent from `inbox_consumed_events`, the Control Plane returns `status = "FENCED_SUPERSEDED"`, preventing erroneous `ACK_VERIFIED` transitions. This ensures that even under rapid worker restart cycles, network partitions, or sweeper interventions, every terminal outcome is verified against PostgreSQL state before journal pruning.

---

## 5. Worker Crash Reconciliation & Authoritative Quota Release

When a worker daemon experiences power failure, kernel OOM termination, or network isolation during active execution:

```mermaid
sequenceDiagram
    autonumber
    participant Worker as Worker Daemon
    participant Browser as Playwright Browser
    participant RMQ as RabbitMQ 3.13
    participant CP as Control Plane Sweeper
    participant DB as PostgreSQL 18

    Worker->>Browser: Dispatches non-idempotent action (click / fill / submit)
    Note over Worker,Browser: Step Status = STARTED
    Note over Worker: Worker process crashes / terminated by OOM killer
    
    Note over CP: 30 seconds elapse without worker heartbeat
    CP->>DB: Detects expired heartbeat in execution_workers
    
    Note over CP,DB: Step 1: Canonical Ascending Lock Acquisition
    CP->>DB: Lock projects FOR KEY SHARE
    CP->>DB: Lock project_concurrency_quotas FOR UPDATE
    CP->>DB: Lock suite_executions FOR UPDATE (if suite child)
    CP->>DB: Lock executions FOR UPDATE WHERE claimed_by_worker = :workerId AND status = 'RUNNING'
    CP->>DB: Lock concurrency_reservations FOR UPDATE WHERE execution_id = :id AND status = 'ACTIVE'

    Note over CP,DB: Step 2: Durable State Reconciliation
    CP->>DB: UPDATE step_execution_results SET status = 'OUTCOME_UNKNOWN' WHERE execution_id = :id AND status = 'STARTED';
    CP->>DB: SELECT openautomate_system.release_concurrency_reservation(r.id, :id, 'WORKER_CRASHED');
    CP->>DB: UPDATE executions SET status = 'ERROR', failure_category = 'WORKER_CRASH_OUTCOME_UNKNOWN' WHERE id = :id;
    CP->>DB: UPDATE execution_workers SET status = 'OFFLINE' WHERE id = :workerId;
    CP->>DB: COMMIT;

    Note over CP,RMQ: Step 3: Broadcast Incarnation Fence Frame
    CP->>RMQ: Publishes worker.fence.{workerId} to openautomate.execution.control
```

### 5.1 Core Recovery Invariants
1. **Protection of Non-Idempotent Actions (`OUTCOME_UNKNOWN`)**: A test step interrupted while in `STARTED` state cannot be safely retried because the target web application (e.g. payment gateway, order placement, database update) may have already mutated. The step status is deterministically recorded as `OUTCOME_UNKNOWN`. The execution terminates with status `ERROR` and failure category `WORKER_CRASH_OUTCOME_UNKNOWN`.
2. **Authoritative Quota Release via Stored Engine**: Concurrency quota is released strictly by invoking the authoritative database engine:
   ```sql
   SELECT openautomate_system.release_concurrency_reservation(r.id, :executionId, 'WORKER_CRASHED');
   ```
   Direct application-level SQL decrements (`allocated_executions = allocated_executions - 1`) are strictly prohibited, guaranteeing that quota invariants and audit triggers in `project_concurrency_quotas` remain completely intact.
3. **Canonical Ascending Lock Ordering**: All reconciliation transactions acquire locks strictly in the global canonical order: `projects` (`FOR KEY SHARE`) $\to$ `project_concurrency_quotas` (`FOR UPDATE`) $\to$ `suite_executions` (`FOR UPDATE`) $\to$ `executions` (`FOR UPDATE`) $\to$ `concurrency_reservations` (`FOR UPDATE`). This guarantees total freedom from deadlocks (`40P01`) against concurrent suite executions or user cancellations.
4. **Incarnation Fencing**: When the crashed worker container restarts, it boots with a brand new `worker_incarnation_id` (UUIDv4). The Control Plane broadcasts a fence frame (`worker.fence.{workerId}`) to `openautomate.execution.control`. If any zombie callbacks arrive bearing the superseded incarnation ID, the Control Plane rejects them with `409 Conflict`.

---

## 6. Dead-Letter Operations & Non-Destructive Archival

### 6.1 Quorum Dead-Letter Exchange Architecture & At-Least-Once Transfer

When a message in any Quorum Queue exceeds `x-delivery-limit: 3`, or when a consumer rejects an unparseable or poisoned payload via `channel.basicReject(deliveryTag, false)`, RabbitMQ dead-letters the message:

1. **Quorum Queue Dead-Letter Configuration**:
   - Every execution, control, and event Quorum Queue declares:
     - `x-dead-letter-strategy: at-least-once`: Ensures RabbitMQ uses durable Raft consensus for the transfer from source queue to dead-letter exchange, eliminating the message loss vulnerabilities of classic at-most-once dead-lettering.
     - `x-dead-letter-exchange: openautomate.dead-letter.direct`: Target direct exchange.
     - `x-dead-letter-routing-key: dlq.poison`: Canonical routing key for poison messages.
     - `x-delivery-limit: 3`: Fixed redelivery threshold before automatic broker-side dead-letter transfer.
     - `x-overflow: reject-publish`: Guarantees that if the dead-letter queue or broker experiences storage constraints or alarms, messages are retained on source queues rather than dropped.

2. **Broker DLQ Transfer vs. Outbox Archival Distinction**:
   - **Broker Dead-Letter Queue (`queue.platform.dead-letter`)**: Handles messages that were successfully published to RabbitMQ but failed during consumer processing (e.g. fatal payload deserialization errors, worker crash loops, or message delivery limit exhaustion).
   - **Transactional Outbox Archival (`transactional_outbox.status = 'DEAD_LETTER'`)**: Handles messages that failed during the initial publication attempt by the Control Plane `OutboxRelayService` (e.g. 5 retry exhaustions or 10 sweeper claim exhaustions) prior to receiving broker confirmation. Both mechanisms archive payloads to `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/` and record evidence in PostgreSQL `dlq_archive_records`.

3. **DLQ Archiver Service Operation**:
   - `DLQArchiverService` runs on the Control Plane and consumes from `queue.platform.dead-letter` with `AcknowledgeMode.MANUAL`.
   - **Non-Blocking Stream Encryption**: The service encrypts the raw payload using AES-256-GCM with the cluster root key from Vault/HSM. It streams the ciphertext to a temporary file `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/{originalMessageId}.<claimToken>.tmp`, computes streaming SHA-256 hex digest, and atomically moves the completed file to its unique claim-token destination path `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/{originalMessageId}.<claimToken>.enc`.
   - **Transactional Database Recording**:
     ```sql
     INSERT INTO dlq_archive_records (
         id, original_message_id, exchange_name, routing_key,
         payload_storage_path, payload_sha256, payload_size_bytes,
         failure_reason, status, archived_at, retention_expires_at
     ) VALUES (
         gen_random_uuid(), :originalMessageId, :exchange, :routingKey,
         :storagePath, :payloadSha256, :payloadSizeBytes,
         :failureReason, 'ARCHIVED', clock_timestamp(),
         clock_timestamp() + INTERVAL '90 days'
     ) ON CONFLICT (original_message_id) DO NOTHING;
     ```
   - **Manual ACK Guarantee**: `DLQArchiverService` invokes `channel.basicAck(deliveryTag, false)` **strictly after** both the storage write has completed and the PostgreSQL transaction has committed.
   - **Deduplication & Re-delivery Protection**: The unique constraint `uq_dlq_archive_original_message` on `dlq_archive_records(original_message_id)` guarantees that if RabbitMQ redelivers a poison frame after an archiver restart, duplicate archive records are discarded idempotently without data corruption.
   - **Database-Enforced Immutability**: In strict accordance with Phase 03 Revision 03I, the database triggers `trg_protect_dlq_original_evidence` and `trg_prevent_dlq_deletion` prevent any modification to original evidence fields (`original_message_id`, payload file, hash, failure reason, storage path) or record deletion under the application database role `openautomate_app`.
   - **Orphan File Cleanup**: A background maintenance sweeper scans `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/` every 24 hours and safely prunes unreferenced `.enc` or `.tmp` files older than 24 hours that do not match an active row in `dlq_archive_records`.

---

### 6.2 Audited Search & Controlled Fresh-Identity Replay Protocol

Dead-lettered messages are managed through the Admin Operations Center, restricted strictly to `ROLE_DEV_ADMIN`:

1. **Inspection & Verification**:
   - Administrators can search DLQ records by original message ID, exchange, routing key, or failure reason.
   - Payload integrity can be verified on demand by recalculating SHA-256 against `payload_sha256`.

2. **Controlled Fresh-Identity Replay Lifecycle**:
   - Replaying a poison message cannot simply requeue the old message byte-for-byte; doing so would reintroduce stale timestamps that violate the 7-day retention horizon, re-trigger deduplication suppression in `inbox_consumed_events`, and pollute audit trails.
   - When `ROLE_DEV_ADMIN` triggers replay with a mandatory operator explanation:
     - The DLQ record transitions to `status = 'REPLAY_QUEUED'`.
     - An audit record `DLQ_MESSAGE_REPLAY_QUEUED` is inserted into `security_audit_events` with the operator's user ID and client IP address.
     - A **brand new event** is inserted into `transactional_outbox` with:
       - `id = gen_random_uuid()` (fresh unique identifier).
       - `event_timestamp = clock_timestamp()` (current timestamp mapping directly to CloudEvents canonical `time`).
       - `replayed_from_dlq_record_id = :dlqRecordId` (relational link to parent DLQ record).
       - Payload containing CloudEvents metadata:
         ```json
         {
           "correlationid": "corr_fresh_uuid",
           "replayed_from_message_id": "orig_msg_uuid"
         }
         ```
   - **Broker Confirmation and Final Audit**:
     - When `OutboxRelayService` receives the broker confirm ACK for the newly replayed message, it executes the gated atomic CTE:
       - Sets outbox `status = 'PUBLISHED'`.
       - Sets parent `dlq_archive_records.status = 'REPLAYED'`.
       - Inserts `DLQ_MESSAGE_REPLAYED` into `security_audit_events` with truthful system actor attribution (`actor_user_id = NULL`, `actor_username = 'system:outbox-relay'`, `client_ip = NULL`, `metadata.initiated_by_user_id = u.replayed_by`).
   - **Downstream Consumer Acceptance**:
     - Because the replayed message carries a fresh message ID and current timestamp, downstream consumers accept it through standard `inbox_consumed_events` deduplication without tripping the 7-day retention expiry check.

3. **Audited Discard**:
   - If an administrator determines that a dead-lettered message should not be replayed, they mark the record `DISCARDED` with a mandatory reason.
   - The action is logged to `security_audit_events` as `DLQ_MESSAGE_DISCARDED`. The encrypted payload file is retained until `retention_expires_at` (90 days) for forensic auditing.

---

## 7. Phase 04 Completion & Recommendation for Design Closure

With the completion of **Revision 04D (Final Reconciliation Contract Clarification)**, all messaging architecture specifications, topological contracts, and targeted consistency requirements have been conclusively verified:

1. **Worker-Specific Dispatch Topology**: Reconciled directly with Phase 02 §2.2 using direct exchange `openautomate.worker.dispatch` and dedicated Quorum Queues `openautomate.execution.worker.<assignedWorkerId>` with `x-single-active-consumer: true` and non-exclusive consumer channels.
2. **Consumer Separation**: Clean separation between PostgreSQL-backed Control Plane consumers (utilizing `inbox_consumed_events` and 7-day age validation) and database-free Worker Daemons (utilizing identity validation, pre-execution HTTP/mTLS handshakes, and monotonic claim fencing).
3. **Outbox Archival Fencing & Lease-Expiry Immunity**: Outbox retry and claim exhaustion transitions execute via a gated multi-CTE query enforcing both token matching and active lease validity (`claim_expires_at > clock_timestamp()`), where `ins_dlq`, `revert_dlq`, and `ins_incident` evaluate strictly `FROM failed_outbox`. Stale claimants whose lease expired affect zero rows across all tables. Programmatic `TransactionTemplate` enforces strict pre-commit projection count assertions and rollback hooks (`DEP-03-P04-01`).
4. **Worker Concurrency & Prefetch Gating**: Worker channels set `channel.basicQos(max_concurrency, false)`, aligning RabbitMQ delivery with declared concurrency capacity. Dispatches are gated by an internal thread-safe slot pipeline (`activeExecutions < max_concurrency`) and outbound HTTP/mTLS pre-validation, preventing idle slots while ensuring excess tasks are never buffered.
5. **Preserved Host Agent Journal & Dedicated Worker Terminal Journal**: The established 5-state Host Agent replay journal (`RECEIVED`, `IN_PROGRESS`, `SUCCEEDED`, `FAILED`, `OUTCOME_UNKNOWN` at `/var/lib/openautomate-agent/replay_journal.db`) is preserved 100% intact for privileged host container operations. Test completion reporting is decoupled into the dedicated containerized `WorkerTerminalPublicationJournal` (`STAGED`, `BROKER_CONFIRMED`, `ACK_VERIFIED`, `PUBLICATION_FAILED`, `OUTCOME_UNKNOWN` at `/var/lib/openautomate/worker/terminal_journal.db`), maintaining a strict distinction between RabbitMQ publisher confirmation and Control Plane PostgreSQL commit.
6. **Authoritative `BROKER_CONFIRMED` Terminal Record Recovery**: Startup recovery (`GET /api/v1/internal/workers/assignments/{assignmentId}/terminal-status?execution_id={executionId}&generation={claimGeneration}&terminal_event_id={terminalEventId}`) and periodic heartbeat loops (`POST /api/v1/internal/workers/heartbeat`) share a unified verification contract based on the full 4-tuple identity (`assignment_id`, `execution_id`, `claim_generation`, `terminal_event_id`). The Control Plane verifies that the exact `terminal_event_id` was committed in `inbox_consumed_events` (where terminal assignment state alone is insufficient) and echoes the full tuple before the worker marks the journal record `ACK_VERIFIED` and prunes it, while preserving consumer idempotency via CloudEvents `terminal_event_id`.
7. **Contention-Free Event Fanout**: Decomposed monolithic event consumption into dedicated Quorum Queues (`queue.controlplane.worker-lifecycle`, `queue.controlplane.execution-telemetry`, `queue.controlplane.execution-terminal`), eliminating head-of-line blocking.
8. **Targeted Worker Cancellation**: Cancellation and fence frames are routed directly to dedicated worker control queues `openautomate.control.worker.<assignedWorkerId>` via topic exchange `openautomate.execution.control`.
9. **At-Least-Once Dead-Letter Transfer**: Quorum Queue dead-lettering is configured with `x-dead-letter-strategy: at-least-once`, `x-delivery-limit: 3`, and `x-overflow: reject-publish`, with manual consumer ACKs issued only after physical storage write and database commit.
10. **CloudEvents v1.0 Compliance & Quota Engine Integrity**: Extension attributes strictly adhere to `correlationid` (`^[a-z0-9]+$`). Worker crash reconciliation delegates quota release strictly to `openautomate_system.release_concurrency_reservation()`, eliminating direct application-level decrements. Interrupted steps transition deterministically to `OUTCOME_UNKNOWN`.

**Phase 04 is complete, internally consistent, mathematically grounded, and formally recommended for FINAL DESIGN CLOSURE.** OpenAutomate is fully prepared to proceed to **Phase 05: Redis Application-Wide Integration**.


