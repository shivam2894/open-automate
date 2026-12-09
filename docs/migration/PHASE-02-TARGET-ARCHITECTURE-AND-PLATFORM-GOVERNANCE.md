# OpenAutomate — Migration Phase 02
## Target Ecosystem Architecture, Security Safeguards & DEV_ADMIN Governance (Revision 02I)

> **Phase**: 02  
> **Status**: AUTHORITATIVE DESIGN SPECIFICATION (REVISION 02I — FINAL POSTGRESQL OUTAGE TIMING RECONCILIATION & CLOSURE)  
> **Scope**: Target Architecture Blueprint, Subsystem Boundaries & Invariants, Single Technical Platform Owner (`ROLE_DEV_ADMIN`), Crash-Safe Bootstrap Protocol (States 1–6 & REVOKED Lifecycle), Canonical Global Lock Order & Comprehensive Serialization across All 3 Invariant Tables, Enforceable Database Privileges & BEFORE Trigger Protection, Least-Privilege Emergency Recovery Stored Procedure, Inbound/Outbound STOMP Recipient Authorization Architecture (`OutboundMessageSecurityInterceptor`) & Authoritative Direct-PostgreSQL Session Revocation Sweeper, Worker-Dedicated Queue Lifecycle, Queue-Level Single Active Consumer (`x-single-active-consumer: true`) vs. AMQP Exclusivity, Crash-Safe Stale-Message Rejection Protocol & PostgreSQL Assignment Recovery Backstop, Bounded Ephemeral Redis Recovery Semantics, Qualified PostgreSQL HA, Host Agent Request-Correlated Evidence Protocol (Docker Restart & Nginx Reload) & Root Helper Sudoers Boundary  
> **Target Baseline**: OpenJDK 21 LTS | Spring Boot 4.1.2 GA (Spring Framework 7.1.x, Spring Security 7.1.x) | Apache Tomcat 11.0.x | PostgreSQL 18.3 | RabbitMQ 3.13+ | Redis 7.2+ | React 18 / Vite 5  
> **Author**: OpenAutomate Architecture Group  
> **Date**: November 2026  

---

## 1. Executive Summary & Ecosystem Architecture

Phase 02 defines the target architecture, component boundaries, and security governance model of the modernized OpenAutomate platform. It establishes strict separation of concerns across tiers:
- **Control Plane**: Dual-executable WAR (`ROOT.war`) on Tomcat 11 (Java 21 LTS, Spring Boot 4.1.2 GA) executing purely administrative, test authoring, orchestration, and outbox relay logic. In production, the Control Plane **never** executes browser automation locally.
- **Distributed Execution Grid**: Independent, containerized Playwright worker daemons communicating strictly outbound to RabbitMQ and the Control Plane.
- **Authoritative Persistence Tier**: PostgreSQL 18.3 as the sole, durable system of record for all persistent application data, transactional reservations, and audit history.
- **Asynchronous Backbone Tier**: RabbitMQ 3.13+ handling decoupled task dispatch, lifecycle events, cancellation control, and dead-lettering via worker-dedicated Quorum Queues with durable at-least-once delivery guarantees.
- **In-Memory Coordination Tier**: Redis 7.2+ operating strictly as a non-authoritative, reconstructible coordination and caching layer.
- **Platform Governance**: An authoritative, single-owner governance model centered on `ROLE_DEV_ADMIN`, featuring a crash-safe first-user bootstrap protocol, an atomic 5-case ownership transfer protocol governed by a canonical global lock order, and a cryptographically audited host emergency recovery mechanism mediated by a least-privilege database stored procedure.

```mermaid
flowchart TB
    subgraph Public["Public Access Tier"]
        Client["Browser / Developer Client"]
    end

    subgraph Edge["Edge Reverse Proxy"]
        Nginx["Nginx (Port 443 / 80)<br/>TLS Termination & React SPA Host"]
    end

    subgraph CP["Control Plane Tier"]
        ControlPlane["OpenAutomate Control Plane<br/>(Java 21 LTS / Spring Boot 4.1.2 GA / Tomcat 11)<br/>REST APIs, WebSockets, Git, Schedulers, Transactional Outbox"]
    end

    subgraph HostOps["Host Operations Tier"]
        HostAgent["Host Operations Agent (openautomate-ops)<br/>mTLS Daemon outside container"]
        HostHelper["Root Helper: host-worker-ctl<br/>Restricted Sudoers Boundary"]
    end

    subgraph State["Authoritative State Tier"]
        Postgres[("PostgreSQL 18.3<br/>Sole System of Record<br/>(33 Canonical Tables & Invariant Triggers)")]
    end

    subgraph Messaging["Asynchronous Backbone Tier"]
        RabbitMQ{{"RabbitMQ 3.13+<br/>AMQP 0-9-1 Broker<br/>(Worker-Dedicated Dispatch Queues & DLX)"}}
    end

    subgraph InMem["Non-Authoritative Coordination Tier"]
        RedisCache[("Redis Cache Instance<br/>(allkeys-lru)")]
        RedisState[("Redis State Instance<br/>(noeviction, AOF)")]
    end

    subgraph Grid["Distributed Execution Grid Tier (Isolated Containers)"]
        WorkerChromium["Worker Chromium Daemon<br/>(Playwright Chromium)"]
        WorkerFirefox["Worker Firefox Daemon<br/>(Playwright Firefox)"]
        WorkerWebKit["Worker WebKit Daemon<br/>(Playwright WebKit)"]
    end

    subgraph Obs["Unified Observability Tier"]
        Alloy["Grafana Alloy (OTLP Collector)"]
        Prometheus[("Prometheus TSDB")]
        Loki[("Grafana Loki")]
        Tempo[("Grafana Tempo")]
        Alertmanager["Alertmanager"]
        Grafana["Grafana UI"]
    end

    Client -->|HTTPS 443 / WSS| Nginx
    Nginx -->|Reverse Proxy /api, /ws| ControlPlane
    ControlPlane -->|JDBC / HikariCP| Postgres
    ControlPlane -->|Publisher Confirms (Outbox)| RabbitMQ
    ControlPlane -->|Cache Read/Write| RedisCache
    ControlPlane -->|Live Snapshots & STOMP Fan-Out| RedisState
    ControlPlane -->|mTLS Authenticated Commands| HostAgent
    HostAgent -->|Restricted Sudo / execve| HostHelper
    HostHelper -->|Direct Container Control| Grid

    RabbitMQ -->|Consume openautomate.execution.worker.openautomate-worker-chromium-1| WorkerChromium
    RabbitMQ -->|Consume openautomate.execution.worker.openautomate-worker-firefox-1| WorkerFirefox
    RabbitMQ -->|Consume openautomate.execution.worker.openautomate-worker-webkit-1| WorkerWebKit

    WorkerChromium -->|Publish Telemetry / Cancel Ack| RabbitMQ
    WorkerFirefox -->|Publish Telemetry / Cancel Ack| RabbitMQ
    WorkerWebKit -->|Publish Telemetry / Cancel Ack| RabbitMQ

    WorkerChromium -.->|Stream Artifacts HTTPS (POST)| ControlPlane
    WorkerFirefox -.->|Stream Artifacts HTTPS (POST)| ControlPlane
    WorkerWebKit -.->|Stream Artifacts HTTPS (POST)| ControlPlane

    WorkerChromium -->|Push OTLP (Metrics, Logs, Traces)| Alloy
    WorkerFirefox -->|Push OTLP (Metrics, Logs, Traces)| Alloy
    WorkerWebKit -->|Push OTLP (Metrics, Logs, Traces)| Alloy
    ControlPlane -->|Push OTLP (Metrics, Logs, Traces)| Alloy
    HostAgent -->|Push Health & Audit Logs| Alloy

    Alloy -->|Metrics| Prometheus
    Alloy -->|Structured Logs| Loki
    Alloy -->|Distributed Traces| Tempo
    Prometheus --> Alertmanager
    Grafana --> Prometheus
    Grafana --> Loki
    Grafana --> Tempo
```

---

## 2. Subsystem Boundaries, Worker Routing & Architectural Invariants

### 2.1 Non-Negotiable Architectural Invariants

The target platform strictly enforces these core architectural invariants across all deployments:

1. **Outbound-Only Execution Workers**: Worker daemons initiate all network connections outbound to RabbitMQ (AMQP 5672) and Control Plane (HTTPS 443). Workers expose **zero inbound HTTP listening ports**. Worker compromise cannot yield an inbound lateral movement pivot into the worker environment.
2. **Zero Direct Worker Database Access**: Workers have **no network path and zero credentials** to PostgreSQL. All task assignments, execution state updates, quota reservations, and step logs are mediated strictly through AMQP message contracts and Control Plane transactional outbox relays.
3. **Control Plane Never Executes Browser Automation Locally**: In production, browser automation (Playwright Chromium, Firefox, WebKit) is executed exclusively on worker containers. The Control Plane process remains a pure orchestration, REST API, Git repository, and transactional gateway.
4. **PostgreSQL as Sole Authoritative System of Record**: All business and execution state (users, platform credentials, project definitions, test cases, suites, executions, step results, quota reservation ledgers, audit history, and outbox events) is durably anchored in PostgreSQL 18.3. Neither Redis nor RabbitMQ holds authoritative durable state.
5. **Non-Authoritative, Reconstructible Redis Coordination & Caching Layer**: Redis operates strictly as an ephemeral performance acceleration and real-time coordination layer. Progress snapshots, token-bucket rate limits, and STOMP message relays are non-authoritative. A complete Redis cold restart or network partition must never corrupt authoritative execution history or invalidate durable quota permits. Redis state recovery is explicitly differentiated by data type (§2.3).
6. **Incarnation and Claim-Generation Fencing**: Every worker daemon instance generates a unique `worker_incarnation_id` (UUIDv4) upon boot. Every dispatched task carries a monotonic `claim_generation` (BIGINT). Any task callback, progress frame, or cancellation acknowledgement arriving with a superseded worker incarnation or claim generation is rejected immediately by the Control Plane.
7. **Qualified PostgreSQL High Availability & Durability**:
   - Streaming replication alone does not establish zero data loss or safe automatic failover.
   - **Replication Policy**: In the standard production configuration, OpenAutomate deploys PostgreSQL 18.3 with streaming replication. When configured for **synchronous replication** (`synchronous_commit = on`, `synchronous_standby_names = 'ANY 1 (standby1, standby2)'`), transaction commits are guaranteed acknowledged on at least one standby before returning to the caller, achieving **RPO = 0** at the cost of synchronous network latency. When configured for **asynchronous replication**, the system achieves near-zero RPO (sub-second WAL lag) under normal operations, but failover during primary crash may incur data lag bounded by WAL transmission.
   - **Failover Orchestration**: Automatic failover requires an external consensus engine (Patroni with etcd or Consul) enforcing mutual exclusion, STONITH node fencing of the failed primary, and standby promotion to prevent split-brain dual-primary writes.
   - **Client Connection Recovery**: Control Plane HikariCP connection pools detect broken primary sockets via TCP keepalives and fail-fast validation queries (`SELECT 1`), reconnecting gracefully to the newly promoted primary via PgBouncer or virtual IP within seconds.
   - **Backup & Point-in-Time Recovery (PITR)**: Continuous WAL archiving to S3/MinIO via `pgBackRest` provides disaster recovery with an **RPO target < 1 minute** and **RTO target < 15 minutes**.
   - *Cross-Phase Boundary*: The exact container clustering manifests, Patroni daemon orchestration, and automated failover verification are formally recorded in `migration/DEFERRED-CROSS-PHASE-DEPENDENCIES.md` for **Phase 09 (Docker & Deployment)** and **Phase 11 (Cutover & Failure Testing)**.
8. **RabbitMQ Delivery Guarantees & Messaging Boundaries**:
   - RabbitMQ provides durable **at-least-once message delivery** under Quorum Queues, disk-backed persistence (`delivery_mode = 2`), and manual consumer acknowledgements (`basic.ack`).
   - RabbitMQ does **not** provide exactly-once execution. Duplicate message deliveries can occur during network retransmissions, broker restarts, or worker reconnections.
   - **Producer-Side Guarantee**: Transactional Outbox pattern (`outbox_events` table) guarantees that events are durably persisted in PostgreSQL in the same database transaction as the business state mutation. The Control Plane outbox relay publishes to RabbitMQ using Publisher Confirms, retrying until the broker acknowledges disk write.
   - **Consumer-Side Idempotency & Inbox**: Execution workers and Control Plane event consumers maintain consumer idempotency. Message deduplication is enforced using `execution_id` + `claim_generation`.
   - **Browser Automation Non-Idempotency**: Browser actions (clicks, typing, navigations) cannot be rolled back atomically. Worker crash recovery and duplicate message handling rely on claim generation lease fencing and post-ACK outcome reconciliation rather than raw message redelivery.

---

### 2.2 Worker-Dedicated Capability Routing, Single Active Consumer & Queue Lifecycle Topology

To guarantee that tasks reach only eligible workers without shared-queue message stealing or non-target worker dead-lettering, OpenAutomate deploys a **Worker-Dedicated Routing Architecture** with supported RabbitMQ queue-level single-active-consumer semantics:

```
┌────────────────────────────────────────────────────────────────────────┐
│                        Control Plane Dispatcher                        │
│          Matches: engine, version, channel, OS, features               │
│          Selects eligible worker and pins workerIncarnationId          │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │
                                    ▼
┌────────────────────────────────────────────────────────────────────────┐
│              Direct Exchange: openautomate.worker.dispatch             │
└───────┬───────────────────────────┼────────────────────────────┬───────┘
        │ routingKey:               │ routingKey:                │ routingKey:
        │ worker.openautomate-      │ worker.openautomate-       │ worker.openautomate-
        │ worker-chromium-1         │ worker-firefox-1           │ worker-webkit-1
        ▼                           ▼                            ▼
┌───────────────────────────┐┌───────────────────────────┐┌───────────────────────────┐
│       Quorum Queue        ││       Quorum Queue        ││       Quorum Queue        │
│ openautomate.execution.   ││ openautomate.execution.   ││ openautomate.execution.   │
│ worker.openautomate-      ││ worker.openautomate-      ││ worker.openautomate-      │
│ worker-chromium-1         ││ worker-firefox-1          ││ worker-webkit-1           │
│ (x-single-active-consumer)││ (x-single-active-consumer)││ (x-single-active-consumer)│
└─────────────┬─────────────┘└─────────────┬─────────────┘└─────────────┬─────────────┘
              │ basic.consume              │ basic.consume              │ basic.consume
              │ (exclusive = false)        │ (exclusive = false)        │ (exclusive = false)
              ▼                            ▼                            ▼
┌───────────────────────────┐┌───────────────────────────┐┌───────────────────────────┐
│openautomate-worker-       ││openautomate-worker-       ││openautomate-worker-       │
│chromium-1 Worker Daemon   ││firefox-1 Worker Daemon    ││webkit-1 Worker Daemon     │
│       (Prefetch: 4)       ││       (Prefetch: 4)       ││       (Prefetch: 4)       │
└───────────────────────────┘└───────────────────────────┘└───────────────────────────┘
```

#### 1. Supported Queue-Level Single Active Consumer vs. AMQP Consumer Exclusivity
To prevent message interleaving while supporting reliable container restarts, OpenAutomate defines strict, supported AMQP semantics:
- **Durable Quorum Queues**: Worker-dedicated queues are declared as durable Quorum Queues. RabbitMQ Quorum Queues strictly reject queue-level exclusivity declarations (`exclusive = true` at queue declaration throws an AMQP channel exception `403: precondition-failed`).
- **Queue-Level Single Active Consumer (`x-single-active-consumer: true`)**: Worker-dedicated queues are declared with the Single Active Consumer policy argument:
  ```yaml
  queue: openautomate.execution.worker.openautomate-worker-chromium-1
  arguments:
    x-queue-type: quorum
    x-delivery-limit: 3
    x-single-active-consumer: true
    x-dead-letter-exchange: openautomate.execution.dlx
  ```
- **Single Active Consumer vs. AMQP Consumer Exclusivity (`basic.consume(..., exclusive = true)`)**:
  - *Queue-Level Single Active Consumer*: RabbitMQ manages consumer channels registered on the queue, designating exactly **one** channel as the active consumer receiving dispatches. Additional consumer channels registered on the queue (such as a newly spawned container incarnation while the old connection is in socket teardown, or a standby worker instance) are held in standby. If the active consumer disconnects, closes its channel, or terminates, RabbitMQ automatically promotes the next registered consumer to active status without dropping or stranding messages.
  - *AMQP Consumer Exclusivity (`exclusive = true` on `basic.consume`)*: An AMQP client-side flag requesting exclusive access to the queue. If another consumer is already attached, or when a second consumer attempts to attach, RabbitMQ immediately raises an AMQP channel exception `access-refused`.
  - *Non-Interchangeability & Restart Lifecycle*: These two mechanisms are **fundamentally distinct and not interchangeable**. Using AMQP-level `exclusive = true` introduces a fatal operational defect during worker container restarts: if a restarted worker container connects to RabbitMQ before the broker's heartbeat detection finalizes TCP teardown of the dead container's connection, the new worker is rejected with `access-refused` and enters a crash loop.
  - *Standardized Implementation Contract*: OpenAutomate strictly standardizes on **queue-level `x-single-active-consumer: true`** on durable Quorum Queues, and worker daemons register standard non-exclusive consumers (`basic.consume(queue, autoAck = false)` with `exclusive = false`, `basic.qos(4)`). When a worker daemon restarts, its replacement connection registers cleanly alongside or immediately following the previous channel, and RabbitMQ promotes it to active consumer seamlessly.

#### 2. Standardized Worker Identifier & Queue Naming Contract
All routing identifiers, queue names, container hostnames, and registration messages adhere strictly to one uniform naming convention across the entire platform:
- **Worker Identifier**: `openautomate-worker-<engine>-<index>` (e.g. `openautomate-worker-chromium-1`, `openautomate-worker-firefox-1`, `openautomate-worker-webkit-1`).
- **AMQP Routing Key**: `worker.<workerId>` (e.g. `worker.openautomate-worker-chromium-1`).
- **Dedicated Queue Name**: `openautomate.execution.worker.<assignedWorkerId>` (e.g. `openautomate.execution.worker.openautomate-worker-chromium-1`).
- **Registration Exchange**: `openautomate.worker.registration` (Fan-out or Direct).
- **Worker Events Exchange**: `openautomate.worker.events` (Topic or Direct).
- **Worker Incarnation Identifier**: Monotonically assigned or UUIDv4 (e.g. `9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d`), generated fresh on every worker process startup.

#### 3. Complete Worker Capability Contract
Upon boot, each worker daemon establishes its AMQP connection and declares its operational capability contract:
```json
{
  "workerId": "openautomate-worker-chromium-1",
  "workerIncarnationId": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d",
  "supportedEngines": ["CHROMIUM"],
  "engineVersions": {
    "CHROMIUM": "131.0.6778.33"
  },
  "browserChannels": ["stable"],
  "osFamily": "LINUX_X86_64",
  "headfulSupported": false,
  "supportedFeatures": ["MOBILE_EMULATION", "NETWORK_INTERCEPTION", "TRACING", "VIDEO"],
  "concurrencySlots": 4,
  "registeredAt": "2026-11-07T00:00:00Z"
}
```

#### 4. Dispatched Task Contract
```json
{
  "executionId": "c3d4e5f6-a7b8-4c9d-0e1f-2a3b4c5d6e7f",
  "claimGeneration": 1,
  "assignedWorkerId": "openautomate-worker-chromium-1",
  "workerIncarnationId": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d",
  "requiredEngine": "CHROMIUM",
  "minEngineVersion": "130.0.0.0",
  "requiredChannel": "stable",
  "requiredOsFamily": "LINUX_X86_64",
  "requiresHeadful": false,
  "requiredFeatures": ["NETWORK_INTERCEPTION", "TRACING"],
  "viewportWidth": 1920,
  "viewportHeight": 1080,
  "timeoutSeconds": 300
}
```

#### 5. Queue Lifecycle Across Restarts, Crash-Safe Stale-Message Protocol & Assignment Recovery
1. **Durable Persistence Across Restarts**: The dedicated queue `openautomate.execution.worker.<assignedWorkerId>` is persistent and durable. When a worker daemon restarts, its queue is **retained**, preserving any queued messages.
2. **New Incarnation Taking Queue Ownership**: Upon restart, the worker generates a fresh `worker_incarnation_id` (UUIDv4) and connects to RabbitMQ. It registers a non-exclusive consumer (`basic.consume(..., autoAck = false)`). Under `x-single-active-consumer: true`, RabbitMQ promotes the newly connected channel to active consumer without channel contention.
3. **Crash-Safe Stale-Message Rejection Protocol**:
   - If a worker crashes while a task is in-flight or waiting in prefetch, RabbitMQ returns the unacknowledged message to the queue.
   - When the replacement worker incarnation consumes this message, it compares:
     `task.workerIncarnationId != self.workerIncarnationId`.
   - The worker recognizes that this task was addressed to a previous, dead incarnation.
   - **Crash-Safe Acknowledgement Order**: To eliminate any race or message loss:
     - **Step 1 (Publish Confirmed Event First)**: The worker publishes a `TASK_DISPATCH_REJECTED_STALE_INCARNATION` event containing `(executionId, claimGeneration, priorIncarnationId, newIncarnationId)` to `openautomate.worker.events` with AMQP Publisher Confirms enabled (`channel.waitForConfirmsOrDie()`).
     - **Step 2 (Acknowledge Stale Task Only After Confirmation)**: Only after RabbitMQ confirms broker receipt of the rejection event does the worker invoke `basic.ack` on the stale task message in the dedicated queue.
     - *Publisher Confirms vs. Control Plane Processing*: Broker confirmation proves solely that RabbitMQ accepted the rejection message into the exchange; it does not prove the Control Plane has processed or committed the event in PostgreSQL. The Control Plane processes rejection events idempotently on `(executionId, claimGeneration)`. If the worker crashes before `basic.ack`, RabbitMQ returns the task to the queue upon connection drop, and the replacement worker re-reads and repeats the rejection safely.
4. **Authoritative Conditional CAS Reassignment & Transactional Outbox (Closing the Crash Window)**:
   - **PostgreSQL as Sole Authoritative Authority**: Task assignment status, `claim_generation`, `assigned_worker_id`, `worker_incarnation_id`, and authoritative lease expiration timestamps are persisted durably in PostgreSQL table `executions`.
   - **Precise Timestamp Delineation**:
     - `dispatched_at`: When the dispatch was initiated or reassigned.
     - `claim_expires_at`: The authoritative dispatch lease expiration timestamp stored in PostgreSQL (not a documentation artifact like `dispatch_deadline`). It defines the exact instant when the worker's exclusive claim on the task expires if not renewed via active heartbeat.
     - `last_heartbeat_at`: When the assigned worker last reported task-level liveness (or `NULL` if no heartbeat has arrived yet).
     - `started_at`: When the worker transitioned the task to `RUNNING` (concrete evidence of external browser interaction).
   - **Worker Liveness vs. Execution Lease Relationship**:
     - *Daemon Liveness*: Tracked in `execution_workers.last_heartbeat_at` for the overall worker node daemon.
     - *Task Lease*: Tracked in `executions.claim_expires_at` and `executions.last_heartbeat_at` for task-level ownership.
     - While actively assigned, a healthy worker daemon emits periodic task heartbeats that extend `claim_expires_at = clock_timestamp() + INTERVAL '30 seconds'` and update `last_heartbeat_at = clock_timestamp()` under PostgreSQL row locking.
   - **Closing the Lost Notification Window**: If AMQP event transport is temporarily disrupted, or if the Control Plane experiences consumer lag or restarts before processing a rejection event, the task assignment is **not** lost:
     - The Control Plane runs an authoritative background task (`StaleExecutionAssignmentSweeperTask`, running every 15 seconds as part of `recoveryTaskScheduler`).
     - The sweeper operates inside a PostgreSQL database transaction (`@Transactional`).
     - It identifies candidate executions in `DISPATCHED` state where `started_at IS NULL` and `claim_expires_at <= clock_timestamp()`.
     - To prevent concurrent write races with worker heartbeats, task start callbacks, cancellation requests, or competing sweepers, the sweeper executes an **authoritative conditional CAS update** validating the complete expected assignment state:
       ```sql
       UPDATE executions
       SET claim_generation = claim_generation + 1,
           status = 'DISPATCHED',
           assigned_worker_id = :newWorkerId,
           worker_incarnation_id = :newWorkerIncarnationId,
           claimed_by_worker = :newWorkerId || ':' || :newWorkerIncarnationId,
           dispatched_at = clock_timestamp(),
           claim_expires_at = clock_timestamp() + INTERVAL '30 seconds',
           previous_worker_id = assigned_worker_id,
           previous_worker_incarnation_id = worker_incarnation_id,
           reassignment_count = reassignment_count + 1
       WHERE id = :executionId
         AND claim_generation = :expectedClaimGeneration
         AND status = 'DISPATCHED'
         AND assigned_worker_id = :expectedWorkerId
         AND worker_incarnation_id = :expectedWorkerIncarnationId
         AND claim_expires_at = :expectedClaimExpiresAt
         AND claim_expires_at <= clock_timestamp()
         AND last_heartbeat_at IS NOT DISTINCT FROM :expectedLastHeartbeatAt
         AND started_at IS NULL
         AND cancelled_at IS NULL
         AND completed_at IS NULL;
       ```
     - **Strict CAS Invariants**:
       - *Exactly-One-Row Condition*: The reassignment is valid if and only if `rowsUpdated == 1`.
       - *Lost Race Safety (Heartbeat, Start, or Cancellation)*: If `rowsUpdated == 0`, the execution state was concurrently advanced or refreshed. The sweeper treats zero affected rows as a lost race, aborts reassignment, and re-reads the authoritative database state. It **never overwrites a concurrently advanced or heartbeating execution state**:
         - *Exact Null-Safe Heartbeat Matching (`IS NOT DISTINCT FROM`)*: The predicate `last_heartbeat_at IS NOT DISTINCT FROM :expectedLastHeartbeatAt` guarantees strict, exact null-safe equality:
           - The current database heartbeat value must exactly equal the value observed by the sweeper when selecting the candidate.
           - `NULL` matches only `NULL` (i.e. `NULL IS NOT DISTINCT FROM NULL` is `TRUE`).
           - A non-`NULL` expected heartbeat cannot match a current database `NULL` (`FALSE`).
           - A `NULL` expected heartbeat cannot match a current database non-`NULL` (`FALSE`).
           - If a worker heartbeat arrives while the sweeper prepares reassignment, the heartbeat update extends `claim_expires_at` and updates `last_heartbeat_at`. The sweeper's CAS predicates `claim_expires_at = :expectedClaimExpiresAt` and `last_heartbeat_at IS NOT DISTINCT FROM :expectedLastHeartbeatAt` evaluate to `FALSE`; `rowsUpdated == 0`. The sweeper treats zero affected rows as a lost race and aborts.
         - *Concurrent Start Callback*: If the worker successfully initializes the browser session and emits `TASK_STARTED`, `status` transitions to `'RUNNING'` and `started_at` is populated. The sweeper's CAS predicates `status = 'DISPATCHED'` and `started_at IS NULL` evaluate to false; `rowsUpdated == 0`.
         - *Concurrent User Cancellation*: If an operator or user cancels the execution, `status` transitions to `'CANCELLED'` and `cancelled_at` is populated. The sweeper's CAS predicates evaluate to false; `rowsUpdated == 0`.
     - **Atomic Transactional Outbox Sealing**:
       - If and only if `rowsUpdated == 1`, the sweeper inserts an AMQP dispatch command into the transactional outbox table (`execution_dispatch_outbox`) within the **same PostgreSQL transaction**:
         ```sql
         INSERT INTO execution_dispatch_outbox (
             execution_id, claim_generation, assigned_worker_id,
             worker_incarnation_id, payload, status, created_at
         ) VALUES (
             :executionId, :newClaimGeneration, :newWorkerId,
             :newWorkerIncarnationId, :payload, 'PENDING', CURRENT_TIMESTAMP
         );
         ```
       - When the database transaction commits, the reassignment state and outbox record are sealed atomically.
       - An asynchronous outbox relay service publishes the dispatch to `openautomate.worker.dispatch` with routing key `worker.<newWorkerId>` using RabbitMQ Publisher Confirms (`channel.waitForConfirmsOrDie()`). If publication fails or the node crashes, outbox retries ensure eventual delivery without duplicate database state mutations.
5. **Delineation of Execution Semantics vs. Claim Fencing (No Exactly-Once Browser Execution Claim)**:
   - **No Exactly-Once Browser Execution**: OpenAutomate strictly rejects claims of "exactly-once browser execution" or "work is never executed twice." Monotonic claim generation and incarnation fencing in PostgreSQL guarantee that stale or superseded workers cannot commit state mutations to the database (`409 Conflict`), but database fencing cannot undo browser clicks, keystrokes, form submissions, navigation, or external API side effects that already took place in the target web application.
   - **Taxonomy of Execution Outcomes & Failure Handling**:
     1. *Duplicate AMQP Message Delivery*: Idempotently ignored by worker prefetch deduplication on `(executionId, claimGeneration)`.
     2. *Duplicate Dispatch Publication*: Transactional outbox deduplication ensures only one valid message is published per claim generation.
     3. *Concurrent Worker Claims*: Worker-dedicated routing + queue-level Single Active Consumer ensures only one worker consumer receives a task dispatch.
     4. *Stale Worker Callbacks*: Fenced by PostgreSQL conditional updates on `claim_generation` and `worker_incarnation_id`; stale submissions fail with `409 Conflict`.
     5. *Worker Crash Before Execution Begins* (`started_at IS NULL`, in queue/prefetch): Safely re-dispatchable because no browser actions took place and the conditional CAS confirms `started_at IS NULL`.
     6. *Worker Crash During Browser Execution* (`started_at IS NOT NULL`, steps executed): The worker process dies mid-test after performing external browser actions. When the lease expires, the status is `IN_PROGRESS` (not `DISPATCHED`). The Control Plane **strictly prohibits blind automatic re-execution of non-idempotent test steps**. The execution transitions to **`OUTCOME_UNKNOWN`** (or `EXECUTION_UNCERTAIN`), logging the last completed step and requiring explicit test-suite policy evaluation (e.g. `allow_non_idempotent_retry: false` marks test `FAILED`; `allow_non_idempotent_retry: true` re-runs from step 1 with explicit retry audit marker).
     7. *Worker Crash After Browser Actions but Before Result Persistence*: Browser steps succeeded in the external application, but the worker died before persisting results. Because results cannot be verified, the execution is marked **`OUTCOME_UNKNOWN`**; it is never silently re-executed without policy authorization.
     8. *Reassignment After Lease Expiration*: Permitted **only** when `started_at IS NULL` and `status == 'DISPATCHED'`. Once a worker has emitted `TASK_STARTED`, lease expiration triggers worker node recovery and marks the execution `OUTCOME_UNKNOWN`.
     9. *Execution Whose External Outcome Cannot Be Determined*: Retains `OUTCOME_UNKNOWN` permanently until reconciled by test-suite policy or DEV_ADMIN manual review.
6. **Corrected Stale-Event Failure Matrix (Exhaustive Crash and Delivery Scenarios)**:
   1. *Worker crashes before publishing rejection event*: The task remains unacknowledged in RabbitMQ. When the worker's TCP connection drops, RabbitMQ detects consumer death and returns the unacknowledged message to the queue head. When the replacement worker connects, it receives the task and executes the confirmed rejection protocol afresh.
   2. *Event publication fails or is not confirmed*: The worker does not call `basic.ack`. The task remains on the queue. If the worker encounters an unrecoverable AMQP channel or connection error, the channel/connection closes, and RabbitMQ redelivers the message to the active consumer.
   3. *Event is confirmed, then worker crashes before ACK*: The rejection event has safely reached RabbitMQ (and will be delivered to the Control Plane). The task message remains unacknowledged in the worker's queue. When the replacement worker connects, it consumes the redelivered task, observes the stale incarnation, and repeats the confirmed rejection protocol. The Control Plane processes the rejection event idempotently using `(executionId, claimGeneration)` deduplication, ensuring that duplicate rejection events are harmless.
   4. *Event confirmed and task ACKed, but Control Plane has not committed event*: The worker has removed the task from its queue, but the Control Plane has not yet committed the rejection (e.g. consumer lag, temporary Control Plane restart, or database delay). Here, the PostgreSQL recovery sweeper serves as the durable backstop: after dispatch lease expiry (`claim_expires_at <= clock_timestamp()`), the sweeper detects the un-started task and reassigns it via conditional CAS.
   5. *PostgreSQL reassignment commits, but dispatch publication fails*: The sweeper commits the CAS update and inserts the dispatch command into `execution_dispatch_outbox` in the same PostgreSQL transaction. If the subsequent AMQP publication fails or the node crashes, the transactional outbox relay retries publication until confirmed by RabbitMQ.
7. **Permanently Decommissioned Worker Cleanup**:
   - When an administrator permanently decommissions a worker via the Admin Operations Center (or when a worker remains offline for > 24 hours), the Control Plane deletes the dedicated queue:
     `channel.queueDelete("openautomate.execution.worker." + workerId)`.
   - Any pending unconsumed messages are re-queued to alternate workers by the Control Plane prior to deletion.
8. **No Compatible Worker Handling**:
   - If no active registered worker satisfies the task constraints, the task is **not** published to AMQP. It transitions to `QUEUED_PENDING_WORKER` in PostgreSQL with an authoritative deadline (default: 300s). If no compatible worker registers before the deadline, it fails cleanly with `ERROR_NO_COMPATIBLE_WORKER`. Tasks never black-hole or get stranded in RabbitMQ.

---

### 2.3 Redis Semantics: Bounded Ephemeral Recovery vs. Relational Authority

To eliminate architectural ambiguity, OpenAutomate strictly rejects blanket claims that all Redis state is reconstructible, and defines a genuinely short, bounded stale-authorization window:

| State Category | Technology & Instance | Authoritative Source | Durability Policy | Failover & Restart Behavior | Recovery Semantics & Downtime Behavior |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Progress Snapshots** | Redis State (`noeviction`, AOF) | PostgreSQL step results + RabbitMQ worker telemetry | Ephemeral (TTL: 1–24 hours) | On Redis restart, live snapshots reconstruct on-demand from PostgreSQL `step_execution_results` and in-flight worker AMQP telemetry. | **Reconstructible**: UI clients falling back to REST receive authoritative data from PostgreSQL during Redis reboot. Live streaming resumes upon STOMP reconnection. |
| **Session Revocation Epoch Cache** | Redis State (`noeviction`, AOF) | PostgreSQL `users.session_revocation_epoch` | Ephemeral (**Short TTL: 30 seconds**) | Cache is cold on reboot. On cache miss, `AccountStatusFilter` reads the authoritative epoch directly from PostgreSQL and repopulates Redis. | **Bounded Eventual Revocation (≤ 30s)**: Proactive cache invalidation (`DEL openautomate:session:epoch:<userId>`) is broadcast via transactional outbox upon epoch increment. If invalidation is delayed or lost, stale access is strictly bounded by the 30-second TTL. If Redis is down, `AccountStatusFilter` enforces **fail-closed** direct DB queries for every request. |
| **General API Rate Limits** | Redis State (`noeviction`, AOF) | Redis in-memory sliding window | Ephemeral (TTL: 1–60 minutes) | On Redis restart, general API request token buckets reset to baseline. | **Non-Reconstructible (Acceptable Reset)**: Minor transient burst capacity allowed after reboot; no business or security compromise. |
| **Security-Sensitive Auth Rate Limits** (Login, Password Reset, Bootstrap) | Redis State + PostgreSQL Durable Lockout Ledger | PostgreSQL `users.failed_login_attempts`, `users.locked_until`, `ip_lockout_records` | **Durable Relational Authority** | Redis restart **does NOT reset account lockouts**. The authoritative lockout state is checked synchronously against PostgreSQL. | **Dual-Layer Defense**: Redis provides sub-millisecond sliding-window throttling. If Redis restarts or is bypassed, PostgreSQL durable lockout tables strictly block brute-force attempts. Authentication security controls never silently reset. |
| **Real-Time UI Fan-Out Relay** | Redis Pub/Sub (`openautomate.progress.events`) | Transient message frames | **Zero Durability** (Unbuffered) | Redis restart drops transient in-flight frames. Pub/Sub does not buffer or retain messages. | **Non-Reconstructible (Self-Healing)**: Browser clients detect STOMP disconnect, reconnect with exponential backoff, fetch current full state via REST from PostgreSQL, and resume live listening. |

#### Sensitive Operations Direct Database Revalidation
Highly privileged or destructive operations (**ownership transfer, worker draining, workspace pruning, user deactivation, changing platform roles**) **bypass the Redis session cache entirely**. Their endpoints synchronously query PostgreSQL for the user's active status and `session_revocation_epoch`, guaranteeing **zero stale-authorization window** for all sensitive operations.

---

### 2.4 Centralized Observability Pipeline Architecture

The platform provides a unified telemetry pipeline ensuring identical observability capabilities across all three browser worker types (`WorkerChromium`, `WorkerFirefox`, `WorkerWebKit`), the Control Plane, and host-level daemons:

```
┌────────────────────────────────────────────────────────────────────────┐
│                           Telemetry Sources                            │
├───────────────────┬───────────────────┬───────────────────┬────────────┤
│   Control Plane   │  Worker Daemons   │  Playwright Core  │ Host Agent │
│ (Java 21/Boot 4.1)│(Cr / Fx / WebKit) │  (Browser Logs)   │ (Host Ops) │
└─────────┬─────────┴─────────┬─────────┴─────────┬─────────┴─────┬──────┘
          │                   │                   │               │
          │ OTLP              │ OTLP              │ CDP/Console   │ OTLP
          ▼                   ▼                   ▼               ▼
┌────────────────────────────────────────────────────────────────────────┐
│                   Grafana Alloy / OpenTelemetry Collector              │
│       Receives, batches, enriches with tenant/worker metadata          │
└─────────┬───────────────────────────┼───────────────────────────┬──────┘
          │ Metrics                   │ Structured Logs           │ Traces
          ▼                           ▼                           ▼
┌──────────────────┐        ┌──────────────────┐        ┌────────────────┐
│ Prometheus TSDB  │        │   Grafana Loki   │        │  Grafana Tempo │
│ Rate, Latency,   │        │ JSON Lines, Host,│        │ Distributed    │
│ Pool Saturation  │        │ Container, Step  │        │ Trace Spans    │
└─────────┬────────┘        └─────────┬────────┘        └────────┬───────┘
          │                           │                          │
          └─────────────────────┬─────┴──────────────────────────┘
                                ▼
                    ┌────────────────────────┐
                    │       Grafana UI       │
                    │ Unified Correlation    │
                    │ Dashboards (DEV_ADMIN) │
                    └────────────────────────┘
```

#### 1. Signal Separation & Pipeline Integrity
- **Metrics**: Control Plane and worker daemons export Micrometer/OpenTelemetry metrics (JVM memory, GC pauses, Playwright active browser instances, HTTP request rates, AMQP consumer lag) pushed over OTLP to Grafana Alloy, scraped into Prometheus. Spring Boot Actuator endpoints provide container-local health indicators, but **Actuator does not replace centralized TSDB metrics collection**.
- **Structured Logs**: Application, worker daemons, and browser console logs are emitted as structured JSON (including `timestamp`, `level`, `service`, `workerId`, `executionId`, `traceId`, `spanId`). Alloy ships logs directly to Grafana Loki. Local file tailing is permanently retired.
- **Distributed Tracing**: OpenTelemetry instrumentation propagates `traceparent` headers across HTTP requests, RabbitMQ message headers (`x-trace-id`), and async worker execution spans. Spans are streamed to Grafana Tempo, enabling click-to-trace investigation from the Admin Operations Center.

---

## 3. Platform Governance & The DEV_ADMIN Role Model

OpenAutomate implements an enterprise three-tier platform authorization model:

```
ROLE_DEV_ADMIN (Platform Technical Owner - Exactly One Active Account)
       │
       ▼
ROLE_ADMIN (Operations & Team Administrator - Multiple Accounts)
       │
       ▼
ROLE_USER (Automation Engineer & Project Member - Multiple Accounts)
```

### 3.1 Role Hierarchy & Permission Boundaries
- **`ROLE_DEV_ADMIN` (Platform Technical Owner)**:
  - Exactly one active account holding authoritative governance over the entire OpenAutomate deployment.
  - Exclusive access to: Platform Ownership Transfer, Grid Worker Management & Draining, Dispatch Queue Priority Override, Centralized Log Exploration, Workspace Filesystem Maintenance, Platform DLQ Management, Emergency Maintenance, and Observability Configuration.
  - Cannot be assigned, modified, or revoked by ordinary `ROLE_ADMIN` users.
- **`ROLE_ADMIN` (Platform Administrator)**:
  - Manages standard enterprise operational resources: Users, Project Provisioning, Teams, Service Accounts, and High-Level Audit Logs.
  - Strictly prohibited from: self-promoting to `ROLE_DEV_ADMIN`, assigning `ROLE_DEV_ADMIN` to any user, initiating ownership transfers, modifying bootstrap state, or accessing platform-level diagnostic maintenance tools.
- **`ROLE_USER` (Base Platform User)**:
  - Standard user account. Permissions within projects are governed by `project_memberships` (`OWNER`, `MAINTAINER`, `VIEWER`).

---

## 4. Mandatory First-User Deployment Bootstrap

### 4.1 Deployment Bootstrap Lifecycle & Singleton Protection

When OpenAutomate deploys on a fresh PostgreSQL 18.3 database, the bootstrap state is established without runtime application parameter injection:

#### 1. Flyway Migration Responsibility (`V1__init_bootstrap_state.sql`)
Flyway creates the schema and initializes the singleton bootstrap-state row with static, deterministic values:
```sql
CREATE TABLE platform_bootstrap_state (
    id VARCHAR(32) PRIMARY KEY DEFAULT 'GLOBAL_PLATFORM_STATE',
    is_bootstrapped BOOLEAN NOT NULL DEFAULT FALSE,
    dev_admin_user_id UUID REFERENCES users(id) ON DELETE RESTRICT,
    bootstrap_token_hash VARCHAR(255),
    token_status VARCHAR(32) NOT NULL DEFAULT 'UNPROVISIONED' 
        CHECK (token_status IN ('UNPROVISIONED', 'ISSUED', 'CONSUMED', 'REVOKED')),
    token_issued_at TIMESTAMPTZ,
    bootstrapped_at TIMESTAMPTZ,
    client_ip VARCHAR(45),
    user_agent VARCHAR(512),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_platform_bootstrap_singleton CHECK (id = 'GLOBAL_PLATFORM_STATE')
);

-- Seed singleton state: unbootstrapped, no pre-seeded hash
INSERT INTO platform_bootstrap_state (
    id, is_bootstrapped, dev_admin_user_id, bootstrap_token_hash, token_status, bootstrapped_at
) VALUES ('GLOBAL_PLATFORM_STATE', FALSE, NULL, NULL, 'UNPROVISIONED', NULL);
```

#### 2. Singleton Row Protection & Database Permissions
To prevent accidental or malicious alteration of the bootstrap anchor:
- **Check Constraint**: `CHECK (id = 'GLOBAL_PLATFORM_STATE')` ensures no second row can ever be inserted.
- **Database Privilege Boundaries**:
  ```sql
  REVOKE DELETE, TRUNCATE, INSERT ON platform_bootstrap_state FROM openautomate_app;
  GRANT SELECT, UPDATE(dev_admin_user_id, bootstrap_token_hash, token_status, token_issued_at, is_bootstrapped, bootstrapped_at, client_ip, user_agent) 
  ON platform_bootstrap_state TO openautomate_app;
  ```
- **Constraint Trigger Defense**: The deferred constraint trigger (§6.2) blocks any operation that deletes the anchor row or commits an inconsistent owner state.

#### 3. Platform Operational Gate
While `is_bootstrapped == FALSE`:
- All standard operational APIs (test suites, executions, workspaces, projects) reject incoming traffic with `503 Service Unavailable (PLATFORM_NOT_INITIALIZED)`.
- The platform accepts requests strictly at `POST /api/v1/auth/bootstrap-dev-admin` and health checks at `/actuator/health`.
- Standard public registration (`POST /api/v1/auth/register`) is blocked.

---

### 4.2 Complete Crash-Safe Token Provisioning & Reset State Machine

Because database transactions and local filesystem writes reside in independent failure domains, the system must handle intermediate crashes without stranding hashes or silently replacing tokens.

```
┌────────────────────────────────────────────────────────────────────────┐
│            PlatformBootstrapInitializer Startup Sequence               │
└──────────────────────────────────┬─────────────────────────────────────┘
                                   │
                                   ▼
          Acquire Exclusive Row Mutex Lock:
          SELECT is_bootstrapped, bootstrap_token_hash, token_status 
          FROM platform_bootstrap_state WHERE id = 'GLOBAL_PLATFORM_STATE' FOR UPDATE
                                   │
       ┌───────────────────────────┴───────────────────────────┐
       ▼                                                       ▼
is_bootstrapped == TRUE                                 is_bootstrapped == FALSE
       │                                                       │
[Exit Initializer]                                             ▼
(Platform Operational)                          Evaluate (token_status, file_exists):
                                                ┌───────────────────────┬───────────────────────┬───────────────────────┐
                                                ▼                       ▼                       ▼                       ▼
                                       (UNPROVISIONED, false)   (ISSUED, true)          (ISSUED, false)         (REVOKED, any)
                                                │                       │                       │                       │
                                       [Provision Step A:       [Token Active &         [Fatal Startup Blocker: [Re-provisioning
                                        Write .tmp & fsync]      Recoverable]            Token Hash in DB but    Sequence after
                                       [Provision Step B:       [Exit Initializer]       File Missing!]          Explicit Reset:
                                        Atomic rename 0600]     (Awaiting first user)   [Fail-fast: Require CLI  Wipe stale file,
                                       [Provision Step C:                                manual reset]           write fresh token,
                                        Commit DB Hash 'ISSUED']                                                 commit new hash]
```

#### 1. Independent Failure Domain Analysis & Ordering
- **Failure Window 1 (File Written, DB Not Committed)**: If the token file is created first and the container crashes before the DB commit, an orphan token file exists while the database remains `UNPROVISIONED`.
  - *Recovery*: On restart, the application detects `token_status == 'UNPROVISIONED'` while the file exists. It securely wipes and unlinks the orphan file, emits `BOOTSTRAP_ORPHAN_FILE_PURGED` to the audit log, and starts clean provisioning.
- **Failure Window 2 (DB Committed, File Lost / Crash Before fsync)**: If the DB hash were committed before the file was durable, a crash leaves an active hash in the database with no recoverable plaintext token on disk.
  - *Protection*: The provisioning protocol strictly enforces **File-First Durable Sync**:
    1. Generates 256-bit cryptographically secure random entropy using `java.security.SecureRandom` (64-character hexadecimal string).
    2. Writes the token to a temporary file: `/data/openautomate/secrets/bootstrap.token.tmp` with POSIX permissions `0600` (`openautomate:openautomate`).
    3. Calls `FileChannel.force(true)` (`fsync`) on the file descriptor and parent directory to ensure disk durability.
    4. Atomically renames `/data/openautomate/secrets/bootstrap.token.tmp` to `bootstrap.token` using atomic move (`Files.move(..., ATOMIC_MOVE)`).
    5. In the same database transaction holding the `GLOBAL_PLATFORM_STATE` row lock, computes BCrypt hash (cost factor 12) and executes:
       ```sql
       UPDATE platform_bootstrap_state 
       SET bootstrap_token_hash = :saltedHash,
           token_status = 'ISSUED',
           token_issued_at = clock_timestamp()
       WHERE id = 'GLOBAL_PLATFORM_STATE' AND is_bootstrapped = FALSE;
       ```
    6. Commits the database transaction.

#### 2. Startup Behavior for Every Intermediate State & REVOKED Lifecycle

| Database State | Token File on Disk | Diagnostic Classification | Automated / Operator Action Taken | Audit Event Emitted |
| :--- | :--- | :--- | :--- | :--- |
| `is_bootstrapped=FALSE`<br/>`token_status=UNPROVISIONED` | File absent | **State 1: Clean Fresh Deployment** | Executes File-First Durable Sync steps 1–6. Generates token, persists file `0600`, commits DB hash `ISSUED`. | `BOOTSTRAP_TOKEN_INITIALIZED` |
| `is_bootstrapped=FALSE`<br/>`token_status=UNPROVISIONED` | File present | **State 4: Uncommitted Orphan File** | Crash occurred before Step 5. Wipes and unlinks orphan file. Re-enters State 1 clean provisioning. | `BOOTSTRAP_ORPHAN_FILE_PURGED` |
| `is_bootstrapped=FALSE`<br/>`token_status=ISSUED` | File present & valid | **State 2: Pending Registration** | Token is safely active and awaiting operator consumption. Exits initializer cleanly. **Does NOT regenerate or rotate**. | None (Idempotent bypass) |
| `is_bootstrapped=FALSE`<br/>`token_status=ISSUED` | File missing | **State 3: Unrecoverable Active Token** | Crash after commit or operator deleted file before registration. **Refuses silent token replacement**. Control Plane aborts startup with exit code `1` and fatal log. | `BOOTSTRAP_TOKEN_FILE_MISSING` |
| `is_bootstrapped=FALSE`<br/>`token_status=REVOKED` | Any state | **State 6: Re-provisioning After Reset** | Wipes any stale file, executes File-First Durable Sync, transitions `token_status -> 'ISSUED'`, commits fresh hash. | `BOOTSTRAP_TOKEN_REPROVISIONED_AFTER_RESET` |
| `is_bootstrapped=TRUE` | Any state | **State 5: Platform Operational** | Platform already initialized. If any residual file exists, it is wiped and unlinked. Initializer exits. | `BOOTSTRAP_TOKEN_CLEANUP` |

#### 3. Operator-Authorized Token Reset CLI Protocol
In State 3, the platform **strictly forbids silent token rotation**, preventing an attacker from displacing an active token. An authorized host operator must explicitly authorize a token reset:
```bash
/usr/local/bin/openautomate-admin reset-bootstrap-token \
    --reason="Token file lost on host during storage remount prior to initial registration"
```
- **Operator Authentication**: Executable strictly by root or members of the `openautomate-admin` OS group (`0750 root:openautomate-admin`). Operator identity is audited via POSIX UID and PAM session tracking.
- **Database Action**:
  ```sql
  UPDATE platform_bootstrap_state 
  SET bootstrap_token_hash = NULL,
      token_status = 'REVOKED',
      token_issued_at = NULL
  WHERE id = 'GLOBAL_PLATFORM_STATE' AND is_bootstrapped = FALSE;
  ```
- **Filesystem Cleanup**: The CLI overwrites `/data/openautomate/secrets/bootstrap.token` with zeroes and unlinks it (if present).
- **Audit Trail**: Logs `BOOTSTRAP_TOKEN_EXPLICIT_RESET` in `security_audit_events`.
- **Subsequent Boot**: When the Control Plane boots, it encounters `token_status == 'REVOKED'` (State 6) under the `GLOBAL_PLATFORM_STATE FOR UPDATE` lock, wiping any remnants and cleanly provisioning a fresh token via File-First Durable Sync.

---

### 4.3 Atomic First-Registration Transaction & Secret Erasure

The first user registers by providing the bootstrap token to `POST /api/v1/auth/bootstrap-dev-admin`:

```sql
BEGIN;

-- Step 1: Acquire exclusive mutex lock on singleton bootstrap state record (Order Position 1)
SELECT id, is_bootstrapped, bootstrap_token_hash, token_status
FROM platform_bootstrap_state 
WHERE id = 'GLOBAL_PLATFORM_STATE' 
FOR UPDATE;

-- Step 2: Validate bootstrap status and token verification
-- If is_bootstrapped == TRUE, abort with 409 Conflict (PLATFORM_ALREADY_BOOTSTRAPPED)
-- If token_status != 'ISSUED', abort with 400 Bad Request
-- Perform constant-time BCrypt verification: BCrypt.checkpw(rawToken, bootstrap_token_hash)
-- If verification fails, abort with 401 Unauthorized (INVALID_BOOTSTRAP_TOKEN)

-- Step 3: Insert initial user account into users table (Order Position 2)
INSERT INTO users (
    id, email, password_hash, full_name, status,
    session_revocation_epoch, created_at, updated_at
) VALUES (
    :userId, :email, :passwordHash, :fullName, 'ACTIVE',
    1, clock_timestamp(), clock_timestamp()
);

-- Step 4: Grant initial platform roles (Order Position 3)
INSERT INTO user_platform_roles (user_id, role, assigned_at)
VALUES 
    (:userId, 'ROLE_DEV_ADMIN', clock_timestamp()),
    (:userId, 'ROLE_USER', clock_timestamp());

-- Step 5: Commit ownership anchor, invalidate token, and permanently close bootstrap
UPDATE platform_bootstrap_state 
SET is_bootstrapped = TRUE,
    dev_admin_user_id = :userId,
    bootstrap_token_hash = NULL,
    token_status = 'CONSUMED',
    bootstrapped_at = clock_timestamp(),
    client_ip = :clientIp,
    user_agent = :userAgent
WHERE id = 'GLOBAL_PLATFORM_STATE';

-- Step 6: Record immutable audit event
INSERT INTO security_audit_events (
    event_type, actor_user_id, actor_username, target_resource, target_id,
    client_ip, user_agent, description, created_at
) VALUES (
    'DEV_ADMIN_INITIAL_BOOTSTRAP', :userId, :email, 'platform_bootstrap_state', 'GLOBAL_PLATFORM_STATE',
    :clientIp, :userAgent, 'Initial platform owner registered successfully via bootstrap token', clock_timestamp()
);

COMMIT;
```

#### Realistic Secret Erasure & Lifecycle Guarantees
- **Primary Defense (Cryptographic Invalidation)**: Step 5 sets `bootstrap_token_hash = NULL` and `token_status = 'CONSUMED'` inside the atomic transaction. Once committed, the bootstrap token is permanently dead in PostgreSQL. Even if the raw token string were intercepted subsequently, it cannot authenticate or be re-activated.
- **Physical Erasure Reality**: The application unlinks `/data/openautomate/secrets/bootstrap.token` after zeroing its memory buffers. OpenAutomate **does not claim** that zeroing an application file guarantees physical overwrite of underlying flash blocks on modern storage (due to SSD wear leveling, ext4/XFS filesystem journaling, and copy-on-write volume snapshots). Cryptographic hash erasure in the database is the primary authoritative security barrier; file unlinking is defense-in-depth hygiene.

---

## 5. Atomic Ownership Transfer with Role Preservation

### 5.1 Safe 5-Case Role-Transfer Matrix

When the current `DEV_ADMIN` transfers platform ownership to a designated active target user, the transaction must safely handle all permutations of existing roles without violating composite primary key `(user_id, role)`, without violating the `uk_single_active_dev_admin` partial index, and without destroying unrelated roles (`ROLE_USER`) or project memberships (`project_memberships`):

| Case # | Former DEV_ADMIN Initial Roles | Target User Initial Roles | Transition Action Taken | Resulting Former Roles | Resulting Target Roles |
| :---: | :--- | :--- | :--- | :--- | :--- |
| **Case 1** | `ROLE_DEV_ADMIN` only | `ROLE_USER` only | Former: update `ROLE_DEV_ADMIN -> ROLE_ADMIN`.<br/>Target: insert `ROLE_DEV_ADMIN`. | `ROLE_ADMIN` | `ROLE_DEV_ADMIN`, `ROLE_USER` |
| **Case 2** | `ROLE_DEV_ADMIN`, `ROLE_ADMIN` | `ROLE_USER` only | Former: delete `ROLE_DEV_ADMIN` (retains `ROLE_ADMIN`).<br/>Target: insert `ROLE_DEV_ADMIN`. | `ROLE_ADMIN` | `ROLE_DEV_ADMIN`, `ROLE_USER` |
| **Case 3** | `ROLE_DEV_ADMIN` only | `ROLE_ADMIN` only | Former: update `ROLE_DEV_ADMIN -> ROLE_ADMIN`.<br/>Target: update `ROLE_ADMIN -> ROLE_DEV_ADMIN`. | `ROLE_ADMIN` | `ROLE_DEV_ADMIN` |
| **Case 4** | `ROLE_DEV_ADMIN`, `ROLE_ADMIN` | `ROLE_ADMIN`, `ROLE_USER` | Former: delete `ROLE_DEV_ADMIN` (retains `ROLE_ADMIN`).<br/>Target: update `ROLE_ADMIN -> ROLE_DEV_ADMIN`. | `ROLE_ADMIN` | `ROLE_DEV_ADMIN`, `ROLE_USER` |
| **Case 5** | `ROLE_DEV_ADMIN` only | `ROLE_ADMIN`, `ROLE_USER` | Former: update `ROLE_DEV_ADMIN -> ROLE_ADMIN`.<br/>Target: update `ROLE_ADMIN -> ROLE_DEV_ADMIN`. | `ROLE_ADMIN` | `ROLE_DEV_ADMIN`, `ROLE_USER` |

---

### 5.2 Canonical Global Lock Order & Authoritative 12-Step Transfer Transaction

To eliminate all possibility of deadlock between normal user-initiated transfers and host emergency recovery, OpenAutomate defines **One Canonical Global Lock Order**:

```
Order Position 1: platform_bootstrap_state WHERE id = 'GLOBAL_PLATFORM_STATE' FOR UPDATE (Global Mutex)
Order Position 2: users WHERE id IN (:userA, :userB) ORDER BY id ASC FOR UPDATE (Ascending User Rows)
Order Position 3: user_platform_roles WHERE user_id IN (:userA, :userB) ORDER BY user_id ASC, role ASC FOR UPDATE (Ascending Roles)
```

The user-initiated transfer transaction adheres strictly to this canonical ordering:

```sql
BEGIN;

-- Step 1: Acquire exclusive lock on singleton bootstrap state record (Order Position 1)
-- Acts as a global mutex serializing ALL transfers (normal web transfers and emergency CLI recovery)
SELECT id, is_bootstrapped, dev_admin_user_id
FROM platform_bootstrap_state
WHERE id = 'GLOBAL_PLATFORM_STATE'
FOR UPDATE;

-- Step 2: Verify caller remains the authoritative platform owner
-- If dev_admin_user_id != :formerUserId, rollback immediately with 409 Conflict (CALLER_NOT_CURRENT_OWNER)

-- Step 3: Acquire exclusive row locks on users in deterministic ascending ID order (Order Position 2)
-- Prevents reciprocal lock cycles: locks min(:formerUserId, :targetUserId) then max(:formerUserId, :targetUserId)
SELECT id, email, status, session_revocation_epoch
FROM users 
WHERE id IN (:formerUserId, :targetUserId) 
ORDER BY id ASC 
FOR UPDATE;

-- Step 4: Verify platform is bootstrapped and target user is active
-- Assert is_bootstrapped == TRUE (if FALSE, rollback with 400 Bad Request)
-- Assert target user status == 'ACTIVE' (if 'SUSPENDED' or 'DEACTIVATED', rollback with 422 Unprocessable Entity)
-- Assert :formerUserId != :targetUserId (self-transfer prohibited)

-- Step 5: Lock current role mappings for both users in deterministic order (Order Position 3)
SELECT user_id, role 
FROM user_platform_roles 
WHERE user_id IN (:formerUserId, :targetUserId) 
ORDER BY user_id ASC, role ASC
FOR UPDATE;

-- Step 6: Revalidate role preconditions in locked state:
-- - Assert former owner holds 'ROLE_DEV_ADMIN'
-- - Assert target user does NOT hold 'ROLE_DEV_ADMIN'
-- - Assert target user holds at least one base platform role ('ROLE_USER' or 'ROLE_ADMIN')

-- Step 7: Demote/relieve former owner of ROLE_DEV_ADMIN FIRST (respects uk_single_active_dev_admin)
IF former_already_has_admin THEN
    DELETE FROM user_platform_roles 
    WHERE user_id = :formerUserId AND role = 'ROLE_DEV_ADMIN';
ELSE
    UPDATE user_platform_roles 
    SET role = 'ROLE_ADMIN', assigned_at = clock_timestamp() 
    WHERE user_id = :formerUserId AND role = 'ROLE_DEV_ADMIN';
END IF;

-- Step 8: Elevate target user to ROLE_DEV_ADMIN
IF target_already_has_admin THEN
    UPDATE user_platform_roles 
    SET role = 'ROLE_DEV_ADMIN', assigned_at = clock_timestamp() 
    WHERE user_id = :targetUserId AND role = 'ROLE_ADMIN';
ELSE
    INSERT INTO user_platform_roles (user_id, role, assigned_at)
    VALUES (:targetUserId, 'ROLE_DEV_ADMIN', clock_timestamp());
END IF;

-- Step 9: Update singleton bootstrap anchor to target user
UPDATE platform_bootstrap_state 
SET dev_admin_user_id = :targetUserId 
WHERE id = 'GLOBAL_PLATFORM_STATE';

-- Step 10: Increment session revocation epochs for BOTH users
-- Forces immediate session invalidation across all nodes via AccountStatusFilter
UPDATE users 
SET session_revocation_epoch = session_revocation_epoch + 1, updated_at = clock_timestamp() 
WHERE id IN (:formerUserId, :targetUserId);

-- Step 11: Persist immutable transfer history record
INSERT INTO dev_admin_transfer_history (
    prior_dev_admin_id, new_dev_admin_id, initiated_by, operator_id,
    transfer_type, reason, client_ip, created_at
) VALUES (
    :formerUserId, :targetUserId, :formerUserId, NULL,
    'USER_INITIATED', :reason, :clientIp, clock_timestamp()
);

-- Step 12: Record immutable security audit event
INSERT INTO security_audit_events (
    event_type, actor_user_id, actor_username, target_resource, target_id,
    client_ip, user_agent, description, created_at
) VALUES (
    'DEV_ADMIN_OWNERSHIP_TRANSFERRED', :formerUserId, :formerUserEmail, 'users', :targetUserId::text,
    :clientIp, :userAgent, :reason, clock_timestamp()
);

COMMIT;
```

---

### 5.3 Concurrency Serialization & Mathematical Deadlock Immunity

The canonical lock hierarchy provides mathematical deadlock immunity across all transfer vectors:

1. **Global Single-Entry Serialization (Order Position 1)**: Both normal transfers and emergency CLI recovery acquire `platform_bootstrap_state WHERE id = 'GLOBAL_PLATFORM_STATE' FOR UPDATE` as their first database lock. Because `platform_bootstrap_state` contains exactly one row, this acts as a global mutex. At most one transaction can enter the transfer protocol at any instant platform-wide. Any concurrent transfer transaction (normal or emergency) blocks at Order Position 1 before acquiring any user or role row locks.
2. **Deterministic Multi-Row Ordering (Order Positions 2 & 3)**: Inside the critical section, user rows are locked strictly in ascending primary key order (`min(A, B)` then `max(A, B)`), and role rows are locked strictly by `(user_id ASC, role ASC)`.
3. **Impossibility of Inverted Lock Acquisition**: Because the singleton mutex is acquired first by all transfer operations, two concurrent transfers cannot acquire user and state locks in opposing orders. Reciprocal transfers (A->B vs B->A) are serialized at the singleton: the first acquires the lock, completes the transfer; the second unblocks, detects that the caller is no longer the active owner, and cleanly aborts with `409 Conflict`. Circular wait cycles (`40P01: deadlock_detected`) are physically impossible.

---

## 6. Active Owner Invariant, Comprehensive Database Serialization & Emergency Recovery

### 6.1 The Complete DEV_ADMIN Invariant

When the platform is bootstrapped (`platform_bootstrap_state.is_bootstrapped == TRUE`), the following composite invariant must hold true across all database states:

$$\begin{aligned}
1. &\quad \big|\{ r \in \texttt{user\_platform\_roles} \mid r.\texttt{role} = \text{'ROLE\_DEV\_ADMIN'} \}\big| = 1 \\
2. &\quad \forall r \in \texttt{user\_platform\_roles} \text{ where } r.\texttt{role} = \text{'ROLE\_DEV\_ADMIN'} \implies r.\texttt{user\_id} = \texttt{platform\_bootstrap\_state.dev\_admin\_user_id} \\
3. &\quad \exists u \in \texttt{users} \mid u.\texttt{id} = \texttt{platform\_bootstrap\_state.dev\_admin\_user_id} \land u.\texttt{status} = \text{'ACTIVE'} \\
4. &\quad \text{The singleton ownership anchor and active role mapping remain synchronized at all times.} \\
5. &\quad \text{No transaction can commit a partially transferred, orphaned, or unowned platform state.}
\end{aligned}$$

---

### 6.2 Comprehensive Database-Enforced Serialization Across All Three Tables

A deferred trigger alone validates the settled state only at commit; it does not prevent concurrent direct SQL sessions from executing un-serialized writes. To guarantee that **all invariant-changing operations acquire the singleton mutex before acquiring user or role row locks**, OpenAutomate defines an enforceable database-level write protocol across all three participating tables:

```
┌────────────────────────────────────────────────────────────────────────┐
│ 1. platform_bootstrap_state (Order Position 1 - Global Mutex)          │
│    • DML UPDATE inherently acquires row lock on GLOBAL_PLATFORM_STATE  │
│    • BEFORE DELETE OR TRUNCATE trigger: immediately raises exception   │
│    • Privilege: REVOKE INSERT, DELETE, TRUNCATE FROM openautomate_app  │
├────────────────────────────────────────────────────────────────────────┤
│ 2. users (Order Position 2 - Ascending User Locks)                     │
│    • BEFORE UPDATE OF status trigger: if updating DEV_ADMIN status     │
│      away from ACTIVE, locks singleton mutex FOR UPDATE, then ABORTS   │
│    • FOREIGN KEY ... ON DELETE RESTRICT blocks deleting DEV_ADMIN      │
├────────────────────────────────────────────────────────────────────────┤
│ 3. user_platform_roles (Order Position 3 - Ascending Role Locks)       │
│    • BEFORE INSERT OR UPDATE OR DELETE trigger: if touching            │
│      ROLE_DEV_ADMIN, locks singleton mutex FOR UPDATE as Order Pos 1   │
│    • Partial unique index uk_single_active_dev_admin (at-most-one)     │
├────────────────────────────────────────────────────────────────────────┤
│ 4. Deferred Invariant Trigger at COMMIT (Final State Validation)       │
│    • check_dev_admin_invariants() validates full composite invariant   │
└────────────────────────────────────────────────────────────────────────┘
```

#### 1. Table 1 (`platform_bootstrap_state`): Anchor Mutation & Deletion Protection
Any direct or application `UPDATE` on `platform_bootstrap_state` automatically acquires an exclusive row lock on `id = 'GLOBAL_PLATFORM_STATE'` (Order Position 1). To prevent deletion or insertion:
```sql
CREATE OR REPLACE FUNCTION prevent_bootstrap_state_deletion()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'Deletion or truncation of GLOBAL_PLATFORM_STATE is strictly prohibited'
        USING ERRCODE = 'restrict_violation';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_prevent_bootstrap_deletion
BEFORE DELETE OR TRUNCATE ON platform_bootstrap_state
FOR EACH STATEMENT EXECUTE FUNCTION prevent_bootstrap_state_deletion();
```

#### 2. Table 2 (`users`): Serialized Status Mutations Affecting DEV_ADMIN
If a direct SQL writer executes `UPDATE users SET status = 'SUSPENDED'` or `DEACTIVATED` on the active owner, a `BEFORE UPDATE` trigger intercepts the mutation:
```sql
CREATE OR REPLACE FUNCTION serialize_user_status_mutations()
RETURNS TRIGGER AS $$
DECLARE
    v_dev_admin_id UUID;
BEGIN
    IF NEW.status IS DISTINCT FROM OLD.status AND NEW.status != 'ACTIVE' THEN
        -- Check if user being modified is currently the platform DEV_ADMIN
        SELECT dev_admin_user_id INTO v_dev_admin_id
        FROM platform_bootstrap_state
        WHERE id = 'GLOBAL_PLATFORM_STATE' AND is_bootstrapped = TRUE;

        IF v_dev_admin_id = OLD.id THEN
            -- Acquire singleton mutex first to obey canonical lock order
            PERFORM 1 FROM platform_bootstrap_state
            WHERE id = 'GLOBAL_PLATFORM_STATE' FOR UPDATE;

            -- Reject status deactivation of active owner
            RAISE EXCEPTION 'Cannot suspend or deactivate active DEV_ADMIN (user_id: %). Ownership must be transferred first.', OLD.id
                USING ERRCODE = 'restrict_violation';
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_serialize_user_status_mutations
BEFORE UPDATE OF status ON users
FOR EACH ROW EXECUTE FUNCTION serialize_user_status_mutations();
```

#### 3. Table 3 (`user_platform_roles`): Direct SQL Role Serialization
If any statement attempts to insert, update, or delete a row with `role = 'ROLE_DEV_ADMIN'`, the `BEFORE` trigger acquires the singleton mutex before row modification:
```sql
CREATE OR REPLACE FUNCTION serialize_dev_admin_mutations()
RETURNS TRIGGER AS $$
BEGIN
    IF (TG_OP = 'INSERT' AND NEW.role = 'ROLE_DEV_ADMIN') OR
       (TG_OP = 'UPDATE' AND (OLD.role = 'ROLE_DEV_ADMIN' OR NEW.role = 'ROLE_DEV_ADMIN')) OR
       (TG_OP = 'DELETE' AND OLD.role = 'ROLE_DEV_ADMIN') THEN
        
        -- Enforce Order Position 1 at the database engine level
        PERFORM 1 FROM platform_bootstrap_state 
        WHERE id = 'GLOBAL_PLATFORM_STATE' FOR UPDATE;
    END IF;
    RETURN COALESCE(NEW, OLD);
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_serialize_dev_admin_roles
BEFORE INSERT OR UPDATE OR DELETE ON user_platform_roles
FOR EACH ROW EXECUTE FUNCTION serialize_dev_admin_mutations();
```

#### 4. Verification that All Lifecycle Operations Obey the Same Protocol
- **Bootstrap Registration**: Locks `platform_bootstrap_state FOR UPDATE` (Order Pos 1), inserts user (Order Pos 2), inserts roles (Order Pos 3), updates anchor.
- **Normal Web Transfer**: Follows canonical order: `platform_bootstrap_state FOR UPDATE` -> `users (id ASC)` -> `user_platform_roles (user_id ASC, role ASC)`.
- **Emergency CLI Recovery**: Stored procedure executes the exact same canonical order: `platform_bootstrap_state FOR UPDATE` -> `users (id ASC)` -> `user_platform_roles (user_id ASC, role ASC)`.
- **Direct SQL Role Mutation**: Intercepted by `trg_serialize_dev_admin_roles`, which acquires `platform_bootstrap_state FOR UPDATE` before row locks.
- **Direct SQL Owner Suspension/Deactivation**: Intercepted by `trg_serialize_user_status_mutations`, which acquires `platform_bootstrap_state FOR UPDATE` before aborting.
- **Direct SQL Owner Deletion**: Blocked by `platform_bootstrap_state.dev_admin_user_id REFERENCES users(id) ON DELETE RESTRICT`.
- **No Opposing Lock Orders via Nested Triggers**: Triggers perform purely read validations or acquire `GLOBAL_PLATFORM_STATE FOR UPDATE` at Order Position 1. No trigger ever acquires user or role row locks in an inverted sequence.

#### 5. Deferred Constraint Trigger at Transaction COMMIT
```sql
CREATE UNIQUE INDEX uk_single_active_dev_admin 
ON user_platform_roles (role) 
WHERE role = 'ROLE_DEV_ADMIN';

CREATE OR REPLACE FUNCTION check_dev_admin_invariants() 
RETURNS TRIGGER AS $$
DECLARE
    v_is_bootstrapped BOOLEAN;
    v_anchor_user_id UUID;
    v_role_user_id UUID;
    v_role_count INT;
    v_user_status VARCHAR(32);
BEGIN
    SELECT is_bootstrapped, dev_admin_user_id 
    INTO v_is_bootstrapped, v_anchor_user_id
    FROM platform_bootstrap_state 
    WHERE id = 'GLOBAL_PLATFORM_STATE';

    IF NOT v_is_bootstrapped THEN
        RETURN NULL;
    END IF;

    IF v_anchor_user_id IS NULL THEN
        RAISE EXCEPTION 'DEV_ADMIN invariant violation: platform is bootstrapped but dev_admin_user_id is NULL'
            USING ERRCODE = 'restrict_violation';
    END IF;

    SELECT COUNT(*), MAX(user_id) 
    INTO v_role_count, v_role_user_id
    FROM user_platform_roles 
    WHERE role = 'ROLE_DEV_ADMIN';

    IF v_role_count != 1 THEN
        RAISE EXCEPTION 'DEV_ADMIN invariant violation: expected exactly 1 ROLE_DEV_ADMIN, found %', v_role_count
            USING ERRCODE = 'restrict_violation';
    END IF;

    IF v_role_user_id != v_anchor_user_id THEN
        RAISE EXCEPTION 'DEV_ADMIN invariant violation: role user_id (%) does not match anchor user_id (%)',
            v_role_user_id, v_anchor_user_id
            USING ERRCODE = 'restrict_violation';
    END IF;

    SELECT status INTO v_user_status FROM users WHERE id = v_anchor_user_id;
    IF v_user_status != 'ACTIVE' THEN
        RAISE EXCEPTION 'DEV_ADMIN invariant violation: owner user (%) status is %, expected ACTIVE',
            v_anchor_user_id, v_user_status
            USING ERRCODE = 'restrict_violation';
    END IF;

    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER trg_enforce_dev_admin_roles
AFTER INSERT OR UPDATE OR DELETE ON user_platform_roles
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW EXECUTE FUNCTION check_dev_admin_invariants();

CREATE CONSTRAINT TRIGGER trg_enforce_dev_admin_anchor
AFTER UPDATE ON platform_bootstrap_state
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW EXECUTE FUNCTION check_dev_admin_invariants();

CREATE CONSTRAINT TRIGGER trg_enforce_dev_admin_user_status
AFTER UPDATE ON users
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW EXECUTE FUNCTION check_dev_admin_invariants();
```

---

### 6.3 Lifecycle Operation Invariant Matrix

| Platform Operation | Potential Invariant Risk | Enforced Guard & Defense Behavior | Outcome |
| :--- | :--- | :--- | :--- |
| **User Suspension** | Suspending active owner leaves platform without an active owner. | `trg_serialize_user_status_mutations` acquires singleton mutex, then aborts with explicit exception. | Prohibited. Must transfer ownership first. |
| **User Deactivation** | Deactivating active owner violates active requirement. | `trg_serialize_user_status_mutations` acquires singleton mutex, then aborts with explicit exception. | Prohibited. Must transfer ownership first. |
| **User Deletion** | Deleting owner leaves dangling foreign key or missing owner. | `platform_bootstrap_state.dev_admin_user_id REFERENCES users(id) ON DELETE RESTRICT` raises FK error. | Prohibited by foreign key constraint. |
| **Direct Role Modification** | Admin user attempts to grant/revoke `ROLE_DEV_ADMIN` via REST API or direct SQL. | `trg_serialize_dev_admin_roles` locks singleton mutex; `check_dev_admin_invariants()` rolls back if count != 1 or does not match anchor. | Prohibited. Direct role changes serialized & blocked. |
| **Ownership Transfer** | Mid-transfer crash or concurrency leaves 0 or 2 owners. | Canonical lock order (singleton mutex then ascending users). Partial index prevents 2 owners; deferred trigger prevents 0 owners. | Safe atomic transfer or complete rollback. |
| **Emergency Recovery** | Host operator forces owner replacement when former owner lost. | Stored procedure executes exact canonical lock order using `EMERGENCY_CLI_RECOVERY`. Deferred trigger verifies exact-one active owner. | Safe emergency replacement with audit trail. |
| **Bootstrap Completion** | Unbootstrapped database transitions to operational state. | Atomic registration transaction seeds user, role, and anchor in same transaction. Trigger verifies consistency at commit. | Atomic transition to active single owner. |

---

### 6.4 Host-Side Emergency Recovery Stored Procedure & Least-Privilege Model

If the sole `ROLE_DEV_ADMIN` account becomes permanently inaccessible, an authorized host operator can execute emergency recovery via the host-side administrative CLI.

#### 1. The Audited Database Stored Procedure (`openautomate_system`)
To eliminate broad direct table grants, all recovery operations are encapsulated within a dedicated PostgreSQL stored procedure owned by `openautomate_admin` (`SECURITY DEFINER`):

```sql
CREATE OR REPLACE PROCEDURE openautomate_system.emergency_transfer_dev_admin(
    p_target_user_id UUID,
    p_reason TEXT,
    p_operator_id VARCHAR(128),
    p_client_ip VARCHAR(45)
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = openautomate_system, public, pg_temp
AS $$
DECLARE
    v_former_user_id UUID;
    v_target_status VARCHAR(32);
    v_target_email VARCHAR(255);
    v_former_has_admin BOOLEAN;
    v_target_has_admin BOOLEAN;
    v_first_lock UUID;
    v_second_lock UUID;
BEGIN
    -- Step 1: Input validation
    IF p_target_user_id IS NULL OR p_reason IS NULL OR trim(p_reason) = '' OR p_operator_id IS NULL THEN
        RAISE EXCEPTION 'Invalid parameters: target_user_id, reason, and operator_id must be provided'
            USING ERRCODE = 'invalid_parameter_value';
    END IF;

    -- Step 2: Global state mutex (Order Position 1 - Identical to normal transfer)
    SELECT dev_admin_user_id INTO v_former_user_id
    FROM platform_bootstrap_state
    WHERE id = 'GLOBAL_PLATFORM_STATE' AND is_bootstrapped = TRUE
    FOR UPDATE;

    IF v_former_user_id IS NULL THEN
        RAISE EXCEPTION 'Platform is not in a valid bootstrapped state'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;

    IF v_former_user_id = p_target_user_id THEN
        RAISE EXCEPTION 'Target user is already the active DEV_ADMIN'
            USING ERRCODE = 'invalid_parameter_value';
    END IF;

    -- Step 3: Ascending ID lock ordering on users (Order Position 2 - Identical to normal transfer)
    IF v_former_user_id < p_target_user_id THEN
        v_first_lock := v_former_user_id;
        v_second_lock := p_target_user_id;
    ELSE
        v_first_lock := p_target_user_id;
        v_second_lock := v_former_user_id;
    END IF;

    PERFORM id FROM users WHERE id = v_first_lock FOR UPDATE;
    PERFORM id FROM users WHERE id = v_second_lock FOR UPDATE;

    -- Step 4: Verify target user status
    SELECT status, email INTO v_target_status, v_target_email
    FROM users WHERE id = p_target_user_id;

    IF v_target_status IS NULL OR v_target_status != 'ACTIVE' THEN
        RAISE EXCEPTION 'Target user (%) is not ACTIVE (status: %)', p_target_user_id, v_target_status
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;

    -- Step 5: Lock roles in deterministic ascending order (Order Position 3 - Identical to normal transfer)
    PERFORM user_id FROM user_platform_roles 
    WHERE user_id IN (v_former_user_id, p_target_user_id) 
    ORDER BY user_id ASC, role ASC FOR UPDATE;

    -- Step 6: Determine 5-case role transitions
    SELECT EXISTS(SELECT 1 FROM user_platform_roles WHERE user_id = v_former_user_id AND role = 'ROLE_ADMIN')
    INTO v_former_has_admin;

    SELECT EXISTS(SELECT 1 FROM user_platform_roles WHERE user_id = p_target_user_id AND role = 'ROLE_ADMIN')
    INTO v_target_has_admin;

    -- Step 7: Demote former owner
    IF v_former_has_admin THEN
        DELETE FROM user_platform_roles WHERE user_id = v_former_user_id AND role = 'ROLE_DEV_ADMIN';
    ELSE
        UPDATE user_platform_roles SET role = 'ROLE_ADMIN', assigned_at = clock_timestamp()
        WHERE user_id = v_former_user_id AND role = 'ROLE_DEV_ADMIN';
    END IF;

    -- Step 8: Elevate target user
    IF v_target_has_admin THEN
        UPDATE user_platform_roles SET role = 'ROLE_DEV_ADMIN', assigned_at = clock_timestamp()
        WHERE user_id = p_target_user_id AND role = 'ROLE_ADMIN';
    ELSE
        INSERT INTO user_platform_roles (user_id, role, assigned_at)
        VALUES (p_target_user_id, 'ROLE_DEV_ADMIN', clock_timestamp());
    END IF;

    -- Step 9: Update bootstrap anchor
    UPDATE platform_bootstrap_state 
    SET dev_admin_user_id = p_target_user_id 
    WHERE id = 'GLOBAL_PLATFORM_STATE';

    -- Step 10: Invalidate sessions for both users
    UPDATE users 
    SET session_revocation_epoch = session_revocation_epoch + 1, updated_at = clock_timestamp()
    WHERE id IN (v_former_user_id, p_target_user_id);

    -- Step 11: Audit records
    INSERT INTO dev_admin_transfer_history (
        prior_dev_admin_id, new_dev_admin_id, initiated_by, operator_id,
        transfer_type, reason, client_ip, created_at
    ) VALUES (
        v_former_user_id, p_target_user_id, NULL, p_operator_id,
        'EMERGENCY_CLI_RECOVERY', p_reason, p_client_ip, clock_timestamp()
    );

    INSERT INTO security_audit_events (
        event_type, actor_user_id, actor_username, target_resource, target_id,
        client_ip, user_agent, description, created_at
    ) VALUES (
        'DEV_ADMIN_EMERGENCY_RECOVERY', NULL, 'SYSTEM_CLI:' || p_operator_id, 'users', p_target_user_id::text,
        p_client_ip, 'openautomate-admin CLI', p_reason, clock_timestamp()
    );
END;
$$;
```

#### 2. Least-Privilege Database Permission Model
- The recovery CLI connects to PostgreSQL as a dedicated service user: `openautomate_recovery`.
- **Zero Direct Table Grants**: `openautomate_recovery` has **zero** `UPDATE`, `INSERT`, or `DELETE` permissions on `users`, `user_platform_roles`, or `platform_bootstrap_state`.
- **Single Procedure Grant**:
  ```sql
  REVOKE ALL ON PROCEDURE openautomate_system.emergency_transfer_dev_admin FROM PUBLIC;
  GRANT EXECUTE ON PROCEDURE openautomate_system.emergency_transfer_dev_admin TO openautomate_recovery;
  GRANT SELECT ON users TO openautomate_recovery;
  ```
- **Protected Credential Storage**: Database credentials are read from `/etc/openautomate/recovery.conf` with POSIX permissions `0400` (`root:openautomate-admin`). Credentials are never passed as CLI arguments.

#### 3. Operator Invocation & Safety Protocol
- Executed on the host OS via:
  ```bash
  /usr/local/bin/openautomate-admin emergency-dev-admin-recovery \
      --target-user="backup-admin@enterprise.local" \
      --reason="Primary DEV_ADMIN lost hardware security key"
  ```
- Binary permissions: `0750 root:openautomate-admin`.
- Captures operator UID via POSIX `getlogin()`, `SUDO_USER`, and PAM session ID (`audit_getloginuid()`).
- Requires interactive typing of the target email address to prevent accidental promotion.

---

## 7. Existing Dashboard Transition & Authorization Registry

### 7.1 Existing Dashboard Evaluation & Access Decision

| Existing Dashboard | Current Location | Transition Decision | Access Policy | Technical Rationale |
| :--- | :--- | :---: | :---: | :--- |
| **Grid Workers** | `frontend/src/pages/admin/GridWorkersPage.tsx` | **RETAIN & ENHANCE** | `ROLE_DEV_ADMIN` ONLY | Core operational control: viewing live daemons, draining workers, inspecting capabilities, and manual fencing. ADMIN loses access. |
| **Dispatch Queue** | `frontend/src/pages/admin/GridQueuePage.tsx` | **RETAIN & ENHANCE** | `ROLE_DEV_ADMIN` ONLY | Core execution management: inspecting pending AMQP queue depth, canceling stuck dispatches, reprioritizing tasks. ADMIN loses access. |
| **Application Log Explorer** | `frontend/src/pages/AdminLogExplorerPage.tsx` | **REPLACE (with Loki UI)** | `ROLE_DEV_ADMIN` ONLY | Replace local file tailing with unified Grafana Loki log search interface proxied via Control Plane. ADMIN loses access. |
| **Workspace Maintenance** | `frontend/src/pages/AdminMaintenancePage.tsx` | **RETAIN** | `ROLE_DEV_ADMIN` ONLY | Storage operations: pruning orphaned Git workspaces, cleaning corrupted artifacts, disk quota management. ADMIN loses access. |
| **System Health & Metrics** | `frontend/src/pages/AdminMetricsPage.tsx` | **MERGE** | `ROLE_DEV_ADMIN` ONLY | Merge in-memory metrics into Admin Operations Center backed by Prometheus and embedded Grafana panels. ADMIN loses access. |

---

### 7.2 Centralized Platform Authorization Registry

Access control is enforced at all platform layers through a unified, exact-authority convention:

```
┌────────────────────────────────────────────────────────┐
│               Client Request (Browser / API)           │
└──────────────────────────┬─────────────────────────────┘
                           │
            ┌──────────────┴──────────────┐
            ▼                             ▼
   [REST / HTTP Request]         [STOMP / WebSocket]
            │                             │
   Spring Security Filter         StompSecurityChannel
   Chain & @PreAuthorize          Interceptor (Inbound) &
   hasAuthority('ROLE_...')       OutboundMessageSecurity
            │                     Interceptor (Outbound)
            │                             │
   ┌────────┴────────┐           ┌────────┴────────┐
   ▼                 ▼           ▼                 ▼
Authorized       Unauthorized   Authorized       Unauthorized
[Invoke Endpoint] [HTTP 403]   [Allow Frame]    [AccessDenied / Error]
                     │                                 │
                     ▼                                 ▼
             React Interceptor                 STOMP Error Frame
             Redirect to /unauthorized         Session Terminated
             (UX Presentation Only)
```

#### 1. Backend REST APIs
- Enforce authorization strictly via Spring Security's exact authority checks:
  ```java
  @PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")
  ```
- Platform management endpoints require:
  ```java
  @PreAuthorize("hasAuthority('ROLE_ADMIN') or hasAuthority('ROLE_DEV_ADMIN')")
  ```
- Project-scoped endpoints enforce project permissions via `ProjectSecurityService.hasPermission(projectId, permission)`.

#### 2. Frontend Route Protection vs. Backend Authorization
- **Client Route Guards (`<DevAdminRoute>`)**: Usability and navigational controls only, never security boundaries.
- **Authoritative Boundary**: The backend REST API is the authoritative security boundary emitting **HTTP 403 Forbidden**.
- **Presentation Redirection**: The React API client interceptor intercepts HTTP 403 responses and navigates the browser to `/unauthorized`.

#### 3. Inbound STOMP Frame Authorization Architecture
Spring Framework 7.1 / Spring Boot 4.1 messaging authorization enforces an explicit deny-by-default policy across all client inbound frames:

```java
package com.openautomate.config;

import com.openautomate.security.ProjectPermission;
import com.openautomate.service.ProjectSecurityService;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.security.Principal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class StompSecurityChannelInterceptor implements ChannelInterceptor {

    private static final Pattern PROJECT_TOPIC_PATTERN = Pattern.compile("^/topic/projects/([a-zA-Z0-9_-]+)/.*$");
    private static final Pattern PROJECT_APP_PATTERN = Pattern.compile("^/app/projects/([a-zA-Z0-9_-]+)/.*$");

    private final ProjectSecurityService projectSecurityService;

    public StompSecurityChannelInterceptor(ProjectSecurityService projectSecurityService) {
        this.projectSecurityService = projectSecurityService;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
        StompCommand command = accessor.getCommand();
        if (command == null) {
            return message;
        }

        // 1. CONNECT authorization: Reject anonymous, unauthenticated, or missing principals
        if (StompCommand.CONNECT.equals(command)) {
            Authentication auth = extractAuthenticatedPrincipal(accessor.getUser());
            if (auth == null) {
                throw new AccessDeniedException("Unauthenticated or anonymous STOMP connection rejected");
            }
            return message;
        }

        // 2. SUBSCRIBE authorization: Enforce topic policy with strict deny-by-default
        if (StompCommand.SUBSCRIBE.equals(command)) {
            String destination = accessor.getDestination();
            if (destination == null) {
                throw new AccessDeniedException("Destination required for SUBSCRIBE");
            }

            Authentication auth = extractAuthenticatedPrincipal(accessor.getUser());
            if (auth == null) {
                throw new AccessDeniedException("Anonymous subscription rejected");
            }

            // Privileged DEV_ADMIN topics
            if (destination.startsWith("/topic/admin/")) {
                if (auth.getAuthorities().stream().noneMatch(a -> a.getAuthority().equals("ROLE_DEV_ADMIN"))) {
                    throw new AccessDeniedException("Access denied to admin destination: " + destination);
                }
                return message;
            }

            // Project execution progress topics: Enforce actual project VIEW membership
            Matcher projectMatcher = PROJECT_TOPIC_PATTERN.matcher(destination);
            if (projectMatcher.matches()) {
                String projectId = projectMatcher.group(1);
                if (!projectSecurityService.hasPermission(auth, projectId, ProjectPermission.VIEW)) {
                    throw new AccessDeniedException("Access denied to project topic: " + destination);
                }
                return message;
            }

            // User private destination queues: MUST match authenticated user identity
            if (destination.startsWith("/user/queue/")) {
                return message; // Handled by Spring UserDestinationMessageHandler
            }
            if (destination.startsWith("/queue/")) {
                // Reject direct cross-user queue subscription attempts
                if (!destination.contains("-user" + accessor.getSessionId())) {
                    throw new AccessDeniedException("Unauthorized cross-user queue subscription attempt");
                }
                return message;
            }

            // DENY BY DEFAULT: Any unapproved destination is strictly rejected
            throw new AccessDeniedException("Subscription to unauthorized destination: " + destination);
        }

        // 3. SEND authorization: Enforce application command destination gating with deny-by-default
        if (StompCommand.SEND.equals(command)) {
            String destination = accessor.getDestination();
            if (destination == null) {
                throw new AccessDeniedException("Destination required for SEND");
            }

            Authentication auth = extractAuthenticatedPrincipal(accessor.getUser());
            if (auth == null) {
                throw new AccessDeniedException("Anonymous commands rejected");
            }

            // Privileged DEV_ADMIN application commands
            if (destination.startsWith("/app/admin/")) {
                if (auth.getAuthorities().stream().noneMatch(a -> a.getAuthority().equals("ROLE_DEV_ADMIN"))) {
                    throw new AccessDeniedException("Access denied to admin command: " + destination);
                }
                return message;
            }

            // Project commands: Enforce actual project EXECUTE / MAINTAINER permission
            Matcher projectAppMatcher = PROJECT_APP_PATTERN.matcher(destination);
            if (projectAppMatcher.matches()) {
                String projectId = projectAppMatcher.group(1);
                if (!projectSecurityService.hasPermission(auth, projectId, ProjectPermission.EXECUTE)) {
                    throw new AccessDeniedException("Access denied to project command: " + destination);
                }
                return message;
            }

            // DENY BY DEFAULT: Any unapproved application destination is strictly rejected
            throw new AccessDeniedException("Command to unauthorized destination: " + destination);
        }

        return message;
    }

    private Authentication extractAuthenticatedPrincipal(Principal principal) {
        if (principal instanceof Authentication auth && auth.isAuthenticated()) {
            if (auth instanceof AnonymousAuthenticationToken) {
                return null;
            }
            if (auth.getPrincipal() instanceof String s && "anonymousUser".equalsIgnoreCase(s)) {
                return null;
            }
            return auth;
        }
        return null;
    }
}
```

#### 4. Strict Deny-By-Default Outbound STOMP Destination & Recipient Authorization Architecture

Inbound interceptors alone cannot protect outbound broker frames. Once messages enter the message broker, frames fanned out to client WebSocket sessions must be verified against the receiving client's session and authorization. OpenAutomate registers an **`OutboundMessageSecurityInterceptor`** on `clientOutboundChannel` that enforces an uncompromising **strict deny-by-default** destination and recipient authorization policy.

##### 1. Spring Messaging Pipeline & User-Destination Resolution
In Spring Framework 7.1 / Spring Boot 4.1 messaging:
1. **User-Destination Transformation**: When server-side orchestration logic dispatches a user-targeted notification (e.g. `messagingTemplate.convertAndSendToUser(username, "/queue/worker-events", payload)`), Spring's `UserDestinationMessageHandler` translates the generic `/user/{username}/queue/worker-events` destination into a session-scoped destination by querying `SimpUserRegistry` for all active sessions of that username:
   `/queue/worker-events-user<targetSessionId>`.
2. **Channel Enforcement Point (`clientOutboundChannel`)**: The message broker passes resolved frames to `clientOutboundChannel` for physical transmission over client WebSocket connections as STOMP `MESSAGE` frames.
3. **Visibility on `clientOutboundChannel`**:
   - `StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);`
   - `accessor.getSessionId()`: Exposes the physical WebSocket session ID of the connected client receiving the message.
   - `accessor.getUser()`: Exposes the authenticated `Principal` (e.g., `Authentication`) bound to that client WebSocket session.
   - `accessor.getDestination()`: Exposes the actual resolved destination (`/queue/*-user<targetSessionId>`, `/topic/projects/{projectId}/**`, `/topic/admin/**`, or `/topic/system/heartbeat`).

##### 2. Explicit Outbound Destination Classification & Authorization Contract
Every outbound STOMP frame passing through `clientOutboundChannel` must match an explicitly approved category. Any destination that is unknown, unclassified, malformed, or unresolvable is strictly dropped (`return null;`).

```java
package com.openautomate.config;

import com.openautomate.security.ProjectPermission;
import com.openautomate.service.ProjectSecurityService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.security.Principal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class OutboundMessageSecurityInterceptor implements ChannelInterceptor {

    private static final Logger log = LoggerFactory.getLogger(OutboundMessageSecurityInterceptor.class);

    // Explicitly permitted destination patterns
    private static final Pattern USER_SESSION_DEST_PATTERN =
            Pattern.compile("^/queue/.*-user([a-zA-Z0-9_-]+)$");
    private static final Pattern PROJECT_TOPIC_PATTERN =
            Pattern.compile("^/topic/projects/([a-zA-Z0-9_-]+)/.*$");
    private static final Pattern ADMIN_TOPIC_PATTERN =
            Pattern.compile("^/topic/admin/.*$");
    private static final Pattern SYSTEM_HEARTBEAT_PATTERN =
            Pattern.compile("^/topic/system/heartbeat$");

    private final ProjectSecurityService projectSecurityService;

    public OutboundMessageSecurityInterceptor(ProjectSecurityService projectSecurityService) {
        this.projectSecurityService = projectSecurityService;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
        if (!StompCommand.MESSAGE.equals(accessor.getCommand())) {
            return message;
        }

        String destination = accessor.getDestination();
        if (destination == null || destination.trim().isEmpty()) {
            log.warn("Security Alert: Blocked outbound STOMP message with missing destination");
            return null; // Deny: missing destination metadata
        }

        String clientSessionId = accessor.getSessionId();
        Authentication recipientAuth = extractAuthenticatedPrincipal(accessor.getUser());

        // Fail-closed if receiving client metadata is absent or unauthenticated
        if (clientSessionId == null || recipientAuth == null) {
            log.warn("Security Alert: Blocked outbound STOMP message to unauthenticated or missing session: Destination={}",
                    destination);
            return null; // Deny: unauthenticated or anonymous recipient
        }

        // Category 1: User-specific private destinations (/queue/*-user<targetSessionId>)
        Matcher userDestMatcher = USER_SESSION_DEST_PATTERN.matcher(destination);
        if (userDestMatcher.matches()) {
            String targetSessionId = userDestMatcher.group(1);
            if (!clientSessionId.equals(targetSessionId)) {
                log.warn("Security Alert: Blocked cross-session private STOMP delivery. TargetSession={}, ClientSession={}, Recipient={}",
                        targetSessionId, clientSessionId, recipientAuth.getName());
                return null; // Deny: session mismatch
            }
            return message; // Authorized user private delivery
        }

        // Category 2: Project-scoped destinations (/topic/projects/{projectId}/**)
        Matcher projectMatcher = PROJECT_TOPIC_PATTERN.matcher(destination);
        if (projectMatcher.matches()) {
            String projectId = projectMatcher.group(1);
            if (!projectSecurityService.hasPermission(recipientAuth, projectId, ProjectPermission.VIEW)) {
                log.warn("Security Alert: Blocked unauthorized project STOMP delivery. ProjectId={}, Session={}, Recipient={}",
                        projectId, clientSessionId, recipientAuth.getName());
                return null; // Deny: lacks project VIEW permission
            }
            return message; // Authorized project subscriber
        }

        // Category 3: Admin-scoped destinations (/topic/admin/**)
        if (ADMIN_TOPIC_PATTERN.matcher(destination).matches()) {
            if (recipientAuth.getAuthorities().stream().noneMatch(a -> a.getAuthority().equals("ROLE_DEV_ADMIN"))) {
                log.warn("Security Alert: Blocked unauthorized admin STOMP delivery. Destination={}, Session={}, Recipient={}",
                        destination, clientSessionId, recipientAuth.getName());
                return null; // Deny: lacks ROLE_DEV_ADMIN
            }
            return message; // Authorized platform admin subscriber
        }

        // Category 4: Approved non-sensitive system broadcast (/topic/system/heartbeat)
        if (SYSTEM_HEARTBEAT_PATTERN.matcher(destination).matches()) {
            return message; // Authorized authenticated client
        }

        // Category 5: DENY BY DEFAULT (Unclassified, unknown, or malformed destinations)
        log.warn("Security Alert: Blocked unclassified outbound STOMP destination (Strict Deny-by-Default). Destination={}, Session={}, Recipient={}",
                destination, clientSessionId, recipientAuth.getName());
        return null; // Deny: unclassified destination
    }

    private Authentication extractAuthenticatedPrincipal(Principal principal) {
        if (principal instanceof Authentication auth && auth.isAuthenticated()) {
            if (auth instanceof AnonymousAuthenticationToken) {
                return null;
            }
            if (auth.getPrincipal() instanceof String s && "anonymousUser".equalsIgnoreCase(s)) {
                return null;
            }
            return auth;
        }
        return null;
    }
}
```

##### 3. Recipient Verification & Destination Protection Rules
1. **User Private Queues**:
   - The interceptor extracts `targetSessionId` from `/queue/*-user<targetSessionId>`.
   - It asserts that `accessor.getSessionId().equals(targetSessionId)`.
   - It asserts that `recipientAuth` is non-null, authenticated, and non-anonymous.
   - Combined with the inbound `SUBSCRIBE` guard that forbids subscribing to `/queue/*` unless the destination contains `-user` + `session.getId()`, this mathematically guarantees that malicious clients cannot intercept or receive other users' private queues, even if they guess destination names.
2. **Project Outbound Authorization**:
   - Outbound project frames are intercepted before delivery to client sessions.
   - The interceptor checks `projectSecurityService.hasPermission(recipientAuth, projectId, ProjectPermission.VIEW)`.
   - If a user was removed from a project while connected, or if a concurrent subscription race occurred, the frame is immediately dropped (`return null;`) before hitting the client socket.
3. **Handling System-Generated Messages**:
   - System orchestrators (test execution engines, recovery sweepers) dispatch progress updates via `SimpMessagingTemplate` without an interactive user principal.
   - When the broker fans out the message to individual client sessions, each outbound message on `clientOutboundChannel` represents the transmission to one specific client WebSocket connection.
   - The interceptor evaluates `accessor.getUser()` as the **recipient**, ensuring system events reach only authorized recipients without requiring a synthetic publisher identity.
4. **Non-Disruptive Frame Dropping**:
   - Returning `null` from `preSend()` cleanly suppresses message delivery to the unauthorized client session without terminating the broker channel or interrupting delivery to other authorized subscribers.

---

#### 5. Technically Defensible Authoritative STOMP Session Revocation Architecture

To guarantee that active STOMP connections are revoked without relying on transient messaging or stale caches, OpenAutomate defines an authoritative direct-database revalidation mechanism with transparent, mathematically reconciled timing semantics.

##### 1. Authoritative Scheduler Contract & Execution Semantics (Phase 08 Implementation Contract)
The revalidation task is governed by an explicit scheduling contract owned by the Control Plane's platform thread pool:
- **Scheduler Bean**: Dedicated platform-thread `ThreadPoolTaskScheduler` instance (`recoveryTaskScheduler`, configured in `OpenAutomateSchedulerConfiguration`, Phase 01 §4.2) with a dedicated pool size of 4 threads, insulating revalidation from general virtual-thread dispatcher load.
- **Trigger Contract**: Configured as fixed-rate scheduling:
  `@Scheduled(fixedRate = 15000, scheduler = "recoveryTaskScheduler")`.
- **Target Schedule Epochs**: Fixed ticks occur at $t = k \times T_{\text{interval}}$ ($15.0\text{s}, 30.0\text{s}, 45.0\text{s}, 60.0\text{s}\dots$), measured from the target start of the schedule, not from previous task completion.
- **Sequential Execution Guarantee**: Spring's task scheduling infrastructure enforces that consecutive executions of the same `@Scheduled` method never overlap or run concurrently on the same node. If a sweep blocks for its 3-second query timeout ($3.0\text{s} \ll 15.0\text{s}$), it completes 12 seconds before the next scheduled tick.
- **Non-Accumulating Scheduler Delays**: Under fixed-rate scheduling, scheduler thread acquisition delay ($T_{\text{sched}, i}$) shifts only the execution start of sweep $i$; it does not accumulate or shift the scheduled epochs of subsequent sweeps ($t_{\text{target}, i+1} = (i+1) \times T_{\text{interval}}$).

##### 2. Authoritative Monotonic Elapsed-Time Threshold Condition
Because WebSocket / STOMP connections are held locally in each Control Plane JVM's memory within Spring's `SimpUserRegistry`, each node independently monitors its direct database connectivity and manages its local sockets.

To eliminate wall-clock drift, NTP step adjustments, or leap seconds, each Control Plane instance tracks database failure using an in-process monotonic clock:
- `private long outageStartedNano = -1L;` (initialized via `System.nanoTime()`).
- `private Instant outageStartedEpoch = null;` (recorded for audit logging and observability only).

###### State Machine Evaluation Predicate
Immediately after each failed database query attempt (e.g. `QueryTimeoutException`, `SQLException`), the task executes:
1. **Initial Failure ($N = 1$)**:
   - If `outageStartedNano == -1L`:
     `outageStartedNano = System.nanoTime();`
     `outageStartedEpoch = Instant.now();`
     `failedChecksCount = 1;`
     Elapsed failure duration $\Delta t = 0$. Fail-closed threshold is NOT met.
2. **Subsequent Failures ($N \ge 2$)**:
   - Increment check count: `failedChecksCount++;`
   - Calculate authoritative monotonic elapsed failure duration:
     $$\Delta t = \frac{\text{System.nanoTime()} - \text{outageStartedNano}}{1,000,000,000.0} \text{ seconds}$$
   - **Authoritative Decision Condition**:
     ```java
     if (Duration.ofNanos(System.nanoTime() - outageStartedNano).compareTo(configuredOutageThreshold) >= 0) {
         initiateFailClosedSessionTeardown();
     } else {
         log.warn("Database revalidation failed (attempt {}). Elapsed outage: {}s < configured threshold: {}s. Awaiting next scheduled sweep.",
             failedChecksCount, elapsedSeconds, configuredThresholdSeconds);
     }
     ```
3. **Outage Recovery**:
   - If a revalidation query succeeds while `outageStartedNano != -1L`, the state resets immediately:
     `outageStartedNano = -1L; outageStartedEpoch = null; failedChecksCount = 0;`
4. **Authoritative Invariant**:
   **Check count $N$ is strictly informative; elapsed duration $\Delta t \ge T_{\text{threshold}}$ is authoritative.**
   The system never terminates sessions prematurely merely because a fixed check count was reached.

##### 3. Complete Timing Decomposition & Variable Classification

| Variable | Classification | Semantic Definition | Nominal / Bound |
| :--- | :--- | :--- | :--- |
| **$t_0 = 0$** | Reference Epoch | Database Outage Inception: exact instant PostgreSQL Primary becomes partitioned, unreachable, or dead. | $0.0\text{ s}$ |
| **$T_{\text{interval}}$** | Configured Parameter | Fixed-rate scheduling cadence between revalidation sweeps. | $15.0\text{ seconds}$ |
| **$T_{\text{threshold}}$** | Configured Parameter | Required continuous failure duration measured from first detection ($t_1$) before teardown is permitted. | $30.0\text{ seconds}$ |
| **$T_{\text{query\_timeout}}$** | Configured Parameter | Direct JDBC socket and query execution timeout. | $3.0\text{ seconds}$ |
| **$T_{\text{poll}}$** | Assumed Bound | Initial polling delay until Sweep 1 ($T_{\text{poll}} \in [0, 15.0]\text{ s}$; worst-case: $15.0\text{ s}$). | $\le 15.0\text{ seconds}$ |
| **$T_{\text{sched}, i}$** | Target Operational SLO | Scheduler acquisition delay in `recoveryTaskScheduler` for sweep $i$. | $\le 1.0\text{ second}$ |
| **$t_1$** | Measured Instant | First Failure Detection Instant: instant Sweep 1 query times out ($t_1 = T_{\text{poll}} + T_{\text{sched}, 1} + 3.0\text{s}$). | Baseline instant |
| **$T_{\text{term\_init}}$** | Target Operational SLO | Time to iterate active sessions in `SimpUserRegistry` and dispatch close commands. | $\le 0.2\text{ seconds}$ |
| **$T_{\text{close\_server}}$** | Target Operational SLO | Time for JVM to execute `session.close()` and emit TCP FIN/RST packets across all connections. | $\le 1.8\text{ seconds}$ |
| **$T_{\text{detect\_client}}$** | Network/Client Behavior | Client-side teardown recognition: immediate on TCP FIN; up to 35s in ungraceful half-open partitions. | Qualified |

> [!NOTE]
> Configured timeouts ($T_{\text{interval}} = 15.0\text{s}$, $T_{\text{threshold}} = 30.0\text{s}$, $T_{\text{query\_timeout}} = 3.0\text{s}$) are enforced by Spring and JDBC drivers. Scheduler acquisition delay ($T_{\text{sched}} \le 1.0\text{s}$) and socket teardown times ($T_{\text{term\_init}} \le 0.2\text{s}$, $T_{\text{close\_server}} \le 1.8\text{s}$) are **Phase 08 target service-level objectives (SLOs)** under normal operating conditions on dedicated platform threads, not hard real-time kernel guarantees.

##### 4. Elimination of Query Timeout Double-Counting
Under fixed-rate scheduling, revalidation sweeps are scheduled at fixed epochs ($t = 15.0\text{s}, 30.0\text{s}, 45.0\text{s}, 60.0\text{s}$).
- The query timeout of Sweep 2 occurs *inside* the 15-second interval between the Sweep 2 target start ($30.0\text{s}$) and Sweep 3 target start ($45.0\text{s}$). It is already absorbed by the timeline cadence.
- Intermediate query timeouts must **never** be multiplied by $N$ or added independently on top of $T_{\text{threshold}}$.
- The duration $T_{\text{threshold}} = 30.0\text{s}$ spans exactly two scheduled intervals ($2 \times T_{\text{interval}}$).
- Only the query timeout of the final confirming sweep shifts the completion instant past that sweep's scheduled start.

##### 5. Comprehensive Worked Timeline & Milestones

###### Milestone A — First Database Failure Recorded ($t_1$)
- Sweep 1 starts at $t = T_{\text{poll}} + T_{\text{sched}, 1} \le 15.0\text{s} + 1.0\text{s} = 16.0\text{s}$.
- Query blocks for $T_{\text{query\_timeout}} = 3.0\text{s}$ and throws JDBC timeout exception.
- Query fails at:
  $$t_1 = T_{\text{poll}} + T_{\text{sched}, 1} + T_{\text{query\_timeout}}$$
  - **Nominal** ($T_{\text{poll}} = 15.0\text{s}, T_{\text{sched}, 1} = 0$): $t_1 = 15.0\text{s} + 3.0\text{s} = \mathbf{18.0\text{ seconds}}$.
  - **Upper Worst Case** ($T_{\text{poll}} = 15.0\text{s}, T_{\text{sched}, 1} = 1.0\text{s}$): $t_1 = 15.0\text{s} + 1.0\text{s} + 3.0\text{s} = \mathbf{19.0\text{ seconds}}$.
  - **Best Case** ($T_{\text{poll}} \to 0, T_{\text{sched}, 1} = 0$): $t_1 = 0\text{s} + 3.0\text{s} = \mathbf{3.0\text{ seconds}}$.
At instant $t_1$, the task establishes `outageStartedNano = System.nanoTime()`. All threshold evaluations measure duration elapsed since $t_1$.

###### Milestone B — Fail-Closed Threshold Confirmed ($t_{\text{confirm}}$)
- **Sweep 2 ($t_2$)**:
  - Target start: $30.0\text{s}$. Starts at $30.0\text{s} + T_{\text{sched}, 2}$.
  - Fails after $3.0\text{s}$ at $t_2 = 33.0\text{s} + T_{\text{sched}, 2}$.
  - Elapsed duration: $\Delta t_2 = t_2 - t_1 = 15.0\text{s} + (T_{\text{sched}, 2} - T_{\text{sched}, 1}) \in [14.0\text{s}, 16.0\text{s}] < 30.0\text{s}$.
  - Threshold NOT met ($N = 2$). Awaits Sweep 3.
- **Sweep 3 ($t_3$)**:
  - Target start: $45.0\text{s}$. Starts at $45.0\text{s} + T_{\text{sched}, 3}$.
  - Fails after $3.0\text{s}$ at $t_3 = 48.0\text{s} + T_{\text{sched}, 3}$.
  - Elapsed duration since $t_1$:
    $$\Delta t_3 = t_3 - t_1 = 30.0\text{s} + (T_{\text{sched}, 3} - T_{\text{sched}, 1})$$

  Now evaluate the authoritative elapsed-time condition $\Delta t_3 \ge 30.0\text{ seconds}$:
  - **Case 1: Nominal Schedule (Zero Delay or $T_{\text{sched}, 3} \ge T_{\text{sched}, 1}$)**:
    - Here, $T_{\text{sched}, 1} = 0\text{s}, T_{\text{sched}, 3} = 0\text{s}$ (or $T_{\text{sched}, 3} \ge T_{\text{sched}, 1}$).
    - Elapsed duration: $\Delta t_3 = 30.0\text{s} + (0 - 0) = 30.0\text{ seconds} \ge T_{\text{threshold}}$.
    - **Threshold confirmed on Sweep 3 ($N = 3$)**.
    - Threshold confirmation instant from $t_0$:
      $$t_{\text{confirm}} = t_3 = 45.0\text{s} + T_{\text{sched}, 3} + 3.0\text{s} = \mathbf{48.0\text{ seconds}} \quad (49.0\text{s with } T_{\text{sched}} = 1.0\text{s})$$
  - **Case 2: Unequal Scheduler Delay Variation ($T_{\text{sched}, 1} = 1.0\text{s}, T_{\text{sched}, 3} = 0.0\text{s}$)**:
    - Sweep 1 experienced maximum scheduler acquisition delay ($t_1 = 19.0\text{s}$).
    - Sweep 3 experienced zero scheduler delay ($t_3 = 48.0\text{s}$).
    - Elapsed duration:
      $$\Delta t_3 = 48.0\text{s} - 19.0\text{s} = \mathbf{29.0\text{ seconds}} < 30.0\text{ seconds}!$$
    - Because $\Delta t_3 < 30.0\text{s}$, the continuous threshold is **NOT satisfied**.
    - **Premature Termination Prevented**: The system enforces the elapsed-time rule and **does NOT initiate termination**. Check count increments to $N = 3$. The task awaits Sweep 4.
- **Sweep 4 ($t_4$, Required under Case 2)**:
  - Target start: $4 \times T_{\text{interval}} = 60.0\text{s}$.
  - Starts at $60.0\text{s} + T_{\text{sched}, 4}$.
  - Fails after $3.0\text{s}$ at $t_4 = 63.0\text{s} + T_{\text{sched}, 4}$.
  - Elapsed duration since $t_1$:
    $$\Delta t_4 = t_4 - t_1 = (63.0\text{s} + T_{\text{sched}, 4}) - 19.0\text{s} = 44.0\text{s} + T_{\text{sched}, 4} \ge 44.0\text{ seconds} \ge 30.0\text{ seconds}$$
  - **Threshold confirmed on Sweep 4 ($N = 4$)**.
  - Threshold confirmation instant from $t_0$:
    $$t_{\text{confirm}} = t_4 = 60.0\text{s} + T_{\text{sched}, 4} + 3.0\text{s} = \mathbf{63.0–64.0\text{ seconds}} \quad (\text{with } T_{\text{sched}, 4} \le 1.0\text{s})$$

###### Milestone C — Server-Side Termination Initiated ($t_{\text{init}}$)
Immediately upon Milestone B confirmation, the task invokes `initiateFailClosedSessionTeardown()`.
Iterating active STOMP sessions in `SimpUserRegistry` takes $T_{\text{term\_init}} \le 0.2\text{ seconds}$.
- **Case 1 (Nominal, $N = 3$)**: $t_{\text{init}} = 48.0\text{s} + 0.2\text{s} = \mathbf{48.2\text{ seconds}}$.
- **Case 2 (Delay Variation, $N = 4$)**: $t_{\text{init}} = (63.0\text{–}64.0\text{s}) + 0.2\text{s} = \mathbf{63.2–64.2\text{ seconds}}$.
- **Best Case ($T_{\text{poll}} \to 0, N = 3$)**: $t_{\text{init}} = 33.0\text{s} + 0.1\text{s} = \mathbf{33.1\text{ seconds}}$.

###### Milestone D — Server-Side Socket Closure Completed ($t_{\text{closure}}$)
The task dispatches STOMP `ERROR` frames (`message: "DATABASE_UNAVAILABLE_FAIL_CLOSED"`), executes `session.close(CloseStatus.SERVICE_RESTARTED)`, and emits TCP `FIN`/`RST` packets across all connections ($T_{\text{close\_server}} \le 1.8\text{ seconds}$).
- **Case 1 (Nominal, $N = 3$)**:
  $$t_{\text{closure}} = 48.2\text{s} + 1.8\text{s} = \mathbf{50.0\text{ seconds}} \quad (\text{bounded by operational target } \mathbf{50–55\text{ seconds}})$$
- **Case 2 (Delay Variation, $N = 4$)**:
  $$t_{\text{closure}} = (63.2\text{–}64.2\text{s}) + 1.8\text{s} = \mathbf{65.0–66.0\text{ seconds}} \quad (\text{bounded by operational target } \mathbf{\le 66–70\text{ seconds}})$$
- **Best Case ($T_{\text{poll}} \to 0, N = 3$)**:
  $$t_{\text{closure}} = 33.1\text{s} + 0.5\text{s} = \mathbf{33.6\text{ seconds}}$$

###### Milestone E — Client-Side Outage Recognition
- **Operational TCP Network**:
  Client browser receives server-sent TCP `FIN`/`RST` packet immediately upon completion of Milestone D.
  - Case 1: Client socket closes at **50–55 seconds** from $t_0$.
  - Case 2: Client socket closes at **65–70 seconds** from $t_0$.
- **Ungraceful Half-Open Network Partition (Silent Drop)**:
  If the network path between server and client was simultaneously dropped without TCP teardown packets, the client browser never receives TCP FIN. Client-side recognition is governed by the STOMP ping-pong heartbeat:
  - Configured STOMP heartbeat: 25-second server-to-client heartbeat interval with a 10-second grace window ($T_{\text{stomp\_hb}} = 35.0\text{ seconds}$).
  - Browser limitations: JavaScript heartbeat timers in browsers (`@stomp/stompjs`) depend on thread loop scheduling and may be delayed if the browser tab is backgrounded or throttled by OS power management.
  - Client heartbeat detection runs independently in the browser and is **never a substitute** for authoritative server-side socket termination.

##### 6. Direct Database Revalidation Implementation Details
- **Primary Database Authority**: Revalidation queries MUST execute directly against the **PostgreSQL Primary** (or a synchronous standby with verified zero-lag read consistency).
- **Stale Replica & Local Cache Prohibition**: Querying asynchronous read replicas or local caches for session revocation revalidation is **strictly prohibited**.
- **Batch Query Protocol**:
  ```sql
  SELECT id, session_revocation_epoch, status
  FROM users
  WHERE id IN (:activeUserIds);
  ```
- For each active session: if `user.status != 'ACTIVE'` or `db_epoch > session.attributes["issued_session_epoch"]`:
  - Dispatches STOMP `ERROR` frame (`message: "SESSION_REVOKED"`).
  - Invokes `session.close(CloseStatus.POLICY_VIOLATION)`.

##### 7. Failure Behavior Across Infrastructure Outages

| Scenario | Event-Driven Mechanism | Authoritative Sweeper Behavior | Net Server-Side Revocation Latency |
| :--- | :--- | :--- | :--- |
| **Normal Operation** | Redis Pub/Sub delivers `USER_SESSION_REVOCATION_EVENT` to all nodes. | Sweeper verifies already-terminated sessions; no-op. | **< 500 ms** (Sub-second) |
| **Redis Outage / Pub/Sub Loss** | Real-time broadcast disabled or lost. | Sweeper queries PostgreSQL Primary directly every 15s; disconnects revoked sessions. | **Cadence: 15s; Bounded: ≤ 20s** |
| **Control Plane Node Partition** | Isolated node misses Pub/Sub events. | Local sweeper queries PostgreSQL Primary; if primary unreachable, initiates fail-closed termination. | **≤ 20s** (if DB reachable) or **50–70s** (fail-closed) |
| **Client Reconnect After Revocation** | Inbound `CONNECT` intercepted. | Inbound `StompSecurityChannelInterceptor` checks PostgreSQL Primary directly; rejects handshake immediately. | **Immediate (0 ms)** |
| **PostgreSQL Primary Outage** | Database queries fail or time out. | Monotonic elapsed-time threshold (>= 30s) confirmed; all active STOMP sessions closed. | **Nominal (N=3): 48.0s detect / 50–55s close<br/>Delay Variation (N=4): 63–64s detect / 65–70s close** |

##### 8. Delineation of Revocation Guarantees & Documented Limitations
- **HTTP Session Invariant**: Bounded eventual revocation with a maximum window of **≤ 30 seconds** (governed by the Redis session cache TTL, with immediate zero-delay evaluation for sensitive platform operations via direct database read-through).
- **Active STOMP Sockets Invariant**: Sub-second (< 500 ms) under healthy Redis Pub/Sub; **bounded by ≤ 20 seconds** under complete Pub/Sub failure via direct PostgreSQL Primary sweeper; **fail-closed termination confirmed between 48.0s (nominal) and 63.0–64.0s (delay variation requiring Sweep 4)**, completing server socket closure within **50–70 seconds**.
- **Documented Limitations**:
  - The $\le 20\text{s}$ and $50–70\text{s}$ bounds apply strictly to **server-side socket closure on operational Control Plane nodes**.
  - If a client network interface crashes or enters an ungraceful half-open TCP state, the client-side socket remains until the client's TCP keepalive or STOMP ping-pong heartbeat (default: 25s heartbeat + 10s grace = 35s) detects broker silence.
  - If a Control Plane node hard-crashes (power failure/SIGKILL), client sockets connected to that dead JVM terminate via TCP RST or host keepalive timeout.

---

## 8. Privileged Operations & Host Security Safeguards

### 8.1 Container Isolation Invariants
1. **Non-Privileged Execution**: The Control Plane container runs as a dedicated non-root user (`USER 10001:10001`).
2. **Zero Docker Socket Mount**: The host Docker socket (`/var/run/docker.sock`) is **strictly prohibited from being mounted** inside the Control Plane container. Container escape vectors via Docker API hijacking are physically impossible.

---

### 8.2 Host Operations Agent 5-State Replay Journal & Request-Correlated Evidence

When host-level actions (worker container restarts, worker draining, Nginx reload) are requested by `ROLE_DEV_ADMIN`, they are mediated by a dedicated host-side daemon (`openautomate-host-agent`) executing outside containers on AlmaLinux:

```
┌────────────────────────────────────────────────────────┐
│           Control Plane Container (Non-Root)           │
│           USER 10001:10001 | No Docker Socket          │
└──────────────────────────┬─────────────────────────────┘
                           │
                           │ mTLS Encrypted JSON Command (Port 9443)
                           │ Pinned X.509 Client Cert
                           ▼
┌────────────────────────────────────────────────────────┐
│           Host Operations Agent (Host AlmaLinux)       │
│           User: openautomate-ops (Non-Root)            │
│           Validates: mTLS, Schema, 5-State Journal, Exp│
└──────────────────────────┬─────────────────────────────┘
                           │
                           │ Restricted Sudoers: Fixed Root Helper
                           ▼
┌────────────────────────────────────────────────────────┐
│     Root Helper Script: /usr/local/libexec/openautomate│
│     /host-worker-ctl <action> <worker-id> <requestId>  │
│     (Strict Argument Validation & Direct execve)       │
└──────────────────────────┬─────────────────────────────┘
                           │
                           ▼
┌────────────────────────────────────────────────────────┐
│           Container Engine / systemd                   │
└────────────────────────────────────────────────────────┘
```

#### 1. Durable 5-State Replay Journal Protocol & Request-Correlated Evidence
To ensure that host-level operations are crash-safe, idempotent, and provably correlated with specific requests, the Host Agent maintains a durable journal in `/var/lib/openautomate-agent/replay_journal.db` (`0600 openautomate-ops`):

```
       [Request Arrives]
              │
              ▼
         [RECEIVED] ──────── (Crash before launch) ────────► [Safe Re-execution on Retry]
              │
         (Launch Helper)
              │
              ▼
        [IN_PROGRESS] ────── (Crash during launch) ────────► [OUTCOME_UNKNOWN on Boot]
              │                                                        │
       (Process Exits)                                                 ▼
        ┌─────┴─────┐                                          (Verify Request-Correlated
        ▼           ▼                                           Evidence via Audit Markers)
   [SUCCEEDED]  [FAILED]                                               │
                                                                       ▼
                                                             [SUCCEEDED] or [OUTCOME_UNKNOWN]
                                                             (Never blindly re-executed)
```

##### 1. Request Identity & Idempotency
- Every incoming request from the Control Plane contains:
  - `requestId` (UUIDv4)
  - `action` (`restart`, `drain`, or `reload-nginx`)
  - `target` (`openautomate-worker-<engine>-<index>` or empty for Nginx)
  - `timestamp` (ISO-8601 UTC)
  - `expiresAt` (ISO-8601 UTC, maximum validity window: 15 seconds)
- The Host Agent verifies the mTLS client certificate, validates the JSON schema, and checks `replay_journal.db`:
  - If `requestId` exists and state is `SUCCEEDED`: immediately returns the cached success result without re-executing.
  - If `requestId` exists and state is `IN_PROGRESS`: rejects duplicate concurrent invocation with `409 Conflict`.
  - If `requestId` exists and state is `OUTCOME_UNKNOWN`: returns `504 Gateway Timeout (OPERATION_OUTCOME_UNCERTAIN)` without re-executing.
  - If `requestId` is new: writes `RECEIVED` record to journal with `fsync`.

##### 2. Operation Start & Completion Recording Protocol
The root helper script (`/usr/local/libexec/openautomate/host-worker-ctl`) operates in `/run/openautomate/operations` (`0770 root:openautomate-ops` on tmpfs). Before performing any side effect, the helper records start intent:
1. **Operation Start Intent**:
   - Helper writes `/run/openautomate/operations/<requestId>.in_flight` containing:
     `{"requestId": "<requestId>", "action": "<action>", "target": "<target>", "startedAt": "<ISO-timestamp>"}` (atomic write + `fsync`).
2. **Specific Action Verification Protocols**:
   - **`restart <worker-id> <requestId>`**:
     - *No Mutable Container Labels*: Docker container configuration labels cannot be mutated via `docker restart`. Instead, the helper queries container lifecycle state directly:
       `PRE_STARTED_AT=$(docker inspect --format '{{.State.StartedAt}}' "$CONTAINER_NAME")`
     - Helper executes `/usr/bin/docker restart "$CONTAINER_NAME"`.
     - Upon exit code 0, helper inspects post-restart state:
       `POST_STARTED_AT=$(docker inspect --format '{{.State.StartedAt}}' "$CONTAINER_NAME")`
       `IS_RUNNING=$(docker inspect --format '{{.State.Running}}' "$CONTAINER_NAME")`
     - Verifies: `POST_STARTED_AT != PRE_STARTED_AT` and `IS_RUNNING == true`.
     - Helper atomically writes completion marker `/run/openautomate/operations/<requestId>.completed`:
       `{"requestId": "<requestId>", "action": "restart", "target": "<workerId>", "preStartedAt": "$PRE_STARTED_AT", "postStartedAt": "$POST_STARTED_AT", "completedAt": "<ISO-timestamp>", "exitCode": 0}` (fsynced).
     - Helper removes `/run/openautomate/operations/<requestId>.in_flight`.
   - **`drain <worker-id> <requestId>`**:
     - Helper executes `/usr/bin/docker kill --signal=SIGUSR1 "$CONTAINER_NAME"`.
     - Helper verifies the worker process created its drain confirmation marker inside `/run/openautomate/workers/<workerId>/drain.state` containing `(requestId, drainedAt)`.
     - Helper atomically writes `/run/openautomate/operations/<requestId>.completed`:
       `{"requestId": "<requestId>", "action": "drain", "target": "<workerId>", "completedAt": "<ISO-timestamp>", "exitCode": 0}` (fsynced).
     - Helper removes `.in_flight`.
   - **`reload-nginx <requestId>`**:
     - *Zero Reliance on NRestarts*: `NRestarts` counts crash restarts, not reloads. The helper uses definitive reload signals:
     - Step 1: Pre-flight syntax validation via `/usr/bin/nginx -t`. If invalid, helper aborts with exit code 1 and writes `.failed` marker.
     - Step 2: Helper captures `PRE_PID=$(systemctl show -p MainPID --value nginx)`.
     - Step 3: Helper executes `/usr/bin/systemctl reload nginx`.
     - Step 4: Helper verifies:
       - Exit code of `systemctl reload` was 0.
       - `systemctl is-active nginx` returns `active`.
       - `systemctl show -p ExecReload nginx` confirms `ExecReload={ ... status=0/SUCCESS }`.
       - `POST_PID=$(systemctl show -p MainPID --value nginx)` (MainPID remains stable across reloads while worker pools recycle).
     - Helper atomically writes completion marker `/run/openautomate/operations/<requestId>.completed`:
       `{"requestId": "<requestId>", "action": "reload-nginx", "execReloadStatus": "0/SUCCESS", "serviceActive": true, "mainPid": "$POST_PID", "completedAt": "<ISO-timestamp>", "exitCode": 0}` (fsynced).
     - Helper removes `.in_flight`.

##### 3. Four Crash Recovery Scenarios
When the Host Agent restarts after an ungraceful shutdown or crash, it processes all in-flight journal records:
1. **Crash Before Launching Helper (`RECEIVED`)**:
   - The helper was never launched.
   - On recovery: if `expiresAt < now()`, the agent transitions the record to `FAILED` (`reason: EXPIRED_BEFORE_EXECUTION`). If not expired and retried by Control Plane, it can safely be executed.
2. **Crash While Helper Is Executing (`IN_PROGRESS`)**:
   - The agent crashed while the helper process was running.
   - On recovery: the agent inspects `/run/openautomate/operations/<requestId>.completed`.
   - If `.completed` does NOT exist, or the helper died without finishing: the agent cannot determine whether the requested side effect was partially applied or abandoned.
   - The record **strictly transitions to `OUTCOME_UNKNOWN`** and is **NEVER blindly re-executed**.
3. **Crash After Side Effect But Before Journal Records Success**:
   - The helper finished the side effect and wrote `/run/openautomate/operations/<requestId>.completed` with `exitCode: 0`, but the Host Agent crashed before writing `SUCCEEDED` to `replay_journal.db`.
   - On recovery: the agent finds the journal record in `IN_PROGRESS`, discovers the valid `/run/openautomate/operations/<requestId>.completed` marker matching `requestId`, verifies the post-operation state against the live system (e.g. container `StartedAt == postStartedAt` and `is-active nginx == true`), and **safely transitions the journal to `SUCCEEDED`**.
4. **Crash After Success Is Persisted But Before Response Reaches Control Plane**:
   - The journal record is `SUCCEEDED`, but the network dropped before the Control Plane received the HTTP 200 response.
   - When the Control Plane retries with the same `requestId`, the Host Agent looks up the journal, finds `SUCCEEDED`, and immediately returns the cached success response without re-launching the helper.

##### 4. Handling Uncertain Outcomes & Timeouts
- If evidence cannot be attributed with 100% certainty to `requestId`, the state **strictly retains `OUTCOME_UNKNOWN`**.
- The Host Agent **never blindly re-executes** an operation in `OUTCOME_UNKNOWN`.
- It returns `504 Gateway Timeout (OPERATION_OUTCOME_UNCERTAIN)` to the Control Plane.
- If a helper process times out at 15 seconds, it is terminated with `SIGKILL`. A timed-out process is **not** marked `FAILED` if the requested side effect may have already begun; it is marked **`OUTCOME_UNKNOWN`** (reason: `PROCESS_TIMEOUT_AFTER_15S`).
- **Clock Skew Defense**: Rejects requests where `abs(now - timestamp) > 15s` or `expiresAt < now`.
- **Bounded Storage**: Journal entries older than 60 seconds past expiry are purged asynchronously every minute (journal footprint bounded < 50 KB).

#### 2. Root Helper Script Contract & Strict Sudoers Boundary
To prevent arbitrary Docker execution via sudo wildcards:
1. **Zero Direct Docker CLI in Sudoers**: The `openautomate-ops` user is **never** granted access to `/usr/bin/docker`.
2. **Fixed Root Helper Contract (`/usr/local/libexec/openautomate/host-worker-ctl`)**:
   - Permissions: `0750 root:openautomate-ops`.
   - Permitted Actions & Commands:
     - `restart <worker-identifier> <requestId>`: Executes `/usr/bin/docker restart "$CONTAINER_NAME"` and verifies `postStartedAt`.
     - `drain <worker-identifier> <requestId>`: Executes `/usr/bin/docker kill --signal=SIGUSR1 "$CONTAINER_NAME"` and verifies worker drain state.
     - `reload-nginx <requestId>`: Executes `/usr/bin/systemctl reload nginx` and verifies `ExecReload` success.
   - Identifier Format: `<worker-identifier>` must match regex `^openautomate-worker-(chromium|firefox|webkit)-[0-9]+$`. `<requestId>` must match UUIDv4 regex.
   - Direct Execution via `execve`: The helper script executes commands using positional array arguments without shell interpolation or variable expansion, preventing command injection.
3. **Strict Sudoers Configuration**:
   ```sudoers
   # /etc/sudoers.d/openautomate-ops
   openautomate-ops ALL=(root) NOPASSWD: /usr/local/libexec/openautomate/host-worker-ctl restart openautomate-worker-* *, /usr/local/libexec/openautomate/host-worker-ctl drain openautomate-worker-* *, /usr/local/libexec/openautomate/host-worker-ctl reload-nginx *
   ```

---

## 9. Phase 02 Completion & Readiness for Phase 03

With the target architecture, component invariants, DEV_ADMIN governance model, crash-safe bootstrap protocol, canonical global lock order, database-enforced serialization triggers across all participating tables, least-privilege emergency recovery stored procedure, worker-dedicated capability routing with queue-level single active consumer, crash-safe stale-message rejection with PostgreSQL assignment recovery backstop, bounded ephemeral Redis recovery semantics, qualified PostgreSQL HA, complete inbound and outbound STOMP authorization (`OutboundMessageSecurityInterceptor`), authoritative direct-database session revocation sweeper with fail-closed outage semantics, and host security safeguards established, OpenAutomate declares:

**PHASE 02 — DESIGN REVIEW READY FOR CLOSURE (REVISION 02I).**
