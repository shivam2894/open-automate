# Milestone 11 — Distributed Execution Grid & Remote Browser Runners
## Target Architecture Specification & System Design (Reconciled)

**Document Status**: Authoritative Architecture Specification (Reconciled)  
**Milestone**: 11 (Distributed Execution Grid & Remote Browser Runners)  
**Date**: October 31, 2026  
**Author**: Principal Systems Architect, Senior Distributed Systems Engineer & Verification Lead  

---

## 1. Architectural Philosophy & Core Decisions

Milestone 11 transitions OpenAutomate from an application server running local browser processes into a **distributed execution grid** capable of executing automated tests across independent, horizontal, and heterogeneous browser execution workers.

### 1.1 Invariant Architecture Decisions

1. **Modular Monolith Control Plane (`ROOT.war`)**:
   - The existing Spring Boot 3 backend application remains the single, authoritative **Control Plane**.
   - It retains exclusive authority over authentication, project RBAC, Git-backed workspace definitions, test authoring, execution queueing, assignment ownership, execution history, and artifact persistence.
   - **No microservices split**: OpenAutomate is NOT split into fragmented microservices. It continues to deploy cleanly as `ROOT.war` on Apache Tomcat 10 on internal port 8080.
2. **Independent Standalone Worker Runtime (`openautomate-worker.jar`)**:
   - The execution worker is a separately deployable, lightweight Java 17 daemon (`openautomate-worker.jar`).
   - It runs as an independent operating-system process under `systemd` (user `openautomate-worker`).
   - It is **never packaged inside `ROOT.war`** and does **not run inside Apache Tomcat**.
   - Workers execute Playwright browser automation, capture screenshots and traces, and stream results back to the Control Plane.
3. **Zero Direct Database Access for Workers (Strict Least Privilege)**:
   - Remote workers **never connect to PostgreSQL**. Workers receive zero database credentials or JDBC connection strings.
   - All worker communication traverses outbound, TLS-secured HTTPS APIs (`https://egov-oam.pune.cdac.in/api/v1/grid/...`).
   - Even if a worker VM or container is compromised, the attacker obtains zero database credentials and cannot access other projects or system tables.
4. **Shared Headless Execution Core (`execution-core`)**:
   - Common browser execution logic is extracted into a shared library module (`execution-core`) containing `StepExecutor`, `PlaywrightLocatorResolver`, `NetworkSafetyValidator`, and execution DTO models.
   - `StepExecutor` depends strictly on an in-memory `ObjectResolver` interface, completely free of backend filesystem and database dependencies.
   - Zero duplication of Playwright interaction logic between backend and worker.
5. **Worker-Pull Long-Polling Dispatch**:
   - Workers initiate all connections outbound to the Control Plane. The Control Plane never makes inbound network calls to workers.
   - Workers do not require open inbound ports or public IP addresses. Worker IP addresses recorded in the registry are administrative telemetry, not routing prerequisites.
6. **Decoupled Worker Identity & Lifecycle**:
   - Workers are registered in a dedicated registry table (`execution_workers`), maintaining an independent identity from backend cluster nodes (`cluster_nodes`).
7. **Single Authoritative Ownership & Fencing Invariant**:
   - Task ownership is anchored in PostgreSQL `executions` via `(id, claim_generation, claim_expires_at)`. Every progress update, heartbeat, artifact upload, and completion evaluates `WHERE claim_generation = :expectedGeneration`. Stale or zombie workers from partitioned networks are unconditionally fenced with `409 Conflict`.

---

## 2. Production Topology & Deployment Architecture

### 2.1 Initial Single-VM Production Topology (AlmaLinux 10 Host)

On the authoritative production deployment—an office-provided **AlmaLinux 10 VM** with domain `egov-oam.pune.cdac.in`—the Control Plane and the first execution worker run on the same virtual machine as **distinct, isolated operating-system processes**:

```text
                              USER / BROWSER
                                    |
                                    | HTTPS (Port 443)
                                    v
                        https://egov-oam.pune.cdac.in
                                    |
                              ┌───────────┐
                              │   NGINX   │ (Terminates TLS, Port 443)
                              └───┬───┬───┘
                                  │   │
                     Static UI    │   │ Reverse Proxy: /api/*, /trace-viewer/*
                  (/, /assets)    │   │ (HTTP 1.1, Timeout: 120s, Upload: 100M)
                                  ▼   ▼
                  ┌────────────────────────────────────────┐
                  │    AlmaLinux 10 Single Server Host     │
                  │                                        │
                  │  ┌──────────────────────────────────┐  │
                  │  │  Apache Tomcat 10 (:8080)        │  │
                  │  │  - User: tomcat                  │  │
                  │  │  - ROOT.war (Spring Boot 3)      │  │
                  │  │  - CONTROL PLANE MODULAR MONOLITH│  │
                  │  └──────────────────┬───────────────┘  │
                  │                     │                  │
                  │       JDBC          │ Filesystem I/O   │
                  │  (127.0.0.1:5432)   │                  │
                  │                     ▼                  │
                  │  ┌──────────────┐  ┌────────────────┐  │
                  │  │  PostgreSQL  │  │ Storage Root   │  │
                  │  │   Port 5432  │  │ /data/open-auto│  │
                  │  │ (localhost)  │  │ (workspaces,   │  │
                  │  └──────────────┘  │  artifacts)    │  │
                  │                    └────────────────┘  │
                  │                             ▲          │
                  │  ┌──────────────────────┐   │          │
                  │  │ openautomate-worker  │   │          │
                  │  │  (Standalone JAR)    │   │          │
                  │  │ - User: openautomate-│   │          │
                  │  │         worker       │   │          │
                  │  │ - Separate systemd   │   │          │
                  │  │ - Playwright Engine  │   │          │
                  │  │ - Chromium / Firefox │   │          │
                  │  └──────────┬───────────┘   │          │
                  │             │               │          │
                  └─────────────┼───────────────┼──────────┘
                                │               │
                                │ Outbound HTTPS│ Upload Artifacts
                                │ via Nginx     │ via HTTPS API
                                ▼               │
                     https://egov-oam.pune.cdac.in
```

### 2.2 Future Multi-VM Grid Topology

To scale browser capacity horizontally, additional worker VMs (Linux or Windows) connect to the Control Plane over the same public HTTPS entry point without modifying `ROOT.war` or configuring inbound firewall routes:

```text
                        NGINX / CONTROL PLANE CLUSTER
                        https://egov-oam.pune.cdac.in
                                      │
                                      │ HTTPS Worker API (Outbound Only)
                                      │
             ┌────────────────────────┼────────────────────────┐
             │                        │                        │
             ▼                        ▼                        ▼
    ┌──────────────────┐     ┌──────────────────┐     ┌──────────────────┐
    │  Worker VM 1     │     │  Worker VM 2     │     │  Worker VM 3     │
    │  AlmaLinux 10    │     │  Ubuntu 24.04    │     │  Windows Server  │
    │  Worker JAR      │     │  Worker JAR      │     │  Worker JAR      │
    │  Chromium        │     │  Firefox         │     │  Microsoft Edge  │
    │  Google Chrome   │     │  Chromium        │     │  Google Chrome   │
    └──────────────────┘     └──────────────────┘     └──────────────────┘
```

**Key Multi-VM Invariants**:
- Worker VMs require **no Tomcat, no PostgreSQL, and no frontend static files**.
- They require only JRE 17, `openautomate-worker.jar`, browser dependencies, and outbound network access to `https://egov-oam.pune.cdac.in`.
- Docker containers are supported as a deployment option, not a mandatory prerequisite.

---

## 3. Control Plane URL & Worker Discovery Architecture

### 3.1 Control Plane URL Binding
Workers receive the Control Plane entry point via standard Spring Boot configuration properties and environment variables:

```properties
# Worker Configuration File (/etc/openautomate/worker/worker.properties)
openautomate.worker.control-plane-url=https://egov-oam.pune.cdac.in
openautomate.worker.id=worker-almalinux-01
openautomate.worker.max-concurrency=2
```

Equivalent Environment Variable:
```bash
OPENAUTOMATE_WORKER_CONTROL_PLANE_URL=https://egov-oam.pune.cdac.in
OPENAUTOMATE_WORKER_ID=worker-almalinux-01
OPENAUTOMATE_WORKER_MAX_CONCURRENCY=2
```

- **Zero Hardcoded Domains**: Java code references `@Value("${openautomate.worker.control-plane-url}")`.
- **Same-VM and Remote-VM Symmetry**: Both same-VM workers and remote worker VMs point to `https://egov-oam.pune.cdac.in`.

### 3.2 Dynamic Worker Discovery & Worker-Pull Dispatch
1. **Dynamic Registration**:
   - The Control Plane does not maintain a static list of worker IP addresses.
   - When a worker process starts, it generates a unique runtime `workerIncarnationId` (UUID) and sends an authenticated registration request to `POST /api/v1/grid/workers/register`.
   - The Control Plane records the worker in `execution_workers` and `execution_worker_capabilities`.
2. **Worker-Pull Long-Polling**:
   - Workers query the Control Plane for work by long-polling `POST /api/v1/grid/workers/{workerId}/assignments/poll`.
   - If no tasks are available, the Control Plane holds the connection open for up to 20 seconds.
   - Workers re-poll immediately upon receiving work or after the long-poll timeout expires.
3. **Decentralized Queue Claiming (`SKIP LOCKED`)**:
   - Any backend node in the Control Plane cluster can handle a worker's poll request.
   - When a poll request arrives, the node queries PostgreSQL:
     ```sql
     SELECT queue_id, execution_id, payload 
     FROM execution_dispatch_queue 
     WHERE status = 'QUEUED' 
       AND next_visible_at <= clock_timestamp()
       AND required_browser_engine = ANY(:workerSupportedEngines)
     ORDER BY priority ASC, next_visible_at ASC 
     LIMIT 1 
     FOR UPDATE SKIP LOCKED;
     ```
   - PostgreSQL's row-level lock `FOR UPDATE SKIP LOCKED` guarantees that concurrent worker polls across multiple backend nodes claim distinct tasks atomically with zero lock contention or duplicate assignments.
4. **Role of Clustered Leader Election**:
   - In Milestone 10, `ClusterSchedulerLeaderService` established leader election via PostgreSQL advisory lock `0x0300000000000000L`.
   - **Crucial Architectural Resolution**: The leader node is **NOT a bottleneck for worker assignment polling**. Worker polling and task claiming are fully distributed across all backend instances via `SKIP LOCKED`.
   - The elected leader node is responsible solely for:
     1. The periodic background lease recovery sweeper (`ExecutionRecoveryService`).
     2. Worker liveness monitoring (marking workers `OFFLINE` after 15s without heartbeats).
     3. Scheduled suite recurring triggers and startup misfire reconciliation (`SuiteSchedulerManager`).

---

## 4. Assignment Ownership, Leases & Fencing Invariants

### 4.1 Single Authoritative Ownership Record
The `executions` table is the single authoritative source of truth for task ownership, lease expiration, and generation fencing:

```
+----------------------------------------------------------------------------------------------------+
|                         Authoritative Execution Ownership Invariant                                |
+----------------------------------------------------------------------------------------------------+
|                                                                                                    |
|  PostgreSQL Table: executions                                                                      |
|  ----------------------------                                                                      |
|  - id:                       "exec-4421b8c0"         (Unique Execution Identifier)                 |
|  - status:                   "RUNNING"               (Lifecycle Status)                            |
|  - claimed_by_worker:        "worker-almalinux-01:9b1deb4d..." (Authoritative Current Worker)      |
|  - claim_generation:         1                       (Monotonic Fencing Token)                     |
|  - claim_expires_at:         "2026-10-31 07:30:15Z"  (Server-Side clock_timestamp() Lease)         |
|  - last_heartbeat_at:        "2026-10-31 07:29:45Z"  (Liveness Verification)                       |
|                                                                                                    |
+----------------------------------------------------------------------------------------------------+
```

Supporting Ledger Tables:
- `execution_dispatch_queue`: Buffers pending tasks (`status = 'QUEUED'`). Unique on `execution_id`. Tracks attempt count and exponential retry backoff.
- `execution_worker_assignments`: Immutable historical attempt ledger. Each claim attempt records a discrete row with its own `assignment_id` and `claim_generation`.

### 4.2 Monotonic `clock_timestamp()` & Atomic Generation Fencing
1. **Server-Side Monotonic Leases**:
   - All lease durations (default: 30 seconds) are computed exclusively on the PostgreSQL server using `clock_timestamp()`. Worker client system clocks are completely untrusted.
2. **Atomic Fencing Predicates**:
   - Every mutating request from a worker (step progress, heartbeat, artifact upload, completion, failure) executes an atomic update guarded by the `claim_generation` token:
     ```sql
     UPDATE executions 
     SET last_heartbeat_at = clock_timestamp(),
         claim_expires_at = clock_timestamp() + INTERVAL '30 seconds'
     WHERE id = :executionId 
       AND claim_generation = :expectedGeneration 
       AND status IN ('RUNNING', 'CANCEL_PENDING')
       AND (claim_expires_at IS NULL OR claim_expires_at >= clock_timestamp());
     ```
   - If a lagging or partitioned worker attempts an update after the Control Plane recovery sweeper has reclaimed the execution (incrementing `claim_generation` from 1 to 2), the SQL update matches **0 rows**.
   - The Control Plane rolls back the transaction, rejects the write, and returns `409 Conflict (StaleWorkerFencedException)`, instructing the worker to abort its browser session immediately.

---

## 5. Security Architecture, Authentication & Secret Handling

### 5.1 Worker Authentication Lifecycle
1. **Bootstrap Provisioning**: Administrators generate a registration bootstrap token (`owk_boot_...`) via the Admin API or secure environment variable. It is stored as a SHA-256 hash in PostgreSQL and authorises registration only.
2. **Session Token Issuance**: Upon successful registration, the worker receives a dynamic session token (`owk_sess_...`) cryptographically bound to `(workerId, workerIncarnationId)`.
3. **Stateless Authentication**: Validated by the Control Plane's `ApiTokenAuthenticationFilter` with role `ROLE_GRID_WORKER`.
4. **Revocation & Invalidation**: Setting a worker to `DRAINING` allows current tasks to complete while blocking new polls. If a worker process restarts with a new incarnation UUID, its prior session token is immediately invalidated with `401 Unauthorized`.
5. **Assignment-Bound Artifact Upload Tokens (`aut_...`)**:
   - The assignment package includes a scoped, time-bounded `artifactUploadToken` (`aut_<assignmentId>_<secret>`).
   - Bound strictly to `(assignment_id, execution_id, worker_id, worker_incarnation_id, claim_generation)`.
   - Valid for the duration of the execution plus a **5-minute post-completion upload grace period**.
   - Supports multiple idempotent uploads (traces, screenshots, logs) for that specific assignment only.

### 5.2 Execution Payload & Secret Handling
- **Zero Plaintext Secrets in Queue**: Passwords and sensitive test credentials referenced in test steps are never stored in plaintext within `execution_dispatch_queue.payload`.
- **System Credentials Excluded**: Workers never receive database credentials, master keys, or administrative tokens.
- **Log Masking**: Privacy masking is enforced on both worker and backend; sensitive fields (`type="password"`, `data-sensitive`) are sanitized to `""` or `********`.
- **Ephemeral In-Memory Handling**: Resolved secret values are held in ephemeral character arrays and cleared from memory immediately after step execution.
- **Layered Browser Network Security**:
  - `NetworkSafetyValidator` checks all navigation URLs prior to navigation.
  - Workers use Playwright route interception (`page.route()`) to block requests to link-local and cloud metadata IPs (`169.254.169.254`, `::1`).
  - Worker host firewalls restrict outbound connections to the target application under test and the Control Plane domain.

---

## 6. Architecture Diagrams (Mermaid)

### 6.1 Target Distributed Grid Architecture

```mermaid
flowchart TD
    subgraph ClientTier ["Client Tier"]
        BrowserUI["React Web Application<br/>(https://egov-oam.pune.cdac.in)"]
    end

    subgraph ServerHost ["AlmaLinux 10 Production Host (egov-oam.pune.cdac.in)"]
        subgraph NginxProxy ["Nginx Web Server (:443 / :80)"]
            NginxStatic["React Static Host (/var/www/openautomate/frontend)"]
            NginxProxyPass["Reverse Proxy (/api/*, /trace-viewer/*)<br/>Timeouts: 120s | Upload: 100M"]
        end

        subgraph TomcatAppServer ["Apache Tomcat 10 (:8080 - Loopback Only)"]
            ROOTWAR["ROOT.war (Spring Boot 3 Modular Monolith)<br/>Control Plane Services & REST APIs"]
            SecurityAuth["ProjectSecurityService & WorkerAuthFilter"]
            QueueEngine["Distributed Queue Engine (SKIP LOCKED)"]
            LeaderSweeper["ExecutionRecoveryService (Leader Sweeper)"]
        end

        subgraph LocalWorkerProc ["Separate OS Process (systemd)"]
            LocalWorker["openautomate-worker.jar<br/>(User: openautomate-worker)"]
            PWLocal["Playwright Engine"]
            BrowsersLocal["Chromium / Firefox Binaries"]
        end

        subgraph LocalStorage ["Storage & Database"]
            Postgres[("PostgreSQL 18.3<br/>Port 5432 (Localhost)")]
            DataRoot["/data/open-automate/<br/>(workspaces, artifacts, logs)"]
        end
    end

    subgraph RemoteWorkerVMs ["Future Remote Worker Fleet"]
        subgraph WorkerVM2 ["Remote Worker VM 2 (Linux)"]
            W2["openautomate-worker.jar"]
            PW2["Playwright (Chromium/Firefox)"]
        end
        subgraph WorkerVM3 ["Remote Worker VM 3 (Windows)"]
            W3["openautomate-worker.jar"]
            PW3["Playwright (Edge/Chrome)"]
        end
    end

    BrowserUI -->|HTTPS:443| NginxStatic
    BrowserUI -->|HTTPS:443 /api/*| NginxProxyPass
    NginxProxyPass -->|HTTP:8080| ROOTWAR

    ROOTWAR --> SecurityAuth
    SecurityAuth --> QueueEngine
    QueueEngine <--> Postgres
    LeaderSweeper <--> Postgres
    ROOTWAR --> DataRoot

    %% Local Worker connects via public HTTPS domain
    LocalWorker -->|Outbound HTTPS /api/v1/grid/*| NginxProxyPass
    LocalWorker --> PWLocal
    PWLocal --> BrowsersLocal

    %% Remote Workers connect via public HTTPS domain
    W2 -->|Outbound HTTPS /api/v1/grid/*| NginxProxyPass
    W2 --> PW2
    W3 -->|Outbound HTTPS /api/v1/grid/*| NginxProxyPass
    W3 --> PW3
```

---

### 6.2 Remote Execution Lifecycle Sequence

```mermaid
sequenceDiagram
    autonumber
    actor User as User / CI Pipeline
    participant Nginx as Nginx (:443)
    participant CP as Control Plane (Tomcat :8080)
    participant DB as PostgreSQL 18.3
    participant Worker as Worker Daemon (openautomate-worker)
    participant Browser as Playwright Browser Process

    Note over Worker,CP: Worker establishes long-poll via HTTPS
    Worker->>Nginx: POST /api/v1/grid/workers/{id}/assignments/poll
    Nginx->>CP: Proxy pass to Tomcat :8080 (Timeout: 120s)
    CP->>DB: SELECT ... FROM execution_dispatch_queue FOR UPDATE SKIP LOCKED
    DB-->>CP: Queued Task Available
    CP->>DB: UPDATE executions SET status='RUNNING', claim_generation=claim_generation+1, claim_expires_at=clock_timestamp()+30s
    CP->>DB: INSERT INTO execution_worker_assignments
    CP-->>Worker: 200 OK (ExecutionAssignmentPackage JSON + aut_...)

    Worker->>Browser: Launch Browser (engine=CHROMIUM, headless=true)
    Browser-->>Worker: Context & Page Initialized

    Worker->>Nginx: POST /grid/workers/{id}/assignments/{asgnId}/ack (status='RUNNING')
    Nginx->>CP: Proxy pass
    CP->>DB: UPDATE execution_dispatch_queue SET status='ASSIGNED'

    loop Step Execution & Heartbeats
        Worker->>Browser: Execute Step (OPEN_URL, CLICK, SET_TEXT)
        Browser-->>Worker: Step Completed
        Worker->>Nginx: POST /assignments/{asgnId}/progress (stepResult)
        Nginx->>CP: Proxy pass
        CP->>DB: UPDATE executions SET last_heartbeat=clock_timestamp() WHERE claim_generation=G
        CP->>DB: INSERT INTO step_execution_results
        Worker->>Nginx: POST /assignments/{asgnId}/heartbeat
        Nginx->>CP: Proxy pass
        CP->>DB: UPDATE executions SET claim_expires_at=clock_timestamp()+30s WHERE claim_generation=G
    end

    Note over Worker,Nginx: Artifact Streaming Upload (Multi-Upload Support)
    Worker->>Browser: Stop Tracing & Close Browser
    Browser-->>Worker: trace.zip and screenshot.png generated in worker temp dir
    Worker->>Nginx: POST /assignments/{asgnId}/artifacts (multipart trace.zip, token=aut_...)
    Nginx->>CP: Proxy pass (client_max_body_size 100M)
    CP->>CP: Stream to /data/open-automate/artifacts & compute SHA-256
    CP->>DB: INSERT INTO execution_artifacts
    Worker->>Nginx: POST /assignments/{asgnId}/artifacts (multipart screenshot.png, token=aut_...)
    Nginx->>CP: Proxy pass
    CP->>DB: INSERT INTO execution_artifacts

    Note over Worker,CP: Result Finalization
    Worker->>Nginx: POST /assignments/{asgnId}/complete (status='PASSED', stepResults)
    Nginx->>CP: Proxy pass
    CP->>DB: UPDATE executions SET status='PASSED' WHERE claim_generation=G
    DB-->>CP: 1 row updated
    CP->>DB: UPDATE execution_dispatch_queue SET status='COMPLETED'
    CP->>DB: UPDATE execution_worker_assignments SET status='COMPLETED'
    CP-->>Worker: 200 OK (Acknowledged)
    Worker->>Worker: Clean up temporary browser profile & temp files
```
