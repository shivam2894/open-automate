# Milestone 11 — API & Data Model Design Specification
## Authoritative Schema, Queue Lifecycle, Authentication Contracts & Security Protocol

**Document Status**: Authoritative Implementation Specification  
**Milestone**: 11 (Distributed Execution Grid & Remote Browser Runners)  
**Date**: October 31, 2026  
**Author**: Principal Systems Architect, Senior Distributed Systems Engineer & Verification Lead  

---

## 1. Database Architecture & Schema Design (Flyway V13)

### 1.1 Storage Layer Evaluation: PostgreSQL 18.3 vs. Redis
OpenAutomate evaluated two persistence and queue storage backends for the Distributed Execution Grid:

| Criterion | PostgreSQL 18.3 (Relational + `SKIP LOCKED`) | Redis (Streams / PubSub / Redis Queues) | Evaluation & Decision |
| :--- | :--- | :--- | :--- |
| **Operational Overhead** | Zero additional infrastructure. Leverages the existing verified production PostgreSQL cluster. | Requires deploying, configuring, securing, and monitoring a separate Redis HA cluster. | **PostgreSQL wins**: avoids expanding operational attack surface and administrative burden. |
| **Transaction Boundaries** | Full ACID guarantees across queue state, execution leases, project records, and step results. | Distributed 2-phase commit or eventual consistency across DB and Redis memory stores. | **PostgreSQL wins**: guarantees zero dual-write anomalies and zero phantom assignments. |
| **Queue Concurrency** | Highly efficient `SELECT ... FOR UPDATE SKIP LOCKED` allows lock-free decentralized dequeuing across all backend nodes. | High throughput in-memory queues (100k+ ops/sec). | **Tie**: PostgreSQL comfortably handles hundreds of test dispatches/sec with `SKIP LOCKED`, far exceeding target test grid throughput (10–100 tasks/sec). |
| **Failure Recovery** | Monotonic `clock_timestamp()` leases and claim generation tokens in unified relational tables. | Leases tracked in Redis TTLs; high risk of desynchronization with DB state during network partitions or failover. | **PostgreSQL wins**: unified recovery sweeper with atomic generation fencing. |

**Authoritative Decision**: **PostgreSQL 18.3 is the sole persistence and queue engine for the Distributed Execution Grid**. Redis is rejected to preserve operational simplicity, strict transactional integrity, and zero dual-write architecture.

---

### 1.2 Single Authoritative Ownership & Current Database State

OpenAutomate enforces a strict invariant: **Execution state and current ownership must never be ambiguous, partitioned, or dual-owned**.

#### Existing Schema Baseline (Migrations V1 through V12)
An architectural audit of the active repository confirms that the `executions` table **already contains** the foundational lease and fencing columns introduced in `V5__stage_9c_heartbeats_and_lease_recovery.sql` and preserved through `V12`:
- `claimed_by_worker VARCHAR(128)`: Holds worker identification.
- `claim_expires_at TIMESTAMP WITH TIME ZONE`: Monotonic expiration timestamp.
- `claim_generation BIGINT NOT NULL DEFAULT 1`: Monotonically increasing fencing generation (defaults to 1).
- `last_heartbeat_at TIMESTAMP WITH TIME ZONE`: Last verified liveness timestamp.
- Index `idx_executions_lease ON executions (status, claim_expires_at) WHERE status IN ('RUNNING', 'CANCEL_PENDING')`.
- Index `idx_executions_claim_gen ON executions (id, claim_generation)`.

#### Flyway Migration Policy
- Migrations `V1` through `V12` are **completely immutable**.
- Migration `V13__milestone_11_distributed_execution_grid.sql` will **not** attempt redundant alterations to `executions`. It introduces the 4 execution grid subsystems:
  1. `execution_workers` (Registry of registered worker processes and incarnations).
  2. `execution_worker_capabilities` (Detected browser engines and versions per worker).
  3. `execution_dispatch_queue` (Pending, active, and retried task routing packages).
  4. `execution_worker_assignments` (Immutable audit and attempt-history ledger).

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                           PostgreSQL 18.3 Cluster                           │
│                                                                             │
│  ┌───────────────────────────────────────────────────────────────────────┐  │
│  │                          executions Table                             │  │
│  │              (Single Authoritative Ownership & Fencing)               │  │
│  │                                                                       │  │
│  │  - id: exec-4421b8c0                                                  │  │
│  │  - status: RUNNING                                                    │  │
│  │  - claimed_by_worker: worker-linux-01:9b1deb4d...                     │  │
│  │  - claim_generation: 2  <─── Monotonic Fencing Generation             │  │
│  │  - claim_expires_at: 2026-10-31 07:35:00 UTC (clock_timestamp())     │  │
│  └───────────────────▲───────────────────────────────▲───────────────────┘  │
│                      │                               │                      │
│                      │ Foreign Key                   │ Historical Ledger    │
│                      │                               │                      │
│  ┌───────────────────┴──────────────┐   ┌────────────┴───────────────────┐  │
│  │      execution_dispatch_queue     │   │  execution_worker_assignments  │  │
│  │  (Asynchronous Routing & Match)  │   │   (Audit Trail & Attempt Log)  │  │
│  │                                  │   │                                │  │
│  │  - queue_id: q-9921              │   │  - assignment_id: asgn-001     │  │
│  │  - execution_id: exec-4421b8c0   │   │  - execution_id: exec-4421b8c0 │  │
│  │  - required_browser: CHROMIUM    │   │  - worker_id: worker-linux-01  │  │
│  │  - status: ASSIGNED              │   │  - claim_generation: 1 (FENCED)│  │
│  │  - attempts: 2                   │   │  ────────────────────────────  │  │
│  │  - payload: JSON (self-contained)│   │  - assignment_id: asgn-002     │  │
│  └──────────────────────────────────┘   │  - execution_id: exec-4421b8c0 │  │
│                                         │  - worker_id: worker-linux-02  │  │
│                                         │  - claim_generation: 2 (ACTIVE)│  │
│                                         └────────────────────────────────┘  │
└─────────────────────────────────────────────────────────────────────────────┘
```

---

### 1.3 Flyway Migration DDL: `V13__milestone_11_distributed_execution_grid.sql`

```sql
-- ==============================================================================
-- OpenAutomate - Flyway Migration V13: Distributed Execution Grid & Remote Workers
-- ==============================================================================

-- 1. Execution Workers Registry
CREATE TABLE execution_workers (
    worker_id VARCHAR(64) NOT NULL,
    worker_incarnation_id VARCHAR(36) NOT NULL,
    hostname VARCHAR(255) NOT NULL,
    ip_address VARCHAR(45),
    os VARCHAR(32) NOT NULL,            -- LINUX, WINDOWS, DARWIN
    os_version VARCHAR(64),
    architecture VARCHAR(32) NOT NULL,  -- x86_64, aarch64
    cpu_cores INTEGER NOT NULL DEFAULT 1,
    memory_mb INTEGER NOT NULL DEFAULT 1024,
    max_concurrency INTEGER NOT NULL DEFAULT 2,
    active_concurrency INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(32) NOT NULL,        -- REGISTERED, ONLINE, BUSY, DRAINING, OFFLINE, TERMINATED
    labels JSONB NOT NULL DEFAULT '[]'::jsonb,
    registered_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    last_heartbeat_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    drained_at TIMESTAMP WITH TIME ZONE,
    terminated_at TIMESTAMP WITH TIME ZONE,
    metadata JSONB,
    CONSTRAINT pk_execution_workers PRIMARY KEY (worker_id, worker_incarnation_id)
);

CREATE INDEX idx_execution_workers_status ON execution_workers (status, last_heartbeat_at);
CREATE INDEX idx_execution_workers_labels ON execution_workers USING gin (labels);

-- 2. Worker Browser Capabilities
CREATE TABLE execution_worker_capabilities (
    id VARCHAR(64) NOT NULL,
    worker_id VARCHAR(64) NOT NULL,
    worker_incarnation_id VARCHAR(36) NOT NULL,
    browser_engine VARCHAR(32) NOT NULL, -- CHROMIUM, FIREFOX, WEBKIT
    browser_channel VARCHAR(32),        -- chromium, chrome, msedge, firefox, webkit
    browser_version VARCHAR(64) NOT NULL,
    playwright_revision VARCHAR(64) NOT NULL,
    supports_headless BOOLEAN NOT NULL DEFAULT TRUE,
    supports_headed BOOLEAN NOT NULL DEFAULT FALSE,
    executable_path VARCHAR(512),
    detected_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT pk_worker_capabilities PRIMARY KEY (id),
    CONSTRAINT fk_worker_capabilities_worker FOREIGN KEY (worker_id, worker_incarnation_id)
        REFERENCES execution_workers (worker_id, worker_incarnation_id) ON DELETE CASCADE
);

CREATE INDEX idx_worker_capabilities_engine ON execution_worker_capabilities (browser_engine, browser_channel);

-- 3. Execution Dispatch Queue
CREATE TABLE execution_dispatch_queue (
    queue_id VARCHAR(64) NOT NULL,
    execution_id VARCHAR(64) NOT NULL,
    suite_execution_id VARCHAR(64),
    project_id VARCHAR(64) NOT NULL,
    priority INTEGER NOT NULL DEFAULT 100, -- Lower number = higher priority
    required_browser_engine VARCHAR(32) NOT NULL,
    required_browser_channel VARCHAR(32),
    required_browser_version VARCHAR(64),
    required_labels JSONB DEFAULT '[]'::jsonb,
    payload JSONB NOT NULL,                -- Self-contained ExecutionAssignmentPackage
    status VARCHAR(32) NOT NULL,           -- QUEUED, CLAIMED, ASSIGNED, COMPLETED, RETRY_PENDING, DEAD_LETTER, CANCELLED
    attempts INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL DEFAULT 3,
    enqueued_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    next_visible_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    assigned_at TIMESTAMP WITH TIME ZONE,
    assigned_worker_id VARCHAR(64),
    assigned_worker_incarnation_id VARCHAR(36),
    CONSTRAINT pk_execution_dispatch_queue PRIMARY KEY (queue_id),
    CONSTRAINT uq_dispatch_queue_execution UNIQUE (execution_id),
    CONSTRAINT fk_dispatch_queue_execution FOREIGN KEY (execution_id)
        REFERENCES executions (id) ON DELETE CASCADE
);

-- Partial index for fast, lock-free dequeuing via SKIP LOCKED
CREATE INDEX idx_dispatch_queue_pending 
    ON execution_dispatch_queue (priority ASC, next_visible_at ASC) 
    WHERE status = 'QUEUED';

-- 4. Worker Execution Assignments (Immutable Historical Attempt Ledger)
CREATE TABLE execution_worker_assignments (
    assignment_id VARCHAR(64) NOT NULL,
    execution_id VARCHAR(64) NOT NULL,
    worker_id VARCHAR(64) NOT NULL,
    worker_incarnation_id VARCHAR(36) NOT NULL,
    claim_generation BIGINT NOT NULL DEFAULT 1,
    attempt_number INTEGER NOT NULL DEFAULT 1,
    status VARCHAR(32) NOT NULL,          -- ASSIGNED, RUNNING, COMPLETED, FAILED, FENCED, CANCELLED
    assigned_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    acknowledged_at TIMESTAMP WITH TIME ZONE,
    started_at TIMESTAMP WITH TIME ZONE,
    completed_at TIMESTAMP WITH TIME ZONE,
    last_heartbeat_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    error_summary TEXT,
    CONSTRAINT pk_worker_assignments PRIMARY KEY (assignment_id),
    CONSTRAINT fk_worker_assignments_execution FOREIGN KEY (execution_id)
        REFERENCES executions (id) ON DELETE CASCADE
);

CREATE INDEX idx_worker_assignments_worker ON execution_worker_assignments (worker_id, status);
CREATE INDEX idx_worker_assignments_exec ON execution_worker_assignments (execution_id, claim_generation);
```

---

### 1.4 Queue Retry, Assignment Model & State Machine

#### Identity Ledger
1. **Queue Item Identity (`queue_id`)**: Unique identity of the scheduling task. One-to-one with execution (`uq_dispatch_queue_execution UNIQUE (execution_id)`). Represents the scheduling lifecycle.
2. **Execution Identity (`execution_id`)**: Primary key of the overarching test execution in `executions`.
3. **Assignment Identity (`assignment_id`)**: Primary key of a specific dispatch attempt in `execution_worker_assignments`. A new UUID is minted for every attempt.
4. **Attempt Number (`attempts`)**: Monotonic attempt counter on `execution_dispatch_queue` (0, 1, 2, ...).

#### Queue State Machine
```
                      ┌──────────────┐
                      │   (Trigger)  │
                      └──────┬───────┘
                             │
                             ▼
                      ┌──────────────┐
                      │    QUEUED    │<────────────────────────┐
                      └──────┬───────┘                         │
                             │                                 │
          Worker Poll Claims │ (SELECT ... FOR UPDATE          │
          Task Atomically    │  SKIP LOCKED)                   │
                             ▼                                 │
                      ┌──────────────┐                         │
                      │   CLAIMED    │                         │
                      └──────┬───────┘                         │
                             │                                 │
          Worker Acknowledges│                                 │
          Assignment         │                                 │
                             ▼                                 │
                      ┌──────────────┐                         │
                      │   ASSIGNED   │                         │
                      └───┬────────┬─┘                         │
                          │        │                           │
          Normal Execution│        │ Lease Expired or Crash    │
          Finishes        │        │ (Recovery Sweeper)        │
                          │        ▼                           │
                          │  ┌───────────────┐                 │
                          │  │ RETRY_PENDING │                 │
                          │  └───────┬───────┘                 │
                          │          │                         │
                          │          │ attempts < max_attempts │
                          │          │ next_visible_at = now + backoff
                          │          └─────────────────────────┘
                          │
                          │  ┌───────────────┐
                          │  │  DEAD_LETTER  │ (attempts >= max_attempts)
                          │  └───────────────┘
                          ▼
                   ┌──────────────┐
                   │  COMPLETED   │
                   └──────────────┘

       * CANCELLED state reachable from QUEUED, CLAIMED, ASSIGNED
```

#### Lifecycle Rules & Backoff Policy
- **Enqueue**: Task is created with `status = 'QUEUED'`, `attempts = 0`, `next_visible_at = clock_timestamp()`.
- **Claim**: When a polling worker matches criteria, `status = 'CLAIMED'`, `attempts = attempts + 1`, and `executions.claim_expires_at = clock_timestamp() + 30s`.
- **Acknowledge**: Worker confirms startup; status becomes `ASSIGNED`.
- **Retry Eligibility**: A task is eligible for recovery if `status = 'ASSIGNED'` and `executions.claim_expires_at < clock_timestamp()`.
- **Exponential Backoff**:
  - Attempt 1 failure $\to$ retry delay 5 seconds.
  - Attempt 2 failure $\to$ retry delay 15 seconds.
  - Attempt 3 failure $\to$ retry delay 45 seconds.
  - `UPDATE execution_dispatch_queue SET status = 'QUEUED', next_visible_at = clock_timestamp() + :delayInterval, assigned_worker_id = NULL WHERE queue_id = :queueId;`
- **Terminal Failure (`DEAD_LETTER`)**: If `attempts >= max_attempts` (default 3), the recovery sweeper marks queue `status = 'DEAD_LETTER'`, updates `execution_worker_assignments.status = 'FAILED'`, and finalizes `executions.status = 'ERROR'` with `errorMessage = 'Exceeded maximum retry attempts (3) without successful completion'`.
- **Cancellation**: If a test or suite is cancelled, queue transitions to `CANCELLED`. In-flight worker receives cancellation flag on its next heartbeat or poll.
- **Guarantee**: **Fenced, idempotent result finalization**. Exactly-once browser execution is impossible in distributed environments with arbitrary network partitions; at-least-once task delivery is enforced, and duplicate finalization writes are strictly prevented by generation fencing.

---

## 2. Authoritative Ownership & Fencing Mutation Predicates

Every mutation against `executions` must enforce atomic generation fencing within a PostgreSQL `@Transactional` boundary.

### 2.1 Assignment Claim & Acknowledgment Predicate
Executed when worker claims and acknowledges the assignment:
```sql
-- 1. Advance generation and lock ownership in executions
UPDATE executions
SET status = 'RUNNING',
    claimed_by_worker = :workerIdentifier,
    claim_generation = claim_generation + 1,
    claim_expires_at = clock_timestamp() + INTERVAL '30 seconds',
    last_heartbeat_at = clock_timestamp()
WHERE id = :executionId
  AND status IN ('QUEUED', 'RUNNING');

-- 2. Record attempt in execution_worker_assignments
INSERT INTO execution_worker_assignments (
    assignment_id, execution_id, worker_id, worker_incarnation_id,
    claim_generation, attempt_number, status, assigned_at, acknowledged_at,
    lease_expires_at, last_heartbeat_at
) VALUES (
    :assignmentId, :executionId, :workerId, :workerIncarnationId,
    :newGeneration, :attemptNumber, 'RUNNING', clock_timestamp(), clock_timestamp(),
    clock_timestamp() + INTERVAL '30 seconds', clock_timestamp()
);
```

### 2.2 Task Heartbeat (Lease Renewal) Predicate
Emitted by worker every 5 seconds while test is executing:
```sql
UPDATE executions
SET last_heartbeat_at = clock_timestamp(),
    claim_expires_at = clock_timestamp() + INTERVAL '30 seconds'
WHERE id = :executionId
  AND claim_generation = :claimGeneration
  AND status IN ('RUNNING', 'CANCEL_PENDING')
  AND (claim_expires_at IS NULL OR claim_expires_at >= clock_timestamp());
```
*If rows updated = 0*: The lease expired or was recovered by another worker. The Control Plane throws `StaleWorkerFencedException` and responds `409 Conflict`.

### 2.3 Incremental Step Progress Predicate
Worker streams each completed step:
```sql
-- Fenced validation against executions
UPDATE executions
SET last_heartbeat_at = clock_timestamp(),
    claim_expires_at = clock_timestamp() + INTERVAL '30 seconds'
WHERE id = :executionId
  AND claim_generation = :claimGeneration
  AND status = 'RUNNING'
  AND (claim_expires_at IS NULL OR claim_expires_at >= clock_timestamp());
```
*If rows updated = 0*: Return `409 Conflict`. Worker immediately halts browser and discards in-flight steps.  
*If rows updated = 1*: Insert step result into `step_execution_results` with `claim_generation = :claimGeneration`.

### 2.4 Final Completion & Result Submission Predicate
Worker submits final execution verdict:
```sql
-- 1. Atomic finalization of executions
UPDATE executions
SET status = :finalStatus,
    cleanup_status = 'COMPLETED',
    end_time = clock_timestamp(),
    duration_ms = :durationMs,
    error_message = :errorMessage,
    failed_step_index = :failedStepIndex
WHERE id = :executionId
  AND claim_generation = :claimGeneration
  AND status IN ('RUNNING', 'CANCEL_PENDING');

-- 2. Update queue status
UPDATE execution_dispatch_queue
SET status = 'COMPLETED'
WHERE execution_id = :executionId;

-- 3. Update assignment ledger
UPDATE execution_worker_assignments
SET status = :assignmentStatus,
    completed_at = clock_timestamp(),
    error_summary = :errorMessage
WHERE assignment_id = :assignmentId
  AND claim_generation = :claimGeneration;
```
*Idempotency Guarantee*: If the worker re-transmits completion for the same assignment and claim generation after a transient network blip, the endpoint checks if `executions.status` is already terminal (`PASSED`/`FAILED`) and returns `200 OK` with existing results, preventing duplicate execution errors.

---

## 3. Worker Authentication & Token Lifecycle

```
 Administrator                      Worker Daemon                    Control Plane
       │                                  │                                │
       │ 1. Provisions Bootstrap Token    │                                │
       │    (owk_boot_...)                │                                │
       │─────────────────────────────────>│                                │
       │                                  │                                │
       │                                  │ 2. POST /grid/workers/register │
       │                                  │    Bearer owk_boot_...         │
       │                                  │───────────────────────────────>│
       │                                  │                                │ 3. Validates Bootstrap Token
       │                                  │                                │    Terminates Old Incarnations
       │                                  │                                │    Issues Session Token
       │                                  │ 4. 201 Created                 │
       │                                  │    Bearer owk_sess_...         │
       │                                  │<───────────────────────────────│
       │                                  │                                │
       │                                  │ 5. POST /grid/.../heartbeat    │
       │                                  │    Bearer owk_sess_...         │
       │                                  │───────────────────────────────>│
       │                                  │                                │
       │                                  │ 6. POST /grid/.../poll         │
       │                                  │    Bearer owk_sess_...         │
       │                                  │───────────────────────────────>│
       │                                  │                                │ 7. Dispatches Assignment +
       │                                  │ 8. 200 OK (Task Payload)       │    Upload Token (aut_...)
       │                                  │    aut_... in assignment       │
       │                                  │<───────────────────────────────│
       │                                  │                                │
       │                                  │ 9. POST /artifacts (multipart) │
       │                                  │    Bearer aut_...              │
       │                                  │───────────────────────────────>│
```

### 3.1 Bootstrap Token (`owk_boot_...`)
- **Format**: `owk_boot_<keyId:12>_<secret:43>` (URL-safe base64, consistent with `ApiTokenService`).
- **Generation**: Created by Administrator via CLI or Admin API (`POST /api/v1/admin/grid/tokens`).
- **Storage**: SHA-256 hash stored in PostgreSQL with prefix, evaluated using constant-time comparison (`MessageDigest.isEqual`).
- **Scope**: Single-purpose: authorises `POST /api/v1/grid/workers/register` only. Cannot poll, heartbeat, or execute tasks.
- **Rotation**: Can be revoked or rotated by Administrator at any time without disrupting already-registered online workers.

### 3.2 Dynamic Worker Session Token (`owk_sess_...`)
- **Format**: `owk_sess_<keyId:12>_<secret:43>`.
- **Generation**: Minted dynamically upon successful worker registration.
- **Binding**: Strictly bound to `(workerId, workerIncarnationId)`.
- **Storage**: Stored in PostgreSQL/memory cache as SHA-256 hash.
- **Lifecycle & Invalidation**:
  - Valid while worker emits regular 5-second heartbeats.
  - Automatically invalidated if worker status becomes `DRAINING`, `TERMINATED`, or `OFFLINE`.
  - If a worker crashes and restarts, it generates a fresh `workerIncarnationId` (UUID). Control Plane registration detects the new incarnation, terminates the prior incarnation, and invalidates the previous session token. Stale requests with the old session token receive `401 Unauthorized`.
- **Audit Logging**: Every token generation, authentication failure, and status transition is logged to `security_audit_events`.

### 3.3 Assignment-Bound Artifact Upload Token (`aut_...`)
- **Resolution of Multi-Artifact Support**: An execution routinely produces multiple evidence files (e.g. `trace.zip`, `step-2-error.png`, `console.log`). The artifact token is **not single-use**.
- **Definition**: A **narrowly scoped, assignment-bound upload credential** (`aut_<assignmentId:16>_<secret:32>`).
- **Binding**: Strictly bound to `(assignment_id, execution_id, worker_id, worker_incarnation_id, claim_generation)`.
- **Time Bounds**: Valid for the duration of the execution plus a **5-minute post-completion upload grace period**.
- **Multi-Upload & Idempotency**:
  - The worker can issue multiple `POST /artifacts` calls using the same assignment token for distinct filenames (`trace.zip`, `screenshot-1.png`).
  - If the same file is uploaded twice due to a retry, the Control Plane computes SHA-256; if identical, it acknowledges idempotently (`200 OK`) without duplicating storage.
  - Once the 5-minute grace period elapses, the token is permanently revoked.

---

## 4. Execution Payload & Sensitive Data Handling

### 4.1 Strict Payload Separation
The `ExecutionAssignmentPackage` must strictly separate ordinary test data from secrets:

| Data Classification | Examples | Transmission & Storage Policy |
| :--- | :--- | :--- |
| **Ordinary Test Inputs** | URLs, search terms, user display names | Transmitted in plaintext JSON within payload. Required for functional step execution. |
| **Sensitive Test Inputs** | Passwords, PINs, auth codes | Masked in telemetry. Sanitized to `""` or `********` in Web Recorder and logs. |
| **Secret References** | `${vault:db_pass}`, `${env:API_KEY}` | Never resolved in saved YAML files. Resolved by Control Plane at dispatch time. |
| **System Credentials** | DB passwords, JWT secrets, admin tokens | **NEVER included in payload under any circumstances**. Zero database access for workers. |

### 4.2 Sensitive Data Lifecycle on Remote Workers
1. **Least Privilege**: The Control Plane resolves only secrets explicitly referenced by the specific test case being executed.
2. **In-Memory Handling**: Resolved secret values are stored in ephemeral `char[]` arrays, never written to temporary files, and overwritten with zeros immediately after step execution.
3. **Log & Telemetry Masking**:
   - Web Recorder privacy masking (`type="password"`, `data-sensitive`) is enforced on both worker and backend.
   - All step input values in `StepExecutionResult` and error messages are sanitized against known secret patterns before streaming.
4. **Screenshot & Trace Protection**:
   - When Playwright captures DOM snapshots or videos, sensitive fields must have text replaced or masked via Playwright `mask` locator options.
   - Workers run in headless mode by default, eliminating local desktop display snooping.
5. **Disk Scrubbing**: Upon task completion or abnormal termination, the worker's local browser context directory (cookies, cache, temporary downloads) is recursively deleted and overwritten.

---

## 5. Layered Browser Network Security (SSRF Defense)

The platform implements a multi-layered defense model. **Validating only the initial navigation URL does NOT fully prevent SSRF**.

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                          Layered SSRF Defense Model                         │
├─────────────────────────────────────────────────────────────────────────────┤
│ 1. Application-Level URL Validation (NetworkSafetyValidator)                │
│    - Blocks non-http/https schemes (file://, gopher://, ftp://).           │
│    - Blocks initial DNS resolution to RFC 1918, IPv6 ULA, loopback.         │
├─────────────────────────────────────────────────────────────────────────────┤
│ 2. Playwright Route Interception (In-Browser Redirection & Subresources)   │
│    - page.route("**/*") intercepts all redirects and background fetches.    │
│    - Re-evaluates destination host/IP on every hop before allowing request. │
├─────────────────────────────────────────────────────────────────────────────┤
│ 3. DNS Rebinding Limitations & Defense                                      │
│    - Route interception operates at HTTP layer, not TCP socket layer.        │
│    - Mitigated by worker-level custom DNS resolution or forward proxy.      │
├─────────────────────────────────────────────────────────────────────────────┤
│ 4. Host-Level Network Egress Restrictions (Defense-in-Depth Boundary)       │
│    - iptables / nftables / cloud security groups on worker VM/container.    │
│    - Blocks all egress to 10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16,        │
│      169.254.169.254 (AWS/GCP metadata), and internal subnets.              │
│    - Permits outbound traffic ONLY to Control Plane (Port 443) and Web.     │
└─────────────────────────────────────────────────────────────────────────────┘
```

1. **`NetworkSafetyValidator`**: Validates initial URLs and resolves hostnames against prohibited CIDRs:
   - Loopback: `127.0.0.0/8`, `::1`
   - RFC 1918: `10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`
   - Link-Local: `169.254.0.0/16`, `fe80::/10`
   - Cloud Metadata Service: `169.254.169.254`, `fd00:ec2::254`
2. **Playwright Route Interception**: Even if the initial URL is public, an attacker could trigger an in-page redirect (`302 Found`) or fetch subresources from internal IPs. The worker attaches `page.route("**/*", route -> ...)` to inspect and reject redirects to prohibited IP ranges.
3. **DNS Rebinding Defense**: To prevent an attacker using short TTLs to switch a public domain to `127.0.0.1` after validation, worker host operating systems should use DNS pinning or forward proxy routing.
4. **Worker Host Egress Restrictions**: The authoritative security boundary is network-level egress filtering on the worker host, blocking internal subnet routing regardless of application bugs.

---

## 6. Worker Concurrency & Browser Capability Taxonomy

### 6.1 Concurrency Sizing & Capacity Accounting
Worker concurrency is **configurable with a conservative initial default of 2**, calculated based on available system resources:
$$\text{concurrency} = \min\left(\text{max\_configured}, \max\left(1, \left\lfloor\frac{\text{available\_ram\_mb}}{2048}\right\rfloor\right)\right)$$

Concurrency depends on:
1. **Available RAM**: Each active Playwright browser context typically consumes 500MB to 1.5GB of RAM depending on DOM complexity.
2. **CPU Performance**: Headless rendering of modern JavaScript apps requires substantial CPU during page load. Core count alone does not dictate concurrency.
3. **Browser Engine**: Firefox and WebKit often exhibit higher memory overhead than Chromium headless.
4. **OS Limits**: `LimitNOFILE=65536` must be set to prevent file descriptor exhaustion under concurrent browser sessions.

### 6.2 Browser Taxonomy & Playwright 1.48.0 Compatibility
OpenAutomate clearly distinguishes:
- **Browser Engine**: Core engine (`CHROMIUM`, `FIREFOX`, `WEBKIT`).
- **Browser Channel**: Specific browser distribution (`chromium`, `chrome`, `msedge`, `firefox`, `webkit`).
- **Browser Version**: The upstream release version (e.g. Chromium `130.0.6723.58`).
- **Playwright Revision**: The internal bundle revision pinned to Playwright Java 1.48.0 (Chromium `r1140`, Firefox `r1465`, WebKit `r2083`).
- **Installed Executable**: Absolute path on host filesystem.

#### Compatibility Matrix (Playwright 1.48.0)
| OS Platform | Chromium | Google Chrome | Microsoft Edge | Mozilla Firefox | WebKit |
| :--- | :---: | :---: | :---: | :---: | :---: |
| **AlmaLinux 10 / RHEL 9** | Supported | Supported | Supported | Supported | Supported (requires system libs) |
| **Ubuntu 22.04 / 24.04** | Supported | Supported | Supported | Supported | Supported |
| **Windows 10 / 11 / Server** | Supported | Supported | Supported | Supported | *Experimental* |
| **macOS (x86_64 / arm64)** | Supported | Supported | Supported | Supported | Supported |

---

## 7. Remote Worker Protocol REST API Specifications

Base URL: `https://egov-oam.pune.cdac.in/api/v1/grid`

### 7.1 Worker Registration
- **HTTP Method**: `POST`
- **Path**: `/api/v1/grid/workers/register`
- **Auth**: `Authorization: Bearer owk_boot_<bootstrapToken>`
- **Request Payload**:
```json
{
  "protocolVersion": "1.0.0",
  "workerId": "worker-alma10-01",
  "workerIncarnationId": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d",
  "hostname": "egov-oam.pune.cdac.in",
  "ipAddress": "127.0.0.1",
  "os": "LINUX",
  "osVersion": "AlmaLinux 10.0 (Seafoam)",
  "architecture": "x86_64",
  "cpuCores": 8,
  "memoryMb": 16384,
  "maxConcurrency": 2,
  "labels": ["linux", "cdac-internal", "headless-only"],
  "browsers": [
    {
      "browserEngine": "CHROMIUM",
      "browserChannel": "chromium",
      "browserVersion": "130.0.6723.58",
      "playwrightRevision": "chromium-1140",
      "supportsHeadless": true,
      "supportsHeaded": false,
      "executablePath": "/data/open-automate/worker/playwright-browsers/chromium-1140/chrome-linux/chrome"
    },
    {
      "browserEngine": "FIREFOX",
      "browserChannel": "firefox",
      "browserVersion": "131.0",
      "playwrightRevision": "firefox-1465",
      "supportsHeadless": true,
      "supportsHeaded": false,
      "executablePath": "/data/open-automate/worker/playwright-browsers/firefox-1465/firefox/firefox"
    }
  ]
}
```
- **Response**: `201 Created`
```json
{
  "protocolVersion": "1.0.0",
  "workerId": "worker-alma10-01",
  "workerIncarnationId": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d",
  "status": "ONLINE",
  "sessionToken": "owk_sess_8f9e0d1c2b3a_4e5f6a7b8c9d0e1f2a3b4c5d6e7f8a9b0c1d2e3f4a5",
  "heartbeatIntervalSeconds": 5,
  "pollTimeoutSeconds": 20
}
```

### 7.2 Worker Heartbeat
- **HTTP Method**: `POST`
- **Path**: `/api/v1/grid/workers/{workerId}/heartbeat`
- **Auth**: `Authorization: Bearer owk_sess_<sessionToken>`
- **Request Payload**:
```json
{
  "workerIncarnationId": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d",
  "activeConcurrency": 1,
  "availableMemoryMb": 12450,
  "cpuUsagePercent": 18.2
}
```
- **Response**: `200 OK`
```json
{
  "status": "ONLINE",
  "drainRequested": false,
  "activeAssignmentIds": ["asgn-99214b7e"]
}
```

### 7.3 Assignment Long-Polling (Decentralized Claiming)
- **HTTP Method**: `POST`
- **Path**: `/api/v1/grid/workers/{workerId}/assignments/poll`
- **Auth**: `Authorization: Bearer owk_sess_<sessionToken>`
- **Request Payload**:
```json
{
  "workerIncarnationId": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d",
  "availableCapacity": 1,
  "supportedEngines": ["CHROMIUM", "FIREFOX"],
  "timeoutSeconds": 20
}
```
- **Response (Task Available)**: `200 OK`
```json
{
  "hasAssignment": true,
  "assignment": {
    "assignmentId": "asgn-99214b7e",
    "executionId": "exec-4421b8c0",
    "suiteExecutionId": "sexec-1004a",
    "projectId": "proj-ecommerce",
    "claimGeneration": 1,
    "leaseExpiresAt": "2026-10-31T07:30:30Z",
    "artifactUploadToken": "aut_asgn99214b7e_4e5f6a7b8c9d0e1f2a3b4c5d6e7f8a9b",
    "executionConfiguration": {
      "browserEngine": "CHROMIUM",
      "browserChannel": "chromium",
      "headless": true,
      "timeoutMs": 30000,
      "slowMoMs": 0,
      "traceMode": "ON_FAILURE",
      "screenshotOnFailure": true,
      "screenshotBeforeStep": false,
      "screenshotAfterStep": false,
      "fullPageScreenshot": true
    },
    "testCase": {
      "id": "tc-login-success",
      "name": "Login Successful Verification",
      "steps": [
        {
          "id": "step-1",
          "name": "Navigate to Home",
          "action": "OPEN_URL",
          "targetUrl": "https://example.com/login"
        },
        {
          "id": "step-2",
          "name": "Enter Username",
          "action": "SET_TEXT",
          "targetObjectId": "obj-username-input",
          "inputText": "standard_user"
        }
      ]
    },
    "testObjects": {
      "obj-username-input": {
        "id": "obj-username-input",
        "name": "Username Field",
        "locators": [
          {"strategy": "CSS", "value": "#user-name", "priority": 1},
          {"strategy": "XPATH", "value": "//input[@id='user-name']", "priority": 2}
        ]
      }
    },
    "iterationVariables": {
      "user": "standard_user"
    }
  }
}
```
- **Response (No Work Available within 20s)**: `200 OK`
```json
{
  "hasAssignment": false,
  "retryAfterSeconds": 2
}
```

### 7.4 Assignment Acknowledgment
- **HTTP Method**: `POST`
- **Path**: `/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/ack`
- **Auth**: `Authorization: Bearer owk_sess_<sessionToken>`
- **Request Payload**:
```json
{
  "workerIncarnationId": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d",
  "executionId": "exec-4421b8c0",
  "claimGeneration": 1
}
```
- **Response**: `200 OK`
```json
{
  "acknowledged": true,
  "status": "RUNNING"
}
```

### 7.5 Assignment Progress & Step Telemetry
- **HTTP Method**: `POST`
- **Path**: `/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/progress`
- **Auth**: `Authorization: Bearer owk_sess_<sessionToken>`
- **Request Payload**:
```json
{
  "workerIncarnationId": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d",
  "executionId": "exec-4421b8c0",
  "claimGeneration": 1,
  "stepIndex": 1,
  "stepName": "Navigate to Home",
  "status": "PASSED",
  "durationMs": 420,
  "locatorUsed": null,
  "errorMessage": null
}
```
- **Response (Success)**: `200 OK` (`{"accepted": true, "cancellationRequested": false}`)
- **Response (Fenced)**: `409 Conflict` (`{"error": "STALE_WORKER_FENCED", "message": "Claim generation 1 superseded."}`)

### 7.6 Assignment Task Lease Renewal (Heartbeat)
- **HTTP Method**: `POST`
- **Path**: `/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/heartbeat`
- **Auth**: `Authorization: Bearer owk_sess_<sessionToken>`
- **Request Payload**:
```json
{
  "workerIncarnationId": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d",
  "executionId": "exec-4421b8c0",
  "claimGeneration": 1
}
```
- **Response**: `200 OK` (`{"renewed": true, "newLeaseExpiresAt": "2026-10-31T07:31:00Z", "cancellationRequested": false}`)

### 7.7 Artifact Multipart Streaming Upload (Multi-Upload Support)
- **HTTP Method**: `POST`
- **Path**: `/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts`
- **Auth**: `Authorization: Bearer aut_<artifactUploadToken>`
- **Headers**: `Content-Type: multipart/form-data`
- **Form Fields**:
  - `file`: Binary file stream (`trace.zip`, `step_1_error.png`)
  - `artifactType`: `TRACE` or `SCREENSHOT`
  - `filename`: `trace.zip`
  - `stepIndex`: Optional integer
  - `sha256`: Optional client-computed hash
- **Response**: `201 Created`
```json
{
  "artifactId": "art-10293847",
  "storageKey": "projects/proj-ecommerce/executions/exec-4421b8c0/traces/trace.zip",
  "fileSizeBytes": 1420950,
  "sha256Hash": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
}
```

### 7.8 Assignment Completion & Final Result Submission
- **HTTP Method**: `POST`
- **Path**: `/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/complete`
- **Auth**: `Authorization: Bearer owk_sess_<sessionToken>`
- **Request Payload**:
```json
{
  "workerIncarnationId": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d",
  "executionId": "exec-4421b8c0",
  "claimGeneration": 1,
  "status": "PASSED",
  "startTime": "2026-10-31T07:29:45Z",
  "endTime": "2026-10-31T07:30:15Z",
  "durationMs": 30000,
  "stepResults": [
    {
      "stepId": "step-1",
      "stepIndex": 1,
      "name": "Navigate to Home",
      "action": "OPEN_URL",
      "status": "PASSED",
      "durationMs": 420
    },
    {
      "stepId": "step-2",
      "stepIndex": 2,
      "name": "Enter Username",
      "action": "SET_TEXT",
      "status": "PASSED",
      "durationMs": 150
    }
  ]
}
```
- **Response**: `200 OK` (`{"finalized": true, "executionId": "exec-4421b8c0", "status": "PASSED"}`)

### 7.9 Worker Graceful Deregistration
- **HTTP Method**: `POST`
- **Path**: `/api/v1/grid/workers/{workerId}/deregister`
- **Auth**: `Authorization: Bearer owk_sess_<sessionToken>`
- **Response**: `200 OK` (`{"deregistered": true, "workerId": "worker-alma10-01"}`)

---

## 8. Protocol Versioning & Upgrade Compatibility

1. **Protocol Versioning**: All registration and assignment packages carry `protocolVersion: "1.0.0"`. Semantic versioning rules apply (`major.minor.patch`).
2. **Older Worker Compatibility**: The Control Plane maintains backward compatibility for minor version differences. If a breaking major version mismatch occurs, registration responds `426 Upgrade Required` with the minimum supported protocol version.
3. **Zero-Downtime Worker Draining**:
   - Administrator issues `POST /api/v1/admin/grid/workers/{workerId}/drain`.
   - Control Plane updates worker status to `DRAINING`.
   - Worker continues executing active assignments until finished.
   - Long-polling returns `hasAssignment: false` with drain indication.
   - Worker exits cleanly, allowing systemd or container orchestration to restart with an updated version.
4. **Control Plane Rolling Upgrades**:
   - The PostgreSQL V13 schema is additive and backward-compatible.
   - Workers handle temporary Control Plane unavailability during rolling updates via exponential reconnection backoff (5s, 10s, 20s up to 60s) without terminating active browser sessions.
