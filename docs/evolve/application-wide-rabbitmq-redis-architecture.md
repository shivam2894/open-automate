# OpenAutomate — Application-Wide RabbitMQ & Redis Architecture
## Master System Architecture Specification (Revision 3.4)

> **Document Version**: 3.4.0 (Authoritative Master Specification)  
> **Status**: PROPOSED TECHNICAL DESIGN (PENDING EXECUTIVE APPROVAL)  
> **Scope**: Application-Wide Messaging, Distributed Caching, Ephemeral State, Worker Dispatch, Resource Governance, and Observability Integration  
> **Target Infrastructure**: PostgreSQL 18 (System of Record), RabbitMQ 3.13+ (Messaging & Dispatch), Redis 7.2+ (Cache & Ephemeral State), Grafana Telemetry Stack  
> **Author**: OpenAutomate Core Architecture Group  
> **Date**: November 2026

---

## 1. Architectural Vision & Tripartite Infrastructure Model

OpenAutomate Revision 3.4 establishes an enterprise-grade tripartite architecture that strictly upholds data integrity, worker network isolation, and broker resource governance:

```mermaid
flowchart TD
    subgraph ClientTier["Client & Extension Tier"]
        UI["React 18 SPA (Vite)"]
        BrowserExt["OpenAutomate Web Extension"]
        CLI["CI/CD / REST Clients"]
    end

    subgraph ControlPlaneTier["Control Plane (openautomate-backend.jar)"]
        REST["REST API & Spring Security"]
        Coord["Execution & Suite Coordinators"]
        OutboxPub["Transactional Outbox Publisher\n(Publisher Confirms + At-Least-Once)"]
        EventConsumers["AMQP Telemetry Consumers\n(PostgreSQL inbox_consumed_events)"]
        RedisClient["Redis Cache & Lock Manager"]
        WebSocketHub["WebSocket Progress Fan-Out Hub"]
    end

    subgraph InfrastructureTier["Foundational Infrastructure Tier"]
        direction LR
        subgraph PostgresTier["PostgreSQL 18: System of Record & Quota Authority"]
            DB_Durable[("Durable Business State\nUsers, Projects, Executions,\nSuites, Steps, Artifacts,\nOutbox, Inbox, Incidents,\nAuthoritative Quotas")]
        end

        subgraph RabbitTier["RabbitMQ 3.13+: Messaging & Dispatch Engine"]
            Exchanges["Topic, Direct & Dead-Letter Exchanges"]
            Queues["Durable Priority Queues\nDurable Cancellation Queues\nDLQ (openautomate.dlq)"]
        end

        subgraph RedisTier["Redis 7.2+: High-Speed Cache & Ephemeral State"]
            Cache["Query Metadata Cache (volatile-lru)\nWorker Heartbeat Snapshots (volatile)\nQuota Availability Hints\nPersistent Session Buffers (noeviction)\nPub/Sub Realtime Bus"]
        end
    end

    subgraph WorkerGridTier["Distributed Worker Grid Tier (Stateless Daemons)"]
        subgraph Worker1["Worker Daemon 1 (Chromium)"]
            W1_AMQP["Outbound AMQP Connection\n(Zero Inbound Ports)"]
            W1_Inbox["In-Memory Bounded Dedup Cache"]
            W1_Engine["Playwright Chromium Engine"]
            W1_OTel["Outbound OTLP Telemetry Push"]
        end
        subgraph Worker2["Worker Daemon 2 (Firefox)"]
            W2_AMQP["Outbound AMQP Connection\n(Zero Inbound Ports)"]
            W2_Inbox["In-Memory Bounded Dedup Cache"]
            W2_Engine["Playwright Firefox Engine"]
            W2_OTel["Outbound OTLP Telemetry Push"]
        end
        subgraph Worker3["Worker Daemon 3 (WebKit)"]
            W3_AMQP["Outbound AMQP Connection\n(Zero Inbound Ports)"]
            W3_Inbox["In-Memory Bounded Dedup Cache"]
            W3_Engine["Playwright WebKit Engine"]
            W3_OTel["Outbound OTLP Telemetry Push"]
        end
    end

    subgraph ObservabilityCore["Observability & Telemetry Infrastructure (Revision 3.4)"]
        ALLOY["Grafana Alloy Daemon\n(Receives OTLP Push & Docker Logs)"]
        PROM["Prometheus 2.54+ (:9090)"]
        LOKI["Grafana Loki 3.1+ (:3100)"]
        TEMPO["Grafana Tempo 2.6+ (:4317)"]
        ALERT["Alertmanager 0.27+ (:9093)"]
        GRAF["Grafana Dashboards (:3000)"]
    end

    ClientTier --> REST
    REST --> OutboxPub
    OutboxPub --> RabbitTier
    RabbitTier --> WorkerGridTier
    WorkerGridTier --> RabbitTier
    RabbitTier --> EventConsumers
    EventConsumers --> PostgresTier
    EventConsumers --> RedisTier
    RedisClient --> RedisTier
    REST --> PostgresTier

    WorkerGridTier -- "Outbound OTLP Push (gRPC 4317)" --> ALLOY
    ControlPlaneTier -- "Outbound OTLP Push (gRPC 4317)" --> ALLOY
    ALLOY --> TEMPO
    ALLOY --> LOKI
    ALLOY --> PROM
    PROM --> ALERT --> ControlPlaneTier
```

---

## 2. Definitive Infrastructure Responsibilities & Clean Separation

To eliminate race conditions, dual-write bugs, and stale reads, Revision 3.4 enforces strict invariants across the three tiers:

| Dimension | PostgreSQL 18 (System of Record) | RabbitMQ 3.13+ (Messaging & Dispatch) | Redis 7.2+ (Cache & Ephemeral Coordination) |
| :--- | :--- | :--- | :--- |
| **Durable Business State** | **Sole Authority**: Users, projects, tests, suites, executions, step results, artifacts, incidents, audit logs. | **Ephemeral Buffer**: In-flight messages and queue buffers only. Never acts as long-term storage. | **Bypassed**: Redis stores zero authoritative business entities. |
| **Capacity Quotas & Limits** | **Authoritative Authority**: `project_concurrency_quotas` checked via transactional row locks (`SELECT FOR UPDATE`). | **Bypassed**. | **Cached Availability**: Sub-millisecond reservation hints; falls back to DB on restart. |
| **Task Dispatch & Routing** | **Outbox Ledger**: Durable `transactional_outbox` ensures tasks survive broker crashes. | **Primary Dispatch Engine**: Push-based delivery to idle workers via direct/topic exchanges. | **Bypassed**. |
| **Cancellation Intent** | **Durable Flag**: `executions.status = 'CANCELLATION_REQUESTED'`. | **Durable Worker Queues**: Immediate fanout to `openautomate.cancellation.{workerId}`. | **Ephemeral Cancel Flag**: Fast in-memory check for running Playwright loops. |
| **Worker Liveness & Leases** | **Authoritative Grid State**: `execution_workers` table updated periodically. | **Connection Lifecycle**: TCP heartbeats and channel closure detect sudden worker death. | **High-Velocity Heartbeats**: Sub-second worker lease snapshots via volatile TTL keys. |
| **Real-Time Telemetry** | **Historical Record**: Persisted step results for reports and post-mortem analytics. | **Async Telemetry Pipe**: High-throughput step progress events streamed from workers. | **Pub/Sub Fan-Out**: Real-time push to frontend WebSockets for zero-polling UI updates. |
| **Web Spy & Web Recorder** | **Persisted Definitions**: Final saved object repositories and test YAML files. | **Bypassed**. | **Session State**: In-flight DOM inspection trees and action buffers (`noeviction` protected). |

---

## 3. Worker Idempotency & Inbox Deduplication Protocol

### 3.1 Reconciling the Worker Zero-DB Invariant
In Revision 3.1, a fundamental contradiction existed: workers were said to have zero database access, yet were described as inserting records into PostgreSQL `inbox_consumed_events`.

Revision 3.4 resolves this contradiction by separating **Worker Inbound Deduplication** from **Control Plane Telemetry Deduplication**:

```mermaid
sequenceDiagram
    autonumber
    participant CP as Control Plane (Outbox Publisher)
    participant RMQ as RabbitMQ (openautomate.execution.dispatch)
    participant W as Grid Worker (Stateless Daemon)
    participant Cache as Worker Memory (LRU Dedup Cache)
    participant PW as Headless Playwright Browser
    participant DB as PostgreSQL (inbox_consumed_events)

    Note over CP,RMQ: Step 1: Outbox Publication with Immutable Assignment Token
    CP->>RMQ: BasicPublish(assignment) {assignment_id: "asgn-001", execution_id: "exec-101", generation: 1}
    
    Note over RMQ,W: Step 2: Push Delivery to Idle Worker
    RMQ->>W: BasicDeliver(assignment)
    
    Note over W,Cache: Step 3: Worker Local Idempotency Check (Zero DB)
    W->>Cache: Check if asgn-001 in Local Bounded LRU Cache (10k items)
    alt Already in Local Cache (Duplicate Delivery)
        W->>RMQ: BasicAck (Discard duplicate without re-running browser)
    else First Time Delivery
        W->>Cache: Put asgn-001 (TTL: 24h)
        W->>PW: Launch Playwright & Execute Test Steps
        PW-->>W: Step Results
        W->>RMQ: BasicPublish(openautomate.execution.events) {message_id: "evt-501", asgn_id: "asgn-001"}
        W->>RMQ: BasicAck(deliveryTag)
    end

    Note over RMQ,CP: Step 4: Control Plane Ingestion & Durable Deduplication
    RMQ->>CP: Deliver Telemetry Event (message_id: "evt-501")
    CP->>DB: INSERT INTO inbox_consumed_events (message_id, consumer_name) VALUES ('evt-501', 'telemetry-consumer') ON CONFLICT DO NOTHING
    alt Insert Succeeded (1 Row Affected)
        CP->>DB: UPDATE execution_step_execution_results & executions
    else Conflict (0 Rows Affected - Already Processed)
        Note over CP: Message already processed; ignore side effects
    end
    CP->>RMQ: BasicAck(telemetryDeliveryTag)
```

1. **Worker-Side Safety (Zero DB)**:
   - Workers maintain an in-memory, bounded LRU cache (10,000 recent assignment IDs with 24-hour expiration) managed via Caffeine/Guava.
   - If RabbitMQ redelivers a message (e.g. after a brief network reconnect where the worker already executed the step), the worker verifies the assignment ID against its cache. If present, it acknowledges immediately without re-launching Playwright.
2. **Control Plane Safety (Durable ACID)**:
   - The Control Plane owns the authoritative PostgreSQL `inbox_consumed_events` table.
   - When ingesting step results from `openautomate.execution.events`, it performs an atomic insert with unique constraint on `(message_id, consumer_name)`.
   - If duplicate delivery occurs, the insert is ignored, guaranteeing that database results and metrics are updated exactly once.

---

## 4. Complete Authoritative RabbitMQ Topology (Revision 3.4)

```mermaid
flowchart TD
    subgraph Exchanges["Authoritative Exchanges"]
        EX_DISP["openautomate.execution.dispatch\n(Direct Exchange, Durable)"]
        EX_CANCEL["openautomate.execution.cancellation\n(Direct Exchange, Durable)"]
        EX_EVENTS["openautomate.execution.events\n(Topic Exchange, Durable)"]
        EX_DLX["openautomate.deadletter.exchange\n(Fanout Exchange, Durable)"]
    end

    subgraph Queues["Durable & Governed Queues"]
        Q_CR["openautomate.dispatch.chromium\n(Durable, Priority 0-10, DLX bound)"]
        Q_FF["openautomate.dispatch.firefox\n(Durable, Priority 0-10, DLX bound)"]
        Q_WK["openautomate.dispatch.webkit\n(Durable, Priority 0-10, DLX bound)"]
        Q_CAN_1["openautomate.cancellation.worker-01\n(Durable, TTL 1hr)"]
        Q_CAN_2["openautomate.cancellation.worker-02\n(Durable, TTL 1hr)"]
        Q_EVT["openautomate.events.telemetry\n(Durable, Prefetch 50)"]
        Q_DLQ["openautomate.dlq\n(Durable Dead-Letter Queue)"]
    end

    EX_DISP -- "routing_key = chromium" --> Q_CR
    EX_DISP -- "routing_key = firefox" --> Q_FF
    EX_DISP -- "routing_key = webkit" --> Q_WK

    EX_CANCEL -- "routing_key = worker-docker-chromium-01" --> Q_CAN_1
    EX_CANCEL -- "routing_key = worker-docker-firefox-01" --> Q_CAN_2

    EX_EVENTS -- "routing_key = execution.step.*" --> Q_EVT
    EX_EVENTS -- "routing_key = execution.completed" --> Q_EVT

    Q_CR & Q_FF & Q_WK -- "x-dead-letter-exchange" --> EX_DLX
    EX_DLX --> Q_DLQ
```

### 4.1 Canonical Exchange, Queue & Binding Matrix

| Entity Name | Type | Durability | Routing Key / Binding | DLX Bound | Prefetch | Ack Mode | Purpose |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `openautomate.execution.dispatch` | Direct Exchange | Durable | N/A | No | N/A | N/A | Dispatches test assignments to browser-specific queues. |
| `openautomate.execution.cancellation` | Direct Exchange | Durable | N/A | No | N/A | N/A | Routes immediate cancellation signals to specific workers. |
| `openautomate.execution.events` | Topic Exchange | Durable | N/A | No | N/A | N/A | Ingests execution step progress and terminal completion. |
| `openautomate.deadletter.exchange` | Fanout Exchange| Durable | N/A | No | N/A | N/A | Dead-letter exchange capturing rejected/expired tasks. |
| `openautomate.dispatch.chromium` | Classic Queue | Durable | `chromium` | `openautomate.deadletter.exchange` | 2 | Manual | Chromium browser task queue (Priority 0–10). |
| `openautomate.dispatch.firefox` | Classic Queue | Durable | `firefox` | `openautomate.deadletter.exchange` | 2 | Manual | Firefox browser task queue (Priority 0–10). |
| `openautomate.dispatch.webkit` | Classic Queue | Durable | `webkit` | `openautomate.deadletter.exchange` | 2 | Manual | WebKit browser task queue (Priority 0–10). |
| `openautomate.cancellation.{workerId}`| Classic Queue | Durable | `{workerId}` | None | 5 | Manual | Worker cancellation queue (survives network drops). |
| `openautomate.events.telemetry` | Classic Queue | Durable | `execution.*` | `openautomate.deadletter.exchange` | 50 | Manual | High-throughput telemetry ingestion into Control Plane. |
| `openautomate.dlq` | Classic Queue | Durable | `#` | None | 1 | Manual | Dead-letter quarantine for failed tasks. |

---

## 5. RabbitMQ Resource Governance & Watermark Limits

### 5.1 Memory Watermarks & Publisher Blocking
To eliminate the contradictory definitions in Revision 3.1:
1. **Container Memory Limit**: `1024 MB` enforced via Docker cgroups v2 (`memory.max`).
2. **Erlang VM Memory High Watermark**: Configured in `rabbitmq.conf`:
   ```ini
   vm_memory_high_watermark.relative = 0.60
   ```
   On AlmaLinux 10 with cgroups v2, RabbitMQ detects the 1024MB container boundary, establishing a hard memory watermark at **614 MB**.
3. **Threshold Hierarchy**:
   - **Normal Operating Range**: Resident memory < 450 MB.
   - **Prometheus Warning Alert (`RabbitMQMemoryWarning`)**: Evaluated when resident memory exceeds **491 MB** (80% of watermark / 48% of container memory) for > 2 minutes. Provides early warning to administrators *before* publishers are blocked.
   - **Prometheus Critical Alert (`RabbitMQMemoryAlarm`)**: Triggers immediately (within 15 seconds) when `rabbitmq_alarms{resource="memory"} == 1`. At **614 MB**, RabbitMQ halts incoming connections and blocks publishers to prevent kernel OOM termination.
   - **Kernel OOM Danger Threshold**: Memory usage > 850 MB.
4. **Disk Free Space Governance**:
   - Host Volume: Mounted at `/data/open-automate/rabbitmq`.
   - Broker Configuration: `disk_free_limit.absolute = 5GB`.
   - **Warning Alert (`RabbitMQDiskWarning`)**: Triggers when host volume free space falls below **7.5 GB**.
   - **Critical Alert (`RabbitMQDiskAlarm`)**: Triggers immediately when `rabbitmq_alarms{resource="disk"} == 1` (free space < **5.0 GB**). Publishers are blocked until disk space is reclaimed.

---

## 6. Redis Architecture: Deployable Single-Instance Isolation & Session Durability

### 6.1 Deployable Single-Instance Policy: Global `noeviction` with TTL-Driven Cleanup
In Redis 7.2+, `maxmemory-policy` is an **instance-level setting**, not a per-keyspace or per-database configuration. Attempting to assign `volatile-lru` to query caches while expecting `noeviction` for Web Spy and Web Recorder session buffers in the same instance is architecturally invalid.

To guarantee zero silent data loss for active recording sessions, distributed locks, and concurrency reservations without introducing the operational overhead of running two separate Redis containers on an 8-core/16GB host, OpenAutomate standardizes on:

1. **Global Policy**: `maxmemory 384mb` with `maxmemory-policy noeviction`.
2. **Volatile Data Lifecycle**: All query cache keys (`openautomate:cache:*`) MUST have explicit expiration TTLs (e.g. 5–15 minutes). Expired keys are reclaimed by Redis's native passive expiration and active sample sweeps without requiring an LRU eviction policy.
3. **Fail-Fast Write Boundary**: If total memory reaches 384MB, Redis rejects write operations with `OOM command not allowed when used memory > 'maxmemory'`:
   - For cache writes, the Control Plane catches `RedisSystemException`, logs a `WARN` event, and continues operating without cache (graceful degradation).
   - For Web Spy & Web Recorder sessions, all user interactions execute **synchronous write-through checkpointing to PostgreSQL**, ensuring that a Redis memory alert never causes recorded test step data loss.
4. **Early Warning Incident Alarm**: An Alertmanager rule `RedisMemoryNearLimit` fires at 75% memory utilization (288MB), allowing DEV_ADMIN to clear cache keys or expand memory before write operations are rejected.

### 6.2 Authoritative 5-Tier Redis Data Separation

```mermaid
flowchart TD
    subgraph Tier1["Tier 1: Volatile Query Cache (TTL: 5m, noeviction instance)"]
        C1["openautomate:cache:rbac:{userId}"]
        C2["openautomate:cache:dataset:{id}"]
        C3["openautomate:cache:testcase:{id}"]
    end

    subgraph Tier2["Tier 2: Protected Session Buffers (noeviction / Persistent)"]
        S1["openautomate:session:spy:{sessionId}"]
        S2["openautomate:session:recorder:{sessionId}"]
    end

    subgraph Tier3["Tier 3: Worker Liveness & Leases (volatile, TTL: 15s)"]
        L1["openautomate:lease:worker:{workerId}"]
        L2["openautomate:lease:session:{sessionId}"]
    end

    subgraph Tier4["Tier 4: Real-Time Pub/Sub Bus (Stateless Streams)"]
        P1["openautomate:channel:ui:progress"]
        P2["openautomate:channel:cluster:events"]
    end

    subgraph Tier5["Tier 5: Authoritative Backup (PostgreSQL 18)"]
        PG_SESS[("PostgreSQL: Checkpoints on Step/Pause\nAuthoritative Quotas under SELECT FOR UPDATE")]
    end

    Tier2 -- "Immediate Checkpoint on Step Add / Pause" --> PG_SESS
```

1. **Tier 1 — Volatile Query Cache**:
   - Keys: `openautomate:cache:*`. Configured with short TTLs (5–15 minutes). Safe to evict under memory pressure.
2. **Tier 2 — Protected Web Spy & Web Recorder Session Buffers**:
   - Keys: `openautomate:session:spy:*` and `openautomate:session:recorder:*`.
   - **Durability Guarantee**: Recorded steps are appended to Redis lists for sub-millisecond extension interactions, but **every recorded step is immediately mirrored as a checkpoint to PostgreSQL**. Furthermore, clicking "Pause" or "Stop" in the Web Recorder triggers a synchronous flush to PostgreSQL. If Redis experiences unexpected memory pressure, session data is safe in PostgreSQL.
3. **Tier 3 — Worker Liveness Leases**:
   - Keys: `openautomate:lease:worker:*`. Short TTLs (15s). If evicted or expired, Control Plane falls back to querying PostgreSQL `execution_workers.last_heartbeat_at`.
4. **Tier 4 — Real-Time Pub/Sub**:
   - Channels: In-memory messaging channels for WebSocket progress updates. Completely stateless; zero memory accumulation.
5. **Tier 5 — Quota Availability Hints**:
   - Keys: `openautomate:cache:quota:{projectId}`. High-speed reservation hints. If evicted or desynchronized, the Control Plane executes transactional reservation against PostgreSQL `project_concurrency_quotas` under `SELECT ... FOR UPDATE`.

---

## 7. High-Frequency Browser Event Coalescing

In Revision 3.1, sending every minor browser progress event (e.g. mouse move, scroll, micro-step evaluation) through durable AMQP queues threatened to overwhelm the broker.

Revision 3.4 enforces **Telemetry Event Coalescing**:
1. **Durable Events (100% AMQP Durability)**:
   - `EXECUTION_STARTED`
   - `STEP_COMPLETED`
   - `STEP_FAILED`
   - `EXECUTION_COMPLETED`
   - `EXECUTION_CANCELLED`
   These events represent business state transitions and are published to `openautomate.execution.events` with delivery mode 2 (persistent).
2. **Ephemeral Progress & Console Stream (Coalesced / WebSocket)**:
   - Live browser console messages and progress percentages (e.g. `Steps: 3/10 (30%)`) are coalesced by the worker daemon over 250ms windows.
   - The worker pushes coalesced telemetry frames directly to the local Alloy collector via OTLP, which routes directly to Redis Pub/Sub for frontend display, completely bypassing RabbitMQ message queue persistence.

---

## 8. Summary Architecture Declaration

The Revision 3.4 architecture establishes clean, uncompromised infrastructure boundaries:
- **PostgreSQL 18** provides absolute transactional authority and ACID concurrency quota locks.
- **RabbitMQ 3.13+** provides push-based, prioritized task dispatch with strictly monitored memory watermarks and dead-letter governance.
- **Redis 7.2+** accelerates real-time telemetry fanout and ephemeral coordination with write-through checkpoints protecting active session state.
- **Stateless Workers** operate with zero inbound ports, zero direct database connections, and outbound OTLP telemetry.


---

## 9. Application-Wide Redis Pub/Sub Event Flow & Cursor Recovery (Revision 3.4)

### 9.1 Multi-Tier Real-Time Architecture
OpenAutomate decouples worker task execution from UI presentation via an event bridge combining RabbitMQ, PostgreSQL, and Redis Pub/Sub:

```mermaid
sequenceDiagram
    autonumber
    participant W as Browser Worker Daemon
    participant RMQ as RabbitMQ (test.events.worker)
    participant CP as Control Plane AMQP Consumer
    participant DB as PostgreSQL 18 (step_execution_results)
    participant Redis as Redis Pub/Sub (events:execution)
    participant WS as WebSocket STOMP Hub
    participant UI as React 18 UI Modal

    W->>RMQ: BasicPublish(StepCompletedEvent)
    RMQ->>CP: Deliver StepCompletedEvent
    
    activate CP
    Note over CP,DB: Transaction: Commit Step & Execution Status
    CP->>DB: INSERT INTO execution_step_execution_results ...;
    CP->>DB: UPDATE executions SET current_step = ...;
    CP->>DB: COMMIT;
    
    Note over CP,Redis: Fan-Out to Ephemeral Redis Pub/Sub Channel
    CP->>Redis: PUBLISH pubsub:events:{executionId} JSON(StepEvent)
    deactivate CP

    Redis->>WS: Redis Message Listener receives StepEvent
    WS->>UI: STOMP SEND /topic/executions/{executionId}/steps
    UI->>UI: Append step to visual execution timeline
```

### 9.2 Reconnection & Cursor-Based Snapshot Replay
Because Redis Pub/Sub is inherently **stateless and fire-and-forget**, any network blip, browser tab refresh, or temporary proxy disruption between the UI and Control Plane could cause missed step events.

OpenAutomate guarantees complete timeline recovery via **Cursor-Based Snapshot Synchronization**:
1. Every step event includes a strictly monotonic integer `step_index` (0, 1, 2, ...).
2. The React UI tracks `highestSeenStepIndex`.
3. Upon reconnecting over WebSocket/STOMP, the client transmits a subscription frame with header `last-seen-step: <index>`.
4. The Control Plane interceptor intercepts the subscribe request:
   - Queries PostgreSQL: `SELECT * FROM execution_step_execution_results WHERE execution_id = :id AND step_index > :lastSeen ORDER BY step_index ASC;`
   - Replays all missed steps as a backfill batch over the dedicated subscription queue `/queue/replay/{executionId}`.
   - Binds the client to the live Redis Pub/Sub stream `/topic/executions/{executionId}/steps`.
5. This eliminates duplicate steps, guarantees exactly-once visual presentation, and survives arbitrary network disconnections.
