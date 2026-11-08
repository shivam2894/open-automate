# OpenAutomate — Distributed Suite Execution Unification
## Architecture Design Specification & Technical Blueprint (Revision 3.4)

> **Document Version**: 3.4.0 (Authoritative Master Specification)  
> **Status**: PROPOSED TECHNICAL DESIGN (PENDING EXECUTIVE APPROVAL)  
> **Scope**: Control Plane Orchestration, Distributed Execution Grid, Test Suite Unification, Data-Driven Iterations, Worker Affinity, Ownership Fencing, Deadlock-Free Capacity Reservation, Cancellation State Machine, and Observability Alignment.  
> **Master Reference**: [`docs/evolve/application-wide-rabbitmq-redis-architecture.md`](file:///Users/shivam/Desktop/open-automate/docs/evolve/application-wide-rabbitmq-redis-architecture.md)  
> **Target Module Boundaries**: `execution-core`, `backend`, `worker`, `frontend`

---

> [!IMPORTANT]
> **Revision 3.4 Architectural Alignment**:
> This document details the unified execution pipeline, ownership fencing, step lifecycle, cancellation state machine, and suite reconciliation invariants. Under Revision 3.4, the messaging transport is natively hosted on **RabbitMQ 3.13+** (durable direct and topic exchanges), ephemeral coordination and quotas are accelerated by **Redis 7.2+**, while **PostgreSQL 18** serves as the sole authoritative transactional system of record and quota authority. All legacy references to PostgreSQL queue polling (`execution_dispatch_queue`) and local JVM execution gatekeepers are permanently decommissioned.

---

## 1. Executive Summary & Non-Negotiable Core Invariants

### 1.1 Executive Summary
OpenAutomate provides an enterprise-grade test automation platform combining visual test authoring with Playwright execution. Milestone 11 established a Distributed Execution Grid comprising autonomous, containerized worker daemons (`openautomate-worker.jar`) communicating with a centralized Control Plane (`openautomate-backend.jar`).

However, a source-level audit reveals that while **individual test cases** dispatch to remote grid workers, **test suite executions** (sequential, parallel, scheduled, and shared-session) bypass the distributed grid entirely. In `SuiteExecutionService.java`, suites invoked synchronous local execution (`executionService.startExecution(..., sync = true)`), executing Playwright browser automation inside the Control Plane container on `http-nio-8080-exec-*` web threads.

Revision 3.4 completely unifies execution across both single test cases and test suites:
1. **100% Remote Worker Execution**: Zero browser automation executes on the Control Plane. Playwright dependencies are completely excised from `backend/pom.xml`.
2. **Worker Zero-Inbound-Port Invariant**: Workers maintain zero open listening ports (`spring.main.web-application-type=none`). Metrics and traces flow outbound via OTLP to Grafana Alloy.
3. **Deadlock-Free Atomic Capacity Reservation**: Enforces capacity limits using PostgreSQL `project_concurrency_quotas` with transactional row-level locks (`SELECT ... FOR UPDATE`), with Redis providing sub-millisecond cached hints.
4. **Decoupled Cancellation State Machine**: Resolves races between execution completion and cancellation via a 2-phase lifecycle (`CANCELLATION_REQUESTED` -> `CANCELLED`), guaranteeing capacity is released exactly once.
5. **Incarnation-Bound Shared-Session Affinity**: Pinned browser sessions bind to `(worker_id, worker_incarnation_id)`. A restarted worker with the same hostname cannot inherit a destroyed browser context.
6. **Durable 5-State Step Model**: Enforces `PENDING`, `STARTED`, `COMPLETED`, `FAILED`, and `OUTCOME_UNKNOWN` to protect non-idempotent web actions from blind retries.

### 1.2 Non-Negotiable Architectural Invariants

| ID | Invariant | Architectural Enforcement Mechanism |
| :--- | :--- | :--- |
| **INV-1** | **Zero Browser Automation on Production Control Plane** | The Control Plane (`openautomate-backend.jar`) shall **never** launch Playwright in production. `com.microsoft.playwright:playwright` is removed from `backend/pom.xml`. |
| **INV-2** | **One Unified Execution Pipeline** | Individual test cases and suite child executions flow through the **exact same** RabbitMQ dispatch exchange (`openautomate.execution.dispatch`), worker assignment protocol, Redis heartbeat lease, and artifact pipeline. |
| **INV-3** | **Grid Workers as Pure Execution Engines (Zero DB Access, Zero Inbound Ports)** | Grid workers maintain **zero direct database connections** and **zero inbound HTTP ports**. They consume assignments from RabbitMQ, execute Playwright steps, and push OTLP telemetry outbound. |
| **INV-4** | **Control Plane as Pure Orchestrator** | The Control Plane is strictly responsible for RBAC, definition resolution, validation, task decomposition, outbox publication, progress aggregation, and reporting. |
| **INV-5** | **Event-Driven Suite Orchestration** | Suite orchestration is completely **state-driven and event-driven**. The Control Plane shall not allocate persistent blocking JVM threads while waiting for remote workers to finish. |
| **INV-6** | **Self-Contained Payloads with Secret Protection** | Datasets, variables, and locators are resolved by the Control Plane into self-contained `ExecutionAssignmentPackage` payloads. Sensitive credentials are encrypted with AES-256-GCM envelopes. |
| **INV-7** | **No Silent Fallback to Local Execution** | If no matching worker is available, execution must remain queued or reach a defined queue-timeout outcome. Local execution fallback in production is strictly prohibited. |
| **INV-8** | **Single Canonical Fencing Generation** | Every execution attempt has exactly one authoritative monotonic `generation` token in `executions`. Outdated or stale worker callbacks are rejected with `409 Conflict (WORKER_FENCED)`. |
| **INV-9** | **Suite Terminal State Gated on Child Reconciliation** | A suite must **never** reach a terminal state until all child executions and outstanding worker assignments are fully reconciled and terminal. |
| **INV-10**| **PostgreSQL Quota Authority** | Capacity limits are authoritatively enforced in PostgreSQL `project_concurrency_quotas`. Redis provides fast reservation hints, falling back to DB locks upon Redis outage. |

---

## 2. Source-Level Re-Audit of Existing Implementation

### 2.1 Trace of the Six Execution Paths in the Current Codebase
1. **Interactive Single Test Run (UI)**: Dispatches via distributed queue; executes on remote worker.
2. **Sequential Suite Execution**: Invokes `executionService.startExecution(..., sync = true)`. **Bypasses grid; runs locally on Control Plane**.
3. **Parallel Suite Execution**: Spawns local threads using `OpenAutomateConcurrencyGatekeeper`. **Bypasses grid; runs locally on Control Plane**.
4. **Data-Driven Suite Iterations**: Iterates CSV rows synchronously inside JVM loops. **Bypasses grid; runs locally on Control Plane**.
5. **Scheduled Suite Execution**: Triggered by `@Scheduled` background poller, invoking path 2 or 3. **Bypasses grid; runs locally on Control Plane**.
6. **Shared-Session Suite Execution**: Reuses browser instance across test cases in local JVM memory. **Bypasses grid; runs locally on Control Plane**.

*Conclusion*: Paths 2, 3, 4, 5, and 6 completely bypass the distributed grid, creating severe resource contention on the Control Plane while workers sit idle. Revision 3.4 unifies all 6 paths into a single asynchronous AMQP dispatch pipeline.

---

## 3. Unified Dispatch & Orchestration Architecture

```mermaid
sequenceDiagram
    autonumber
    actor User as User / Scheduler
    participant UI as React SPA (WebSocket)
    participant CP as Control Plane (API & Outbox)
    participant DB as PostgreSQL 18 (System of Record)
    participant Redis as Redis 7.2 (Pub/Sub & Leases)
    participant RMQ as RabbitMQ 3.13 (Dispatch Exchange)
    participant W as Grid Worker (Chromium / Firefox)
    participant PW as Headless Browser (Playwright)

    User->>CP: POST /api/v1/projects/{pId}/suites/{sId}/execute (Parallel: 2)
    CP->>DB: BEGIN TX: Insert suite_executions & child executions
    CP->>DB: Reserve project concurrency quota (SELECT FOR UPDATE)
    CP->>DB: INSERT INTO transactional_outbox (2 assignment packages, status='PENDING')
    DB-->>CP: COMMIT TX
    CP-->>User: 202 Accepted (suite_execution_id)

    rect rgb(30, 45, 30)
        note over CP,RMQ: Asynchronous Outbox Publisher (Publisher Confirms)
        CP->>RMQ: BasicPublish(openautomate.execution.dispatch, routingKey="firefox")
        RMQ-->>CP: BasicAck (Confirm)
        CP->>DB: UPDATE transactional_outbox SET status='PUBLISHED'
    end

    RMQ->>W: BasicDeliver(assignment)
    W->>W: Check Local In-Memory LRU Dedup Cache
    W->>PW: Launch Firefox Browser Context
    
    loop Every Step Execution
        W->>PW: Execute Step (e.g. CLICK, SET_TEXT)
        PW-->>W: Step Result & Screenshot
        W->>RMQ: BasicPublish(openautomate.execution.events, routingKey="execution.step")
        RMQ->>CP: Ingest Step Event
        CP->>DB: UPDATE execution_step_execution_results (inbox_consumed_events dedup)
        CP->>Redis: PUBLISH openautomate:channel:ui {progress: 5/10}
        Redis-->>UI: WebSocket Frame (Live Animation Updates)
    end

    W->>PW: Close Browser Context
    W->>RMQ: BasicPublish(openautomate.execution.events, routingKey="execution.completed")
    RMQ->>CP: Finalize Child Execution
    CP->>DB: Reconcile Suite State & Release Capacity Quota
```

---

## 4. Shared-Session Execution & Incarnation Affinity Protocol

In `SHARED_SESSION` mode, multiple test cases execute within the same persistent browser instance to preserve authentication cookies and session storage:

```mermaid
sequenceDiagram
    autonumber
    participant CP as Control Plane (Suite Coordinator)
    participant RMQ as RabbitMQ (openautomate.dispatch.firefox)
    participant W as Grid Worker (worker-firefox-01 / Incarnation A)
    participant DB as PostgreSQL (worker_session_leases)
    participant W_DIR as RabbitMQ Direct (openautomate.worker.firefox-01.commands)

    Note over CP,RMQ: Step 1: Dispatch Task 1 to General Firefox Queue
    CP->>RMQ: Dispatch Task 1 (session_mode=SHARED, suite_id=suite-101)
    RMQ->>W: Deliver Task 1
    W->>W: Launch Persistent BrowserContext
    W->>CP: Task 1 Initialized (session_id: sess-999, worker_id: worker-01, inc: inc-A)
    CP->>DB: INSERT INTO worker_session_leases (session_id, worker_id, worker_incarnation_id, expires_at)
    
    Note over CP,W_DIR: Step 2: Route Subsequent Tasks Directly to Same Worker
    CP->>W_DIR: Dispatch Task 2 (session_id: sess-999, inc: inc-A)
    W->>W: Validate Incarnation Matches Active BrowserContext
    W->>W: Execute Task 2 within Same BrowserContext (Cookies Preserved)
    W->>CP: Task 2 Completed

    alt Worker Crashes or Restarts during Shared Session
        Note over W: Worker crashes -> restarts with NEW incarnation (inc-B)
        CP->>W_DIR: Dispatch Task 3 (session_id: sess-999, inc: inc-A)
        W->>W: Incarnation Mismatch (inc-B != inc-A). BrowserContext was destroyed!
        W-->>CP: Reject Task (409 Conflict: INCARNATION_MISMATCH_SESSION_LOST)
        CP->>DB: Terminate Suite with SHARED_SESSION_WORKER_DIED
    end
```

### 4.1 Shared-Session Fencing Rules
1. **Binding Tuple**: Every shared-session lease is strictly bound to:
   `(worker_id, worker_incarnation_id, session_id, session_generation, sequence_number, lease_expires_at)`.
2. **Worker Incarnation Guard**: If a worker daemon crashes, Docker restarts it with a **new incarnation ID**. When subsequent shared-session tasks arrive, the worker checks its active incarnation. If the task references the previous incarnation, the worker rejects the task immediately with `INCARNATION_MISMATCH`. It will **never** attempt to execute child steps in an empty, unauthenticated browser context.
3. **Lease Expiration Sweeper**: If a worker disappears during a shared session without rejecting tasks, the Control Plane lease sweeper marks the lease `EXPIRED` after 60 seconds of missed heartbeats, fails the suite safely, and releases project concurrency quotas.

---

## 5. Decoupled Cancellation & Completion Race Resolution

To eliminate race conditions between user cancellation and worker task completion:

```mermaid
stateDiagram-v2
    [*] --> QUEUED
    QUEUED --> RUNNING: Claimed by Worker
    
    RUNNING --> CANCELLATION_REQUESTED: User Initiates Cancel
    
    CANCELLATION_REQUESTED --> CANCELLED: Worker Emits CANCELLATION_ACK
    CANCELLATION_REQUESTED --> CANCELLED: Heartbeat Lease Timeout (Fenced)
    CANCELLATION_REQUESTED --> COMPLETED: Worker Finished Before Seeing Cancel (Race Won)
    
    RUNNING --> COMPLETED: All Steps Passed
    RUNNING --> FAILED: Step Error
    
    CANCELLED --> [*]: Release Capacity Quota (Exactly Once)
    COMPLETED --> [*]: Release Capacity Quota (Exactly Once)
    FAILED --> [*]: Release Capacity Quota (Exactly Once)
```

### 5.1 Resolution Protocol
1. **Phase 1 (Intent Registration)**: When the user cancels an execution, the Control Plane sets `status = 'CANCELLATION_REQUESTED'` in PostgreSQL, writes a cancellation event to `transactional_outbox`, and publishes to `openautomate.execution.cancellation`.
2. **Phase 2 (Worker Interruption)**: The designated worker consumes the cancellation command from its durable queue (`openautomate.cancellation.{workerId}`), immediately halts Playwright execution, and emits a `CANCELLATION_ACK` event.
3. **Race Condition Handling**:
   - *Case A (Worker Acknowledges)*: Control Plane receives `CANCELLATION_ACK`. Status updates to `CANCELLED`. Project concurrency quota is decremented by 1.
   - *Case B (Worker Finished Before Receiving Cancel)*: The worker already completed the final step and published `EXECUTION_COMPLETED`. The Control Plane inspects timestamps: if the worker completed legitimately before receiving the abort signal, the completion is accepted as `PASSED`/`FAILED`. Quota is released.
   - *Case C (Worker Unresponsive)*: If the worker drops off the network, the Control Plane's fencing timer expires after 30 seconds, increments `claim_generation`, forces status to `CANCELLED`, and releases quota. Any subsequent delayed completion callbacks from the fenced worker are rejected with `409 Conflict (WORKER_FENCED)`.
4. **Exact-Once Quota Release**: Capacity quota is released **strictly once** on transition into any terminal state (`CANCELLED`, `PASSED`, `FAILED`), guarded by PostgreSQL row locks.

---

## 6. Durable 5-State Step Execution Lifecycle

To protect non-idempotent web actions (e.g. clicking "Place Order" or submitting credit card details) from blind, catastrophic retries:

| Step State | Description | Retry Policy |
| :--- | :--- | :--- |
| `PENDING` | Step defined in test case; not yet reached by worker. | Safe to re-assign if worker dies before reaching step. |
| `STARTED` | Worker emitted pre-step intent; currently interacting with DOM. | **NON-RETRYABLE**. Target web app state may have changed. |
| `COMPLETED` | Step executed successfully; assertion passed; screenshot captured. | Terminal success. |
| `FAILED` | Assertion failed, locator timeout, or element not interactable. | Terminal failure. |
| `OUTCOME_UNKNOWN` | Network severed or browser crashed while step was in `STARTED`. | **STRICTLY NON-RETRYABLE**. Requires manual human review. |

---

## 7. Observability & Telemetry Integration

- **Distributed Traces**: W3C `traceparent` headers injected into AMQP message properties. Spans flow from Control Plane REST call, through Outbox, across RabbitMQ, and into Playwright browser interactions.
- **Push-Based Metrics**: Workers export slot occupancy (`openautomate_worker_slots_occupied`) and step durations outbound via OTLP to Grafana Alloy.
- **Structured JSON Logs**: Worker logs emitted to stdout, scraped by Alloy, and indexed in Loki with low-cardinality labels. High-cardinality `execution_id` is parsed dynamically via LogQL.
