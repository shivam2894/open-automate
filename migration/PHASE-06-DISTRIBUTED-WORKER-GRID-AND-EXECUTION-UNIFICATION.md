# OpenAutomate — Migration Phase 06
## Distributed Worker Grid, Execution Pipeline Unification & Incarnation Fencing

> **Phase**: 06  
> **Status**: AUTHORITATIVE DESIGN SPECIFICATION (REVISION 06M — FINAL CORRECTIVE PASS AND DESIGN CLOSURE: SINGLE-VM STORAGE SUPERVISION & MULTI-NODE FENCING QUALIFICATION)  
> **Scope**: Outbound Worker Daemon Architecture, Dedicated Registration Direct Exchange (`openautomate.worker.registration`) with Single-Active-Consumer Quorum Queue, Correlated Claim Handshake & Two-Way Execution-Start Commit Confirmation, Distinct Execution-Start Boundary, Full 9-Predicate Stale-Assignment CAS (`StaleExecutionAssignmentSweeperTask`) with Dependable Fail-Closed Capacity & Quota Invariant Stored Functions (`openautomate_system.decrement_worker_capacity`, `openautomate_system.decrement_project_quota`), Authoritative 7-Tier Canonical Lock Ordering Across Both Sweeper Phases (`projects` -> `project_concurrency_quotas` -> `suite_executions` -> `executions` -> `concurrency_reservations` -> `execution_worker_assignments` -> `execution_workers`), Standalone & Suite Child Pipeline Unification (Reconciled with Phase 03 Schema `ISOLATED`/`SHARED_SESSION`), Pre-Creation Shared-Session Lease Activation (`worker_session_leases`), Symmetrical Canonical Dispatch and Release Protocols, Two-Tier Cancellation with Watchdog Escalation, Process-Level Storage Authority (`ArtifactStorageAuthority`) with Exclusive Storage Ownership, Fail-Closed Single-VM systemd Supervisor Lifecycle (`Type=notify`, `WatchdogSec=10s`, `WatchdogSignal=SIGTERM`, `TimeoutAbortSec=15s`, `TimeoutStopSec=15s`, `KillMode=control-group`, `SendSIGKILL=yes`, `Restart=on-failure`, Verified Empty cgroup before Replacement Launch), Qualified Multi-Node Fencing Prerequisites (SCSI-3 PR, STONITH, CSI Detachment Prohibition until Explicit Platform Validation), Orthogonal Five-Identity Model (`fencing_token`, `authority_instance_id`, `E_auth`, `lease_id`/`claim_id`, storage ownership state), Canonical Storage Lock Ordering S0 -> S1 -> S2 -> S3 -> S4, Truly No-Overwrite POSIX Hard-Link Publication with Kernel `EEXIST` Guarantee & Active Upload Leases (`artifact_upload_leases`), Control Plane Lease Renewal Watchdog (`ArtifactLeaseRenewalWatchdog`) with Fail-Closed DB Disconnect Protection & Pre-Publication Fencing, Race-Free Durable Reconciler Deletion Protocol (`artifact_reconciliation_claims`), Database-Level Deduplication, Authoritative Background Orphan Reconciliation with Active Lease & 6-Hour Grace Protection, and Comprehensive 25-Scenario Failure Decision Matrices  
> **Author**: OpenAutomate Architecture Group  
> **Date**: November 2026  

---

## 1. Executive Summary, Governance & Non-Negotiable Invariants

Phase 06 establishes the distributed execution engine of OpenAutomate. It decouples the Control Plane from test execution by routing all Playwright browser workloads into containerized, outbound-only worker daemons (`openautomate-worker.jar`). Individual test case runs and test suite child executions are unified into a single authoritative pipeline governed by PostgreSQL transactional boundaries, RabbitMQ Quorum Queues, and monotonic incarnation fencing.

### 1.1 Non-Negotiable Architecture Invariants

1. **Zero Control Plane Local Browser Execution**:
   In production, the Control Plane container **never** launches Chromium, Firefox, WebKit, or Playwright drivers locally. All browser processes execute strictly inside remote, containerized worker daemons. If no healthy worker matching required capabilities is available, executions remain `QUEUED`; the Control Plane never silently executes tests locally.
2. **Outbound-Only Worker Connectivity & Zero Inbound Ports**:
   Worker daemons initiate all network connections outbound to RabbitMQ (AMQP 5672/5671) and Control Plane (HTTPS 443/8443). Workers expose **zero inbound HTTP listening ports**. There is no worker REST API server, eliminating worker attack surfaces and complex network ingress configurations.
3. **Zero Direct Worker Database Access**:
   Workers have **zero database credentials and no network route** to PostgreSQL. All task claims, step telemetry, heartbeats, cancellations, and completions are mediated asynchronously via RabbitMQ AMQP message frames or authorized HTTPS streaming endpoints.
4. **Authoritative State in PostgreSQL**:
   RabbitMQ is an asynchronous transport fabric, not the durable database of record. An AMQP message acknowledgement (`basic.ack`) confirms queue delivery to or from the broker; it is **never** represented as proof that browser execution completed, that an authoritative claim was committed, or that capacity was released.
5. **Strict Dual-Fencing Protocol**:
   Every worker process startup generates a cryptographically strong UUID (`worker_incarnation_id`). Every execution assignment carries a monotonic `claim_generation` (BIGINT). Any task callback, progress report, heartbeat, artifact stream, or completion arriving with a superseded incarnation or generation is rejected immediately by PostgreSQL conditional updates.
6. **Separation of Claim Acceptance from Execution Start & Start Confirmation (`OUTCOME_UNKNOWN`)**:
   The lifecycle strictly separates: (a) assignment creation; (b) worker claim acceptance; (c) browser context initialization; and (d) execution start with two-way commit confirmation. Browser actions (clicks, keystrokes, form submissions, navigation) mutate external web applications and cannot be safely re-executed upon worker crash or communication loss. Workers are physically prohibited from executing any external browser action until the Control Plane confirms that the `RUNNING` transition committed in PostgreSQL. Any execution interrupted after browser actions have commenced (`ewa.started_at IS NOT NULL`) transitions deterministically to `OUTCOME_UNKNOWN` (`status = 'ERROR'`, `failure_category = 'WORKER_CRASH_OR_TIMEOUT'`). Blind redispatch of active browser executions is strictly prohibited.
7. **Canonical Database Lock Order & Symmetrical Invariant Integrity**:
   All state transitions, quota reservations, terminal completions, and background sweeper reconciliations acquire PostgreSQL row locks strictly in canonical ascending foreign-key order:
   $$\text{projects (Tier 1)} \longrightarrow \text{project\_concurrency\_quotas (Tier 2)} \longrightarrow \text{suite\_executions (Tier 3)} \longrightarrow \text{executions (Tier 4)} \longrightarrow \text{concurrency\_reservations (Tier 5)} \longrightarrow \text{execution\_worker\_assignments (Tier 6)} \longrightarrow \text{execution\_workers (Tier 7)}$$
   Locks must be acquired in this exact sequence for reservation creation (`executeCanonicalExecutionDispatch`), normal release (`executeCanonicalExecutionRelease`), Phase 1 unstarted sweeper reclamation, and Phase 2 `OUTCOME_UNKNOWN` sweeper recovery. For suite-child executions, `suite_executions` is locked immediately after `project_concurrency_quotas` and before `executions`. Standalone executions omit `suite_executions` without violating the hierarchy. Impossible counter states must never be concealed using `GREATEST(0, counter - 1)` or silent conditional updates with zero rows affected. Quota and capacity decrements are governed by `openautomate_system.decrement_project_quota` and `openautomate_system.decrement_worker_capacity`, which execute explicit PL/pgSQL `RAISE EXCEPTION` checks upon invariant mismatch, rolling back the entire transaction.
8. **Binary Payload Isolation, Truly No-Overwrite Content-Addressed Storage, Storage-Level Stale-Writer Fencing & Race-Free Reconciliation**:
   Multi-megabyte binary artifacts (Playwright traces, full-page screenshots, video recordings) are **never** published as AMQP message payloads on RabbitMQ. They are streamed directly to the Control Plane via chunked HTTPS with execution- and claim-bound HMAC tokens. Storage finalization and orphan reconciliation serialize all conflicting operations on the same content-addressed path through a dedicated per-storage-key coordination row (`artifact_storage_coordination`) locked `FOR UPDATE` in PostgreSQL, working in tandem with the authoritative process-level `ArtifactStorageAuthority`. Application threads and background sweepers are **physically prohibited from direct unmediated filesystem mutations** on `${OPENAUTOMATE_ARTIFACTS_DIR}/executions/`. All physical operations (`Files.createLink` / `linkat` and `Files.deleteIfExists` / `unlinkat`) are dispatched strictly through the `ArtifactStorageAuthority`.
   The architecture strictly distinguishes five orthogonal identities: (1) Operation fencing token (`fencing_token`); (2) Authority instance identity (`authority_instance_id`); (3) Authority leadership epoch ($E_{\text{auth}}$); (4) Upload lease or reconciliation claim identity (`lease_id` / `claim_id`); and (5) Actual storage-side ownership/fencing state. Fencing-token durability is anchored in PostgreSQL with fail-closed counter overflow checks, surviving process, OS, and cluster restarts. Authority leadership is governed by durable leadership epochs ($E_{\text{auth}}$) in `artifact_storage_authority_leadership`.
   To eliminate check-to-syscall time-of-check to time-of-use (TOCTOU) races and ensure a stale writer can never mutate storage after an arbitrary pause, storage-level fencing is enforced according to the deployment environment:
   - *Current Single-VM Deployment (AlmaLinux 10 Host)*: Exclusive storage ownership is held by a dedicated host-level daemon (`openautomate-storage.service`). Control Plane and worker containers have zero filesystem mounts to `${OPENAUTOMATE_ARTIFACTS_DIR}/executions/` and communicate exclusively over a host-bound UNIX domain socket (`/run/openautomate/storage.sock`). Single-writer lifecycle is guaranteed by the host OS supervisor (`systemd`), which enforces `Type=notify`, `WatchdogSec=10s`, `WatchdogSignal=SIGTERM`, `TimeoutAbortSec=15s`, `TimeoutStopSec=15s`, `KillMode=control-group`, `SendSIGKILL=yes`, and `Restart=on-failure`. Indefinite pause detection is governed by missed `sd_notify("WATCHDOG=1")` heartbeats ($T_{\text{ping}} \le 5\text{s}$). `WatchdogSignal=SIGTERM` explicitly configures the watchdog-expiry signal as `SIGTERM` rather than systemd's default `SIGABRT`. `TimeoutAbortSec=15s` governs the watchdog-abort termination window and escalation to `SIGKILL`, while `TimeoutStopSec=15s` is retained exclusively for ordinary service-stop operations. `Restart=on-failure` requests automatic restart after failure, but a replacement Storage Authority must not start mutating the final artifact directory until the previous authority's entire systemd service cgroup has been conclusively terminated and verified empty (`/sys/fs/cgroup/.../cgroup.procs` empty). If that condition cannot be confirmed (e.g. unkillable kernel D-state), the system fails closed: no replacement starts, mutations remain unavailable, and consistency takes priority over availability. PostgreSQL lease expiry, leadership expiry, missed application heartbeats, or database connectivity outages must **never** independently authorize a second Storage Authority to take ownership of the same local filesystem.
   - *Clustered Multi-Node Shared-Storage Deployment (Future HA)*: Multi-node deployment remains an unverified future infrastructure capability, not an assumption that the current single-VM implementation already supports safe multi-node storage ownership. In future clustering, stale-writer exclusion must be enforced at the infrastructure/storage controller layer prior to leadership transfer: via SCSI-3 Persistent Reservations (`PREEMPT_AND_ABORT` with service action `0x05`) returning `Reservation Conflict` / `EIO`, hardware-confirmed STONITH (IPMI/Redfish BMC power fencing) with verified power-off before successor takeover, or Kubernetes CSI `ReadWriteOncePod` confirmed volume detachment (`ControllerUnpublishVolume`). Future multi-node activation remains **strictly prohibited** until the selected infrastructure passes explicit platform fencing acceptance testing.
   Upload leases (`artifact_upload_leases`) are maintained and actively renewed by a Control Plane watchdog (`ArtifactLeaseRenewalWatchdog`) every 3 minutes for the 10-minute lease duration, guarded by fail-closed database connectivity checks and synchronous pre-publication fencing (`SELECT ... FOR UPDATE`) before physical file publication. File publication employs POSIX atomic hard-linking (`Files.createLink` / `linkat`) executed by the storage authority that is strictly guaranteed by the OS kernel never to overwrite existing files (`EEXIST`), verifies physical SHA-256 digests upon collision, and enforces database deduplication (`ON CONFLICT (execution_id, filename, sha256_hash) DO NOTHING`). Background orphan cleanup coordinates through `artifact_reconciliation_claims` with an authoritative 12-stage race-free protocol: candidate discovery after 6-hour grace, storage-side exclusion acquisition with monotonic fencing token, intent registration in PostgreSQL, re-validation against committed metadata and active leases under lock, fenced physical unlink via `ArtifactStorageAuthority`, and completion recording before release, mathematically and physically guaranteeing that no actively uploading, renewed, or newly committed file can ever be deleted.

---

## 2. RabbitMQ Distributed Topology & Capability-Matched Routing

### 2.1 Authoritative Messaging Topology

In strict alignment with Phase 04 §2.1–§2.2 and deferred dependency `DEP-02-P04-01`, OpenAutomate completely eliminates generic browser-wide competing queues (`queue.dispatch.chromium`). Competing-consumer contention on shared queues causes head-of-line blocking and prevents deterministic capability matching.

Instead, OpenAutomate enforces:
1. A **dedicated worker registration direct exchange** (`openautomate.worker.registration`) routing to a dedicated single-active-consumer Quorum Queue (`queue.controlplane.worker-registration`) satisfying `DEP-02-P06-01`.
2. A **worker-dedicated dispatch direct exchange** (`openautomate.worker.dispatch`) routing to dedicated single-active-consumer Quorum Queues (`openautomate.execution.worker.{assignedWorkerId}`).
3. A **worker-dedicated control topic exchange** (`openautomate.execution.control`) routing cancellations, claim confirmations, and start confirmations to dedicated control queues (`openautomate.control.worker.{assignedWorkerId}`).
4. An **application execution events topic exchange** (`openautomate.execution.events`) routing life-cycle telemetry, claim requests, start requests, start aborts, and terminal events to dedicated Control Plane consumers.

```mermaid
flowchart TD
    subgraph ControlPlane["OpenAutomate Control Plane (Spring Boot 3.4.1+)"]
        Scheduler["ExecutionDispatchScheduler<br/>(Capability Matcher)"]
        Outbox["Transactional Outbox Relay"]
        RegConsumer["WorkerRegistrationConsumer<br/>(SAC=true)"]
        ClaimConsumer["ExecutionClaimConsumer"]
        StartConsumer["ExecutionStartConsumer"]
        TermConsumer["ExecutionTerminalConsumer"]
        TelemetryConsumer["ExecutionTelemetryConsumer"]
        LifecycleConsumer["WorkerLifecycleCoordinator"]
    end

    subgraph RabbitMQ["RabbitMQ 3.13 Broker"]
        ExReg["openautomate.worker.registration<br/>(Direct Exchange, Durable)"]
        ExDispatch["openautomate.worker.dispatch<br/>(Direct Exchange, Durable)"]
        ExControl["openautomate.execution.control<br/>(Topic Exchange, Durable)"]
        ExEvents["openautomate.execution.events<br/>(Topic Exchange, Durable)"]
        ExDLX["openautomate.dead-letter.direct<br/>(Direct Exchange, Durable)"]

        QReg["queue.controlplane.worker-registration<br/>(Quorum Queue, SAC=true)"]
        QWorker1["openautomate.execution.worker.w_node_1<br/>(Quorum Queue, SAC=true)"]
        QCtrl1["openautomate.control.worker.w_node_1<br/>(Quorum Queue, SAC=true)"]

        QTerminal["queue.controlplane.execution-terminal<br/>(Quorum Queue)"]
        QTelemetry["queue.controlplane.execution-telemetry<br/>(Quorum Queue)"]
        QLifecycle["queue.controlplane.worker-lifecycle<br/>(Quorum Queue)"]
        QDLQ["queue.platform.dead-letter<br/>(Quorum Queue)"]
    end

    subgraph Workers["Containerized Worker Grid"]
        subgraph W1["Worker Daemon 1 (w_node_1)"]
            PW1["Playwright Engine"]
            TaskCons1["AMQP Task Consumer<br/>(Prefetch=1, SAC=true, exclusive=false)"]
            CtrlCons1["AMQP Control Consumer<br/>(Prefetch=10, SAC=true, exclusive=false)"]
            EventPub1["AMQP Event Publisher"]
        end
    end

    EventPub1 -->|worker.register| ExReg
    ExReg -->|worker.register| QReg
    QReg --> RegConsumer

    Scheduler -->|PostgreSQL Assignment Commit| Outbox
    Outbox -->|execution.dispatch.w_node_1| ExDispatch
    Outbox -->|execution.claim_confirmed.w_node_1<br/>execution.start_confirmed.w_node_1<br/>execution.cancel.w_node_1| ExControl

    ExDispatch -->|execution.dispatch.w_node_1| QWorker1
    ExControl -->|execution.claim_confirmed.w_node_1<br/>execution.start_confirmed.w_node_1<br/>execution.cancel.w_node_1| QCtrl1

    QWorker1 --> TaskCons1
    QCtrl1 --> CtrlCons1

    EventPub1 -->|execution.claim.request| ExEvents
    EventPub1 -->|execution.started, execution.start_aborted| ExEvents
    EventPub1 -->|worker.heartbeat, worker.drain, worker.drain_completed| ExEvents
    EventPub1 -->|execution.progress, execution.locator_attempt| ExEvents
    EventPub1 -->|execution.completed, execution.failed, execution.cancelled, execution.rejected| ExEvents

    ExEvents -->|execution.claim.request| QTerminal
    ExEvents -->|execution.started, execution.start_aborted| QTerminal
    ExEvents -->|worker.heartbeat, worker.drain, worker.drain_completed| QLifecycle
    ExEvents -->|execution.progress, execution.locator_attempt| QTelemetry
    ExEvents -->|execution.completed, execution.failed, execution.cancelled, execution.rejected| QTerminal

    QLifecycle --> LifecycleConsumer
    QTelemetry --> TelemetryConsumer
    QTerminal --> TermConsumer
    QTerminal --> ClaimConsumer
    QTerminal --> StartConsumer

    QWorker1 -.->|Dead-Letter Poison| ExDLX
    ExDLX -->|dlq.poison| QDLQ
```

### 2.2 AMQP Queue Configuration & Arguments Matrix

| Exchange Name | Type | Durability | Routing Key Pattern | Target Queue Name | Queue Arguments (`x-arguments`) | Target Consumer |
| :--- | :---: | :---: | :--- | :--- | :--- | :--- |
| **`openautomate.worker.registration`** | `direct` | Durable | `worker.register` | `queue.controlplane.worker-registration` | `x-queue-type: quorum`<br/>`x-single-active-consumer: true`<br/>`x-delivery-limit: 5`<br/>`x-dead-letter-strategy: at-least-once`<br/>`x-dead-letter-exchange: openautomate.dead-letter.direct`<br/>`x-dead-letter-routing-key: dlq.poison` | Control Plane `WorkerRegistrationConsumer` |
| **`openautomate.worker.dispatch`** | `direct` | Durable | `execution.dispatch.{workerId}` | `openautomate.execution.worker.{workerId}` | `x-queue-type: quorum`<br/>`x-single-active-consumer: true`<br/>`x-delivery-limit: 3`<br/>`x-dead-letter-strategy: at-least-once`<br/>`x-dead-letter-exchange: openautomate.dead-letter.direct`<br/>`x-dead-letter-routing-key: dlq.poison`<br/>`x-overflow: reject-publish` | Dedicated Worker Task Consumer (`{workerId}`) |
| **`openautomate.execution.control`** | `topic` | Durable | `execution.claim_confirmed.{workerId}`<br/>`execution.start_confirmed.{workerId}`<br/>`execution.cancel.{workerId}`<br/>`worker.fence.{workerId}` | `openautomate.control.worker.{workerId}` | `x-queue-type: quorum`<br/>`x-single-active-consumer: true`<br/>`x-delivery-limit: 3`<br/>`x-dead-letter-strategy: at-least-once`<br/>`x-dead-letter-exchange: openautomate.dead-letter.direct`<br/>`x-dead-letter-routing-key: dlq.poison` | Dedicated Worker Control Consumer (`{workerId}`) |
| **`openautomate.execution.events`** | `topic` | Durable | `worker.heartbeat`<br/>`worker.drain`<br/>`worker.drain_completed` | `queue.controlplane.worker-lifecycle` | `x-queue-type: quorum`<br/>`x-delivery-limit: 5`<br/>`x-dead-letter-strategy: at-least-once`<br/>`x-dead-letter-exchange: openautomate.dead-letter.direct`<br/>`x-dead-letter-routing-key: dlq.poison` | Control Plane `WorkerLifecycleCoordinator` |
| **`openautomate.execution.events`** | `topic` | Durable | `execution.claim.request`<br/>`execution.started`<br/>`execution.start_aborted`<br/>`execution.completed`<br/>`execution.failed`<br/>`execution.cancelled`<br/>`execution.rejected` | `queue.controlplane.execution-terminal` | `x-queue-type: quorum`<br/>`x-delivery-limit: 5`<br/>`x-dead-letter-strategy: at-least-once`<br/>`x-dead-letter-exchange: openautomate.dead-letter.direct`<br/>`x-dead-letter-routing-key: dlq.poison` | Control Plane `ExecutionTerminalConsumer`, `ExecutionClaimConsumer`, `ExecutionStartConsumer` |
| **`openautomate.execution.events`** | `topic` | Durable | `execution.progress`<br/>`execution.locator_attempt` | `queue.controlplane.execution-telemetry` | `x-queue-type: quorum`<br/>`x-delivery-limit: 5`<br/>`x-dead-letter-strategy: at-least-once`<br/>`x-dead-letter-exchange: openautomate.dead-letter.direct`<br/>`x-dead-letter-routing-key: dlq.poison` | Control Plane `ExecutionTelemetryConsumer` |
| **`openautomate.dead-letter.direct`** | `direct` | Durable | `dlq.poison` | `queue.platform.dead-letter` | `x-queue-type: quorum`<br/>`x-overflow: reject-publish` | Control Plane `DLQArchiverService` (Phase 04 §4.1) |

### 2.3 Single Active Consumer & Non-Exclusive Channel Contract

1. **Queue-Level Single Active Consumer (`x-single-active-consumer: true`)**:
   Enforced across:
   - `queue.controlplane.worker-registration` (guaranteeing that exactly one Control Plane node coordinates worker registration sequencing).
   - `openautomate.execution.worker.{workerId}` (guaranteeing exactly one worker consumer process processes tasks from its dedicated queue).
   - `openautomate.control.worker.{workerId}` (guaranteeing exactly one control consumer process receives control frames).
2. **Channel-Level Configuration**:
   Consumers initialize consumption with manual acknowledgements (`autoAck = false`), prefetch 1 for task executions, and non-exclusive mode:
   ```java
   channel.basicQos(1); // Strict prefetch of 1 task per worker execution slot
   channel.basicConsume(
       "openautomate.execution.worker." + workerId,
       false, // autoAck = false (manual ACK strictly required)
       "worker-consumer-" + workerId + "-" + workerIncarnationId,
       false, // noLocal = false
       false, // exclusive = false (AMQP exclusive flag MUST be false)
       null,  // arguments
       consumerCallback
   );
   ```
3. **Strict Prohibition of AMQP `exclusive = true`**:
   Setting `exclusive = true` at the AMQP protocol level is **strictly prohibited**. RabbitMQ rejects `basic.consume(..., exclusive = true)` on quorum queues configured with `x-single-active-consumer: true`. Furthermore, exclusive channel locks prevent orderly reconnection and failover during container restarts.

---

## 3. Worker Lifecycle, Dedicated Registration Exchange & POSIX `SIGUSR1` Draining

### 3.1 Reconciled Dedicated Registration Exchange (`openautomate.worker.registration`)

In direct fulfillment of deferred dependency `DEP-02-P06-01`, worker registration does **not** publish to generic event streams. Registration establishes physical cluster membership and capability indexing; it is isolated on its own dedicated durable direct exchange:

- **Exchange**: `openautomate.worker.registration` (`direct`, durable = true).
- **Routing Key**: `worker.register`.
- **Target Quorum Queue**: `queue.controlplane.worker-registration` (`x-single-active-consumer: true`).
- **CloudEvents v1.0 Type**: `com.openautomate.worker.registered`.

#### Registration Handshake Sequence:
```mermaid
sequenceDiagram
    autonumber
    participant Worker as Worker Daemon (w_node_1)
    participant ExReg as openautomate.worker.registration
    participant QReg as queue.controlplane.worker-registration
    participant CPConsumer as WorkerRegistrationConsumer (SAC Leader)
    participant PG as PostgreSQL 18 Primary

    Note over Worker: Worker boots: generates worker_incarnation_id = UUID.randomUUID()
    Worker->>ExReg: Publish worker.register (deliveryMode=2, publisher confirm)
    ExReg->>QReg: Route to queue.controlplane.worker-registration
    QReg->>CPConsumer: Deliver registration frame (Prefetch=10)

    Note over CPConsumer,PG: Atomic Registration & Superseded Incarnation Fencing
    CPConsumer->>PG: Lock execution_workers WHERE worker_id = :workerId FOR UPDATE
    CPConsumer->>PG: UPDATE execution_workers SET status = 'TERMINATED', is_fenced = TRUE WHERE worker_id = :workerId AND worker_incarnation_id != :newIncarnationId
    CPConsumer->>PG: INSERT INTO execution_workers (worker_id, worker_incarnation_id, status = 'ONLINE', active_concurrency = 0, ...)<br/>ON CONFLICT (worker_id, worker_incarnation_id) DO UPDATE SET status = 'ONLINE', last_heartbeat_at = clock_timestamp(), is_fenced = FALSE
    CPConsumer->>PG: INSERT INTO execution_worker_capabilities (capabilities list...) ON CONFLICT DO NOTHING
    CPConsumer->>PG: COMMIT
    CPConsumer->>QReg: channel.basicAck(deliveryTag, false)
```

#### Registration CloudEvents Payload Schema:
```json
{
  "specversion": "1.0",
  "id": "evt_reg_01JBCDEF89ABCDEF0123456789",
  "source": "openautomate/worker/w_node_1",
  "type": "com.openautomate.worker.registered",
  "datacontenttype": "application/json",
  "time": "2026-11-06T20:45:00.000Z",
  "correlationid": "corr_reg_01JBCDEF1234567890",
  "data": {
    "worker_id": "w_node_1",
    "worker_incarnation_id": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d",
    "hostname": "worker-pod-774f8c9b-x8q2l",
    "ip_address": "10.244.3.42",
    "os": "LINUX",
    "os_version": "AlmaLinux 9.4",
    "architecture": "X86_64",
    "cpu_cores": 4,
    "memory_mb": 4096,
    "max_concurrency": 2,
    "auth_token_hash": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
    "labels": ["os:linux", "screen:1920x1080", "pool:default"],
    "capabilities": [
      {
        "browser_engine": "CHROMIUM",
        "browser_channel": "CHROME",
        "browser_version": "130.0.6723.69",
        "playwright_revision": "1.48.0",
        "supports_headless": true,
        "supports_headed": false,
        "executable_path": "/ms-playwright/chromium-1134/chrome-linux/chrome"
      }
    ]
  }
}
```

#### Idempotency & Retry Guarantee:
If RabbitMQ redelivers the registration frame, `inbox_consumed_events` deduplicates the message. If the worker restarts repeatedly, each restart presents a distinct `worker_incarnation_id`. The database transaction fences out the prior incarnation, utilizes `ON CONFLICT (worker_id, worker_incarnation_id) DO UPDATE` for safe idempotency, and commits the new incarnation cleanly.

### 3.2 Heartbeat Protocol & Offline Detection

1. **Worker Heartbeat ($T_{\text{heartbeat}} = 10\text{s}$)**:
   The worker daemon runs a high-priority background thread publishing `worker.heartbeat` to `openautomate.execution.events` every 10 seconds.
2. **Offline Detection Sweeper ($T_{\text{sweep}} = 10\text{s}$)**:
   A scheduled task on the Control Plane leader evaluates:
   ```sql
   UPDATE execution_workers
   SET status = 'OFFLINE'
   WHERE status IN ('ONLINE', 'BUSY')
     AND last_heartbeat_at < clock_timestamp() - INTERVAL '30 seconds';
   ```
   Workers marked `OFFLINE` are immediately excluded from new task dispatch scheduling.

### 3.3 Graceful Draining Protocol & POSIX `SIGUSR1` Handling (`DEP-02-P06-03`)

1. **Triggering Draining**:
   - Operator clicks "Drain Worker" in Admin Operations Center (`POST /api/v1/admin/workers/{workerId}/drain`). Control Plane sets `status = 'DRAINING'` and publishes `worker.fence.{workerId}` to `openautomate.execution.control`.
   - Host orchestrator sends `SIGUSR1` to the worker process (`kill -USR1 <pid>`).
2. **Worker `SIGUSR1` Signal Handling Protocol**:
   Inside `openautomate-worker.jar`, a dedicated POSIX signal handler intercepts `SIGUSR1`:
   - Enters internal `DRAINING` mode.
   - **Immediate Cancellation of AMQP Dispatch Consumer**:
     ```java
     // Stops pulling any new dispatches from the dedicated queue
     channel.basicCancel(taskConsumerTag);
     ```
     RabbitMQ immediately stops delivering new tasks to this worker.
   - **Active Task Draining**:
     The worker allows all currently running browser executions to continue uninterrupted.
   - **Process Exit**:
     Once all active executions finish and `active_concurrency` reaches `0`:
     The worker publishes `worker.drain_completed` to `openautomate.execution.events` and invokes `System.exit(0)`.
3. **Container Teardown Protection**:
   Docker Compose and Kubernetes pods configure `stop_grace_period: 120s`. If active executions take longer than the grace period, the host sends `SIGTERM` followed by `SIGKILL`. Mid-execution crashes are safely resolved via Section 5.

---

## 4. Durable Dispatch, Correlated Claim Handshake & Two-Way Execution-Start Boundaries

### 4.1 Separation of Four Distinct Lifecycle Phases

To eliminate race conditions between message delivery, database claims, browser process launching, and external side effects, OpenAutomate strictly separates four lifecycle concepts:

```
[Phase 1: Assignment Created] ──► executions: status = 'DISPATCHED', start_time IS NULL
                                   execution_worker_assignments: status = 'ASSIGNED', acknowledged_at IS NULL, started_at IS NULL
                                   │ (RabbitMQ delivers dispatch frame to worker queue)
                                   ▼
[Phase 2: Worker Claim Accepted] ──► Worker publishes claim.request; CP commits:
                                   │ execution_worker_assignments: acknowledged_at = now(), last_heartbeat_at = now()
                                   │ CP replies: execution.claim_confirmed.{workerId}
                                   │ Worker receives confirmation ──► Worker basic.ack(dispatchDeliveryTag)
                                   ▼
[Phase 3: Browser Initialized]   ──► Worker launches Playwright browser process & BrowserContext
                                   │ (Internal to worker; ZERO external web actions performed)
                                   ▼
[Phase 4: Two-Way Start Confirmed] ──► Worker publishes execution.started (correlationid = corr_start_888);
                                   │ CP commits under canonical lock order:
                                   │   executions: status = 'RUNNING', start_time = clock_timestamp()
                                   │   execution_worker_assignments: status = 'RUNNING', started_at = clock_timestamp()
                                   │ CP replies: execution.start_confirmed.{workerId} (corr_start_888)
                                   │ Worker receives start_confirmed ──► PERMITTED TO EXECUTE STEP 1
```

### 4.2 Durable Correlated Claim & Execution-Start Handshake Protocol

```mermaid
sequenceDiagram
    autonumber
    participant Outbox as CP Outbox Relay
    participant QWorker as openautomate.execution.worker.w_node_1
    participant Worker as Worker Daemon (w_node_1)
    participant QCtrl as openautomate.control.worker.w_node_1
    participant ExEvents as openautomate.execution.events
    participant ClaimCons as CP ExecutionClaimConsumer
    participant StartCons as CP ExecutionStartConsumer
    participant PG as PostgreSQL 18 Primary

    Outbox->>QWorker: Deliver dispatch frame (Prefetch=1)
    QWorker->>Worker: Dispatch delivery (deliveryTag = 101)

    Note over Worker: 1. Validate Incarnation & Generation Locally
    Worker->>Worker: Validate: assigned_worker_id == localId AND worker_incarnation_id == localIncarnation

    alt Incarnation Valid
        Note over Worker,ExEvents: 2. Correlated Claim Request
        Worker->>ExEvents: Publish execution.claim.request (correlationid = corr_claim_777,<br/>assignment_id = asgn_1, claim_generation = 1, worker_incarnation_id = inc_1)
        ExEvents->>ClaimCons: Deliver claim request

        Note over ClaimCons,PG: 3. Atomic Database Claim Commit
        ClaimCons->>PG: UPDATE execution_worker_assignments<br/>SET acknowledged_at = clock_timestamp(), last_heartbeat_at = clock_timestamp()<br/>WHERE assignment_id = :assignmentId AND worker_id = :workerId<br/>AND worker_incarnation_id = :workerIncarnationId AND claim_generation = :claimGeneration<br/>AND status = 'ASSIGNED'
        PG-->>ClaimCons: 1 row updated (Commit OK)

        Note over ClaimCons,QCtrl: 4. Durable Claim Confirmation Reply
        ClaimCons->>QCtrl: Publish execution.claim_confirmed.w_node_1<br/>(correlationid = corr_claim_777, assignment_id = asgn_1, confirmed = true)

        Note over QCtrl,Worker: 5. Worker Receives Claim Confirmation & ACKs Original Dispatch
        QCtrl->>Worker: Deliver claim_confirmed frame
        Worker->>Worker: Match correlationid == corr_claim_777
        Worker->>QWorker: channel.basicAck(101, false) [Original dispatch safely ACKed!]

        Note over Worker: 6. Browser Context Initialization (Internal)
        Worker->>Worker: Launch Playwright Browser & BrowserContext (ZERO external actions)

        Note over Worker,ExEvents: 7. Correlated Execution-Start Request (Before Step 1)
        Worker->>ExEvents: Publish execution.started (correlationid = corr_start_888,<br/>assignment_id = asgn_1, execution_id = exec_1, claim_generation = 1)
        ExEvents->>StartCons: Deliver start request

        Note over StartCons,PG: 8. Atomic Database Execution-Start Commit (Canonical Lock Order)
        StartCons->>PG: Lock execution (Tier 4) and assignment (Tier 6) FOR UPDATE<br/>UPDATE executions SET status = 'RUNNING', start_time = clock_timestamp() WHERE id = :execId AND current_assignment_id = :asgnId;<br/>UPDATE execution_worker_assignments SET status = 'RUNNING', started_at = clock_timestamp() WHERE assignment_id = :asgnId;
        PG-->>StartCons: 1 row updated (Commit OK)

        Note over StartCons,QCtrl: 9. Durable Start Confirmation Reply
        StartCons->>QCtrl: Publish execution.start_confirmed.w_node_1<br/>(correlationid = corr_start_888, assignment_id = asgn_1, confirmed = true)

        Note over QCtrl,Worker: 10. Worker Receives Start Confirmation
        QCtrl->>Worker: Deliver start_confirmed frame
        Worker->>Worker: Match correlationid == corr_start_888
        Note over Worker: 11. Worker Permitted to Execute Step 1 (External Actions Begin!)
        Worker->>Worker: page.navigate("https://app.example.com")
    else Stale Incarnation or Replaced Assignment
        Worker->>ExEvents: Publish execution.rejected (reason = 'SUPERSEDED_INCARNATION')
        Worker->>QWorker: channel.basicAck(101, false) [Drains poison frame without launching browser]
    end
```

### 4.3 Start Handshake Failure, Timeout & Retry Protocol

1. **Start Confirmation Timeout ($T_{\text{start\_timeout}} = 10\text{s}$)**:
   - If the worker does not receive `execution.start_confirmed` within 10 seconds:
   - **Worker MUST NOT execute any external browser action!**
   - The worker retries publishing `execution.started` with the identical `correlationid` (up to 3 attempts, 2-second backoff).
2. **Control Plane Idempotent Start Confirmation**:
   - If Control Plane receives a retry of `execution.started` with a `correlationid` that was already committed:
   - Control Plane detects that `started_at IS NOT NULL` on `execution_worker_assignments`.
   - Control Plane immediately re-publishes `execution.start_confirmed` with `correlationid` and `confirmed = true`.
3. **Unresolved Start Confirmation (Safe Worker Abort)**:
   - If after 3 retry attempts (30s total) no confirmation arrives, the worker enters **Defensive Abort**:
     - Closes the Playwright `BrowserContext` and browser process immediately.
     - Releases local resources.
     - Publishes `execution.start_aborted` with `reason = 'START_CONFIRMATION_TIMEOUT'`.
   - **Critical Freshness Invariant**: Because the worker never received confirmation, zero external clicks, form submissions, or network navigations were permitted. The sweeper safely reclaims the execution.
4. **Crash After Start Confirmation**:
   - If the worker crashes *after* receiving `execution.start_confirmed`:
   - External actions may have been executed on the target web application.
   - Because `ewa.started_at IS NOT NULL` in PostgreSQL, the stale-assignment sweeper guarantees that this task is marked `OUTCOME_UNKNOWN` and **never blindly redispatched**.

---

## 5. Stale-Assignment Sweeper (`StaleExecutionAssignmentSweeperTask`), Canonical Lock Ordering & Fail-Closed Invariants

### 5.1 Sweeper Architecture & Authoritative Stored Functions (`DEP-02-P06-01`)

In strict satisfaction of deferred dependency `DEP-02-P06-01`, the Control Plane runs a persistent leader-elected scheduled task (`StaleExecutionAssignmentSweeperTask`, fixed-rate $T_{\text{sweep}} = 5\text{s}$) to detect and recover assignments whose claim leases expire without worker activity.

#### 1. Authoritative Stored Function for Fail-Closed Project Quota Decrements:
To prevent silent counter underflows or conditional updates with zero rows affected, project concurrency quota decrements are exclusively governed by an authoritative PL/pgSQL function:

```sql
CREATE OR REPLACE FUNCTION openautomate_system.decrement_project_quota(
    p_project_id VARCHAR(64),
    p_decrement_count INT
) RETURNS INT AS $$
DECLARE
    v_allocated INT;
BEGIN
    -- 1. Lock Project Concurrency Quota Row FOR UPDATE (Tier 2 in Canonical Lock Order)
    SELECT allocated_executions
    INTO v_allocated
    FROM public.project_concurrency_quotas
    WHERE project_id = p_project_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'INVARIANT_VIOLATION_QUOTA_NOT_FOUND: Project % does not exist in project_concurrency_quotas',
            p_project_id
            USING ERRCODE = 'data_exception';
    END IF;

    -- 2. Explicit Verification of Quota Invariant (Fail-Closed)
    IF v_allocated < p_decrement_count THEN
        RAISE EXCEPTION 'INVARIANT_VIOLATION_NEGATIVE_QUOTA: Project % has allocated_executions % which is less than release count %',
            p_project_id, v_allocated, p_decrement_count
            USING ERRCODE = 'check_violation';
    END IF;

    -- 3. Exact Decrement
    UPDATE public.project_concurrency_quotas
    SET allocated_executions = v_allocated - p_decrement_count,
        updated_at = clock_timestamp()
    WHERE project_id = p_project_id;

    RETURN v_allocated - p_decrement_count;
END;
$$ LANGUAGE plpgsql;
```

#### 2. Authoritative Stored Function for Fail-Closed Worker Capacity Decrements:
```sql
CREATE OR REPLACE FUNCTION openautomate_system.decrement_worker_capacity(
    p_worker_id VARCHAR(64),
    p_worker_incarnation_id VARCHAR(36),
    p_decrement_count INT
) RETURNS INT AS $$
DECLARE
    v_active_concurrency INT;
    v_max_concurrency INT;
    v_status VARCHAR(32);
BEGIN
    -- 1. Lock Worker Row FOR UPDATE (Tier 7 in Canonical Lock Order)
    SELECT active_concurrency, max_concurrency, status
    INTO v_active_concurrency, v_max_concurrency, v_status
    FROM public.execution_workers
    WHERE worker_id = p_worker_id AND worker_incarnation_id = p_worker_incarnation_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'INVARIANT_VIOLATION_WORKER_NOT_FOUND: Worker % with incarnation % does not exist',
            p_worker_id, p_worker_incarnation_id
            USING ERRCODE = 'data_exception';
    END IF;

    -- 2. Explicit Verification of Capacity Invariant (Fail-Closed)
    IF v_active_concurrency < p_decrement_count THEN
        RAISE EXCEPTION 'INVARIANT_VIOLATION_NEGATIVE_WORKER_CONCURRENCY: Worker % with incarnation % has active_concurrency % which is less than decrement count %',
            p_worker_id, p_worker_incarnation_id, v_active_concurrency, p_decrement_count
            USING ERRCODE = 'check_violation';
    END IF;

    -- 3. Exact Decrement & Status Update
    UPDATE public.execution_workers
    SET active_concurrency = v_active_concurrency - p_decrement_count,
        status = CASE 
            WHEN (v_active_concurrency - p_decrement_count) < v_max_concurrency AND status = 'BUSY' THEN 'ONLINE'
            ELSE status
        END,
        updated_at = clock_timestamp()
    WHERE worker_id = p_worker_id AND worker_incarnation_id = p_worker_incarnation_id;

    RETURN v_active_concurrency - p_decrement_count;
END;
$$ LANGUAGE plpgsql;
```

#### Safe Separation & Mutual Exclusivity:
The sweeper divides work into two strictly mutually exclusive phases:
- **Phase 1 (Unstarted Dispatches)**: `executions.status = 'DISPATCHED'` AND `ewa.started_at IS NULL`.
- **Phase 2 (Interrupted Executions)**: `executions.status = 'RUNNING'` AND `ewa.started_at IS NOT NULL`.

Both query phases specify `FOR UPDATE OF e, ewa SKIP LOCKED`, preventing concurrent sweeper threads or other workers from claiming or recovering the same records simultaneously.

### 5.2 Authoritative Phase 1: Reclaim Stale Unstarted Dispatches (Safe for Redispatch)

When an execution expires in `DISPATCHED` state before browser actions commence (`ewa.started_at IS NULL`), zero external web actions occurred. The execution is safely reclaimed to `QUEUED` within an atomic single transaction acquiring locks strictly in canonical ascending order:

```sql
CREATE OR REPLACE FUNCTION openautomate_system.reclaim_stale_unstarted_dispatch(
    p_execution_id VARCHAR(64)
) RETURNS BOOLEAN AS $$
DECLARE
    v_project_id VARCHAR(64);
    v_suite_execution_id VARCHAR(64);
    v_current_assignment_id VARCHAR(64);
    v_claimed_by_worker VARCHAR(128);
    v_worker_incarnation_id VARCHAR(36);
    v_claim_generation BIGINT;
    v_claim_expires_at TIMESTAMPTZ;
    v_last_heartbeat_at TIMESTAMPTZ;
    v_res_status VARCHAR(32);
    v_asgn_status VARCHAR(32);
    v_started_at TIMESTAMPTZ;
BEGIN
    -- Preliminary MVCC read to identify hierarchy keys
    SELECT project_id, suite_execution_id, current_assignment_id, claimed_by_worker, 
           worker_incarnation_id, claim_generation, claim_expires_at, last_heartbeat_at
    INTO v_project_id, v_suite_execution_id, v_current_assignment_id, v_claimed_by_worker,
         v_worker_incarnation_id, v_claim_generation, v_claim_expires_at, v_last_heartbeat_at
    FROM public.executions
    WHERE id = p_execution_id AND status = 'DISPATCHED';

    IF NOT FOUND THEN
        RETURN FALSE;
    END IF;

    -- =========================================================================
    -- CANONICAL ASCENDING 7-TIER LOCK ACQUISITION
    -- =========================================================================

    -- Tier 1: Lock Project Parent Row (FOR KEY SHARE)
    PERFORM 1 FROM public.projects 
    WHERE id = v_project_id 
    FOR KEY SHARE;

    -- Tier 2: Lock Project Concurrency Quota Row (FOR UPDATE)
    PERFORM 1 FROM public.project_concurrency_quotas 
    WHERE project_id = v_project_id 
    FOR UPDATE;

    -- Tier 3: Lock Suite Parent Row (FOR UPDATE, if suite child execution)
    IF v_suite_execution_id IS NOT NULL THEN
        PERFORM 1 FROM public.suite_executions 
        WHERE id = v_suite_execution_id 
        FOR UPDATE;
    END IF;

    -- Tier 4: Lock Execution Row (FOR UPDATE) & Revalidate All 9 Predicates
    PERFORM 1 FROM public.executions e
    WHERE e.id = p_execution_id                                                  -- Predicate 1: Execution ID
      AND e.claim_generation = v_claim_generation                               -- Predicate 2: Expected claim generation
      AND e.status = 'DISPATCHED'                                                 -- Predicate 3: DISPATCHED state
      AND e.claimed_by_worker = v_claimed_by_worker                             -- Predicate 4: Assigned worker ID
      AND e.worker_incarnation_id = v_worker_incarnation_id                     -- Predicate 5: Worker incarnation ID
      AND e.claim_expires_at = v_claim_expires_at                               -- Predicate 6: Expected claim expiry timestamp
      AND e.claim_expires_at <= clock_timestamp()                                 -- Predicate 7: Expiry evaluated via PG time
      AND e.last_heartbeat_at IS NOT DISTINCT FROM v_last_heartbeat_at           -- Predicate 8: Expected heartbeat
      AND e.current_assignment_id = v_current_assignment_id                     -- Revalidation: Current assignment ID
    FOR UPDATE;

    IF NOT FOUND THEN
        -- Assignment advanced or was reclaimed concurrently; exit cleanly
        RETURN FALSE;
    END IF;

    -- Tier 5: Lock Concurrency Reservation Row (FOR UPDATE)
    SELECT status INTO v_res_status
    FROM public.concurrency_reservations
    WHERE execution_id = p_execution_id
    FOR UPDATE;

    -- Tier 6: Lock Execution Worker Assignment Row (FOR UPDATE) & Revalidate Predicate 9
    SELECT status, started_at INTO v_asgn_status, v_started_at
    FROM public.execution_worker_assignments
    WHERE assignment_id = v_current_assignment_id
      AND execution_id = p_execution_id
      AND worker_id = v_claimed_by_worker
      AND worker_incarnation_id = v_worker_incarnation_id
      AND claim_generation = v_claim_generation
    FOR UPDATE;

    IF NOT FOUND OR v_asgn_status != 'ASSIGNED' OR v_started_at IS NOT NULL THEN -- Predicate 9: started_at IS NULL
        RETURN FALSE;
    END IF;

    -- Tier 7: Lock Worker Row & Decrement Capacity via Authoritative PL/pgSQL Function
    PERFORM openautomate_system.decrement_worker_capacity(v_claimed_by_worker, v_worker_incarnation_id, 1);

    -- =========================================================================
    -- ATOMIC STATE MUTATIONS UNDER ACQUIRED CANONICAL LOCKS
    -- =========================================================================

    -- Reconcile Quota if Reservation was ACTIVE
    IF v_res_status = 'ACTIVE' THEN
        PERFORM openautomate_system.decrement_project_quota(v_project_id, 1);
        UPDATE public.concurrency_reservations
        SET status = 'RELEASED', released_at = clock_timestamp(), release_reason = 'LEASE_TIMEOUT'
        WHERE execution_id = p_execution_id;
    END IF;

    -- Reclaim Execution to QUEUED (Increment generation to fence superseded callbacks)
    UPDATE public.executions
    SET status = 'QUEUED',
        claimed_by_worker = NULL,
        worker_incarnation_id = NULL,
        claim_generation = claim_generation + 1,
        claim_expires_at = NULL,
        current_assignment_id = NULL,
        error_message = 'Worker dispatch timed out before execution start; returned to queue'
    WHERE id = p_execution_id;

    -- Fence Assignment
    UPDATE public.execution_worker_assignments
    SET status = 'FENCED',
        completed_at = clock_timestamp(),
        error_summary = 'Fenced by StaleExecutionAssignmentSweeperTask: claim lease expired before execution start'
    WHERE assignment_id = v_current_assignment_id;

    -- Seal Transactional Outbox
    UPDATE public.transactional_outbox
    SET status = 'SEALED_SUPERSEDED',
        error_details = 'Assignment reclaimed by StaleExecutionAssignmentSweeperTask before worker claim'
    WHERE aggregate_type = 'EXECUTION' AND aggregate_id = p_execution_id AND status = 'PENDING';

    RETURN TRUE;
END;
$$ LANGUAGE plpgsql;
```

### 5.3 Authoritative Phase 2: Atomic Interrupted Execution Recovery (`OUTCOME_UNKNOWN`)

When a worker dies or network partitions after external browser actions have commenced (`ewa.started_at IS NOT NULL`), the execution must **NEVER** be blindly redispatched. Recovery executes in **one atomic transaction** under the exact canonical 7-tier lock order:

```sql
CREATE OR REPLACE FUNCTION openautomate_system.recover_interrupted_execution(
    p_execution_id VARCHAR(64)
) RETURNS BOOLEAN AS $$
DECLARE
    v_project_id VARCHAR(64);
    v_suite_execution_id VARCHAR(64);
    v_current_assignment_id VARCHAR(64);
    v_claimed_by_worker VARCHAR(128);
    v_worker_incarnation_id VARCHAR(36);
    v_claim_generation BIGINT;
    v_last_heartbeat_at TIMESTAMPTZ;
    v_res_status VARCHAR(32);
    v_asgn_status VARCHAR(32);
    v_started_at TIMESTAMPTZ;
BEGIN
    -- Preliminary MVCC read to identify hierarchy keys
    SELECT project_id, suite_execution_id, current_assignment_id, claimed_by_worker, 
           worker_incarnation_id, claim_generation, last_heartbeat_at
    INTO v_project_id, v_suite_execution_id, v_current_assignment_id, v_claimed_by_worker,
         v_worker_incarnation_id, v_claim_generation, v_last_heartbeat_at
    FROM public.executions
    WHERE id = p_execution_id AND status = 'RUNNING';

    IF NOT FOUND THEN
        RETURN FALSE;
    END IF;

    -- =========================================================================
    -- CANONICAL ASCENDING 7-TIER LOCK ACQUISITION
    -- =========================================================================

    -- Tier 1: Lock Project Parent Row (FOR KEY SHARE)
    PERFORM 1 FROM public.projects 
    WHERE id = v_project_id 
    FOR KEY SHARE;

    -- Tier 2: Lock Project Concurrency Quota Row (FOR UPDATE)
    PERFORM 1 FROM public.project_concurrency_quotas 
    WHERE project_id = v_project_id 
    FOR UPDATE;

    -- Tier 3: Lock Suite Parent Row (FOR UPDATE, if suite child execution)
    IF v_suite_execution_id IS NOT NULL THEN
        PERFORM 1 FROM public.suite_executions 
        WHERE id = v_suite_execution_id 
        FOR UPDATE;
    END IF;

    -- Tier 4: Lock Execution Row (FOR UPDATE) & Revalidate State
    PERFORM 1 FROM public.executions e
    WHERE e.id = p_execution_id
      AND e.status = 'RUNNING'
      AND e.claim_generation = v_claim_generation
      AND e.claimed_by_worker = v_claimed_by_worker
      AND e.worker_incarnation_id = v_worker_incarnation_id
      AND e.current_assignment_id = v_current_assignment_id
      AND e.last_heartbeat_at < clock_timestamp() - INTERVAL '30 seconds'
    FOR UPDATE;

    IF NOT FOUND THEN
        RETURN FALSE;
    END IF;

    -- Tier 5: Lock Concurrency Reservation Row (FOR UPDATE)
    SELECT status INTO v_res_status
    FROM public.concurrency_reservations
    WHERE execution_id = p_execution_id
    FOR UPDATE;

    -- Tier 6: Lock Execution Worker Assignment Row (FOR UPDATE) & Verify started_at IS NOT NULL
    SELECT status, started_at INTO v_asgn_status, v_started_at
    FROM public.execution_worker_assignments
    WHERE assignment_id = v_current_assignment_id
      AND execution_id = p_execution_id
      AND worker_id = v_claimed_by_worker
      AND worker_incarnation_id = v_worker_incarnation_id
      AND claim_generation = v_claim_generation
    FOR UPDATE;

    IF NOT FOUND OR v_asgn_status != 'RUNNING' OR v_started_at IS NULL THEN
        RETURN FALSE;
    END IF;

    -- Tier 7: Lock Worker Row & Decrement Capacity via Authoritative PL/pgSQL Function
    PERFORM openautomate_system.decrement_worker_capacity(v_claimed_by_worker, v_worker_incarnation_id, 1);

    -- =========================================================================
    -- ATOMIC STATE MUTATIONS UNDER ACQUIRED CANONICAL LOCKS
    -- =========================================================================

    -- Reconcile Quota if Reservation was ACTIVE
    IF v_res_status = 'ACTIVE' THEN
        PERFORM openautomate_system.decrement_project_quota(v_project_id, 1);
        UPDATE public.concurrency_reservations
        SET status = 'RELEASED', released_at = clock_timestamp(), release_reason = 'WORKER_CRASHED'
        WHERE execution_id = p_execution_id;
    END IF;

    -- Finalize Execution to ERROR / OUTCOME_UNKNOWN (Zero Blind Redispatch)
    UPDATE public.executions
    SET status = 'ERROR',
        failure_category = 'WORKER_CRASH_OR_TIMEOUT',
        error_message = 'Execution interrupted after browser actions commenced; worker heartbeat lost. Marked OUTCOME_UNKNOWN to prevent non-idempotent re-execution.',
        end_time = clock_timestamp()
    WHERE id = p_execution_id;

    -- Terminate Assignment to FAILED
    UPDATE public.execution_worker_assignments
    SET status = 'FAILED',
        completed_at = clock_timestamp(),
        error_summary = 'Worker heartbeat lost while RUNNING. In-flight execution marked OUTCOME_UNKNOWN.'
    WHERE assignment_id = v_current_assignment_id;

    -- Insert Audit Event
    INSERT INTO public.security_audit_events (
        event_type, action, details, created_at
    ) VALUES (
        'EXECUTION_INTERRUPTED_OUTCOME_UNKNOWN',
        'SWEEPER_RECOVERED_IN_PROGRESS',
        jsonb_build_object(
            'execution_id', p_execution_id,
            'project_id', v_project_id,
            'worker_id', v_claimed_by_worker,
            'worker_incarnation_id', v_worker_incarnation_id,
            'claim_generation', v_claim_generation
        ),
        clock_timestamp()
    );

    RETURN TRUE;
END;
$$ LANGUAGE plpgsql;
```

### 5.4 Dependable Invariant Violation Handling & Rollback Protocol

If an invariant mismatch occurs during sweeper execution (e.g. `allocated_executions < release_count` in `decrement_project_quota` or `active_concurrency < p_decrement_count` in `decrement_worker_capacity`), the transaction behaves as follows:

1. **Atomic Transaction Abort**: The stored function raises an explicit PL/pgSQL exception (`ERRCODE = 'check_violation'`).
2. **Zero Partial Mutation**: PostgreSQL automatically rolls back the **entire transaction**. Zero execution statuses, assignments, reservations, quotas, or outbox records commit.
3. **Out-of-Band Audit Alerting**: The Control Plane sweeper catches the `PSQLException`. In a new, independent transaction (`@Transactional(propagation = Propagation.REQUIRES_NEW)`), it logs an emergency alert record to `security_audit_events` (`action: 'INVARIANT_VIOLATION_QUOTA_UNDERFLOW'` or `'INVARIANT_VIOLATION_NEGATIVE_WORKER_CONCURRENCY'`), increments Prometheus counters, and notifies operators.

---

## 6. Execution Pipeline Unification (Standalone & Suite Parent/Child Lifecycle)

### 6.1 Unified Child Execution Model

OpenAutomate unifies standalone test runs and suite executions into a single child execution model. Every browser interaction runs through the exact same database entity (`executions`), queue structure (`openautomate.execution.worker.{workerId}`), and worker runtime daemon.

The worker daemon does **not** know or care whether an execution is standalone or part of a suite. It receives a standard CloudEvents dispatch payload and executes it uniformly.

### 6.2 Suite Parent vs. Child Lifecycle Architecture

In strict alignment with the Phase 03 authoritative schema (`suite_executions.execution_mode IN ('ISOLATED', 'SHARED_SESSION')`):

```
+---------------------------------------------------------------------------------------------------+
| SUITE PARENT: suite_executions (Orchestrator Container — Pure Metadata, ZERO Browser Execution)   |
|   id: suite_run_101                                                                               |
|   status: RUNNING                                                                                 |
|   execution_mode: ISOLATED (parallel_workers >= 1) | SHARED_SESSION (parallel_workers = 1)          |
|   failure_policy: CONTINUE_ON_FAILURE | STOP_ON_FAILURE                                           |
+---------------------------------------------------------------------------------------------------+
       │                                       │                                       │
       ▼                                       ▼                                       ▼
+-----------------------+       +-----------------------+       +-----------------------+
| Child Execution 1     |       | Child Execution 2     |       | Child Execution 3     |
| executions table      |       | executions table      |       | executions table      |
| status: PASSED        |       | status: RUNNING       |       | status: QUEUED        |
| suite_exec_id: 101    |       | suite_exec_id: 101    |       | suite_exec_id: 101    |
+-----------------------+       +-----------------------+       +-----------------------+
```

### 6.3 Suite Parent Lifecycle Invariants
1. **Parent Metadata Invariant**:
   `suite_executions` records are **pure orchestration metadata**. A suite parent is **never** dispatched to RabbitMQ, has no worker queue, and never launches a browser.
2. **Stateless Orchestration Loop**:
   The Control Plane `SuiteOrchestrator` does not maintain long-lived threads in JVM memory! Orchestration progress is driven entirely by PostgreSQL state transitions and incoming AMQP terminal events (`execution.completed`, `execution.failed`, `execution.cancelled`).
3. **Execution Modes & Parallel Workers**:
   - **`ISOLATED` (Parallel, `parallel_workers > 1`)**: The orchestrator evaluates the project quota. If quota allows $K$ concurrent executions, it dispatches up to $\min(K, \text{parallel\_workers})$ child test cases concurrently across available workers.
   - **`ISOLATED` (Sequential, `parallel_workers = 1`)**: Child executions run one at a time. Child $N+1$ is dispatched only after Child $N$ commits a terminal status.
   - **`SHARED_SESSION` (`parallel_workers = 1`)**: Sequential execution with worker context pinning (Section 7).
4. **`STOP_ON_FAILURE` Policy**:
   If a suite specifies `failure_policy = 'STOP_ON_FAILURE'`, and any child test case transitions to `FAILED` or `ERROR`:
   - All subsequent child executions in `QUEUED` state are immediately cancelled:
     ```sql
     UPDATE executions
     SET status = 'CANCELLED',
         cleanup_status = 'SKIPPED_DUE_TO_PRIOR_FAILURE',
         end_time = clock_timestamp()
     WHERE suite_execution_id = :suiteExecutionId
       AND status = 'QUEUED';
     ```
   - The active shared browser context (if any) is immediately closed.
   - The suite parent transitions to `FAILED`.
5. **Parent Status Aggregation Rules**:
   When all child executions reach terminal states:
   - If ALL children are `PASSED` $\longrightarrow$ Suite parent is `PASSED`.
   - If ANY child is `FAILED` $\longrightarrow$ Suite parent is `FAILED`.
   - If ANY child is `ERROR` (including `OUTCOME_UNKNOWN`) $\longrightarrow$ Suite parent is `ERROR`.
   - If ALL children are `CANCELLED` $\longrightarrow$ Suite parent is `CANCELLED`.
6. **Recovery After Control Plane Restart**:
   Upon Control Plane reboot, `SuiteRecoverySweeper` queries `suite_executions WHERE status = 'RUNNING'`. For each active suite, it inspects child execution states in PostgreSQL, reconciles terminal statuses, and triggers the next dispatch or aggregates final status. Zero orchestration progress is lost.

---

## 7. Shared-Session Browser Context Affinity, Pre-Creation Lease Activation & Context Loss Handling

When a test suite specifies `execution_mode = 'SHARED_SESSION'`, consecutive test cases must execute within the exact same persistent Playwright `BrowserContext` to preserve cookies, local storage, session storage, and active authentication state.

### 7.1 Pre-Creation Lease Lifecycle (`worker_session_leases`)

In accordance with Phase 03 §3 Table 33 (`worker_session_leases`), the session lease is created in a durable `ACQUIRED` state **before** the worker creates the `BrowserContext`:

```mermaid
sequenceDiagram
    autonumber
    participant Sched as CP Suite Orchestrator
    participant PG as PostgreSQL 18 Primary
    participant Worker as Pinned Worker (w_node_1)
    participant ExEvents as openautomate.execution.events
    participant CP as Control Plane Lease Consumer

    Note over Sched,PG: 1. Select Worker & Create Reserved Lease
    Sched->>PG: Lock execution_workers FOR UPDATE (w_node_1, inc_1)
    Sched->>PG: INSERT INTO worker_session_leases<br/>(session_id, worker_id, worker_incarnation_id, project_id, suite_execution_id, browser_engine, status, acquired_at, expires_at)<br/>VALUES ('sess_101', 'w_node_1', 'inc_1', 'proj_abc', 'suite_101', 'CHROMIUM', 'ACQUIRED', clock_timestamp(), clock_timestamp() + INTERVAL '60s')
    Sched->>PG: Bind Child Execution 1 to sess_101 & dispatch to w_node_1

    Note over Worker: 2. Worker Validates Lease Parameters
    Worker->>Worker: Validate: session_id == sess_101, worker_incarnation == localIncarnation

    Note over Worker: 3. Worker Creates Playwright BrowserContext
    Worker->>Worker: browser.newContext(storageState = ...)

    Note over Worker,ExEvents: 4. Correlated Context-Ready Event
    Worker->>ExEvents: Publish session.context_ready (session_id = sess_101, worker_id = 'w_node_1',<br/>worker_incarnation_id = 'inc_1', correlationid = corr_ctx_101)

    Note over CP,PG: 5. Atomic Lease Activation
    CP->>PG: UPDATE worker_session_leases<br/>SET status = 'ACTIVE', expires_at = clock_timestamp() + INTERVAL '60 seconds'<br/>WHERE session_id = :sessionId AND worker_id = :workerId<br/>AND worker_incarnation_id = :workerIncarnationId AND status = 'ACQUIRED'
    PG-->>CP: 1 row updated (Lease ACTIVE)

    Note over Sched,Worker: 6. Subsequent Children Dispatched While Lease ACTIVE
    Sched->>Worker: Dispatch Child 2 (routed to execution.dispatch.w_node_1 with sess_101)
    Worker->>Worker: Reuses existing active BrowserContext
```

### 7.2 Handling Failure Modes & Context Loss (Zero Silent Migration)

1. **Duplicate `context_ready` Events**:
   If `session.context_ready` is redelivered, the SQL update matches 0 rows (since status is already `ACTIVE`) and is acknowledged idempotently without error.
2. **Worker Crash During Context Creation**:
   If the worker crashes while launching Chromium:
   - The lease remains in `status = 'ACQUIRED'`.
   - Because no heartbeat renews it, `expires_at` lapses ($> 60\text{s}$).
   - `StaleSessionLeaseSweeper` marks the lease `EXPIRED` and aborts the suite.
3. **Control Plane Crash Before/After Activation**:
   - If Control Plane crashes before activation, worker re-publishes `session.context_ready` upon reconnect.
   - If Control Plane crashes after activation, lease remains `ACTIVE` in PostgreSQL. Surviving CP nodes recognize the active lease.
4. **Context Loss Mandate (Zero Silent Reassignment)**:
   - **Strict Non-Negotiable Invariant**: The Control Plane **must never silently reassign subsequent test cases to a different worker or create a fresh `BrowserContext`** when `SHARED_SESSION` was requested.
   - Because cookies, local storage, and application workflow state were lost with the crash of $W_1$, executing subsequent test cases in a fresh browser would result in misleading false failures or data corruption.
   - **Resolution Action**:
     - Active in-flight child execution transitions to `status = 'ERROR'`, `failure_category = 'SHARED_SESSION_CONTEXT_LOST'`.
     - Remaining queued child executions transition to `status = 'CANCELLED'`, `cleanup_status = 'SKIPPED_DUE_TO_CONTEXT_LOSS'`.
     - `worker_session_leases` transitions to `status = 'EXPIRED'`.
     - Suite parent transitions to `FAILED`.
5. **Prevention of Orphaned BrowserContexts**:
   The worker daemon maintains an internal watchdog. If no child test case arrives for an active `session_id` within 120 seconds, or if its AMQP connection to RabbitMQ drops, the worker automatically closes the `BrowserContext` and unlinks temporary profile directories.

---

## 8. Two-Tier Cancellation, Watchdog Escalation & Strict Canonical Lock Order

### 8.1 Cancellation Protocol & Watchdog Escalation

1. **Phase 1: User Request**: User/API submits cancel request.
2. **Phase 2: Database State Commit**:
   Under canonical lock order, Control Plane sets `executions.status = 'CANCEL_PENDING'`, `cancellation_requested_at = clock_timestamp()`, `cancellation_reason = :reason`, and writes outbox cancel event inside the same transaction.
3. **Phase 3: Cancellation Delivery**:
   Control Plane outbox relay publishes `com.openautomate.execution.cancel` to `openautomate.execution.control` with routing key `execution.cancel.{assignedWorkerId}`.
4. **Phase 4: Worker Interruption Attempt**:
   Worker control consumer receives cancel frame, identifies active thread running `execution_id`, and calls `playwrightPage.close()` / `browserContext.close()`.
5. **Phase 5: Worker Cancellation Acknowledgement**:
   Worker publishes `execution.cancelled` event carrying `assignment_id`, `worker_incarnation_id`, and `claim_generation`.
6. **Phase 6: Verified Termination & Capacity Release**:
   Control Plane receives verified ACK, invokes `executeCanonicalExecutionRelease`, transitions `executions.status = 'CANCELLED'`, and releases quota reservations under canonical lock order.
7. **Phase 7: Timeout Escalation (Watchdog Timeout > 30s)**:
   - **Critical Rule**: A 30-second watchdog timeout is **NEVER treated as proof that Playwright has stopped**!
   - If 30 seconds elapse without worker ACK (`cancellation_requested_at < clock_timestamp() - INTERVAL '30 seconds'`):
     The Control Plane assumes the worker is unresponsive, hanging in native browser code, or partitioned.
     Control Plane executes **Fencing Escalation**:
     - Marks assignment `status = 'FENCED'` in PostgreSQL.
     - Marks `execution_workers.is_fenced = TRUE`.
     - Issues host-level container kill/restart via Host Agent (`/usr/local/libexec/openautomate/host-worker-ctl restart`).
8. **Phase 8: Unknown Termination Outcome**:
   If Playwright cannot be verified stopped, the execution status is finalized as `status = 'ERROR'` with `failure_category = 'CANCELLATION_TIMEOUT_OUTCOME_UNKNOWN'`. Capacity and quota are released idempotently under canonical lock order.

### 8.2 Strict Canonical Database Lock Order & Symmetrical Invariant Enforcement

To eliminate deadlocks (`40P01`) and guarantee that counters are never corrupted, concealed, or double-decremented, all mutating operations adhere strictly to the canonical 7-tier lock order:

```sql
-- CANONICAL LOCK ORDER:
-- 1. projects (id ASC)
-- 2. project_concurrency_quotas (project_id ASC)
-- 3. suite_executions (id ASC) -- (If suite child execution)
-- 4. executions (id ASC)
-- 5. concurrency_reservations (id ASC)
-- 6. execution_worker_assignments (assignment_id ASC)
-- 7. execution_workers (worker_id ASC, worker_incarnation_id ASC)
```

#### Protocol 1: Symmetrical Dispatch Allocation Protocol (`executeCanonicalExecutionDispatch`)

```java
@Transactional(isolation = Isolation.READ_COMMITTED)
public ExecutionDispatchResult executeCanonicalExecutionDispatch(
    String projectId,
    @Nullable String suiteExecutionId,
    String executionId,
    String workerId,
    String workerIncarnationId,
    long currentClaimGeneration
) {
    // 1. Lock Project (Tier 1)
    projectRepository.lockProjectForKeyShare(projectId);

    // 2. Lock Project Concurrency Quota (Tier 2)
    ProjectConcurrencyQuotaEntity quota = quotaRepository.lockQuotaForUpdate(projectId);
    if (quota.getAllocatedExecutions() >= quota.getMaxConcurrentExecutions()) {
        throw new QuotaExceededException("Project concurrency quota exceeded: " 
            + quota.getAllocatedExecutions() + " / " + quota.getMaxConcurrentExecutions());
    }

    // 3. Lock Suite Parent (Tier 3 - Required for Suite Children, Omitted for Standalone)
    if (suiteExecutionId != null) {
        suiteExecutionRepository.lockSuiteExecutionForKeyShare(suiteExecutionId, projectId);
    }

    // 4. Lock Execution (Tier 4)
    ExecutionEntity execution = executionRepository.lockExecutionForUpdate(executionId);
    if (!"QUEUED".equals(execution.getStatus())) {
        throw new IllegalStateException("Execution " + executionId + " is not in QUEUED state: " + execution.getStatus());
    }

    // 5. Create Concurrency Reservation (Tier 5)
    UUID reservationId = UUID.randomUUID();
    ConcurrencyReservationEntity reservation = new ConcurrencyReservationEntity();
    reservation.setId(reservationId);
    reservation.setProjectId(projectId);
    reservation.setSuiteExecutionId(suiteExecutionId);
    reservation.setExecutionId(executionId);
    reservation.setStatus("ACTIVE");
    reservation.setClaimGeneration(currentClaimGeneration);
    reservation.setAllocatedAt(Instant.now());
    reservationRepository.save(reservation);

    // Increment Project Quota Counter exactly once
    quota.setAllocatedExecutions(quota.getAllocatedExecutions() + 1);
    quota.setUpdatedAt(Instant.now());
    quotaRepository.save(quota);

    // 6. Create Execution Worker Assignment (Tier 6)
    String assignmentId = "asgn_" + UUID.randomUUID().toString();
    ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
    assignment.setAssignmentId(assignmentId);
    assignment.setExecutionId(executionId);
    assignment.setWorkerId(workerId);
    assignment.setWorkerIncarnationId(workerIncarnationId);
    assignment.setClaimGeneration(currentClaimGeneration);
    assignment.setStatus("ASSIGNED");
    assignment.setAssignedAt(Instant.now());
    assignment.setLastHeartbeatAt(Instant.now());
    assignmentRepository.save(assignment);

    // 7. Lock Execution Worker (Tier 7)
    ExecutionWorkerEntity worker = workerRepository.lockWorkerForUpdate(workerId, workerIncarnationId);
    if (!"ONLINE".equals(worker.getStatus()) && !"BUSY".equals(worker.getStatus())) {
        throw new IllegalStateException("Worker " + workerId + " is not online: " + worker.getStatus());
    }
    if (worker.getActiveConcurrency() >= worker.getMaxConcurrency()) {
        throw new WorkerCapacityExceededException("Worker capacity exceeded for " + workerId);
    }
    worker.setActiveConcurrency(worker.getActiveConcurrency() + 1);
    worker.setStatus(worker.getActiveConcurrency() >= worker.getMaxConcurrency() ? "BUSY" : "ONLINE");
    worker.setUpdatedAt(Instant.now());
    workerRepository.save(worker);

    // Update Execution to DISPATCHED
    execution.setStatus("DISPATCHED");
    execution.setClaimedByWorker(workerId);
    execution.setWorkerIncarnationId(workerIncarnationId);
    execution.setCurrentAssignmentId(assignmentId);
    execution.setClaimExpiresAt(Instant.now().plusSeconds(30));
    executionRepository.save(execution);

    // Transactional Outbox Dispatch Event
    outboxRepository.save(new OutboxEvent(
        "openautomate.worker.dispatch",
        "execution.dispatch." + workerId,
        new ExecutionDispatchPayload(executionId, assignmentId, currentClaimGeneration, workerIncarnationId)
    ));

    return new ExecutionDispatchResult(assignmentId, reservationId);
}
```

#### Protocol 2: Symmetrical Execution Release Protocol (`executeCanonicalExecutionRelease`)

```java
@Transactional(isolation = Isolation.READ_COMMITTED)
public void executeCanonicalExecutionRelease(
    String projectId,
    @Nullable String suiteExecutionId,
    String executionId,
    String assignmentId,
    String workerId,
    String workerIncarnationId,
    long claimGeneration,
    String releaseReason,          // Value from ck_concurrency_reservations_reason
    String executionTerminalStatus, // PASSED, FAILED, ERROR, CANCELLED
    String assignmentTerminalStatus // COMPLETED, FAILED, FENCED, CANCELLED
) {
    // 1. Lock Project (Tier 1)
    projectRepository.lockProjectForKeyShare(projectId);

    // 2. Lock Project Concurrency Quota (Tier 2) & Decrement via Authoritative PL/pgSQL Function
    // 3. Lock Suite Parent (Tier 3 - Required for Suite Children, Omitted for Standalone)
    if (suiteExecutionId != null) {
        suiteExecutionRepository.lockSuiteExecutionForUpdate(suiteExecutionId);
    }

    // 4. Lock Execution (Tier 4)
    ExecutionEntity execution = executionRepository.lockExecutionForUpdate(executionId);

    // 5. Lock Concurrency Reservation (Tier 5)
    ConcurrencyReservationEntity reservation = reservationRepository.lockReservationForUpdate(executionId);

    // 6. Lock Worker Assignment (Tier 6)
    ExecutionWorkerAssignmentEntity assignment = assignmentRepository.lockAssignmentForUpdate(assignmentId);

    // --- RECONCILE PROJECT CONCURRENCY QUOTA VIA STORED FUNCTION ---
    if ("ACTIVE".equals(reservation.getStatus())) {
        reservation.setStatus("RELEASED");
        reservation.setReleasedAt(Instant.now());
        reservation.setReleaseReason(releaseReason);
        reservationRepository.save(reservation);

        // Fail-closed quota decrement function: raises exception if allocated_executions < 1
        quotaRepository.decrementProjectQuota(projectId, 1);
    } else {
        log.info("Reservation {} already in status {}; skipping quota decrement (Idempotent)", 
                 reservation.getId(), reservation.getStatus());
    }

    // --- RECONCILE WORKER ACTIVE CONCURRENCY VIA STORED FUNCTION ---
    if ("RUNNING".equals(assignment.getStatus()) || "ASSIGNED".equals(assignment.getStatus())) {
        if (assignment.getClaimGeneration() == claimGeneration 
            && assignment.getWorkerIncarnationId().equals(workerIncarnationId)) {

            // Transition assignment
            assignment.setStatus(assignmentTerminalStatus);
            assignment.setCompletedAt(Instant.now());
            assignmentRepository.save(assignment);

            // Tier 7: Lock Worker & Decrement Capacity via Authoritative PL/pgSQL Function
            workerRepository.decrementWorkerCapacity(workerId, workerIncarnationId, 1);
        } else {
            log.warn("Assignment {} presented superseded generation {} or incarnation {}; fencing update",
                     assignmentId, claimGeneration, workerIncarnationId);
        }
    } else {
        log.info("Assignment {} already in status {}; skipping worker capacity decrement (Idempotent)",
                 assignmentId, assignment.getStatus());
    }

    // Finalize execution entity
    execution.setStatus(executionTerminalStatus);
    execution.setEndTime(Instant.now());
    executionRepository.save(execution);
}
```

#### Deterministic Ordering Across Multi-Row Updates:
When multiple rows of the same table are locked (e.g. bulk cancellation of child executions in a suite), rows are locked strictly in ascending primary key order (`ORDER BY id ASC`).

---

## 9. Hardened Streaming Artifact Ingestion, Genuinely Content-Addressed Storage & Authoritative Reconciliation

### 9.1 HTTPS Streaming Ingestion vs. AMQP Isolation

Playwright execution artifacts (traces, screenshots, videos) range from 1MB to 500MB. Publishing binary blobs to RabbitMQ degrades broker memory, increases GC pressure, and triggers head-of-line blocking.

All artifacts are streamed directly from workers to the Control Plane via chunked HTTPS:
`POST /api/v1/grid/artifacts/stream`

### 9.2 Execution- and Claim-Bound Upload Token Authorization

When a task is dispatched, the Control Plane issues a cryptographic upload token:
$$\text{upload\_token} = \text{HMAC\_SHA256}(K_{\text{artifact\_secret}}, \text{execution\_id} + ":" + \text{claim\_generation} + ":" + \text{worker\_incarnation\_id} + ":" + \text{expires\_at})$$

1. **Upload Request Headers**:
   - `Authorization: Bearer <upload_token>`
   - `X-Artifact-ID: art_<stableId>` (deterministic artifact ID)
   - `X-Execution-ID: exec_abc123456`
   - `X-Claim-Generation: 1`
   - `X-Worker-Incarnation-ID: 9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d`
   - `X-Artifact-Type: TRACE | SCREENSHOT | VIDEO | LOG`
   - `X-Artifact-Filename: trace.zip`
   - `X-Artifact-Size: 15420188`
   - `X-Artifact-SHA256: e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855`
2. **Authorization Enforcement & Input Sanitization**:
   The Control Plane validates:
   - HMAC token signature and `expires_at > clock_timestamp()`.
   - Matching `(execution_id, claim_generation, worker_incarnation_id)` against PostgreSQL active/just-completed assignment.
   - Filename sanitization regex: `^[a-zA-Z0-9._-]+$`. Any path traversal (`..`), slashes, or null bytes are rejected with `400 Bad Request`.
   - Max stream size limit (500MB). Exceeding stream terminates immediately with `413 Payload Too Large`.

### 9.3 Truly No-Overwrite Content-Addressed Storage Protocol with Storage-Level Stale-Writer Fencing & Orthogonal Identity Coordination

A naive check-then-move sequence (`if (!Files.exists(finalPath)) Files.move(...)`) is intrinsically susceptible to race conditions under concurrent uploads, and standard POSIX `rename()` atomically overwrites target files.

Furthermore, distributed systems theory and operational realities prove that an application-level check (e.g. database query, PostgreSQL advisory lock, Redis lease, in-memory flag, Java `FileLock`, or epoch-file comparison) performed prior to a filesystem syscall **does not provide atomic storage-side fencing**. Any application-level check leaves an unavoidable Time-of-Check to Time-of-Use (TOCTOU) gap:
$$\text{Check Epoch / Lease in Userspace} \longrightarrow [\Delta t: \text{Thread Freeze / GC Pause / Hypervisor Stall}] \longrightarrow \text{Execute POSIX Syscall in Kernel}$$

If an authority process $A_1$ validates its lease and then experiences an arbitrary pause (e.g., JVM stop-the-world garbage collection, OS kernel paging lockup, or hypervisor CPU starvation), a successor authority $A_2$ can acquire leadership and publish or unlink files. In POSIX filesystems, directory descriptors (`dirfd`) remain open across directory file changes, and standard kernel system calls (`linkat`, `unlinkat`) take **no generation, epoch, or lease arguments**. When $A_1$ resumes, the OS kernel executes the held syscall unconditionally!

To eliminate this vulnerability without manufacturing false proofs from application-level checks, OpenAutomate enforces **storage-level stale-writer fencing** tailored to deployment realities, combined with durable PostgreSQL business metadata and an **orthogonal five-identity coordination model**.

#### 9.3.1 Architectural Evaluation of Storage-Side Fencing Mechanisms & Deployment Realities

To guarantee that a process or node that has lost ownership can never mutate storage, OpenAutomate conducted a rigorous evaluation of candidate architectures:

##### 1. Option A — Dedicated Storage Authority Service with Exclusive Storage Ownership
- **Architecture**:
  The persistent artifact storage root `${OPENAUTOMATE_ARTIFACTS_DIR}/executions/` is mounted with strict `0700` POSIX permissions **exclusively by a dedicated Storage Authority service** (`openautomate-storage.service`). Control Plane containers, background sweepers, and worker daemons have **zero volume mounts and zero filesystem write permissions** to `executions/`. All mutations (`linkat` and `unlinkat`) are dispatched over an authenticated local IPC channel (UNIX domain socket `/run/openautomate/storage.sock` on the host).
- **Single-Writer Lifecycle Enforcement on Single Host**:
  On a single Linux host (the current deployment environment), the host OS supervisor (`systemd`) enforces a provable single-writer lifecycle. The service is configured with `Type=notify`, `WatchdogSec=10s`, `WatchdogSignal=SIGTERM`, `TimeoutAbortSec=15s`, `TimeoutStopSec=15s`, `KillMode=control-group`, `SendSIGKILL=yes`, and `Restart=on-failure`. `WatchdogSignal=SIGTERM` ensures that watchdog expiration delivers `SIGTERM` rather than default `SIGABRT`, and `TimeoutAbortSec=15s` governs the watchdog termination window before escalating to `SIGKILL`. `TimeoutStopSec=15s` is retained for ordinary stop operations. Crucially, `systemd` inspects `/sys/fs/cgroup/.../cgroup.procs` and verifies that **all processes in the cgroup have completely exited and no PIDs remain** before launching a replacement daemon under `Restart=on-failure` or unbinding the socket. Inside the daemon, mutations are serialized through an event-loop critical section where file descriptors and in-process coordination locks are held continuously across the syscall.
- **Multi-Node Limitation**:
  In a multi-node cluster where storage is shared across separate VMs, Option A alone cannot prevent a paused node running the daemon from issuing I/O after another node starts a daemon, unless backed by storage-level fencing (Option C).
- **Verdict**: **ADOPTED AS THE AUTHORITATIVE ARCHITECTURE FOR SINGLE-VM DEPLOYMENTS; COMPLEMENTED BY OPTION C FOR MULTI-NODE CLUSTERING**.

##### 2. Option B — Storage-Native Conditional Mutation and Generation Fencing
- **Architecture**:
  Evaluate storage backends that natively validate generation identifiers at the actual mutation boundary. For example, Object Storage engines (S3 API, MinIO, Ceph RGW) support native conditional object creation (`PutObject` with header `If-None-Match: *`) and version-qualified deletion (`DeleteObject(Bucket, Key, VersionId)`).
- **Evaluation**:
  In an object store, conditional checks are executed atomically inside the storage engine during the mutation request. A stale delete carrying an obsolete `VersionId` cannot delete an object uploaded by a newer authority.
- **Compatibility with OpenAutomate**:
  OpenAutomate's artifact storage model uses POSIX filesystems to achieve **zero-copy hard-link deduplication** (`linkat`) between upload staging directories and final execution paths. Standard POSIX filesystems (`ext4`, `XFS`, `NFSv4`) do **not** support generation-conditional `linkat` or `unlinkat` syscalls in the Linux kernel VFS. Migrating to an object engine would eliminate zero-copy hard linking, requiring full network payload streaming or object duplication.
- **Verdict**: **REJECTED FOR CURRENT POSIX ARTIFACT MODEL; DOCUMENTED AS THE STRATEGIC CLOUD-NATIVE STORAGE EVOLUTION TARGET**.

##### 3. Option C — Storage-Level Single-Writer Fencing with Verified Node Isolation
- **Architecture**:
  Investigate whether the underlying storage infrastructure can enforce fencing during leader failover across multiple nodes sharing storage:
  1. *SCSI-3 Persistent Reservations (PR)*: On shared SAN/iSCSI block devices, Node 1 registers reservation key $K_1$ with the storage controller. When Node 2 acquires leadership, Node 2 issues a `PREEMPT_AND_ABORT` SCSI command (service action `0x05`) targeting $K_1$. The storage controller immediately invalidates Node 1's key and aborts all pending I/O from Node 1. If Node 1 resumes and attempts any write or unlink, the storage controller rejects the block command with `SAM_STAT_RESERVATION_CONFLICT` (0x18), and the kernel returns `EIO` (I/O error).
  2. *Hardware-Confirmed STONITH (Shoot The Other Node In The Head)*: In clustered Linux deployments (Corosync/Pacemaker), before Node 2 is authorized to mount shared storage or assume authority, Node 2 triggers a hardware fencing agent (IPMI, iLO, BMC, Redfish, or hypervisor power API) to cut power to Node 1. Node 2 **waits for positive confirmation** from the BMC hardware that Node 1 is powered off before mounting the storage. If confirmation times out, failover **halts closed**. Because Node 1 is powered off, it can never resume execution.
  3. *Kubernetes CSI Volume Detachment (`ReadWriteOncePod`)*: In Kubernetes, the CSI VolumeAttachment controller executes `ControllerUnpublishVolume` against the cloud/SAN storage provider, confirming volume detachment from Node 1 before `ControllerPublishVolume` is granted to Node 2. When Node 1 resumes, its underlying block device is gone; any syscall returns `ENODEV` or `EIO`.
- **Verdict**: **ADOPTED AS THE MANDATORY INFRASTRUCTURE PREREQUISITE FOR MULTI-NODE CLUSTERED DEPLOYMENTS**.

##### 4. Option D — Architectural Synthesis & Two Deployment Realities
OpenAutomate explicitly distinguishes between the guarantees available in the current deployment versus future clustered environments:
1. **Current Single-VM Deployment (AlmaLinux 10 Host VM `egov-oam.pune.cdac.in`)**:
   - Storage is local host storage at `/data/open-automate/artifacts/` (`ext4`/`XFS`).
   - Exclusive ownership is enforced by a dedicated host-level daemon (`openautomate-storage.service`).
   - Control Plane and worker containers have **no volume mounts** to `executions/`.
   - Single-instance lifecycle is guaranteed by the host OS supervisor (`systemd`), which enforces `Type=notify`, `WatchdogSec=10s`, `WatchdogSignal=SIGTERM`, `TimeoutAbortSec=15s`, `TimeoutStopSec=15s`, `KillMode=control-group`, `SendSIGKILL=yes`, `Restart=on-failure`, and verifies that `/sys/fs/cgroup/.../cgroup.procs` is completely empty (0 PIDs) before a replacement process is launched.
   - Within the daemon, operations are serialized through an event loop where in-process locks are held continuously across the syscall.
   - Because there is only one host, multi-host split-brain is physically impossible on the local disk.
2. **Clustered Multi-VM Shared-Storage Deployment (Future Production HA)**:
   - When scaling to multiple VMs sharing storage (NFSv4, CephFS, SAN), application-level checks cannot prevent a paused node from issuing a syscall.
   - True storage-level fencing **must be provided by the infrastructure** via SCSI-3 PR (`PREEMPT_AND_ABORT`), hardware-confirmed STONITH (IPMI/Redfish), or CSI confirmed volume detachment (`ReadWriteOncePod`).
   - **Fail-Closed Rule**: If the infrastructure fencing mechanism is unavailable or cannot confirm power-off/detachment of the former writer, leadership failover **halts immediately**. The replacement authority is prohibited from mounting or mutating shared storage.

---

#### 9.3.1.1 Single-VM Storage Authority Lifecycle & systemd Supervision Safety Contract

##### 1. Single Authoritative Owner
- **Exclusive Local Filesystem Ownership**: Only one Storage Authority process (`ArtifactStorageAuthority` running as `openautomate-storage.service`) may own and mutate the local final artifact directory (`${OPENAUTOMATE_ARTIFACTS_DIR}/executions/`).
- **Zero Direct Write Access**: The Control Plane, background sweepers, and worker runtimes have zero volume mounts and zero filesystem write permissions to that directory. All final artifact mutations (`linkat` for upload publication, `renameat2` and `unlinkat` for tombstone reconciliation deletion) must pass through the Storage Authority's controlled local interface (UNIX domain socket `/run/openautomate/storage.sock`).
- **Local Ownership Independence from Database Leases**: PostgreSQL lease expiry, leadership expiry, missed application heartbeats, or a database connectivity failure must **never** independently authorize a second Storage Authority process to take ownership of the same local filesystem. Local filesystem ownership is physical and host-scoped; database records and advisory locks alone cannot prevent an un-terminated local process from issuing syscalls.

##### 2. Paused or Unresponsive Authority & The Six Lifecycle States
To guarantee zero split-brain and zero uncoordinated mutations, the lifecycle of the Storage Authority across all six operational states is defined as follows:

1. **Alive and Responsive**:
   - The daemon processes mutation requests dispatched over `/run/openautomate/storage.sock`.
   - Every request is validated against active caller lease and fencing token under in-process critical sections.
   - The dedicated watchdog thread issues `sd_notify("WATCHDOG=1")` heartbeats to systemd at nominal interval $T_{\text{ping}} = 4\text{s}$ ($\le 5\text{s}$, well within `WatchdogSec=10s`).
2. **Alive but Indefinitely Paused**:
   - The daemon process experiences an indefinite pause (e.g. JVM Stop-The-World garbage collection freeze, OS page thrashing, or hypervisor CPU scheduling freeze).
   - In this state, the process ceases executing instructions and fails to emit `sd_notify("WATCHDOG=1")`.
   - While paused, it cannot mutate the filesystem. Crucially, it must NOT be permitted to execute previously queued or resumed syscalls if a successor process is started.
3. **Unresponsive to Watchdog**:
   - The systemd supervisor watchdog timer detects that $T_{\text{elapsed}} > \text{WatchdogSec}$ (10 seconds) has elapsed without receiving a `WATCHDOG=1` notification.
   - systemd marks the unit as failed and immediately initiates service termination.
4. **Terminating but Not Yet Confirmed Dead**:
   - systemd issues `WatchdogSignal=SIGTERM` (explicitly configured via `WatchdogSignal=SIGTERM` rather than default `SIGABRT`) to all processes in the service cgroup (`KillMode=control-group`) and begins the `TimeoutAbortSec=15s` timer (for watchdog termination) or `TimeoutStopSec=15s` (for ordinary stop operations).
   - A replacement Storage Authority process is **strictly prohibited** from starting while the existing service remains in this state.
5. **Crashed Unexpectedly**:
   - The daemon terminates abnormally due to an unhandled signal (`SIGSEGV`, `SIGBUS`) or kernel OOM killer invocation.
   - systemd receives kernel process termination (`waitpid`/cgroup notification), unlinks `/run/openautomate/storage.sock`, verifies the cgroup is empty, and prepares for restart.
6. **Unable to be Terminated or Reaped by Supervisor**:
   - A process is wedged in an uninterruptible sleep state (kernel D-state, e.g. waiting indefinitely on dead block I/O or kernel lock deadlock).
   - Even uncatchable `SIGKILL` cannot terminate a thread in D-state until the kernel syscall returns.
   - systemd waits `TimeoutAbortSec=15s` (or `TimeoutStopSec=15s` for ordinary stops), sends `SIGKILL`, but `/sys/fs/cgroup/system.slice/openautomate-storage.service/cgroup.procs` continues to list the wedged PID.

> **THE NON-NEGOTIABLE LIFECYCLE INVARIANT**:
> **A replacement Storage Authority must not start mutating the final artifact directory until the previous authority's entire systemd service cgroup has been conclusively terminated and verified empty (`cgroup.procs` contains 0 PIDs / `cgroup.events` reports `populated 0`).**

- **Fail-Closed Handling When Termination Cannot Be Confirmed**:
  If conclusive cgroup termination cannot be established (State 6):
  - Do NOT start a replacement authority.
  - Do NOT permit another process or container to mutate final artifacts.
  - Keep artifact publication and reconciliation unavailable.
  - Fail closed and expose an operationally visible failure (`CRITICAL_SUPERVISOR_CGROUP_TERMINATION_FAILED`).
  - Restore availability only after exclusive ownership is established again (e.g. host reboot or manual operator kernel resolution).
  - **Consistency takes absolute priority over availability in this failure case.**

##### 3. systemd Supervision and Watchdog Semantics
The service is supervised under a strictly implementable systemd configuration:

```ini
[Unit]
Description=OpenAutomate Dedicated Artifact Storage Authority
After=network.target local-fs.target
DefaultDependencies=no

[Service]
Type=notify
ExecStart=/opt/openautomate/bin/openautomate-storage-daemon

Restart=on-failure
RestartSec=5s

WatchdogSec=10s
WatchdogSignal=SIGTERM
TimeoutAbortSec=15s

TimeoutStopSec=15s

KillMode=control-group
SendSIGKILL=yes

# Restrict filesystem access to storage authority
User=openautomate-storage
Group=openautomate-storage
UMask=0077
RuntimeDirectory=openautomate
RuntimeDirectoryMode=0755
```

- **Lifecycle & Safety Semantics**:
  - `Type=notify`: The daemon sends `sd_notify("READY=1")` only after binding `/run/openautomate/storage.sock` and establishing its PostgreSQL coordination connection. systemd does not consider the service active until this notification is processed.
  - `Restart=on-failure` and `RestartSec=5s`: Requests automatic restart after failure (such as watchdog termination or abnormal crash), but the replacement process must not become an active mutation authority until the previous service cgroup is verified completely empty (`cgroup.procs` has 0 PIDs / `cgroup.events` reports `populated 0`).
  - `WatchdogSec=10s`: Enforces periodic liveness verification. The daemon's internal watchdog thread issues `sd_notify("WATCHDOG=1")` every 4 seconds ($T_{\text{ping}} \le 5\text{s}$). If the event loop stalls or JVM enters a STW freeze, the heartbeat fails to arrive within 10 seconds.
  - **What Constitutes a Missed Heartbeat**: Any condition where systemd's monotonic timer for the unit exceeds `WatchdogSec` without receiving `WATCHDOG=1` from the daemon's registered main PID.
  - `WatchdogSignal=SIGTERM`: Explicitly configures the watchdog-expiry signal as `SIGTERM` rather than relying on systemd's default `SIGABRT`. This ensures the daemon receives a clean termination signal upon watchdog expiry, avoiding uncoordinated core dumps while initiating immediate process shutdown.
  - `TimeoutAbortSec=15s`: Governs the watchdog-abort termination window and escalation to `SIGKILL`. When watchdog expiration occurs and `WatchdogSignal=SIGTERM` is delivered, systemd starts the `TimeoutAbortSec` timer. If processes in the cgroup fail to exit within 15 seconds, systemd delivers unconditional `SIGKILL` across the cgroup.
  - `TimeoutStopSec=15s`: Retained specifically for ordinary service-stop operations (`systemctl stop`, administrative shutdowns, host reboot). It governs the graceful stop timeout for non-watchdog termination and does *not* govern the watchdog-abort timeout window.
  - `KillMode=control-group` and `SendSIGKILL=yes`: Ensures that `SIGTERM` and subsequent `SIGKILL` are sent to every PID belonging to the unit's dedicated cgroup. No background worker threads or child processes can escape termination.
  - **Final SIGKILL Behavior**: The Linux kernel delivers uncatchable `SIGKILL` across the cgroup. If the paused process is later scheduled by the CPU, the kernel handles the pending `SIGKILL` before the thread can return to userspace, preventing any pending syscall execution.
  - **Supervisor Cgroup Release Verification**: Before systemd transitions the service to `inactive` or spawns an `ExecStart` replacement under `Restart=on-failure`, it verifies that `/sys/fs/cgroup/system.slice/openautomate-storage.service/cgroup.procs` is empty (0 PIDs) and confirms that cgroup v2 `cgroup.events` reports `populated 0`.
  - **Fail-Closed Handling When Termination Cannot Be Confirmed**: If an old process remains in an uninterruptible kernel state (D-state, e.g. blocked on dead block I/O or kernel deadlock) and cgroup emptiness cannot be confirmed, systemd halts restart; NO replacement process is spawned under `Restart=on-failure`; socket remains unlinked; mutations remain unavailable. Consistency takes absolute priority over availability.
  - **Architectural Caveats**:
    - A watchdog detects an unresponsive daemon only when the watchdog path itself is operating as specified (host kernel scheduling and systemd event loop active). `TimeoutAbortSec` and `TimeoutStopSec` alone do *not* detect a paused process; they apply exclusively after termination has been initiated.
    - A watchdog does *not* guarantee recovery from a host-wide or hypervisor-level freeze. If the host OS or hypervisor cannot establish that the previous process is dead, the system remains unavailable rather than permit uncertain ownership.

##### 4. Exact Replacement Sequence
When a replacement Storage Authority must be launched on the host, the following 8-step sequence is strictly executed:

1. **Failure or Unresponsiveness Occurs**: The existing Storage Authority becomes unresponsive (e.g. JVM pause, deadlock, or crash).
2. **Supervisor Detection**: The configured supervisor (`systemd`) detects the failure (via missed `sd_notify("WATCHDOG=1")` exceeding `WatchdogSec=10s`, or process exit signal).
3. **Termination Initiation**: The supervisor initiates watchdog-abort termination of the existing service, sending `WatchdogSignal=SIGTERM` to the unit cgroup and starting the `TimeoutAbortSec=15s` timer.
4. **Cgroup Process Termination**: The supervisor kills remaining processes in the service cgroup as necessary, escalating to `SIGKILL` if `TimeoutAbortSec` expires without clean exit (`KillMode=control-group`, `SendSIGKILL=yes`).
5. **Cgroup Empty Verification**: The supervisor verifies the previous service cgroup is completely empty (`cgroup.procs` has 0 PIDs, `cgroup.events` reports `populated 0`). If the cgroup cannot be verified empty (e.g. unkillable kernel D-state), the supervisor HALTS CLOSED and does NOT start a replacement.
6. **IPC Endpoint Cleanup**: The supervisor cleans up the IPC endpoint, unlinking the stale UNIX domain socket `/run/openautomate/storage.sock`.
7. **Replacement Process Launch**: The supervisor starts the replacement Storage Authority process under `Restart=on-failure` (`ExecStart`).
8. **Initialization & Service Activation**: The replacement binds the socket `/run/openautomate/storage.sock`, generates a fresh authority identity (`authority_instance_id` UUID), establishes its PostgreSQL fencing generation, sends `READY=1` via `sd_notify`, and begins serving requests.

---

#### 9.3.1.2 Future Multi-Node Fencing Qualification & Prerequisites

##### 1. Unverified Future Capability
Multi-node deployment sharing storage across multiple VM nodes is an **unverified future capability**, NOT present in the current single-VM deployment.

##### 2. Mandatory Multi-Node Fencing Prerequisites
Before multi-node shared storage can ever be made safe, the infrastructure MUST support and enforce one of the following hard fencing mechanisms:
1. **SCSI-3 Persistent Reservations (PR)**: On shared SAN/iSCSI block devices, Node 1 registers reservation key $K_1$. When Node 2 acquires leadership, Node 2 issues a `PREEMPT_AND_ABORT` SCSI command (service action `0x05`) targeting $K_1$. The storage controller forcibly invalidates $K_1$ and immediately aborts all pending I/O from Node 1. If Node 1 resumes and attempts any write or unlink, the storage controller rejects the block command with `SAM_STAT_RESERVATION_CONFLICT` (0x18), and the kernel returns `EIO`.
2. **Hardware-Confirmed STONITH (Shoot The Other Node In The Head)**: In clustered Linux deployments (Corosync/Pacemaker), before Node 2 is authorized to mount shared storage or assume authority, Node 2 triggers a hardware fencing agent (IPMI, iLO, BMC, Redfish, or hypervisor power API) to cut power to Node 1. Node 2 **waits for positive confirmation** from the BMC hardware that Node 1 is powered off before mounting the storage. If confirmation times out, failover **halts closed**. Because Node 1 is powered off, it can never resume execution.
3. **Kubernetes CSI Volume Detachment (`ReadWriteOncePod`)**: In containerized environments, the shared volume is bound with access mode `ReadWriteOncePod`. Before a replacement Pod can mount the volume, the Kubernetes Storage Controller must execute a confirmed `ControllerUnpublishVolume` / `VolumeAttachment` deletion against the old node. The cloud/SAN storage provider detaches the volume at the infrastructure layer, causing any stale I/O from the old node to fail with `ENODEV` or `EIO`.

##### 3. Non-Negotiable Rule: Database Lease is NOT Storage Fencing
> **CRITICAL ARCHITECTURAL RULE**:
> **A successful database lease change or Kubernetes scheduling decision is NOT proof of storage fencing.**
> PostgreSQL leases, advisory locks, and Kubernetes scheduling decisions operate entirely at the control plane layer and cannot prevent a paused or partitioned VM from issuing buffered or scheduled disk writes.

##### 4. Prohibition on Multi-Node Shared-Storage Activation
Future multi-node shared-storage activation remains **strictly prohibited** until target infrastructure passes explicit platform fencing acceptance testing:
- Automated chaos fault injection simulating network partitions and delayed packet delivery.
- Kernel freeze simulation (`kill -STOP` or hypervisor VM freeze) during active I/O.
- Storage-controller rejection verification (confirming `SAM_STAT_RESERVATION_CONFLICT` / `EIO`).
- Confirmed inability of former nodes to issue `linkat` or `unlinkat` through existing open descriptors.

---

#### 9.3.1.3 The Five Orthogonal Coordination Identities

To eliminate semantic confusion between database transactions, process lifecycles, and storage-level ownership, OpenAutomate decouples and defines five distinct identities:

1. **Operation Fencing Token (`fencing_token`)**:
   A strictly monotonic 64-bit integer (`BIGINT`) allocated per `storage_key` in PostgreSQL table `artifact_storage_coordination`. It increments on every operation ($F_{\text{current}} = F_{\text{prev}} + 1$) and is bound to a specific upload lease or reconciliation claim. It survives process and cluster restarts.
2. **Authority Instance Identity (`authority_instance_id`)**:
   A cryptographically random UUID generated by the Storage Authority process at startup. It identifies the ephemeral running process and changes on every restart.
3. **Authority Leadership Epoch ($E_{\text{auth}}$)**:
   A strictly monotonic 64-bit integer (`BIGINT`) maintained in PostgreSQL table `artifact_storage_authority_leadership`. It increments each time cluster leadership is transferred.
4. **Upload Lease / Reconciliation Claim Identity (`lease_id` / `claim_id`)**:
   An ephemeral UUID identifying a specific 10-minute upload lease (`artifact_upload_leases`) or 2-minute reconciliation claim (`artifact_reconciliation_claims`).
5. **Storage-Side Ownership / Fencing State**:
   The actual state enforced by the storage layer or OS supervisor:
   - *In Single-VM*: The host OS supervisor (`systemd`) cgroup process registration and ownership of the UNIX domain socket `/run/openautomate/storage.sock`.
   - *In Multi-VM*: The SCSI-3 PR registered reservation key on the storage controller, the BMC hardware power-on state, or the CSI `VolumeAttachment` status.

> **CRITICAL ARCHITECTURAL DISTINCTION**:
> - A valid PostgreSQL token or lease does **not** automatically fence a stale process at the filesystem layer.
> - A valid leadership epoch does **not** automatically fence a stale process at the filesystem layer.
> - A successful database connectivity check does **not** prove continued ownership of the physical storage resource.
> Fencing at the storage layer is enforced exclusively by the OS supervisor cgroup lifecycle (Single-VM) or storage-controller / BMC hardware isolation (Multi-VM).

---

#### 9.3.1.4 The Mutation-Boundary Guarantees: Why Stale Syscalls Cannot Corrupt Storage

##### 1. Upload Publication Boundary (`linkat` / POSIX Hard-Link):
- **Kernel-Level No-Overwrite Guarantee**:
  In POSIX, `linkat(olddirfd, oldpath, newdirfd, newpath, 0)` possesses an **inherent kernel-enforced no-overwrite guarantee**:
  - If `newpath` already exists, the Linux kernel VFS returns `-1` with `errno = EEXIST` (`FileAlreadyExistsException`).
  - The OS kernel **never overwrites** an existing directory entry during `linkat`.
- **Content-Addressed Immutability**:
  Because storage paths are strictly content-addressed (`executions/{executionId}/{digest}.{ext}`), if a former authority $A_1$ resumes and attempts to link a file to an already-published path, the kernel returns `EEXIST`. The Storage Authority inspects the existing file, verifies its size and SHA-256 match expected values, unlinks the temporary staging file, and converges cleanly. If the digest mismatches, it throws `StorageCorruptionException`.
- **Zero Stale Overwrite**: It is physically impossible for `linkat()` to overwrite an existing artifact.

##### 2. Reconciliation Deletion Boundary (`unlinkat` / POSIX Unlink):
- **Unconditional Syscall Reality**:
  Unlike `linkat()`, POSIX `unlinkat(dirfd, path, 0)` is unconditional: if the file exists, the kernel unlinks it regardless of whether it is an orphan or a newly published file.
- **Enforcement Mechanism**:
  1. *In Single-VM Deployment*: Application containers have zero filesystem access. The reconciler dispatches unlinks to `openautomate-storage-daemon`. Within the daemon, unlinks and uploads for the same key are serialized under an in-process lock. Because systemd reaps old daemon processes with `SIGKILL` and verifies that `cgroup.procs` is empty before starting a replacement, no stale daemon process exists.
  2. *In Multi-VM Deployment*: Stale nodes are fenced prior to leadership takeover via SCSI-3 PR (`PREEMPT_AND_ABORT`) or STONITH BMC power-off. If a stale node resumes, its I/O commands are rejected by the storage controller with `SAM_STAT_RESERVATION_CONFLICT` / `EIO`.
  3. *Tombstone Staging via Atomic Rename*: To provide defense-in-depth, the Storage Authority does not call `unlinkat()` directly on `finalPath`. Instead, it moves the file to an isolated tombstone directory via POSIX `renameat2(finalDirFd, filename, tombstoneDirFd, tombstoneName, RENAME_NOREPLACE)`. If a new upload concurrently published to `finalPath`, the tombstone rename moves only the expected inode, ensuring active artifacts are never unlinked.

---

#### 9.3.1.5 The Twelve Mandatory Dimensions of the Storage Authority:
1. **Ownership Authority**: `ArtifactStorageAuthority` daemon (`openautomate-storage.service`) exclusively mounting the persistent artifact storage root `${OPENAUTOMATE_ARTIFACTS_DIR}/executions/` with `0700` POSIX permissions. It alone possesses write permissions to `executions/`. Control Plane and worker containers possess zero write permissions to final storage and may only write to temporary staging directories (`staging/`).
2. **Per-Storage-Key Lock Identity**: The canonical storage key string `storage_key` (e.g. `executions/{executionId}/{artifactId}.{ext}`).
3. **Lock Acquisition and Release Lifecycle**:
   - Acquisition: Caller calls `storageAuthority.acquireExclusion(storageKey, ownerType, ownerId, duration)` before entering critical storage phase.
   - Token Generation: The authority allocates the monotonic `fencing_token` for `storageKey` ($F_{\text{current}} = F_{\text{prev}} + 1$) in PostgreSQL and returns a leased credential `StorageExclusionLease(storageKey, ownerId, fencingToken, leadershipEpoch, expiresAt)`.
   - Release: Caller explicitly calls `storageAuthority.releaseExclusion(storageKey, fencingToken)` upon transaction commit or rollback, OR the lease expires automatically after `duration` (30 seconds) if not renewed.
4. **Cross-Process and Cross-Node Behavior**:
   - Single-VM: Control Plane connects to host storage daemon via UNIX domain socket `/run/openautomate/storage.sock`.
   - Multi-VM: Nodes connect to cluster singleton storage authority via mutual TLS RPC, governed by infrastructure fencing.
5. **Ownership-Loss Detection**:
   - Local host: `systemd` supervisor watchdog (`Type=notify`, `WatchdogSec=10s`, `WatchdogSignal=SIGTERM`, `TimeoutAbortSec=15s`, `TimeoutStopSec=15s`) detecting missed `sd_notify("WATCHDOG=1")` heartbeats ($T_{\text{ping}} \le 5\text{s}$); process termination via cgroup controller.
   - In PostgreSQL: lease expiration (`expires_at < clock_timestamp()`), epoch displacement ($E_{\text{caller}} < E_{\text{current\_epoch}}$), and monotonic generation displacement ($F_{\text{caller}} < F_{\text{current\_token}}$).
   - Multi-node (future): Storage-level I/O rejection (`Reservation Conflict` / `EIO`) upon SCSI-3 PR preemption or STONITH power cut.
   - Invariant: Database lease expiry or advisory lock expiration is NOT authorization for a replacement process to touch local files.
6. **Fencing-Token Stale-Owner Rejection**: Monotonic 64-bit integer (`fencing_token`). Inside the Storage Authority, every mutation request is checked under lock: if `fencingToken < current_fencing_token[storageKey]`, the request is unconditionally rejected with `StaleFencingTokenException`.
7. **Process Pause and Resume Behavior**:
   - Single-VM: If authority pauses, watchdog trips after `WatchdogSec=10s`. Supervisor initiates watchdog termination with `WatchdogSignal=SIGTERM`, followed by `TimeoutAbortSec=15s` and unconditional `SIGKILL` to the entire cgroup (`KillMode=control-group`, `SendSIGKILL=yes`). Supervisor verifies cgroup is empty (`cgroup.procs` empty / `populated 0`). A replacement cannot start under `Restart=on-failure` until cgroup is empty. If paused process resumes before kill, internal operations fail with `StaleFencingTokenException`. If it resumes after kill, the kernel delivers `SIGKILL` before userspace execution. If cgroup cannot be verified empty (e.g. process stuck in kernel D-state), supervisor halts closed and NO replacement starts; mutations fail closed.
   - Multi-VM (future): Storage controller preemption or BMC power cut ensures paused node cannot issue I/O upon waking.
8. **Database Disconnection and Network Partition Behavior**:
   - If PostgreSQL disconnects, the database transaction rolls back, releasing database locks.
   - Storage Authority requires active PostgreSQL connection to allocate tokens and verify leases; fails closed (`503 Service Unavailable`) if database is unreachable.
9. **Process Crash and Restart Recovery**:
   - Single-VM: Supervisor verifies cgroup empty (`cgroup.procs` 0 PIDs), unlinks stale `/run/openautomate/storage.sock`, and starts replacement under `Restart=on-failure`. Replacement binds socket, generates fresh `authority_instance_id`, reads/updates PostgreSQL fencing state, and resumes serving. If supervisor cannot verify cgroup empty, it halts closed.
   - Database State: Abandoned storage leases expire after 30 seconds. Stale tokens are superseded by $F + 1$ upon recovery.
10. **Lock-Service / Storage-Service Failure Behavior**: Fail-closed. If `ArtifactStorageAuthority` is unreachable or crashes, all upload finalizations and reconciler deletions fail closed immediately. Direct filesystem bypass is strictly prohibited.
11. **Timeout and Bounded Waiting Behavior**: Acquisition wait timeout is bounded at 10 seconds (`StorageExclusionTimeoutException`). Lease duration is 30 seconds, renewable every 10 seconds while data transfer is active.
12. **Recovery of Abandoned Operations**: Abandoned leases expire after 30 seconds. Orphaned staging files left behind in `staging/` are purged by staging cleanup tasks. Abandoned DB claims expire after 2 minutes.

#### Mandatory Fencing Invariant:
> **Storage-Side Fencing Invariant**: A former authority instance or process that has lost leadership, after resuming from an arbitrarily long pause, must be physically and logically unable to execute a filesystem mutation (`linkat` or `unlinkat`) against shared artifact storage.
> 
> Enforced indivisibly by OS supervisor cgroup single-instance lifecycle (`Type=notify`, `WatchdogSec=10s`, `WatchdogSignal=SIGTERM`, `TimeoutAbortSec=15s`, `TimeoutStopSec=15s`, `KillMode=control-group`, `SendSIGKILL=yes`, `Restart=on-failure`, verified empty `cgroup.procs` before replacement launch) in Single-VM, storage-controller SCSI-3 PR / BMC STONITH fencing in Multi-VM, and PostgreSQL durable fencing-token allocation.

---

#### 9.3.2 Schemas: Coordination, Leadership & Upload Leases Tables

PostgreSQL remains authoritative for durable business metadata, authority leadership, upload leases, reconciliation claims, and relational lock ordering.

```sql
CREATE TABLE public.artifact_storage_authority_leadership (
    singleton_id INT PRIMARY KEY DEFAULT 1,
    current_leader_instance_id VARCHAR(64) NOT NULL,
    current_leadership_epoch BIGINT NOT NULL DEFAULT 1,
    lease_expires_at TIMESTAMPTZ NOT NULL,
    last_heartbeat_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    fencing_token_sequence BIGINT NOT NULL DEFAULT 1000,
    CONSTRAINT ck_singleton_row CHECK (singleton_id = 1),
    CONSTRAINT ck_epoch_positive CHECK (current_leadership_epoch > 0)
);

CREATE TABLE public.artifact_storage_coordination (
    storage_key VARCHAR(1024) PRIMARY KEY,
    fencing_generation BIGINT NOT NULL DEFAULT 1,
    active_owner_type VARCHAR(32), -- 'UPLOAD' or 'RECONCILER'
    active_owner_id UUID,
    leadership_epoch BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_fencing_generation_positive CHECK (fencing_generation > 0)
);

CREATE TABLE public.artifact_upload_leases (
    lease_id UUID PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    artifact_id VARCHAR(64) NOT NULL,
    storage_key VARCHAR(1024) NOT NULL,
    sha256_hash VARCHAR(64) NOT NULL,
    worker_id VARCHAR(64) NOT NULL,
    worker_incarnation_id VARCHAR(36) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    last_renewed_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    CONSTRAINT ck_upload_lease_status CHECK (status IN ('ACTIVE', 'COMPLETED', 'ABORTED', 'EXPIRED'))
);

CREATE INDEX idx_upload_leases_reconcile ON public.artifact_upload_leases (storage_key, status, expires_at);
```

#### Canonical Storage Lock Ordering:
All operations accessing a content-addressed storage path acquire locks strictly in this canonical hierarchy:
$$\text{artifact\_storage\_authority\_leadership (Tier S0)} \longrightarrow \text{artifact\_storage\_coordination (Tier S1)} \longrightarrow \text{artifact\_reconciliation\_claims (Tier S2)} \longrightarrow \text{artifact\_upload\_leases (Tier S3)} \longrightarrow \text{execution\_artifacts (Tier S4)}$$

To eliminate race conditions when a storage key is accessed for the first time by concurrent threads, operations execute an atomic upsert followed immediately by row-level locking:
```sql
-- Safe creation and acquisition of per-storage-key exclusive coordination lock
INSERT INTO public.artifact_storage_coordination (storage_key, fencing_generation, leadership_epoch)
VALUES (:storageKey, 1, :currentEpoch)
ON CONFLICT (storage_key) DO UPDATE
SET fencing_generation = artifact_storage_coordination.fencing_generation + 1,
    leadership_epoch = :currentEpoch,
    updated_at = clock_timestamp();

SELECT storage_key, fencing_generation, leadership_epoch FROM public.artifact_storage_coordination
WHERE storage_key = :storageKey
FOR UPDATE;
```

---

#### 9.3.3 Authoritative Control Plane Lease Renewal Protocol

1. **Component Ownership of Lease Renewal**:
   - Because the worker daemon has **zero database credentials and no network route** to PostgreSQL, lease renewal is owned and executed entirely by the Control Plane.
   - Specifically, the worker-facing HTTP streaming connection handler (`ArtifactStreamIngestionController`) instantiates an asynchronous watchdog task (`ArtifactLeaseRenewalWatchdog`) bound to the active HTTP streaming session upon successful HMAC authentication and initial lease registration.
2. **Renewal Interval & Lease Duration**:
   - **Initial Lease Duration ($T_{\text{lease}}$)**: 600 seconds (10 minutes) from `created_at`.
   - **Renewal Interval ($T_{\text{renew}}$)**: 180 seconds (3 minutes).
   - As long as chunked payload bytes are actively being received on the HTTP socket (tracked via an atomic monotonic timestamp `lastStreamByteReceivedAt`), the watchdog triggers a conditional lease extension every 180 seconds.
   - Each renewal extends `expires_at` by an additional 10 minutes (`clock_timestamp() + INTERVAL '10 minutes'`).
3. **Exact Conditional SQL Update for Lease Renewal**:
   ```sql
   UPDATE public.artifact_upload_leases
   SET expires_at = clock_timestamp() + INTERVAL '10 minutes',
       last_renewed_at = clock_timestamp()
   WHERE lease_id = :leaseId
     AND execution_id = :executionId
     AND artifact_id = :artifactId
     AND storage_key = :storageKey
     AND worker_id = :workerId
     AND worker_incarnation_id = :workerIncarnationId
     AND status = 'ACTIVE'
     AND expires_at > clock_timestamp();
   ```
4. **Validation of All Identity Columns**:
   - The query validates all 6 identity columns: `lease_id`, `execution_id`, `artifact_id`, `storage_key`, `worker_id`, and `worker_incarnation_id`.
   - Renewal is strictly permitted only while `status = 'ACTIVE'` and the current lease has not expired (`expires_at > clock_timestamp()`). If the lease was marked `EXPIRED` or `ABORTED`, the update affects 0 rows.
5. **Fencing Behavior on Renewal Failure or Expiry**:
   - If the renewal query affects 0 rows:
     - The watchdog immediately marks the upload context as fenced (`leaseFenced = true`).
     - The streaming controller terminates the HTTP chunked connection immediately.
     - The temporary staging file is deleted: `Files.deleteIfExists(stagingPath)`.
     - The HTTP response returns `410 Gone` (`reason: "UPLOAD_LEASE_EXPIRED_OR_FENCED"`).
     - Publication to `finalPath` and database metadata insertion are strictly aborted.
6. **PostgreSQL Connectivity Loss During Renewal**:
   - If PostgreSQL is temporarily unreachable when a renewal attempt is executed:
     - The watchdog retries renewal with exponential backoff every 3 seconds for up to 30 seconds.
     - If database connectivity cannot be restored and the lease enters its critical 15-second window before expiration (`expires_at - clock_timestamp() <= INTERVAL '15 seconds'`), the watchdog fails closed:
       - Marks `leaseFenced = true`.
       - Closes the HTTP stream.
       - Unlinks the staging file (`Files.deleteIfExists(stagingPath)`).
       - Returns `503 Service Unavailable` (`reason: "DATABASE_UNAVAILABLE_LEASE_RENEWAL_FAILED"`).
     - Under no circumstances does the Control Plane allow an in-flight stream to finalize without active lease protection.

---

#### 9.3.4 The Ten-Stage Upload Publication Protocol

The upload protocol coordinates between the Control Plane ingestion controller, PostgreSQL durable tables, and the `ArtifactStorageAuthority`:

1. **Step 1: Upload Lease Registration (In `TxLeaseReg`)**:
   Upon receiving upload initialization from worker, Control Plane opens transaction `TxLeaseReg`:
   - Locks `artifact_storage_coordination` row for `storage_key` (`SELECT ... FOR UPDATE`).
   - Verifies no active unexpired claim exists in `artifact_reconciliation_claims`.
   - Inserts row into `public.artifact_upload_leases` with `status = 'ACTIVE'`, initial 10-minute expiry.
   - Commits `TxLeaseReg`.
2. **Step 2: Stream Buffering into Immutable Staging & Watchdog Renewal**:
   - Ingestion controller streams chunked bytes into unique staging path:
     $$\text{stagingPath} = \$\{\text{OPENAUTOMATE\_ARTIFACTS\_DIR}\} + \text{"/staging/"} + \text{executionId} + \text{"/"} + \text{uploadNonce} + \text{".tmp"}$$
   - Streaming watchdog (`ArtifactLeaseRenewalWatchdog`) actively renews the lease in PostgreSQL every 3 minutes while bytes arrive.
   - Upon EOF, controller computes SHA-256 digest and verifies `streamedBytes == X-Artifact-Size` and `computedSHA256.equals(X-Artifact-SHA256)`. If mismatch, staging is unlinked and HTTP 400 returned.
   - Staging file is closed and set read-only.
3. **Step 3: Acquisition of Authoritative Per-Storage-Key Storage-Side Exclusion**:
   - Controller requests storage-side exclusion from `ArtifactStorageAuthority`:
     ```java
     StorageExclusionLease storageLease = storageAuthority.acquireExclusion(
         storageKey, OwnerType.UPLOAD, leaseId, Duration.ofSeconds(30)
     );
     long fencingToken = storageLease.getFencingToken();
     ```
   - Storage Authority enforces mutual exclusion on `storage_key`, increments the monotonic fencing token ($F_{\text{current}} = F_{\text{prev}} + 1$), binds the lease to `leaseId`, and returns the active lease.
4. **Step 4: Validation of Current Lease & Identity (Inside `TxUploadFinalize`)**:
   - Controller opens transaction `TxUploadFinalize` in PostgreSQL.
   - Acquires Tier S1 lock: `SELECT storage_key FROM artifact_storage_coordination WHERE storage_key = :storageKey FOR UPDATE`.
   - Validates active lease under lock:
     ```sql
     SELECT 1 FROM public.artifact_upload_leases
     WHERE lease_id = :leaseId
       AND execution_id = :executionId
       AND artifact_id = :artifactId
       AND storage_key = :storageKey
       AND worker_id = :workerId
       AND worker_incarnation_id = :workerIncarnationId
       AND status = 'ACTIVE'
       AND expires_at > clock_timestamp()
     FOR UPDATE;
     ```
   - If 0 rows returned (lease expired or DB dropped), fails closed: rolls back `TxUploadFinalize`, releases storage lease, unlinks `stagingPath`, throws `UploadLeaseExpiredException`, returns `410 Gone`.
5. **Step 5: Validation of No Conflicting Reconciliation Operation**:
   - Queries `artifact_reconciliation_claims` for active unexpired claims on `storage_key`. If active claim exists, aborts with conflict.
6. **Step 6: Fenced Hard-Link Publication via `ArtifactStorageAuthority`**:
   - The application does NOT execute POSIX syscalls directly. Instead, it dispatches the publication request to the Storage Authority (`openautomate-storage-daemon`):
     ```java
     storageAuthority.executeHardLinkPublication(
         storageKey, stagingPath, fencingToken, expectedSha256, expectedSize
     );
     ```
   - Inside the Storage Authority daemon, executed within an uninterrupted critical section:
     - **Identity & Fencing Authorization**: Verifies `fencingToken == current_fencing_token[storageKey]`. If a newer operation arrived or token was displaced, throws `StaleFencingTokenException`!
     - **Storage Ownership Verification**: On single-VM, verifies caller is authenticated Control Plane process on the UNIX socket. On multi-node, verifies SCSI-3 PR or CSI volume attachment is active and unrevoked.
     - **POSIX Atomic Hard-Link (Inherent No-Overwrite Guarantee)**: Executes `Files.createLink(finalPath, stagingPath)` / POSIX `linkat(olddirfd, stagingName, newdirfd, finalName, 0)`. Under POSIX specification, if `finalPath` already exists, the kernel returns `-1` with `errno = EEXIST` (`FileAlreadyExistsException`). The kernel never overwrites an existing file.
     - **Content-Addressed Digest Collision Handling**: Upon `FileAlreadyExistsException`, verifies existing file size and SHA-256 digest match expected digest. If identical, converges cleanly (idempotent deduplication); if digest mismatches, aborts immediately and throws `StorageCorruptionException`.
     - **Staging Cleanup**: Unlinks staging file: `Files.deleteIfExists(stagingPath)`.
     - **Crash Recovery**: If the authority crashes before `linkat()`, staging exists and DB rolls back; next retry creates link. If it crashes after `linkat()` but before Step 7 DB commit, physical file exists; subsequent retries detect identical SHA-256 and converge cleanly, or orphan reconciler cleans it after 6 hours.
7. **Step 7: Database Metadata Insertion & Lease Completion**:
   - Still inside `TxUploadFinalize`:
     ```sql
     -- 1. Insert Metadata (Idempotent deduplication)
     INSERT INTO public.execution_artifacts (
         id, execution_id, artifact_type, filename, storage_key,
         content_type, file_size_bytes, sha256_hash, step_index, created_at
     ) VALUES (
         :artifactId, :executionId, :artifactType, :filename, :storageKey,
         :contentType, :fileSizeBytes, :sha256Hash, :stepIndex, clock_timestamp()
     )
     ON CONFLICT (execution_id, filename, sha256_hash) DO NOTHING
     RETURNING id;

     -- 2. Complete Lease Atomically
     UPDATE public.artifact_upload_leases
     SET status = 'COMPLETED',
         completed_at = clock_timestamp()
     WHERE lease_id = :leaseId AND status = 'ACTIVE';
     ```
   - Commit `TxUploadFinalize`, releasing PostgreSQL Tier S1 lock.
8. **Step 8: Safe Release of Storage-Side Ownership**:
   - Controller notifies Storage Authority: `storageAuthority.releaseExclusion(storageKey, fencingToken)`.
   - Returns HTTP 201 Created (or 200 OK on deduplication) to worker daemon.
9. **Step 9: Recovery When Database Commit Fails After Physical Publication**:
   - If PostgreSQL commit throws an exception in Step 7:
     - Roll back `TxUploadFinalize`.
     - Release storage-side exclusion: `storageAuthority.releaseExclusion(storageKey, fencingToken)`.
     - Mark lease `status = 'ABORTED'` in a new connection if available.
     - **CRITICAL DIRECTIVE**: The application and Storage Authority **MUST NEVER call `Files.delete(finalPath)`** in this exception path!
     - Another concurrent upload or previous transaction may already be referencing `finalPath`. Deleting `finalPath` would corrupt active committed data!
     - The physical file remains on disk as an unreferenced orphan and will be cleaned up safely by the reconciler only after the 6-hour grace period has lapsed.
10. **Step 10: Recovery When Storage Ownership Is Lost or Storage Authority Becomes Unavailable**:
    - If `storageAuthority.acquireExclusion` times out or throws `StorageAuthorityUnavailableException`: Fail closed; rollback PostgreSQL; delete `stagingPath`; return HTTP 503.
    - If Storage Authority rejects publication with `StaleFencingTokenException` or `StorageLeaseExpiredException`: The application fails closed immediately; rolls back `TxUploadFinalize`; deletes `stagingPath`; returns HTTP 410 / 503. The worker daemon retries cleanly.

### 9.4 Race-Free Authoritative Background Orphan Reconciliation Protocol with Storage-Side Fencing

#### Schema: `artifact_reconciliation_claims` Table
```sql
CREATE TABLE public.artifact_reconciliation_claims (
    storage_key VARCHAR(1024) PRIMARY KEY,
    claim_id UUID NOT NULL,
    reconciler_node_id VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'CLAIMED',
    claimed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    expires_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    CONSTRAINT ck_reconciliation_claim_status CHECK (status IN ('CLAIMED', 'COMPLETED', 'ABORTED'))
);

CREATE INDEX idx_reconciliation_claims_active ON public.artifact_reconciliation_claims (storage_key, status, expires_at);
```

#### 9.4.1 The Twelve-Stage Reconciliation Protocol

The background reconciler (`ArtifactStorageReconciliationTask`) runs periodically (every 6 hours) to reclaim disk space occupied by orphaned files. It coordinates between candidate discovery, storage-side exclusion with monotonic fencing tokens, and PostgreSQL transactional claims:

1. **Step 1: Candidate Discovery & Grace-Period Evaluation**:
   The reconciler scans candidate files in `${OPENAUTOMATE_ARTIFACTS_DIR}/executions/` and filters strictly for files whose last-modified timestamp exceeds the 6-hour grace period:
   $$\text{candidateAge} = \text{now} - \text{file.lastModified} > 6\text{ hours}$$
2. **Step 2: Acquisition of Authoritative Per-Storage-Key Storage-Side Exclusion**:
   Before modifying database state or touching files, the reconciler requests storage-side exclusion from the `ArtifactStorageAuthority`:
   ```java
   StorageExclusionLease storageLease = storageAuthority.acquireExclusion(
       storageKey, OwnerType.RECONCILER, claimId, Duration.ofSeconds(30)
   );
   long fencingToken = storageLease.getFencingToken();
   ```
   The Storage Authority serializes requests on `storage_key`, increments the monotonic `fencing_token` ($F_{\text{current}} = F_{\text{prev}} + 1$), and issues a 30-second lease bound to `claimId`.
3. **Step 3: Durable Reconciliation Claim Registration (Inside `TxReconcile`)**:
   The reconciler opens transaction `TxReconcile` in PostgreSQL:
   - Acquires Tier S1 lock: `SELECT storage_key FROM artifact_storage_coordination WHERE storage_key = :storageKey FOR UPDATE;`
   - Upserts intent claim (Tier S2):
     ```sql
     INSERT INTO public.artifact_reconciliation_claims (
         storage_key, claim_id, reconciler_node_id, status, claimed_at, expires_at
     ) VALUES (
         :storageKey, :claimId, :nodeId, 'CLAIMED', clock_timestamp(), clock_timestamp() + INTERVAL '2 minutes'
     )
     ON CONFLICT (storage_key) DO UPDATE
     SET claim_id = EXCLUDED.claim_id,
         reconciler_node_id = EXCLUDED.reconciler_node_id,
         status = 'CLAIMED',
         claimed_at = clock_timestamp(),
         expires_at = clock_timestamp() + INTERVAL '2 minutes',
         completed_at = NULL
     WHERE artifact_reconciliation_claims.status IN ('ABORTED', 'COMPLETED')
        OR artifact_reconciliation_claims.expires_at < clock_timestamp()
     RETURNING claim_id;
     ```
     If 0 rows returned, another active reconciler claimed this file; roll back `TxReconcile`, release storage exclusion, and skip.
4. **Step 4: Revalidation of Committed Artifact Metadata (Tier S4)**:
   ```sql
   SELECT 1 FROM public.execution_artifacts WHERE storage_key = :storageKey LIMIT 1;
   ```
   If a row is returned, the file is committed! The reconciler aborts its claim (`UPDATE artifact_reconciliation_claims SET status = 'ABORTED'`), commits `TxReconcile`, releases storage exclusion via `storageAuthority.releaseExclusion(storageKey, fencingToken)`, and skips the file.
5. **Step 5: Revalidation of Active Upload Leases (Tier S3)**:
   ```sql
   SELECT 1 FROM public.artifact_upload_leases
   WHERE storage_key = :storageKey
     AND status = 'ACTIVE'
     AND expires_at > clock_timestamp()
   LIMIT 1;
   ```
   If an active unexpired upload lease exists, upload or renewal is underway. The reconciler aborts its claim (`status = 'ABORTED'`), commits `TxReconcile`, releases storage exclusion, and skips the file. Expired leases (`expires_at <= clock_timestamp()`) are transitioned to `status = 'EXPIRED'`.
6. **Step 6: Fenced Physical Unlink via `ArtifactStorageAuthority`**:
   The reconciler process **never calls `Files.deleteIfExists` directly**. It dispatches the deletion request to the `ArtifactStorageAuthority` (`openautomate-storage-daemon`):
   ```java
   storageAuthority.executeUnlink(storageKey, fencingToken);
   ```
   Inside the Storage Authority daemon, executed within an uninterrupted critical section:
   - **Identity & Fencing Authorization**: Verifies `fencingToken == current_fencing_token[storageKey]`. If a newer operation arrived or token was displaced, throws `StaleFencingTokenException`!
   - **Storage Ownership Verification**: On single-VM, verifies caller is authenticated Control Plane process on the UNIX socket. On multi-node, verifies SCSI-3 PR or CSI volume attachment is active and unrevoked.
   - **Atomic Move to Tombstone**: To prevent deleting newly uploaded files in the presence of concurrent uploads, the Storage Authority atomically renames the file to an isolated tombstone directory before unlinking:
     `renameat2(finalDirFd, filename, tombstoneDirFd, tombstoneName, RENAME_NOREPLACE)`
   - **POSIX Unlink**: Unlinks the tombstone file: `Files.deleteIfExists(tombstonePath)`.
   - **Crash Recovery**: If the authority crashes before moving/unlinking, the file remains on disk and DB rolls back; next sweep re-evaluates the file. If it crashes after unlink but before Step 7 DB commit, physical file is already gone; subsequent sweeps detect `Files.exists == false` and skip cleanly.
7. **Step 7: Durable Completion Recording (Inside `TxReconcile`)**:
   Still inside `TxReconcile`:
   ```sql
   UPDATE public.artifact_reconciliation_claims
   SET status = 'COMPLETED',
       completed_at = clock_timestamp()
   WHERE claim_id = :claimId AND status = 'CLAIMED';
   ```
   Commit `TxReconcile`, releasing the PostgreSQL Tier S1 row lock on `artifact_storage_coordination`.
8. **Step 8: Safe Release of Storage-Side Ownership**:
   Reconciler calls `storageAuthority.releaseExclusion(storageKey, fencingToken)`.

#### 9.4.2 Deterministic Restart and Failover Recovery Protocols

##### 1. Authoritative Failure-Case Invariant Proofs (Proofs 1 through 8)

To eliminate any ambiguity regarding single-VM supervision and multi-node fencing, the eight mandatory failure scenarios are proven below with their formal execution ordering and safety invariants:

| # | Failure Scenario | Required Outcome | Formal Ordering & Invariant Proof |
| :-: | :--- | :--- | :--- |
| **1** | **Authority process pauses indefinitely** | No replacement mutation authority until old cgroup is empty | 1. Authority $A_1$ pauses indefinitely (JVM STW freeze, OS paging stall).<br/>2. $A_1$ stops sending `sd_notify("WATCHDOG=1")`.<br/>3. `systemd` watchdog timer exceeds `WatchdogSec=10s`.<br/>4. `systemd` initiates watchdog termination: sends `WatchdogSignal=SIGTERM` to cgroup (`KillMode=control-group`), starts `TimeoutAbortSec=15s`.<br/>5. $A_1$ cannot process `SIGTERM`; `TimeoutAbortSec` expires.<br/>6. `systemd` delivers uncatchable `SIGKILL` to the entire service cgroup (`SendSIGKILL=yes`).<br/>7. `systemd` reads `/sys/fs/cgroup/system.slice/openautomate-storage.service/cgroup.procs` and verifies 0 PIDs remain (`cgroup.events` reports `populated 0`).<br/>8. Only after verified emptiness does replacement $A_2$ launch under `Restart=on-failure`.<br/>*Invariant*: No replacement mutation authority starts until the old cgroup is verified empty. |
| **2** | **Watchdog detects a missed heartbeat** | Supervisor terminates old service and verifies cgroup termination | 1. Daemon watchdog thread fails to ping within $T_{\text{ping}} \le 5\text{s}$.<br/>2. `systemd` detects no heartbeat within `WatchdogSec=10s`.<br/>3. `systemd` marks unit failed and initiates service termination.<br/>4. `systemd` delivers `WatchdogSignal=SIGTERM` to the cgroup, followed by `SIGKILL` if `TimeoutAbortSec=15s` expires (`KillMode=control-group`, `SendSIGKILL=yes`).<br/>5. `systemd` confirms cgroup is completely empty before starting replacement under `Restart=on-failure`.<br/>*Invariant*: Missed heartbeat unconditionally triggers supervisor termination and cgroup verification before restart. |
| **3** | **SIGTERM does not terminate the process** | SIGKILL is applied to the service cgroup | 1. `systemd` issues `SIGTERM` to the service cgroup (via `WatchdogSignal=SIGTERM` or ordinary stop).<br/>2. Process ignores signal, is frozen, or blocks in shutdown hook.<br/>3. The termination countdown (`TimeoutAbortSec=15s` for watchdog aborts, or `TimeoutStopSec=15s` for ordinary stops) expires.<br/>4. `systemd` delivers uncatchable `SIGKILL` to all processes in the cgroup (`KillMode=control-group`, `SendSIGKILL=yes`).<br/>5. Linux kernel forcefully terminates all threads before returning from kernel space.<br/>6. Supervisor verifies `cgroup.procs` has 0 PIDs.<br/>*Invariant*: Unresponsive processes are guaranteed to be reaped via cgroup-wide SIGKILL. |
| **4** | **Old process cannot be conclusively terminated** | Fail closed; no replacement authority | 1. Process thread is wedged in uninterruptible sleep (kernel D-state, e.g. dead NFS RPC or kernel deadlock).<br/>2. `systemd` sends `SIGTERM`, waits `TimeoutAbortSec=15s` (or `TimeoutStopSec=15s`), sends `SIGKILL` (`KillMode=control-group`, `SendSIGKILL=yes`).<br/>3. In D-state, the kernel cannot deliver signals until the sleeping syscall returns.<br/>4. `systemd` reads `cgroup.procs` and finds PID(s) still present.<br/>5. **FAIL CLOSED**: `systemd` halts restart; NO replacement process is spawned under `Restart=on-failure`; socket remains unlinked; mutations remain unavailable.<br/>*Invariant*: Consistency takes absolute priority over availability. No takeover occurs while ownership is uncertain. |
| **5** | **Host or hypervisor becomes unresponsive** | No speculative takeover while old ownership is uncertain | 1. Host OS freezes completely or hypervisor deschedules the VM.<br/>2. Local watchdog and supervisor are suspended along with the guest.<br/>3. Single-VM: Control plane and workers fail closed on socket connection timeout.<br/>4. Clustered (future): PostgreSQL lease expires; however, without confirmed storage-level fencing (SCSI-3 PR preemption or STONITH power-off), successor is strictly prohibited from assuming authority.<br/>*Invariant*: Lease expiration alone is never authorization for speculative takeover. |
| **6** | **Authority crashes and systemd confirms cgroup empty** | Replacement may start and establish a new valid identity/generation | 1. Authority process crashes abruptly (e.g. fatal signal, OOM killer).<br/>2. `systemd` receives process exit notification via kernel cgroup controller.<br/>3. `systemd` inspects `cgroup.procs` and confirms 0 PIDs remain.<br/>4. `systemd` unlinks stale `/run/openautomate/storage.sock`.<br/>5. `systemd` launches replacement authority process (`ExecStart`).<br/>6. Replacement binds socket, generates fresh `authority_instance_id`, reads/increments PostgreSQL fencing token, sends `READY=1`, and resumes serving.<br/>*Invariant*: A clean, verified restart allows the replacement to safely establish a new valid identity and resume operations. |
| **7** | **Future SCSI reservation is preempted** | Old initiator must be unable to mutate through the actual storage path | 1. In future clustered deployment, Node 1 holds reservation key $K_1$.<br/>2. Node 2 acquires leadership and issues SCSI-3 PR `PREEMPT_AND_ABORT` targeting $K_1$.<br/>3. Storage controller forcibly invalidates $K_1$ and aborts all pending I/O queues for Node 1.<br/>4. Node 1 wakes up and attempts `linkat()` or `unlinkat()` through open descriptors.<br/>5. Storage controller rejects block command with `SAM_STAT_RESERVATION_CONFLICT` (0x18).<br/>6. Kernel block driver translates to `EIO`; POSIX syscall returns -1 with `errno = EIO`.<br/>*Invariant*: Preempted initiator is physically unable to mutate shared storage blocks. |
| **8** | **Future node fencing/detachment is incomplete** | No successor is permitted to mutate shared storage | 1. In future clustered deployment, Node 1 becomes unresponsive.<br/>2. Successor Node 2 initiates fencing via BMC/IPMI STONITH or CSI detachment.<br/>3. Fencing agent times out or fails (BMC unreachable, IPMI network down).<br/>4. Node 2 receives fencing failure or timeout.<br/>5. **FAIL CLOSED**: Node 2 halts failover immediately; does NOT mount storage, does NOT start authority daemon.<br/>*Invariant*: Incomplete infrastructure fencing strictly halts failover to prevent split-brain corruption. |

---

##### 2. End-to-End Operational Recovery Protocols (Scenarios A through H)

To satisfy strict distributed durability invariants, `ArtifactStorageAuthority` and the Control Plane handle failure, restart, and recovery across the eight authoritative scenarios:

- **Scenario A — Former authority resumes after arbitrary pause**:
  - *Durable State Before Failure*: Authority $A_1$ holds leadership at epoch $E_1$, obtains fencing token $F_1$, and begins a mutation. $A_1$ suffers an indefinite pause (e.g. JVM stop-the-world GC freeze, OS kernel paging stall, or hypervisor CPU starvation). Authority $A_2$ acquires leadership at epoch $E_2 > E_1$.
  - *State After Recovery*: $A_1$ resumes from its pause and attempts to execute its pending filesystem syscall (`linkat` or `unlinkat`).
  - *Authorized Component*: Authority $A_2$ exclusively.
  - *Enforcement Mechanism*:
    1. *In Single-VM Deployment*: $A_1$ and $A_2$ run on the same host under `systemd` supervisor management (`openautomate-storage.service`). The supervisor enforces `Type=notify`, `WatchdogSec=10s`, `WatchdogSignal=SIGTERM`, `TimeoutAbortSec=15s`, `TimeoutStopSec=15s`, `KillMode=control-group`, `SendSIGKILL=yes`, and `Restart=on-failure`. When watchdog heartbeat expires, `systemd` issues `WatchdogSignal=SIGTERM` and arms `TimeoutAbortSec=15s`. If unresponsive, `systemd` sends `SIGKILL` to $A_1$'s cgroup and verifies `/sys/fs/cgroup/.../cgroup.procs` is completely empty before launching $A_2$. When $A_1$'s paused thread is scheduled by the kernel, the pending uncatchable `SIGKILL` terminates the process immediately before it returns to userspace. If $A_1$ was an in-process thread within the daemon, in-memory critical section validation rejects the stale operation.
    2. *In Multi-VM Clustered Deployment*: $A_2$ is prohibited from acquiring storage authority until the cluster manager executes storage-level fencing against $A_1$:
       - Under SCSI-3 Persistent Reservations: $A_2$ executes `PREEMPT_AND_ABORT` targeting $A_1$'s reservation key. The storage controller invalidates $A_1$'s reservation. When $A_1$ resumes, the kernel block layer receives `SAM_STAT_RESERVATION_CONFLICT` (0x18), and the syscall fails immediately with `EIO`.
       - Under STONITH: $A_2$ cuts power to $A_1$ via BMC/IPMI and waits for positive confirmation. $A_1$ is powered off and never resumes.
    3. *Result*: Neither `linkat()` nor `unlinkat()` is executed successfully by $A_1$.
  - *Consistency Restoration*: Storage remains 100% consistent under the sole authority of $A_2$.

- **Scenario B — Old authority loses database connectivity**:
  - *Durable State Before Failure*: Authority $A_1$ is executing with valid filesystem access, but loses its network route to the PostgreSQL coordination database. Authority $A_2$ attempts leadership acquisition.
  - *State After Recovery*: $A_1$ remains alive with open filesystem descriptors, but is disconnected from PostgreSQL.
  - *Authorized Component*: Authority $A_2$ exclusively upon confirmed fencing.
  - *Enforcement Mechanism*:
    1. *Database Connection Coupling*: The Storage Authority requires an active PostgreSQL connection to allocate fencing tokens and verify leases. When PostgreSQL becomes unreachable, all pending in-flight transactions roll back.
    2. *Fail-Closed In-Flight Revocation*: The Storage Authority immediately fails closed, revokes local cached leases, throws `DurableFencingStateUnavailableException`, and returns HTTP 503 for all mutation requests.
    3. *Multi-Node Fencing*: $A_2$ cannot assume leadership until $A_1$'s 10-second lease expires in PostgreSQL AND $A_1$ is fenced at the storage layer via SCSI-3 PR or STONITH. Once fenced, any disk I/O from $A_1$ is rejected by the storage controller.
  - *Consistency Restoration*: Uncoordinated mutations are blocked; storage remains uncorrupted.

- **Scenario C — Authority crash after hard-link publication**:
  - *Durable State Before Failure*: `Files.createLink(finalPath, stagingPath)` / POSIX `linkat()` succeeded on disk. The physical file exists at `finalPath`. Database transaction `TxUploadFinalize` did not commit. Staging file may still exist.
  - *State After Recovery*: Physical file exists at `finalPath`. PostgreSQL has no row in `execution_artifacts`. The lease in `artifact_upload_leases` remains `ACTIVE` until expiry.
  - *Authorized Component*: Active Storage Authority leader at epoch $E_2$.
  - *Resolution Action*: The client catches a connection timeout and retries the upload stream. Ingestion streams bytes to a new temporary staging file, allocates token $G_2 > G_1$, and calls `executeHardLinkPublication`. POSIX `linkat()` returns `EEXIST` (`FileAlreadyExistsException`). The Storage Authority reads `finalPath`, verifies its size and SHA-256 match expected values, converges cleanly (idempotent deduplication), unlinks the new staging file, and commits metadata to `execution_artifacts` (`ON CONFLICT DO NOTHING`).
  - *Consistency Restoration*: Staging residue is cleaned up; metadata is durably committed; zero data loss.

- **Scenario D — Authority crash after physical unlink**:
  - *Durable State Before Failure*: The physical orphan file was unlinked from disk by the Storage Authority (Step 6). Database transaction `TxReconcile` did not commit (reconciler or DB crashed). Claim remains in `CLAIMED` status in `artifact_reconciliation_claims`.
  - *State After Recovery*: The physical file is absent from disk. PostgreSQL shows claim `CLAIMED`.
  - *Authorized Component*: Next scheduled run of `ArtifactReconciliationTask`.
  - *Resolution Action*:
    1. The claim expires automatically after 2 minutes (`expires_at < clock_timestamp()`).
    2. The next reconciler execution acquires the row lock on `artifact_storage_coordination`.
    3. The reconciler checks whether the physical file exists on disk via the Storage Authority.
    4. The Storage Authority reports `Files.exists(finalPath) == false`.
    5. The reconciler marks the expired claim as `COMPLETED` and commits `TxReconcile`.
  - *Consistency Restoration*: Phantom deletion is resolved; database metadata matches filesystem reality.

- **Scenario E — Split-brain or network partition**:
  - *Durable State Before Failure*: A network partition separates the cluster into two segments. Authority $A_1$ is isolated on the minority side; Authority $A_2$ is elected on the majority side.
  - *State After Recovery*: Both authorities attempt to process artifact operations.
  - *Authorized Component*: Authority $A_2$ exclusively.
  - *Enforcement Mechanism*:
    1. *Relational Leader Election*: PostgreSQL singleton advisory lock and `artifact_storage_authority_leadership` row can only be held by ONE node. $A_1$'s lease expires and cannot be renewed.
    2. *Storage-Level Preemption*: $A_2$ executes SCSI-3 PR `PREEMPT_AND_ABORT` or triggers STONITH power fencing against $A_1$.
    3. *Hardware Rejection*: The storage controller revokes $A_1$'s access before granting write access to $A_2$. If $A_1$ attempts any write or unlink, the storage controller rejects the command with `Reservation Conflict` / `EIO`.
  - *Consistency Restoration*: Conflicting mutations from both authorities are physically impossible at the storage controller layer.

- **Scenario F — Storage fencing mechanism unavailable**:
  - *Durable State Before Failure*: The infrastructure fencing mechanism (e.g. BMC IPMI network unreachable, or SCSI controller unresponsive) cannot confirm revocation or power-off of the former writer.
  - *State After Recovery*: Former writer state is unconfirmed.
  - *Authorized Component*: None. All mutations fail closed.
  - *Resolution Action*:
    1. *Strict Fail-Closed Rule*: If storage-level fencing cannot be confirmed, failover **HALTS IMMEDIATELY**.
    2. *Mutation Prohibition*: The replacement authority $A_2$ is strictly prohibited from mounting shared storage or processing mutation requests.
    3. *Operator Alert*: $A_2$ logs a critical security alert (`CRITICAL_FENCING_FAILURE_STORAGE_MUTATIONS_HALTED`) and returns HTTP `503 Service Unavailable`.
    4. *Manual Intervention*: Requires explicit operator intervention to verify former node shutdown before manual fence override is permitted.
  - *Consistency Restoration*: Zero unverified failover; absolute prevention of split-brain corruption.

- **Scenario G — Former authority resumes after infrastructure-level failover**:
  - *Durable State Before Failure*: Node 1 was paused or network-isolated. Node 2 became storage owner following successful storage-level fencing. Node 1 resumes with previously open file and directory descriptors (`dirfd`).
  - *State After Recovery*: Node 1 attempts to issue `linkat()` or `unlinkat()` through existing open file descriptors.
  - *Authorized Component*: Node 2 exclusively.
  - *Proof that Old Node Cannot Mutate*:
    - Open directory descriptors point to a block device or filesystem whose reservation was preempted or whose volume was detached.
    - Under SCSI-3 PR: The SCSI controller aborted all reservations for Node 1. The Linux block layer receives `SAM_STAT_RESERVATION_CONFLICT` and returns `EIO` (Input/output error) for any write/unlink syscall.
    - Under CSI Volume Detachment: The volume was detached from VM 1 at the hypervisor/cloud controller; existing file descriptors point to a disconnected mount returning `ENODEV` or `EIO`.
    - Under STONITH: Node 1 was powered off; it cannot resume with open descriptors because its entire OS and memory were terminated.
  - *Result*: Syscalls from former descriptors fail immediately with `EIO` / `ENODEV`. Zero mutation occurs.

- **Scenario H — Upload publication races with reconciliation deletion**:
  - *Durable State Before Failure*: An orphaned file exists on disk from an aborted run hours ago. A new upload for the same content-addressed key arrives just as the background reconciler initiates orphan cleanup.
  - *State After Recovery*: Both operations target the exact same `storage_key`.
  - *Serialization & Fencing Proof*:
    - Both operations must acquire the per-storage-key coordination row lock in PostgreSQL: `SELECT ... FROM artifact_storage_coordination WHERE storage_key = :storageKey FOR UPDATE`.
    - If Reconciler locks first: Upload blocks. Reconciler verifies active upload lease in `artifact_upload_leases`; detects active lease, aborts claim (`status = 'ABORTED'`), commits, and releases lock. If true orphan, moves to tombstone via `renameat2(RENAME_NOREPLACE)`, unlinks tombstone, commits `COMPLETED`. Upload unblocks, finds clean path, links new file via `linkat()`, commits metadata.
    - If Upload locks first: Reconciler blocks. Upload links new file via `linkat()`, commits metadata to `execution_artifacts`, commits, and releases lock. Reconciler unblocks, reads `execution_artifacts`, detects committed metadata row, marks claim `ABORTED`, releases lock, and never calls `unlinkat()`.
    - Furthermore, if a stale reconciler thread was paused and resumes with an obsolete token, `ArtifactStorageAuthority` rejects the deletion request with `StaleFencingTokenException`. Stale reconciler can never delete a newly published artifact.

---

#### 9.4.3 Sequence Diagram: Fenced Storage & Database Lifecycle

```mermaid
sequenceDiagram
    autonumber
    participant Worker as Worker Daemon
    participant Endpoint as Artifact Ingestion Endpoint (TxUploadFinalize)
    participant Watchdog as ArtifactLeaseRenewalWatchdog
    participant Coord as artifact_storage_coordination (Tier S1)
    participant PG as PostgreSQL 18 Primary
    participant Daemon as openautomate-storage-daemon (UNIX Socket / IPC)
    participant Disk as Persistent Storage Root (executions/)
    participant Reconciler as ArtifactStorageReconciliationTask (TxReconcile)

    Worker->>Endpoint: POST /api/v1/grid/artifacts/stream
    Endpoint->>Endpoint: 1. Stream bytes to staging/*.tmp & verify digest
    Endpoint->>Coord: 2. Acquire lock: SELECT ... FROM artifact_storage_coordination FOR UPDATE
    Endpoint->>PG: INSERT INTO artifact_upload_leases (status='ACTIVE', expires_at=now()+10m)
    Endpoint->>Coord: Commit TxLeaseReg (Release Lock)
    Endpoint->>Watchdog: Spawn renewal watchdog (Interval: 180s)

    loop Active Chunk Streaming
        Watchdog->>PG: UPDATE artifact_upload_leases SET expires_at=now()+10m, last_renewed_at=now()<br/>WHERE lease_id=:leaseId AND status='ACTIVE' AND expires_at>now()
    end

    Note over Endpoint,Disk: --- UPLOAD FINALIZATION WINDOW ---
    Endpoint->>Daemon: 3. acquireExclusion(storageKey, UPLOAD, leaseId, 30s) -> fencingToken=G_up
    Endpoint->>Coord: 4. Begin TxUploadFinalize: SELECT ... FOR UPDATE on artifact_storage_coordination
    Endpoint->>PG: Verify no active claim in artifact_reconciliation_claims
    Endpoint->>PG: Pre-publication fencing check: SELECT ... FROM artifact_upload_leases FOR UPDATE
    Endpoint->>Daemon: 5. executeHardLinkPublication(storageKey, stagingPath, G_up, sha256, size)
    Daemon->>Daemon: Validate caller identity, active lease & fencingToken==current_token
    Daemon->>Disk: linkat(staging, final) -> Kernel returns 0 (or EEXIST on duplicate)
    Daemon->>Disk: unlink(staging)
    Endpoint->>PG: 6. INSERT INTO execution_artifacts (...) ON CONFLICT DO NOTHING;<br/>UPDATE artifact_upload_leases SET status='COMPLETED';
    Endpoint->>Coord: Commit TxUploadFinalize (Release PostgreSQL Lock)
    Endpoint->>Daemon: 7. releaseExclusion(storageKey, G_up)
    Endpoint-->>Worker: 201 Created / 200 OK

    Note over Reconciler,Disk: --- RECONCILER DELETION WINDOW ---
    Reconciler->>Disk: Scan executions/ for candidate orphan (Age > 6h)
    Reconciler->>Daemon: 1. acquireExclusion(storageKey, RECONCILER, claimId, 30s) -> fencingToken=G_rec
    Reconciler->>Coord: 2. Begin TxReconcile: SELECT ... FOR UPDATE on artifact_storage_coordination
    Reconciler->>PG: INSERT INTO artifact_reconciliation_claims (status='CLAIMED', expires_at=now()+2m)
    Reconciler->>PG: Check: Committed in execution_artifacts OR Active in artifact_upload_leases?
    alt Committed Metadata or Active Lease Detected
        Reconciler->>PG: UPDATE artifact_reconciliation_claims SET status='ABORTED'
        Reconciler->>Coord: Commit TxReconcile (Release Lock - Skip Deletion)
        Reconciler->>Daemon: releaseExclusion(storageKey, G_rec)
    else Unreferenced & No Active Lease
        Reconciler->>Daemon: 3. executeUnlink(storageKey, G_rec)
        Daemon->>Daemon: Validate caller identity, active claim & fencingToken==current_token
        Daemon->>Disk: renameat2(final, tombstone, RENAME_NOREPLACE)
        Daemon->>Disk: unlink(tombstone)
        Reconciler->>PG: 4. UPDATE artifact_reconciliation_claims SET status='COMPLETED'
        Reconciler->>Coord: Commit TxReconcile (Release PostgreSQL Lock)
        Reconciler->>Daemon: 5. releaseExclusion(storageKey, G_rec)
    end
```

---

#### 9.4.4 Mathematical Interleaving Proofs & Mandatory Failure Timelines (Scenarios A through H)

Let $S$ denote an arbitrary content-addressed storage key on the persistent filesystem.
Let $T_{\text{reconcile}}$ denote the reconciliation execution and $T_{\text{upload}}$ denote the upload execution.
All physical mutations are governed exclusively by `ArtifactStorageAuthority` under leadership epoch $E_{\text{auth}} \in \mathbb{N}$ with monotonic fencing generation $G_S \in \mathbb{N}$ and leased ownership duration $T_{\text{lease}} = 30\text{s}$.

| Scenario | Required Invariant Proof | Formal Mathematical Guarantee |
| :--- | :--- | :--- |
| **Scenario A: Former authority resumes after arbitrary pause** | Stale authority cannot execute `linkat` or `unlinkat` | In Single-VM: supervisor terminates old cgroup with `SIGKILL` before successor binds socket. In Multi-VM: storage controller preempts reservation via SCSI-3 PR; any I/O returns `EIO`. Zero stale mutation. |
| **Scenario B: Old authority loses database connectivity** | Disconnected authority fails closed | Without active PostgreSQL connection, authority cannot allocate fencing tokens or verify leases; fails closed with HTTP 503. Local leases expire after 30s. |
| **Scenario C: Crash after hard-link publication** | Retried upload converges idempotently without data loss | POSIX `linkat` returns `EEXIST`. Authority verifies identical SHA-256 digest, completes DB metadata insert (`ON CONFLICT DO NOTHING`), unlinks temporary staging file. Zero corruption. |
| **Scenario D: Crash after physical unlink** | Subsequent reconciliation converges cleanly | Physical file absent from disk. Database claim expires after 2m. Next sweep skips absent file (`Files.exists == false`). Expired claim overwritten. |
| **Scenario E: Split-brain or network partition** | Partitioned authority cannot issue conflicting mutations | PostgreSQL advisory lock held by single primary leader. Non-leader loses lease; storage-level fencing (SCSI-3 PR or STONITH) revokes storage access. Disk controller rejects partitioned commands. |
| **Scenario F: Storage fencing mechanism unavailable** | Failover halts closed without unverified takeover | If power-off (STONITH) or SCSI preemption cannot be confirmed, replacement node halts failover immediately. Storage mutations remain locked. |
| **Scenario G: Resumed node after infrastructure failover** | Open descriptors invalidated by controller | Storage controller aborted reservations or detached CSI volume; existing descriptors return `EIO` / `ENODEV`. Syscalls fail immediately. |
| **Scenario H: Upload publication races with reconciler deletion** | Conflicting operations strictly serialized | Serialized by PostgreSQL Tier S1 row lock and daemon critical section. If upload wins, reconciler detects metadata and aborts. If reconciler wins, upload waits, links into clean path. |

---

#### Timeline A: Scenario A — Former Authority Resumes After Arbitrary Pause

```
Time   Authority Leader A1 (Epoch E1=10)      systemd Supervisor (Host OS)         PostgreSQL Primary                   Successor Leader A2 (Epoch E2=11)
----   ---------------------------------      ----------------------------         ------------------                   ---------------------------------
t0     Holds authority at Epoch E1=10.        Monitors unit via WatchdogSec=10s.   Advisory lock held by A1.
t1     Receives mutation request for key K.   Healthy sd_notify("WATCHDOG=1").
t2     *** LEADER A1 PAUSES (STALL) ***
       (JVM GC freeze / kernel paging stall)
t3     [A1 Frozen]                            *** WATCHDOG TIMEOUT TRIPPED! ***
(t2+10s)                                      No sd_notify for > 10s (WatchdogSec).
                                              systemd initiates watchdog abort:
                                              - Sends WatchdogSignal=SIGTERM to cgroup!
                                              - Starts TimeoutAbortSec=15s countdown!
t4     [A1 Frozen: cannot process SIGTERM]    *** TIMEOUTABORTSEC EXPIRES! ***
(t2+25s)                                      systemd delivers SIGKILL to cgroup
                                              (KillMode=control-group, SendSIGKILL=yes)!
t5     [A1 Processes Forcefully Terminated]   systemd reads cgroup.procs:
(t2+26s)                                      - Verified 0 PIDs remain!
                                              - cgroup.events reports populated 0!
                                              systemd unlinks stale socket:
                                              /run/openautomate/storage.sock!
t6     [Clean State Confirmed]                systemd launches replacement daemon  Lease expires. Advisory lock -> A2.
(t2+27s)                                      via ExecStart!                       Epoch updated: E2=11 committed!
t7                                                                                                                      A2 binds storage.sock!
(t2+28s)                                                                                                                Generates fresh authority_instance_id!
                                                                                                                        Allocates monotonic token sequence!
                                                                                                                        Sends sd_notify("READY=1")!
                                                                                                                        Processes valid mutation on key K!
t8     *** HYPOTHETICAL A1 THREAD RESUME ***
       In Single-VM: A1 processes were reaped by SIGKILL before userspace execution could resume; zero syscall issued!
       If wedged in kernel D-state: cgroup.procs was NOT empty -> systemd HALTED CLOSED; A2 NEVER STARTED!
       In Multi-VM (future): Storage controller rejected block I/O with SAM_STAT_RESERVATION_CONFLICT (EIO)!

RESULT: Stale authority A1 is physically prevented from mutating storage. Single-writer ownership strictly preserved.
```

---

#### Timeline B: Scenario B — Old Authority Loses Database Connectivity

```
Time   Authority Leader A1 (Epoch E1)         PostgreSQL Primary                   Control Plane Clients            Successor Leader A2 (Epoch E2)
----   ------------------------------         ------------------                   ---------------------            ------------------------------
t0     Executing healthy storage operations.  Heartbeat valid.                     Streaming chunks.
t1     *** NETWORK PARTITION TO POSTGRESQL ***
       A1 loses connectivity to database.
t2     Client requests upload finalization -> A1 attempts lease check in DB:
                                              Database connection timed out!
       A1 catches DataAccessException:
       *** FAILS CLOSED IMMEDIATELY! ***
       Local leases revoked; in-flight requests abort;
       Returns HTTP 503 (DurableFencingStateUnavailable).
t3     A1 remains alive with filesystem mount. Heartbeat lease expires (t0+15s).
                                              PostgreSQL elects A2 leader (E2) ---> Executes storage-level fencing
                                                                                    (SCSI-3 PR or STONITH) against A1.
t4     A1 attempts any background mutation -- Storage controller rejects I/O with Reservation Conflict (EIO).
                                                                                    A2 assumes storage authority cleanly.

RESULT: A1 cannot allocate tokens or verify leases; storage-level fencing guarantees zero uncoordinated mutations.
```

---

#### Timeline C: Scenario C — Authority Crash After Hard-Link Publication

```
Time   Client / Ingestion Endpoint            ArtifactStorageAuthority             Persistent Storage Disk          PostgreSQL Primary (Metadata Store)
----   ---------------------------            ------------------------             -----------------------          -----------------------------------
t0     Upload streams to staging.tmp.
t1     Executes hard-link publication ------> linkat(staging.tmp, finalPath) ----> Physical hard link created!
t2     *** AUTHORITY CRASHES / KILLED ***
       (Power failure or process crash)
       Database transaction TxUploadFinalize
       did NOT commit! Staging file remains.
t3     Authority restarts / recovers.
t4     Client retries upload stream:
       Streams to new staging_retry.tmp.
       Calls executeHardLinkPublication ----> linkat(staging_retry, finalPath) --> Kernel returns -1 (EEXIST)!
                                              Authority catches FileAlreadyExistsException:
                                              Reads finalPath, computes SHA-256 -> Digest MATCHES expected!
                                              Idempotent convergence confirmed! -> Unlinks staging_retry.tmp!
                                              Authority returns success! --------> Commits TxUploadFinalize:
                                                                                   INSERT INTO execution_artifacts
                                                                                   ON CONFLICT DO NOTHING committed!
                                                                                   Lease marked COMPLETED!

RESULT: Retried upload converges idempotently without clobbering; metadata committed cleanly; zero data corruption.
```

---

#### Timeline D: Scenario D — Authority Crash After Physical Unlink

```
Time   Background Reconciler                  ArtifactStorageAuthority             Persistent Storage Disk          PostgreSQL Primary (Claim Store)
----   ---------------------                  ------------------------             -----------------------          --------------------------------
t0     Identifies candidate orphan (> 6h).
t1     Registers claim in DB (TxReconcile).
t2     Calls executeUnlink(storageKey) -----> unlinkat(finalPath) ---------------> Physical file deleted from disk!
t3     *** RECONCILER CRASHES ***
       TxReconcile did NOT commit!
       Claim row remains status='CLAIMED'.
t4     Storage lease expires after 30s.
       Database claim expires after 2m.
t5     Next 6-hour reconciliation cycle:
       Scanner traverses executions/ -------> Directory scan on executions/ -----> File is absent (Files.exists == false)!
                                              Scanner ignores absent path cleanly!
       DB maintenance task cleans expired claim row.

RESULT: Physical space was reclaimed; absent file skipped idempotently; database converges cleanly without errors.
```

---

#### Timeline E: Scenario E — Split-Brain Network Partition

```
Time   Authority A1 (Partitioned Node 1)      PostgreSQL Primary                   Cluster Fencing Agent            Authority A2 (Quorum Node 2)
----   ---------------------------------      ------------------                   ---------------------            ----------------------------
t0     Connected to storage; partitioned
       from PostgreSQL and Control Plane.
t1     A1 attempts lease renewal -----------> Cannot reach PostgreSQL!
t2     A1 fails closed: local lease expires.  Lease expires in PostgreSQL.
                                              PostgreSQL grants lock to A2. -----> Cluster manager initiates fencing
                                                                                   against Node 1:
                                                                                   - Executes SCSI-3 PR PREEMPT
                                                                                     or BMC STONITH power-off!
                                                                                   - Confirms fencing completed! --> A2 mounts storage & assumes authority!
t3     If A1 resumes and attempts I/O:
       Storage controller rejects command (EIO)!
       Zero split-brain storage writes!                                                                              A2 handles active traffic cleanly.

RESULT: PostgreSQL primary maintains single leadership; storage controller physically rejects split-brain writes.
```

---

#### Timeline F: Scenario F — Storage Fencing Mechanism Unavailable

```
Time   Standby Authority A2                   PostgreSQL Primary                   Cluster Fencing Agent / BMC      Storage Volume State
----   --------------------                   ------------------                   ---------------------------      --------------------
t0     Former leader A1 unresponsive.         Lease expires in PostgreSQL.
t1     A2 elected leader in PostgreSQL.
t2     A2 requests storage fencing of A1 ---> Attempts BMC IPMI power-off:
                                              BMC network unreachable / timed out!
                                              Fencing confirmation FAILS!
t3     *** STRICT FAIL-CLOSED RULE ***
       Fencing cannot be confirmed!
       A2 REFUSES to mount storage volume!
       A2 REFUSES to process mutations!
       Logs CRITICAL_FENCING_FAILURE alert!
       Returns HTTP 503 Service Unavailable.                                                                        Storage volume remains locked!
                                                                                                                    No unverified writes permitted!

RESULT: Zero unverified failover; cluster halts closed until operator confirms former node isolation.
```

---

#### Timeline G: Scenario G — Former Authority Resumes After Infrastructure Failover

```
Time   Former Node 1 (Open dirfd=5)           Storage Controller (SAN/EBS)         Successor Node 2                 PostgreSQL Primary
----   ----------------------------           ----------------------------         ----------------                 ------------------
t0     Node 1 held reservation key K1.
       Open directory descriptor dirfd=5.
t1     Node 1 paused / isolated.
t2                                            Node 2 issues PREEMPT_AND_ABORT ---> Node 2 acquires reservation K2!
                                              Controller drops key K1!             Node 2 mounts volume!
                                              Aborts all pending I/O for K1!
t3     *** NODE 1 RESUMES ***
       Node 1 thread attempts POSIX syscall:
       unlinkat(dirfd=5, "artifact.png", 0) -> Block command sent to controller:
                                              Controller detects K1 is revoked!
                                              Returns SAM_STAT_RESERVATION_CONFLICT!
                                              Linux VFS driver aborts I/O:
       Syscall returns -1 with errno = EIO!
       POSIX syscall fails completely!

RESULT: Open file/directory descriptors on former nodes cannot mutate storage after controller-level preemption.
```

---

#### Timeline H: Scenario H — Upload Publication Races with Reconciliation Deletion

```
Time   Upload Thread (Key K)                  ArtifactStorageAuthority             PostgreSQL Tier S1 (Coord)       Reconciler Thread (Key K)
----   ---------------------                  ------------------------             --------------------------       -------------------------
t0     Finishes streaming staging.tmp.                                                                              Finds candidate orphan K (> 6h).
t1     Requests exclusion for key K.                                                                                Requests exclusion for key K.
t2     Enters TxUploadFinalize:                                                                                     Enters TxReconcile:
       Acquires Lock_S on Tier S1! ---------> Lock granted to Upload! -----------> [Row Locked by Upload] --------> Blocks waiting for Lock_S on Tier S1!
t3     Validates upload lease: ACTIVE.
t4     Calls executeHardLinkPublication ----> Executes linkat(staging, final)
                                              Hard link created cleanly!
t5     Inserts metadata in execution_artifacts;
       Updates upload_leases -> COMPLETED;
       Commits TxUploadFinalize! -----------> Releases Lock_S on Tier S1! -------> Lock_S granted to Reconciler! -> Reconciler unblocks!
t6     Upload finishes (HTTP 201 Created).                                                                          Reconciler checks Step 4:
                                                                                                                    SELECT FROM execution_artifacts
                                                                                                                    WHERE storage_key = K!
                                                                                                                    Row FOUND (Uploaded just now)!
                                                                                                                    Reconciler detects valid file:
                                                                                                                    Updates claim -> ABORTED!
                                                                                                                    Commits TxReconcile!
                                                                                                                    SKIPS DELETION ENTIRELY!
                                                                                                                    unlinkat is NEVER CALLED!

RESULT: Strict Tier S1 serialization guarantees reconciler detects newly committed metadata and never deletes active file.
```

---

#### 9.4.5 Concurrency Invariants & Storage-Level Fencing Verification

1. **Large Uploads Exceeding 10-Minute Lease Duration**:
   A 2GB trace/video stream taking 25 minutes maintains continuous lease validity via `ArtifactLeaseRenewalWatchdog`. Every 180 seconds ($T_{\text{renew}} = 3\text{m}$), the watchdog conditionally updates `expires_at = clock_timestamp() + 10m` in PostgreSQL. When the stream completes, the pre-publication check succeeds and the artifact is published cleanly.
2. **Lease Renewal Failure During PostgreSQL Outage**:
   If PostgreSQL becomes unreachable during active streaming, the watchdog retries with exponential backoff. Upon entering the critical 15-second expiration threshold, the Control Plane fails closed: sets `leaseFenced = true`, aborts the HTTP stream, unlinks the temporary staging file, and returns HTTP `503 Service Unavailable`. An unleased file is never published.
3. **Upload Process Pause Followed by Lease Expiry**:
   If an ingesting thread experiences a 12-minute GC pause after streaming, its 10-minute lease expires in PostgreSQL. Upon unfreezing, the synchronous pre-publication check (`SELECT ... FOR UPDATE` on `artifact_upload_leases`) returns 0 rows. The controller throws `UploadLeaseExpiredException`, unlinks staging, rolls back, and returns HTTP `410 Gone`. `linkat()` is never called.
4. **Reconciler Claim Racing with Upload Renewal**:
   If a reconciler scans a file while an active upload is renewing, the reconciler acquires the Tier S1 coordination lock in `TxReconcile`. In Step 5, it queries `artifact_upload_leases`. Detecting the renewed active lease, it aborts its claim (`status = 'ABORTED'`), commits, and skips deletion.
5. **Upload Finalization Racing with Physical Reconciler Deletion**:
   Serialized completely by PostgreSQL Tier S1 row locks and daemon critical sections. If the reconciler locks first, it moves the orphan to tombstone via `renameat2(RENAME_NOREPLACE)`, unlinks tombstone, and commits. The upload unblocks, finds clean path, and links the new file. If upload locks first, it links and commits; the reconciler unblocks, detects committed metadata, and aborts without unlinking.
6. **Reconciler Crash After Claim but Before Unlink**:
   The claim expires after 2 minutes. On the next 6-hour cycle, the scanner re-evaluates the path, claims it with a new lease, and completes the cleanup.
7. **Reconciler Crash After Unlink but Before Recording Completion**:
   The file is absent from disk. On the next cycle, the scanner sees `Files.exists == false` and skips the path cleanly.
8. **Stale Reconciler Attempting Deletion After Newer Upload Acquired Protection**:
   A reconciler thread pauses for 3 minutes after acquiring token $G_1 = 100$. During the pause, a new upload acquires token $G_2 = 101$, links the file, and commits metadata. When the stale reconciler thread unfreezes and attempts to unlink, the Storage Authority compares tokens ($100 < 101$) and unconditionally rejects the call with `StaleFencingTokenException`. `unlinkat()` is never executed. The newly uploaded artifact remains completely intact and safe.

---

## 10. Failure Modes, Edge-Case Handling & Acceptance Matrices

### 10.1 Comprehensive 25-Scenario Failure & Recovery Decision Matrix

| # | Failure Scenario | Subsystem Impact | Authoritative State | Allowed Recovery Action | Prohibited Action | Durable Integrity Guarantee |
| :-: | :--- | :--- | :--- | :--- | :--- | :--- | :---: |
| **1** | **RabbitMQ Redelivers Dispatch Frame** | Worker consumer receives duplicate task message | `executions.status = 'DISPATCHED'` or `'RUNNING'` | Worker checks local task map; if executing, drops frame and ACKs. If not executing, verifies with CP. | Never launch concurrent browser instance for same task | **Zero Duplicate Browser Execution** |
| **2** | **Stale Worker Receives Dispatch** | Dispatch arrives at worker after container restart | Worker has new incarnation ID | Worker rejects task (`execution.rejected`) and ACKs queue frame to drain it. | Never execute task with mismatched incarnation | **Strict Incarnation Fencing** |
| **3** | **Claim Lease Timeout (Unstarted)** | Worker takes > 30s to claim; no browser started | `started_at IS NULL`, `status = 'DISPATCHED'` | `StaleExecutionAssignmentSweeperTask` Phase 1 single-transaction CAS resets `executions.status = 'QUEUED'`, releases quota via `decrement_project_quota`, decrements capacity via `decrement_worker_capacity`. | Never fail task permanently before browser start | **Safe Automatic Redispatch** |
| **4** | **Worker Mid-Execution Crash** | Worker killed during test; steps executed | `started_at IS NOT NULL`, `last_heartbeat_at` stale | Sweeper Phase 2 single-transaction recovery marks `executions.status = 'ERROR'`, `failure_category = 'WORKER_CRASH_OR_TIMEOUT'`, releases quota via `decrement_project_quota`, decrements capacity via `decrement_worker_capacity`. | **NEVER BLINDLY REDISPATCH!** | **`OUTCOME_UNKNOWN` Strict Safety** |
| **5** | **Start Confirmation Timeout** | Worker publishes `execution.started` but confirmation lost | `started_at` potentially committed or uncommitted | Worker retries with stable `correlationid`. If unresolved after 30s, worker aborts without browser actions. | Never perform external browser actions without start confirmation | **Zero Unconfirmed Side Effects** |
| **6** | **Control Plane Reboots During Execution** | Workers executing; CP offline for 15s | Workers buffer progress events | Workers retry AMQP publishes. Upon CP boot, recovery sweeper reconnects consumers; resumes. | Never abort healthy running tests on CP reboot | **Zero Execution Disruption** |
| **7** | **Split-Brain Incarnation Callback** | Superseded worker process attempts step report | `worker_incarnation_id` superseded | PostgreSQL update matches 0 rows. CP drops callback and logs fencing warning. | Never write progress from superseded worker | **Zero Split-Brain Mutation** |
| **8** | **Shared-Session Worker Context Loss** | Pinned worker crashes; cookies/storage lost | `worker_session_leases.status = 'EXPIRED'` | Abort in-flight test as `ERROR`; cancel remaining suite tests (`CONTEXT_LOST`); parent `FAILED`. | **NEVER reassign shared session to new worker** | **Zero False-Positive Execution** |
| **9** | **Cancellation Watchdog Timeout (> 30s)** | Worker hangs in browser; does not ACK cancel | `cancellation_requested_at < now() - 30s` | CP fences worker (`is_fenced = TRUE`), triggers container kill/restart via Host Agent. | Never assume Playwright stopped without proof | **Guaranteed Runaway Process Termination** |
| **10** | **Concurrent Completion & Cancellation** | Worker finishes as user clicks cancel | Race on database row lock | First transaction to acquire lock commits. Loser is rejected idempotently. | Never release capacity twice | **Strict Canonical Lock Ordering** |
| **11** | **Project Quota Underflow during Sweeper (Phase 1 or 2)** | Counter would decrement below zero | `allocated_executions < release_count` | `decrement_project_quota` raises PL/pgSQL exception; entire transaction rolls back; alert logged in separate transaction. | Never conceal via `GREATEST(0, ...)` or silent skipping | **Strict Counter Invariant Integrity** |
| **12** | **Worker Capacity Invariant Mismatch during Sweeper** | Worker counter would decrement below zero | `active_concurrency < reclaim_count` | `decrement_worker_capacity` raises PL/pgSQL exception; entire transaction rolls back; alert logged in separate transaction. | Never conceal via `GREATEST(0, ...)` or silent skipping | **Strict Counter Invariant Integrity** |
| **13** | **Concurrent Sweeper Transactions Contending for Canonical Locks** | Two sweeper replicas process overlapping batches | Row locks contended in canonical order | Locks acquired strictly in ascending order (Tier 1 -> Tier 7) with `SKIP LOCKED`; transactions serialize or skip cleanly without deadlock (`40P01` count = 0). | Never acquire lower tiers before higher tiers | **Deadlock-Free Canonical Locking** |
| **14** | **Host Worker Pool Exhaustion** | All workers at `max_concurrency` | Quotas reserved; dispatches queued | Scheduler waits for worker capacity; executions remain `QUEUED`. | Never execute browser tests on Control Plane | **Zero Silent Local Fallback** |
| **15** | **PostgreSQL Outage During Start Handshake** | Worker publishes `execution.started`, CP DB unavailable | DB transaction rolls back | CP consumer drops frame unacknowledged (NACK with requeue) or worker retries after timeout. Worker remains blocked from Step 1. | Never execute Step 1 on DB failure | **Fail-Closed Execution Gate** |
| **16** | **RabbitMQ Outage During Active Execution** | Broker nodes partition while worker executes steps | Worker running Playwright | Worker buffers step progress events locally (up to 500 events). Retries broker connection with exponential backoff. | Never terminate running tests solely due to temporary AMQP drop | **Resilient Telemetry Buffering** |
| **17** | **Duplicate Completion Callback** | Worker re-sends `execution.completed` on network retry | Assignment already `COMPLETED` | Control Plane detects `assignment.status != 'RUNNING'`, skips capacity release idempotently, logs debug notice. | Never decrement capacity twice | **Idempotent Completion Processing** |
| **18** | **Large Upload Exceeding 10-Minute Lease** | Large video/trace upload stream runs for > 10m | `artifact_upload_leases.status = 'ACTIVE'`, `expires_at` approaching | `ArtifactLeaseRenewalWatchdog` renews lease conditionally every 180s in PostgreSQL, extending `expires_at` by 10m as long as bytes arrive. Storage authority validates active epoch $E_{\text{auth}}$ and matching lease. | Never allow lease to expire silently while active streaming is ongoing | **Continuous Active Lease Protection** |
| **19** | **Lease Renewal Failure During PostgreSQL Outage (Scenario B)** | Control Plane cannot reach PostgreSQL during renewal watchdog sweep | DB connection unavailable, lease nearing expiry (<= 15s) | Watchdog retries for 30s; if DB down and within 15s of expiry, fails closed: sets `leaseFenced = true`, aborts stream, unlinks staging file, returns 503. Storage Authority fails closed without DB connectivity. | Never publish file to `finalPath` without committed active lease and active leadership epoch | **Fail-Closed Unleased Ingestion Defense** |
| **20** | **Upload Process Pause Followed by Lease Expiry (Scenario A)** | Ingestion thread experiences long GC pause (> 10m) before publishing | `artifact_upload_leases.expires_at < clock_timestamp()` | Pre-publication fencing check (`SELECT ... FOR UPDATE`) in `TxUploadFinalize` returns 0 rows. Controller unlinks staging, rolls back `TxUploadFinalize`, releases storage exclusion, returns 410 Gone. Syscall is never issued. | Never call `Files.createLink` without pre-publication lease verification, active epoch validation, and storage-side fencing token validation | **Stall-Safe Storage-Side Fencing** |
| **21** | **Reconciler Claim Racing with Upload Renewal (Scenario H)** | Reconciler scans file while upload watchdog attempts lease renewal | Concurrency on `storage_key` in `artifact_upload_leases` | Reconciler acquires Tier S1 lock on `artifact_storage_coordination` in `TxReconcile`; re-validates active lease under lock in Step 5; detects renewed lease, aborts claim (`status = 'ABORTED'`), commits, releases storage exclusion, and skips deletion. | Never delete file while active upload lease exists | **Zero Premature Deletion of Active Upload** |
| **22** | **Upload Finalization Racing with Physical Reconciler Deletion (Scenario H)** | New upload arrives for key while reconciler is deleting old orphan | Mutual exclusion on `ArtifactStorageAuthority` and `artifact_storage_coordination` | Strict serialization via Storage Authority daemon and Tier S1 row lock: if Reconciler holds exclusion, Upload blocks until Reconciler moves orphan to tombstone, unlinks tombstone, releases exclusion, and commits `COMPLETED`; Upload unblocks, links file via Storage Authority, and commits. If Upload holds exclusion, Reconciler blocks, unblocks, reads committed metadata, aborts claim, and never unlinks. | Never permit uncoordinated concurrent filesystem operations across epochs or processes | **Absolute Storage-Side Mutual Exclusion** |
| **23** | **Reconciler Crash After Claim but Before Unlink (Scenario D / Timeline D)** | Reconciler node crashes after committing claim (Step 3) | `status = 'CLAIMED'`, file remains on disk | Storage lease expires in 30s; claim expires after 2m (`expires_at < clock_timestamp()`). On crash recovery, token in `artifact_storage_coordination` remains durable in PostgreSQL. Next sweep acquires row lock, increments generation $G = G+1$, overwrites expired claim, and completes unlink under lock. | Never leave permanent orphaned lock preventing future cleanup or upload | **Crash-Safe Bounded Claim TTL & Token Monotonicity** |
| **24** | **Reconciler Crash After Unlink but Before Recording Completion (Scenario D / Timeline D)** | Reconciler unlinks file via Storage Authority but crashes before updating DB (Step 7) | File absent from disk, claim remains `CLAIMED` | Storage lease expires in 30s; claim expires after 2m. On sweep recovery, subsequent sweep acquires row lock, verifies filesystem via Storage Authority; detects file already absent (`Files.exists == false`), commits `status = 'COMPLETED'`, and converges safely. Future uploads create file cleanly with incremented fencing generation. | Never fail or panic if orphaned file is already absent | **Idempotent Physical Unlink Convergence** |
| **25** | **Former Authority Resumes After Arbitrary Pause or Infrastructure Failover (Scenarios A & G)** | Old Storage Authority $A_1$ pauses or node is isolated, wakes up after failover to $A_2$ (epoch $E_2 > E_1$) | $A_1$ thread attempts `linkat()` or `unlinkat()` through open descriptors | In Single-VM: supervisor (`systemd`) detects pause via `WatchdogSec=10s`, initiates `WatchdogSignal=SIGTERM`, escalates after `TimeoutAbortSec=15s` to `SIGKILL` across cgroup (`KillMode=control-group`, `SendSIGKILL=yes`), and verifies `cgroup.procs` empty (0 PIDs) before $A_2$ starts under `Restart=on-failure`. If cgroup not empty, supervisor fails closed and launches no replacement. In Multi-VM (future): storage controller preempts reservation via SCSI-3 PR (`PREEMPT_AND_ABORT`) or STONITH powers off node before $A_2$ is granted storage access. Syscall fails immediately. Zero stale write/unlink. | Never permit former leader or node to mutate shared filesystem after lease loss or epoch advancement | **Storage-Level Fencing & Zero Stale Mutation** |

### 10.2 Deferred Dependency Acceptance Matrix

| Dependency ID | Exact Implementation Obligation | Acceptance Test Evidence Required | Lifecycle Status | Phase 06 Specification Reference |
| :--- | :--- | :--- | :---: | :--- |
| **DEP-02-P06-01** | Worker registration on `openautomate.worker.registration`, dedicated quorum queue (`x-single-active-consumer: true`), publisher-confirmed stale-task rejection prior to `basic.ack`, and `StaleExecutionAssignmentSweeperTask` with 9-predicate CAS, transactional outbox sealing, and explicit `OUTCOME_UNKNOWN` handling. | Integration test verifying conditional CAS rejection on concurrently advanced tasks, transactional outbox dispatch relay, and `OUTCOME_UNKNOWN` transition for interrupted in-progress browser executions. | **OPEN** | Specified in Phase 06 Rev 06M (§2, §3, §4, §5) |
| **DEP-02-P06-02** | Monotonic `claim_generation` and `worker_incarnation_id` lease fencing on task completion callbacks and cancellation acknowledgements. | Test verifying stale worker result submissions with superseded claim generations are rejected with 409 Conflict. | **OPEN** | Specified in Phase 06 Rev 06M (§3.2, §4, §8) |
| **DEP-02-P06-03** | Worker `SIGUSR1` signal handler for graceful task draining and AMQP `basic.cancel`. | Unit test verifying worker completes in-flight tasks and rejects new dispatches after `SIGUSR1`. | **OPEN** | Specified in Phase 06 Rev 06M (§3.3) |

---

## 11. Phase 06 Completion & Design Closure Submission

With the completion of **Revision 06M (FINAL CORRECTIVE PASS AND DESIGN CLOSURE: SINGLE-VM STORAGE SUPERVISION & MULTI-NODE FENCING QUALIFICATION)**, all material findings, architectural ambiguities, and storage-side fencing requirements have been conclusively resolved in strict accordance with distributed systems theory, the master architecture, and closed phases:

1. **Dedicated Storage Authority Service & Zero Container Mounts**: Exclusive storage ownership of `${OPENAUTOMATE_ARTIFACTS_DIR}/executions/` is held by a dedicated host-level daemon (`openautomate-storage.service`). Control Plane, sweepers, and worker containers have zero filesystem write access to final storage and may only write to temporary staging paths (`staging/`). All mutations are dispatched over an authenticated local UNIX domain socket (`/run/openautomate/storage.sock`).
2. **Single-VM Fail-Closed Supervisor Lifecycle (`systemd`)**:
   - Supervised under `Type=notify`, `WatchdogSec=10s`, `WatchdogSignal=SIGTERM`, `TimeoutAbortSec=15s`, `TimeoutStopSec=15s`, `KillMode=control-group`, `SendSIGKILL=yes`, and `Restart=on-failure`.
   - The daemon's dedicated watchdog thread emits `sd_notify("WATCHDOG=1")` heartbeats at $T_{\text{ping}} \le 5\text{s}$. If the process pauses indefinitely (e.g. JVM STW freeze, page thrashing), `WatchdogSec=10s` expires without heartbeats.
   - `WatchdogSignal=SIGTERM` explicitly configures `SIGTERM` as the watchdog-expiry signal rather than relying on systemd's default `SIGABRT`.
   - `TimeoutAbortSec=15s` governs the watchdog-abort termination window and escalation to unconditional `SIGKILL` across the entire service cgroup (`KillMode=control-group`, `SendSIGKILL=yes`).
   - `TimeoutStopSec=15s` is retained specifically for ordinary service-stop operations. It does not govern the watchdog-abort termination window.
   - `Restart=on-failure` requests automatic restart after failure, but the replacement must not become an active mutation authority until the previous service cgroup is verified empty.
   - **Non-Negotiable Replacement Invariant**: A replacement Storage Authority must not start mutating the final artifact directory until the previous authority's entire systemd service cgroup has been conclusively terminated and verified empty (`/sys/fs/cgroup/.../cgroup.procs` contains 0 PIDs / `cgroup.events` reports `populated 0`). If termination cannot be established (e.g. process stuck in kernel D-state), the system **fails closed**: NO replacement authority is started, socket remains unlinked, artifact mutations remain unavailable, and consistency takes absolute priority over availability.
   - **Local Ownership Independence from Database Leases**: PostgreSQL lease expiry, leadership expiry, missed application heartbeats, or a database connectivity failure must **never** independently authorize a second Storage Authority process to take ownership of the same local filesystem.
3. **Qualified Future Multi-Node Fencing Prerequisites**:
   - Multi-node shared-storage deployment is explicitly recognized as an **unverified future capability**, not present in the current single-VM deployment.
   - True multi-node shared storage is conditional on validated infrastructure-level fencing: SCSI-3 Persistent Reservations (`PREEMPT_AND_ABORT`), hardware-confirmed STONITH (IPMI/Redfish BMC power fencing), or Kubernetes CSI `ReadWriteOncePod` confirmed volume detachment (`ControllerUnpublishVolume`).
   - A successful database lease change or Kubernetes scheduling decision is NOT proof of storage fencing.
   - Future multi-node shared-storage activation remains **strictly prohibited** until target infrastructure passes explicit platform fencing acceptance testing (chaos fault injection, kernel freeze simulation, controller rejection).
4. **Orthogonal Five-Identity Coordination Model**: Explicitly decoupled (1) Operation fencing token (`fencing_token`); (2) Authority instance identity (`authority_instance_id`); (3) Authority leadership epoch ($E_{\text{auth}}$); (4) Upload lease or reconciliation claim identity (`lease_id` / `claim_id`); and (5) Actual storage-side ownership/fencing state (cgroup process state or SCSI reservation key).
5. **Mutation-Boundary Guarantees for Upload and Reconcile**:
   - *Upload Publication*: Governed by POSIX `linkat()`, which possesses an inherent kernel-enforced no-overwrite guarantee (`EEXIST`), verified digest deduplication, and PostgreSQL idempotent insertion (`ON CONFLICT DO NOTHING`).
   - *Reconciliation Deletion*: Governed by daemon critical section serialization and atomic move to tombstone via `renameat2(RENAME_NOREPLACE)` prior to unlinking, guaranteeing active files are never deleted.
6. **Deterministic Recovery Protocols & Timelines for Scenarios A through H and Failure Proofs 1 through 8**: Formalized rigorous convergence proofs and step-by-step ASCII timelines for all eight operational scenarios and the eight mandatory failure-case proofs (indefinite pause, watchdog timeout, uncooperative SIGTERM escalation, kernel D-state unkillable process, host/hypervisor unresponsiveness, crash recovery, SCSI reservation preemption, and incomplete fencing fail-closed behavior).
7. **Canonical Lock Ordering Across Sweeper & Storage Systems**:
   - Sweeper Canonical Lock Order: Tier 1 (`projects`) $\rightarrow$ Tier 2 (`project_concurrency_quotas`) $\rightarrow$ Tier 3 (`suite_executions`) $\rightarrow$ Tier 4 (`executions`) $\rightarrow$ Tier 5 (`concurrency_reservations`) $\rightarrow$ Tier 6 (`execution_worker_assignments`) $\rightarrow$ Tier 7 (`execution_workers`).
   - Storage Canonical Lock Order: Tier S0 (`artifact_storage_authority_leadership`) $\rightarrow$ Tier S1 (`artifact_storage_coordination`) $\rightarrow$ Tier S2 (`artifact_reconciliation_claims`) $\rightarrow$ Tier S3 (`artifact_upload_leases`) $\rightarrow$ Tier S4 (`execution_artifacts`).
8. **Dependable Fail-Closed Capacity & Quota Invariants**: Authoritative stored functions `openautomate_system.decrement_project_quota` and `openautomate_system.decrement_worker_capacity` lock rows `FOR UPDATE`, verify counters against release counts, and execute an explicit PL/pgSQL `RAISE EXCEPTION` (`ERRCODE = 'check_violation'`) to abort the entire transaction upon mismatch, eliminating partial mutations and silent skips.
9. **Authoritative Control Plane Lease Renewal Watchdog Protocol**: Maintained `ArtifactLeaseRenewalWatchdog` executing periodic conditional renewals ($T_{\text{renew}} = 180\text{s}$) on active 10-minute upload leases in `artifact_upload_leases` as long as chunked payload bytes arrive. Enforced fail-closed termination upon PostgreSQL connectivity loss (30-second retry bounded by 15-second critical expiry threshold, returning HTTP 503) and synchronous in-transaction pre-publication fencing (`SELECT ... FOR UPDATE`) immediately prior to physical hard-link publication.
10. **Race-Free 12-Stage Durable Reconciler Deletion Protocol**: Coordinated background orphan purging across 12 rigorous steps: candidate discovery after 6-hour grace, storage-side exclusion acquisition with monotonic fencing token, intent registration in PostgreSQL, re-validation against committed metadata and active upload leases under lock, fenced physical unlink via `ArtifactStorageAuthority`, completion recording before release, and fail-closed handling.

---

### Formal Declaration of Design Closure

**PHASE06 — FINAL DESIGN CLOSURE: APPROVED**

In accordance with Section 8 of the authoritative instructions:
- The single-VM Storage Authority lifecycle is defined fail-closed.
- A successor cannot mutate storage until the previous service cgroup is conclusively empty.
- Future multi-node storage ownership remains conditional on validated infrastructure fencing.
- Remaining deferred obligations are tracked for their designated downstream phases (all 32 preserved as OPEN in `migration/DEFERRED-CROSS-PHASE-DEPENDENCIES.md`).
- Design closure does not itself authorize implementation or deployment.
