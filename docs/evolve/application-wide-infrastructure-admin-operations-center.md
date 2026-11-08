# OpenAutomate — Application-Wide Infrastructure Admin Operations Center
## Revision 3.4: Secure Administrative Operations, Controlled DLQ Governance & Durable Incident Remediation

> **Document Version**: 3.4.0 (Authoritative Master Specification)  
> **Status**: PROPOSED TECHNICAL DESIGN (PENDING EXECUTIVE APPROVAL)  
> **Subsystem**: OpenAutomate Platform Administration & Infrastructure Governance  
> **Target Audience**: Platform Administrators (`ROLE_DEV_ADMIN`, `ROLE_DEV_ADMIN`), DevOps Engineers  
> **Author**: OpenAutomate Core Architecture Group  
> **Date**: November 2026

---

## 1. Executive Summary & Mandatory Security Corrections

> [!CAUTION]
> **Absolute Prohibition of Indiscriminate Queue Purging**:
> OpenAutomate Revision 3.4 enforces a zero-tolerance policy against queue purging. No emergency purge endpoint or UI button exists. Purging dispatch or cancellation queues permanently breaks PostgreSQL transaction consistency and leaves execution rows orphaned in non-terminal states. Dead-letter messages in `openautomate.dlq` may only be processed via individual, audited archival or outbox-driven replay.


Revision 3.4 corrects critical security and operational deficiencies identified in Revision 3.1:

1. **Docker Socket Security Invariant**:
   - In Revision 3.1, mounting `/var/run/docker.sock` into the Control Plane was considered for worker restarts. This represented a severe container escape and host compromise risk.
   - **Revision 3.4 Correction**: The Control Plane container (`openautomate-control-plane`) **NEVER** mounts `/var/run/docker.sock`. Worker lifecycle actions (restart, drain) are executed exclusively through a dedicated, locked-down **Host Operations Agent** communicating over an internal authenticated unix socket or loopback HTTP interface with an explicit container allowlist.
2. **Prohibition of Indiscriminate Queue Purging**:
   - Revision 3.1 contained contradictory references to an "Emergency Queue Purge".
   - **Revision 3.4 Correction**: General one-click queue purging is **strictly prohibited**. The Admin UI will **never** allow purging of execution dispatch queues (`openautomate.dispatch.*`), cancellation queues, or scheduler queues, which would leave PostgreSQL execution records permanently orphaned in `QUEUED` state. Dead-letter messages in `openautomate.dlq` may only be processed via controlled archival, fenced replay, or audited discard.
3. **Dedicated Controlled DLQ Consumer Service**:
   - In Revision 3.1, the RabbitMQ Management API `get` endpoint was incorrectly assumed to support message retrieval by specific message ID.
   - **Revision 3.4 Correction**: A dedicated background DLQ Consumer Service in the Control Plane consumes sequentially from `openautomate.dlq` on demand, streaming payloads to persistent storage, encrypting sensitive fields with AES-256-GCM, and generating random UUID archive paths to eliminate path traversal risks.
4. **Separation of Alertmanager from Durable Incident Management**:
   - Alertmanager handles ephemeral alert grouping, routing, inhibition, and silencing.
   - OpenAutomate owns durable incident records, acknowledgment, administrative assignment, and post-mortem audit trails in PostgreSQL `infrastructure_incidents`. An Alertmanager silence is **never** treated as an administrative incident acknowledgment.
5. **Safe Storage Management**:
   - Automatic silent artifact deletion on disk pressure is completely removed. Disk alerts trigger an administrative workflow with impact previews and explicit user authorization.

```mermaid
flowchart TD
    subgraph BrowserClient["Admin Web Console"]
        UI["Admin Operations Center\n(/admin/operations)"]
        MODAL_DLQ["DLQ Inspector & Replay Modal"]
        MODAL_INC["Incident Lifecycle Drawer"]
        MODAL_WORKER["Worker Drain & Restart Modal"]
    end

    subgraph ControlPlane["Control Plane (openautomate-backend.jar)"]
        RBAC["Spring Security Gate\n(@PreAuthorize('hasRole(ADMIN)'))"]
        OPS_SVC["AdminOperationsService"]
        DLQ_SVC["ControlledDlqConsumerService"]
        INC_SVC["IncidentManagementService"]
        AUDIT["AuditLogService"]
    end

    subgraph HostAgent["Restricted Host Operations Agent"]
        AGENT["openautomate-host-ops-agent\n(Unix Domain Socket / Internal Only)\nAllowlist: openautomate-worker-* ONLY"]
    end

    subgraph InfrastructureServices["Infrastructure Services & Storage"]
        RMQ["RabbitMQ Broker (Port 5672 / 15672)"]
        RDS["Redis 7.2 (Port 6379)"]
        PG["PostgreSQL 18 (System of Record)"]
        STORAGE["Encrypted Storage (/artifacts/dlq/)"]
    end

    UI --> RBAC --> OPS_SVC
    OPS_SVC --> INC_SVC --> PG
    OPS_SVC --> AUDIT --> PG

    MODAL_WORKER --> OPS_SVC --> AGENT
    AGENT -- "POST /containers/{id}/restart\n(Worker Allowlist Enforced)" --> DOCKER_DAEMON["Host Docker Daemon"]

    MODAL_DLQ --> DLQ_SVC
    DLQ_SVC -- "Sequential AMQP Consume" --> RMQ
    DLQ_SVC -- "AES-256-GCM Encrypted File" --> STORAGE
    DLQ_SVC -- "INSERT dlq_archive_records" --> PG

    ALERT_MGR["Alertmanager (:9093)"] -- "Webhook POST /api/v1/internal/alerts" --> INC_SVC
```

---

## 2. Docker Socket Security & Host Operations Agent

### 2.1 The Container Escape Hazard
Mounting `/var/run/docker.sock` into an application container allows any process with file access to issue raw Docker API calls, mount arbitrary host directories (e.g. `/etc`, `/root`), spawn privileged containers, and execute root-level commands on the host OS.

### 2.2 Host Operations Agent Specification
To provide safe, least-privilege container lifecycle controls without exposing the Docker daemon:
1. **Architecture**: A minimal, standalone Go binary (`openautomate-host-ops-agent`) runs directly on the AlmaLinux host as a `systemd` service.
2. **Access Boundary**:
   - The agent communicates with the Control Plane over an internal Unix domain socket (`/run/openautomate/ops.sock`) or a loopback interface (`127.0.0.1:9095`) accessible only by the Control Plane process.
   - Every request requires a cryptographically strong preshared HMAC secret token (`X-OpenAutomate-Host-Token`).
3. **Strict Container Allowlist**:
   The agent exposes only three fixed REST operations:
   - `GET /api/v1/containers/status`: Returns container CPU, memory, and uptime for OpenAutomate containers.
   - `POST /api/v1/containers/worker/{workerName}/drain`: Signals the worker to reject new task assignments.
   - `POST /api/v1/containers/worker/{workerName}/restart`: Gracefully restarts the container after a 30-second drain period.
4. **Enforced Constraints**:
   - The agent strictly validates the requested container name against the regex: `^openautomate-worker-(chromium|firefox|webkit)-\d{2}$`.
   - Any attempt to restart `openautomate-postgres`, `openautomate-rabbitmq`, or any host container is rejected with `403 Forbidden`.
   - The agent does **NOT** expose arbitrary command execution, volume mounting, or container creation endpoints.

---

## 3. Dedicated Controlled Dead-Letter Queue (DLQ) Governance

### 3.1 Dedicated DLQ Consumer Service
Because the RabbitMQ Management HTTP API does not allow selecting messages by ID, inspection and archival of messages in `openautomate.dlq` is managed by an authenticated **Controlled DLQ Consumer Service**:

```mermaid
sequenceDiagram
    autonumber
    actor Admin as System Administrator
    participant UI as Admin Operations Center
    participant CP as Controlled DLQ Consumer Service
    participant RMQ as RabbitMQ (openautomate.dlq)
    participant Disk as Persistent Storage (/artifacts/dlq/)
    participant DB as PostgreSQL (dlq_archive_records)
    participant Outbox as PostgreSQL (transactional_outbox)

    Admin->>UI: Request DLQ Inspection
    UI->>CP: GET /api/v1/admin/operations/dlq/messages (limit=20)
    CP->>RMQ: BasicGet(openautomate.dlq, autoAck=false)
    RMQ-->>CP: Return up to 20 message envelopes
    Note over CP: Mask sensitive parameters (passwords, tokens)<br/>Hold unacked in memory buffer
    CP-->>UI: Return sanitized message list

    Admin->>UI: Click "Archive Message" (archiveId)
    UI->>CP: POST /api/v1/admin/operations/dlq/{archiveId}/archive
    
    rect rgb(30, 45, 30)
        Note over CP,Disk: Step 1: Encrypted Disk Streaming
        CP->>CP: Generate random UUID archive_id
        CP->>CP: Encrypt payload with AES-256-GCM (Master DEK)
        CP->>Disk: Stream to /artifacts/dlq/2026-11/{archive_id}.enc
        CP->>CP: Calculate SHA-256 digest of ciphertext
        
        Note over CP,DB: Step 2: Durable Database Commit
        CP->>DB: INSERT INTO dlq_archive_records (...)
        
        Note over CP,RMQ: Step 3: Broker Acknowledgment
        CP->>RMQ: BasicAck(deliveryTag)
    end
    CP-->>UI: 200 OK (Archived, SHA-256 Verified, Removed from DLQ)

    Admin->>UI: Click "Replay Message" (After Worker Patch)
    UI->>CP: POST /api/v1/admin/operations/dlq/archived/{archiveId}/replay
    CP->>DB: Validate execution generation is active & not cancelled
    CP->>Outbox: INSERT INTO transactional_outbox (aggregate_type='EXECUTION', status='PENDING')
    CP->>DB: UPDATE dlq_archive_records SET status='REPLAYED'
    CP->>DB: INSERT INTO audit_logs (action='DLQ_MESSAGE_REPLAYED')
    CP-->>UI: 200 OK (Replay Scheduled via Outbox)
```

### 3.2 Failure & Crash Matrix for DLQ Archival

| Crash Point | Immediate Failure Mode | State in RabbitMQ | State in Storage / DB | Automatic Recovery Behavior |
| :--- | :--- | :--- | :--- | :--- |
| **Crash during File Write** | Disk full or I/O timeout. | Message remains UNACKED in RabbitMQ. | Temporary `.tmp` file abandoned. DB untouched. | Channel closes on crash; RabbitMQ returns message to head of DLQ. Temp file cleaned by sweeper. |
| **Crash after File Write, before DB Commit** | Process killed before SQL execution. | Message remains UNACKED in RabbitMQ. | Ciphertext file on disk; zero rows in PostgreSQL. | On recovery, message is re-consumed; new archive UUID generated. Orphaned disk file cleaned by periodic integrity audit. |
| **Crash after DB Commit, before AMQP Ack** | DB committed; RabbitMQ channel drops. | Message remains in RabbitMQ (requeued on disconnect). | Record marked `ARCHIVED` in `dlq_archive_records`. | On next DLQ read, service checks `uk_dlq_message_id`. If message_id already exists in `dlq_archive_records`, service acknowledges immediately (`basicAck`) without duplicate write. |
| **Archive Verification Failure** | SHA-256 checksum mismatch after write. | Message remains in RabbitMQ. | Corrupted file deleted immediately; DB transaction rolled back. | Exception returned to Admin UI; message remains safe in DLQ. |

### 3.3 Payload Encryption & Storage Path Security
1. **AES-256-GCM Envelope Encryption**: Sensitive test parameters (passwords, tokens, cookies) contained within failed message payloads are encrypted with AES-256-GCM using the application master key prior to writing to disk.
2. **Path Traversal Defense**: The service **never** uses message IDs or user-provided strings as filesystem names. Storage paths are strictly generated as:
   `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/{yyyy-MM}/{random_uuid}.enc`
   enforced by regex validation `^[a-f0-9-]{36}\.enc$`.

---

## 4. Prohibition of Indiscriminate Queue Purging

1. **Strictly Forbidden Operations**:
   The Admin Operations Center explicitly disallows one-click purge operations on:
   - `openautomate.dispatch.chromium`
   - `openautomate.dispatch.firefox`
   - `openautomate.dispatch.webkit`
   - `openautomate.execution.cancellation`
   - `openautomate.execution.events`
   - `openautomate.scheduler`
   *Justification*: Purging execution queues deletes in-flight test assignments while leaving parent test executions in PostgreSQL in an indefinite `QUEUED` state, corrupting project concurrency quotas and breaking test suite orchestration.
2. **Exceptional DLQ Emergency Purge (Disaster Recovery Only)**:
   If `openautomate.dlq` accumulates millions of invalid poison messages threatening RabbitMQ memory:
   - Requires `ROLE_DEV_ADMIN` platform privileges.
   - Requires an impact preview displaying total message count and affected test cases.
   - Enforces PostgreSQL reconciliation: all referenced `executions` are marked `FAILED` with error reason: `EMERGENCY_PURGE_BY_DEV_ADMIN`.
   - Requires explicit typed confirmation in the modal: `CONFIRM-PURGE-DEAD-LETTER-QUEUE`.
   - An immutable security audit record is written to `security_audit_events`.

---

## 5. Durable Incident Management vs. Alertmanager Boundary

Revision 3.4 clearly delineates operational responsibilities between Alertmanager and OpenAutomate:

```mermaid
flowchart TD
    subgraph Alertmanager_Domain["Alertmanager (Routing, Throttling & Silencing)"]
        ALERT_IN["Incoming Alert from Prometheus"]
        GROUP["Grouping & Deduplication (5m window)"]
        SILENCE["Alertmanager Silence (e.g. 2hr Mute)"]
        ROUTER["Notification Router (Slack, Email, Webhooks)"]
    end

    subgraph OpenAutomate_Domain["OpenAutomate (Durable Incidents & Audit)"]
        WH_RECV["Webhook Receiver (/api/v1/internal/alerts)"]
        INC_DB[("PostgreSQL 18: infrastructure_incidents")]
        INC_STATE["Incident State Machine\n(TRIGGERED -> ACKNOWLEDGED -> RESOLVED)"]
        ADMIN_ACT["Admin Remediation & Attribution"]
        AUDIT_DB[("PostgreSQL 18: audit_logs")]
    end

    ALERT_IN --> GROUP --> ROUTER
    SILENCE -. "Mutes Notifications" .-> ROUTER

    ROUTER -- "HTTP POST Webhook\n(Alert Fingerprint, Labels, StartsAt)" --> WH_RECV
    WH_RECV --> INC_DB
    INC_DB --> INC_STATE
    ADMIN_ACT --> INC_STATE
    ADMIN_ACT --> AUDIT_DB
```

| Dimension | Alertmanager | OpenAutomate Incident Management |
| :--- | :--- | :--- |
| **Primary Role** | Dynamic alert routing, deduplication, inhibition, and temporary muting. | Authoritative system of record for incident history, remediation, and audits. |
| **Storage Lifetime** | Ephemeral in-memory state; lost on Alertmanager container restart. | **Durable**: Persisted permanently in PostgreSQL `infrastructure_incidents`. |
| **Silence vs. Acknowledgment** | **Silence**: Suppresses outgoing notification delivery (Slack/Email). | **Acknowledgment**: Binds administrator identity, starts SLA clock, assigns owner. |
| **Resolution Trigger** | Prometheus `endsAt` timestamp when metric returns below threshold. | Verified by administrator or automatically closed upon Prometheus recovery. |
| **Audit Requirement** | Standard console logs. | **Full Security Audit**: Commits admin UUID, IP address, and resolution notes. |

---

## 6. Safe Storage Management (No Automatic Silent Pruning)

- **Elimination of Silent File Deletion**: Revision 3.1's proposed automatic deletion of execution artifacts upon disk pressure is **completely eliminated**. Automatically deleting test videos or traces without user consent violates auditability and compliance.
- **Authoritative Disk Pressure Protocol**:
  1. *Warning Alert* (`ArtifactDiskWarning` at 80% capacity): Notifies administrators in the Operations Center.
  2. *Critical Alert* (`ArtifactDiskCritical` at 90% capacity): Halts new test execution triggers in the Control Plane, displaying a prominent banner:
     > **EXECUTION HALTED**: Artifact storage has reached 90% capacity (45 GB / 50 GB). Test submissions are suspended until storage is reclaimed.
  3. *Administrative Retention Workflow*: The administrator accesses **Admin Console -> Storage Maintenance**:
     - Previews storage consumption by project, age, and artifact type (`TRACE`, `VIDEO`, `SCREENSHOT`).
     - Selects a pruning rule (e.g., "Prune video artifacts for passed executions older than 30 days").
     - The UI displays an **Impact Preview**: `142 files (12.4 GB) will be removed. Execution history and step logs will be preserved`.
     - Pruning executes only upon explicit administrator authorization and logs to `audit_logs`.

---

## 7. Verification & Security Invariants

1. **Zero Docker Socket Exposure**: Control Plane has zero direct Docker daemon access. All worker restarts route through the `openautomate-host-ops-agent`.
2. **Zero In-Flight Queue Purging**: Execution dispatch queues are immutable to bulk purge commands.
3. **AES-256-GCM DLQ Payloads**: Dead-letter files on disk are cryptographically protected at rest.
4. **Authoritative Incident Audit**: Incident acknowledgment and resolution are permanently recorded in PostgreSQL.


---

## 7. Hardened Host Operations Agent Security Specification (Revision 3.4)

### 7.1 Threat Model & Security Posture
The Control Plane container (`openautomate-control-plane`) MUST NEVER mount `/var/run/docker.sock`. Direct Docker socket access allows full root privilege escalation on the host OS.

All container operational commands (such as worker restarts after a freeze or drain) must transit through the standalone **Host Operations Agent** (`openautomate-ops-agent`):

```mermaid
flowchart LR
    CP["Control Plane Container
(Non-Root UID 1001)"] -->|Unix Domain Socket
/var/run/openautomate/ops.sock| HOA["Host Operations Agent Daemon
(Host Service: openautomate-agent)"]
    HOA -->|Local Docker Engine Socket
/var/run/docker.sock| DOCKER["Docker Engine (dockerd)"]

    style CP fill:#1e293b,stroke:#3b82f6,color:#fff
    style HOA fill:#1e293b,stroke:#10b981,color:#fff
    style DOCKER fill:#1e293b,stroke:#ef4444,color:#fff
```

### 7.2 Non-Bypassable Security Controls
1. **Dedicated Host Service Account**: The agent daemon runs under dedicated Linux user `openautomate-agent` (UID 1002) belonging to the `docker` group.
2. **Unix Domain Socket Permissions**: The socket `/var/run/openautomate/ops.sock` is initialized with permissions `0660` and ownership `openautomate-agent:openautomate`.
3. **Cryptographic Request Authentication & Replay Defense**:
   - Every request from the Control Plane must include HTTP headers:
     - `X-Ops-Timestamp`: ISO 8601 UTC timestamp. Requests with skew > 5 seconds are immediately rejected.
     - `X-Ops-Nonce`: Cryptographic 128-bit random UUID. Cached in-memory for 60 seconds; duplicate nonces are rejected.
     - `X-Ops-Signature`: HMAC-SHA256 signature of `timestamp + nonce + method + path + payload`, computed using a pre-shared 256-bit secret mounted from `/run/secrets/host_ops_hmac_key`.
4. **Strict Regex Container Allowlist**:
   The agent parses the requested container target and strictly asserts against the regex:
   ```regex
   ^openautomate-worker-(chromium|firefox|webkit)-\d{2}$
   ```
   Any attempt to target the Control Plane, PostgreSQL, RabbitMQ, Redis, or host infrastructure returns `403 Forbidden` and logs a high-severity alert.
5. **Permitted Actions Whitelist**:
   The agent only implements two verbs:
   - `POST /containers/{name}/restart`: Restarts the worker container.
   - `POST /containers/{name}/stop`: Stops the worker container (drain termination).
   Arbitrary command execution (`exec`), volume mounting, port forwarding, or image modification endpoints DO NOT EXIST in the agent codebase.
