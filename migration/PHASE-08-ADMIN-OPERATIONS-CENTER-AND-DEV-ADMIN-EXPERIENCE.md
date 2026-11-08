# OpenAutomate — Migration Phase 08
## Application-Native Admin Operations Center & DEV_ADMIN Operational Experience

> **Phase**: 08  
> **Revision**: 08A (Authoritative Design Completion & Cross-Phase Reconciliation)  
> **Status**: DESIGN COMPLETE WITH EXPLICIT DEFERRED DEPENDENCIES (PREREQUISITE TO PHASE 09)  
> **Scope**: React Admin Operations Center, Strict Role-Gated Dashboard Policies, Centralized Authorization Registry, STOMP Channel Interceptors, Trusted Grafana Auth Proxy Architecture, Server-Side LogQL AST Visitor, Dead-Letter Queue (DLQ) Management Center, Durable Incident Management & Webhook Ingestion, Grid Worker Graceful Draining Engine, Dispatch Queue Inspector, and Hardened Diagnostic & Storage Maintenance.  
> **Author**: OpenAutomate Architecture Group  
> **Date**: November 2026  

---

## 1. Executive Summary, System Architecture & Operational Scope Separation

Phase 08 defines the native administrative operational interface inside OpenAutomate. Operating strictly under the DEV_ADMIN governance model established in Phase 02 (§7) and the PostgreSQL state foundation established in Phase 03 (§4, §5), the Admin Operations Center provides deep application-level control, real-time remediation, and incident post-mortems while maintaining a clean functional separation from external observability tooling:

- **Grafana's Role**: External infrastructure telemetry, long-term metric visualization, time-series analysis, and cluster resource aggregation.
- **OpenAutomate Operations Center Role**: Application-native operational interventions: draining workers, managing active dispatch queues, inspecting and replaying dead-letter messages, resolving durable incidents, and cleaning Git workspaces.

```mermaid
flowchart TD
    subgraph UI["OpenAutomate Frontend (React 18)"]
        subgraph DevAdminDashboards["DEV_ADMIN Operations Center (/admin/*)"]
            D1["Grid Workers Management (/admin/grid-workers)"]
            D2["Dispatch Queue Inspector (/admin/grid-queue)"]
            D3["Centralized Log Explorer (/admin/logs)"]
            D4["Workspace Maintenance Center (/admin/maintenance)"]
            D5["System Health & Incidents (/admin/incidents)"]
            D6["Dead-Letter (DLQ) Replay Center (/admin/dlq)"]
        end
        subgraph AdminDashboards["Standard ADMIN Management (/management/*)"]
            A1["Users & Roles Management"]
            A2["Projects Provisioning"]
            A3["Teams & Memberships"]
            A4["High-Level Audit Logs"]
        end
    end

    subgraph SecurityGate["Security & Access Gate"]
        AuthFilter["Spring Security Authorization Filter
(@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')"))"]
        StompInbound["StompSecurityChannelInterceptor
(Inbound CONNECT, SUBSCRIBE, SEND)"]
        StompOutbound["OutboundMessageSecurityInterceptor
& StompSessionRevalidationTask"]
        GrafanaVerify["Nginx auth_request Edge Gate
(GET /api/v1/auth/verify-dev-admin)"]
        LokiAstProxy["LokiLogProxyService
(Server-Side LogQL AST Visitor)"]
    end

    subgraph BackendServices["Control Plane Operations Services"]
        WorkerMgmtSvc["GridWorkerAdminService"]
        QueueMgmtSvc["GridQueueAdminService"]
        DLQSvc["DLQManagementService"]
        IncidentSvc["InfrastructureIncidentService"]
        MaintSvc["AdminMaintenanceService"]
        LokiProxy["LokiLogProxyService"]
    end

    subgraph Subsystems["Authoritative Systems of Record & Infrastructure"]
        Postgres["PostgreSQL 18 HA Cluster
(incidents, dlq_archive_records,
transactional_outbox, audit_events)"]
        Rabbit["RabbitMQ 3.13 Quorum Queues
(dispatch, cancellations, dlq)"]
        RedisCluster["Redis 7.2 Cluster
(Session Revocation & Worker Heartbeats)"]
        Storage["Storage Authority Root
(${OPENAUTOMATE_WORKSPACE_ROOT}
${OPENAUTOMATE_ARTIFACTS_DIR})"]
        GrafanaLoki["Grafana OSS & Loki v3.1
(Internal Docker Network telemetry-net)"]
    end

    DevAdminDashboards -->|Requires ROLE_DEV_ADMIN| AuthFilter
    AdminDashboards -->|Requires ROLE_ADMIN| AuthFilter
    UI -->|WebSocket STOMP| StompInbound
    StompInbound --> AuthFilter

    AuthFilter --> WorkerMgmtSvc
    AuthFilter --> QueueMgmtSvc
    AuthFilter --> DLQSvc
    AuthFilter --> IncidentSvc
    AuthFilter --> MaintSvc
    AuthFilter --> LokiAstProxy

    WorkerMgmtSvc --> Postgres
    WorkerMgmtSvc --> Rabbit
    WorkerMgmtSvc --> RedisCluster

    QueueMgmtSvc --> Postgres
    QueueMgmtSvc --> Rabbit

    DLQSvc --> Postgres
    DLQSvc --> Storage

    IncidentSvc --> Postgres
    MaintSvc --> Storage
    MaintSvc --> Postgres

    GrafanaVerify --> AuthFilter
    GrafanaVerify -.->|Injects X-WEBAUTH-USER/ROLE| GrafanaLoki
    LokiAstProxy -.->|Rewritten LogQL over telemetry-net| GrafanaLoki
```

### 1.1 Core Operational Invariants

1. **Strict Authority Isolation (`ROLE_DEV_ADMIN`)**: No administrative operational endpoint or STOMP destination can be accessed by standard platform administrators (`ROLE_ADMIN`) or standard users (`ROLE_USER`). All endpoints enforce `@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")` as mandated by Phase 02 §7.2 and deferred dependency `DEP-02-P08-01`.
2. **PostgreSQL as Sole Authoritative State**: RabbitMQ queues and Redis telemetry provide observational operational signals only. In-progress executions, worker leases, dead-letter records, and incident histories are authoritatively maintained in PostgreSQL with full transactional ACID guarantees.
3. **Immutability of Evidence**: Original failure evidence in DLQ records and security audit logs is physically protected by PostgreSQL database triggers (`trg_protect_dlq_original_evidence`, `trg_prevent_dlq_deletion`).
4. **Zero Destructive Blind Interventions**: Destructive operations such as production queue purging (`queue.purge`), blind task redispatch on worker failure, or direct workspace deletion without pre-validation and quarantine are strictly prohibited.
5. **Fail-Closed Perimeter Defense**: Direct external network access to Grafana OSS, Grafana Loki, or RabbitMQ Management APIs is blocked. All external interaction flows through authenticated Control Plane proxies or Nginx edge authentication gates.

---

## 2. Dashboard Transition, Centralized Authorization Registry & Security Gate

OpenAutomate enforces strict operational segregation between tenant/business administration (`/management/*`) and infrastructure/developer operations (`/admin/*`). The 5 platform-level operational dashboards transition as follows:

| Dashboard Name | Former URL | Transition Decision | Permitted Role | Enforcement Mechanism |
| :--- | :--- | :---: | :---: | :--- |
| **Grid Workers** | `/admin/grid-workers` | **RETAIN & ENHANCE** | `ROLE_DEV_ADMIN` ONLY | Backend `@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")`; React `<DevAdminRoute>`. Standard `ROLE_ADMIN` access revoked with `403 Forbidden`. |
| **Dispatch Queue** | `/admin/grid-queue` | **RETAIN & ENHANCE** | `ROLE_DEV_ADMIN` ONLY | Backend `@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")`; React `<DevAdminRoute>`. Standard `ROLE_ADMIN` access revoked with `403 Forbidden`. |
| **Application Log Explorer** | `/admin/logs` | **REPLACE (with Loki Proxy)** | `ROLE_DEV_ADMIN` ONLY | Replaces legacy disk log tailing with Control Plane proxy to Grafana Loki over `telemetry-net`. Standard `ROLE_ADMIN` access revoked. |
| **Workspace Maintenance** | `/admin/maintenance` | **RETAIN** | `ROLE_DEV_ADMIN` ONLY | Prunes orphaned workspaces, quarantines corrupted artifacts, enforces storage quotas. Standard `ROLE_ADMIN` access revoked. |
| **System Health & Incidents** | `/admin/incidents` | **MERGE & ENHANCE** | `ROLE_DEV_ADMIN` ONLY | Merged into Unified Health & Incident Center bridging Alertmanager webhooks with durable PostgreSQL records. Standard `ROLE_ADMIN` access revoked. |

### 2.1 Role-Gated Dashboard Policies & Navigation

Access control is enforced at every layer of the application hierarchy:

1. **Frontend Navigation & Routing**: Sidebar navigation hides DEV_ADMIN dashboards from `ROLE_ADMIN` and `ROLE_USER`. Direct URL navigation is intercepted by React Router via `<DevAdminRoute>` and redirects to `/unauthorized`.
2. **Backend REST Controllers**: Protected by Spring Security `@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")`. The former `@PreAuthorize("hasRole('ROLE_DEV_ADMIN')")` pattern is completely deprecated and eliminated to prevent role-prefix conflicts with `user_platform_roles` authorities.
3. **Download Endpoints**: Artifact and log downloads check user platform authority in the Spring Security filter chain before streaming bytes from disk.
4. **WebSocket / STOMP Channels**: Administrative event channels reject subscription and command frames if the authenticated session lacks `ROLE_DEV_ADMIN`.

### 2.2 STOMP Inbound and Outbound Channel Interceptors (DEP-02-P08-01, DEP-02-P08-03)

Real-time telemetry and operational updates are delivered via Spring WebSocket / STOMP over SockJS. Real-time security is enforced at the channel layer by two complementary interceptors:

#### 2.2.1 Inbound Channel Security (`StompSecurityChannelInterceptor`)
Configured on `clientInboundChannel` to validate every incoming frame before message broker routing:
- **`CONNECT` Frame**:
  - Anonymous connections are rejected immediately with a STOMP `ERROR` frame and socket termination (`401 Unauthorized`).
  - Session authentication is validated against the active HTTP session (`JSESSIONID`) or Bearer token.
  - Active account status is checked via the Redis session revocation cache (`AccountStatusFilter`).
- **`SUBSCRIBE` Frame**:
  - `/topic/admin/**` (e.g. `/topic/admin/workers`, `/topic/admin/queues`, `/topic/admin/incidents`): Requires `hasAuthority('ROLE_DEV_ADMIN')`. Rejects unauthorized users with STOMP `ERROR` frame (`403 Forbidden`).
  - `/topic/projects/{projectId}/**`: Checks tenant authorization via `ProjectSecurityService.hasPermission(projectId, VIEW)`.
  - `/user/queue/**`: Session-scoped user queues. Enforces that the session owner matches the authenticated principal, preventing cross-user eavesdropping.
  - **Deny-by-Default Policy**: Any unmapped subscription destination is rejected immediately.
- **`SEND` Frame**:
  - `/app/projects/{projectId}/**`: Checks execution authority via `ProjectSecurityService.hasPermission(projectId, EXECUTE)`.
  - `/app/admin/**`: Requires `hasAuthority('ROLE_DEV_ADMIN')`.
  - Any unmapped destination is dropped and logged as a security violation.

#### 2.2.2 Outbound Channel Security & Revalidation Task (`OutboundMessageSecurityInterceptor`)
Configured on `clientOutboundChannel` to prevent information leakage to invalidated sessions (`DEP-02-P08-03`):
- **Outbound Message Filtering**: Re-evaluates destination classification before emitting frames to client sockets:
  - User queues (`/queue/*-user*`): Verified against target session ownership.
  - Project topics (`/topic/projects/{projectId}/**`): Recipient must possess active `VIEW` permission.
  - Admin topics (`/topic/admin/**`): Recipient must possess `ROLE_DEV_ADMIN`.
  - Unclassified outbound destinations are dropped unconditionally.
- **Authoritative STOMP Session Revalidation Task (`AuthoritativeStompSessionRevalidationTask`)**:
  - Background scheduled task executing under fixed-rate scheduling: $T_{\text{interval}} = 15\text{s}$, $T_{\text{query\_timeout}} = 3\text{s}$.
  - Directly queries primary PostgreSQL (`platform_bootstrap_state`, `users`, `user_platform_roles`) to revalidate active STOMP session authorities.
  - **Monotonic Elapsed-Time Outage Tracking**: Implements elapsed-time failure tracking (`clock_now - db_outage_started_at >= 30s`) preventing premature socket termination when scheduler delays vary.
  - **Fail-Closed Socket Termination**: During primary PostgreSQL connection outages, active STOMP sockets are terminated at nominal $N = 3$ sweeps (48.0s elapsed, socket closure bounded within 50–55s) or $N = 4$ sweeps (63.0–64.0s elapsed under scheduler delay variations, closure bounded within 65–70s).
  - Handles client-side teardown under healthy TCP FIN and half-open ping-pong heartbeats.

### 2.3 Trusted Grafana Auth Proxy Architecture

Phase 07 establishes Grafana OSS for infrastructure time-series visualization. Standard tenant users have no Grafana accounts and access logs strictly through the Control Plane React frontend via `LokiLogProxyService`. Direct access to `/grafana/` is restricted strictly to `ROLE_DEV_ADMIN` through an edge perimeter authentication proxy:

```mermaid
sequenceDiagram
    autonumber
    participant Browser as DEV_ADMIN Browser
    participant Nginx as Nginx Edge Proxy
    participant ControlPlane as Control Plane (/api/v1/auth/verify-dev-admin)
    participant Grafana as Grafana OSS (Internal Port 3000)

    Browser->>Nginx: GET /grafana/dashboard/db/cluster-overview (Cookie: JSESSIONID)
    Nginx->>Nginx: Strip client headers: proxy_set_header X-WEBAUTH-USER ""; proxy_set_header X-WEBAUTH-ROLE "";
    Nginx->>ControlPlane: Internal auth_request GET /api/v1/auth/verify-dev-admin (Cookie forwarded)
    ControlPlane->>ControlPlane: Verify session & check authority: hasAuthority('ROLE_DEV_ADMIN')
    alt User is Valid DEV_ADMIN
        ControlPlane-->>Nginx: HTTP 200 OK (X-Forwarded-DevAdmin-User: shivam, X-Forwarded-DevAdmin-Role: Admin)
        Nginx->>Nginx: auth_request_set $devadmin_user, $devadmin_role
        Nginx->>Grafana: Proxy request with X-WEBAUTH-USER: shivam, X-WEBAUTH-ROLE: Admin
        Grafana-->>Nginx: Rendered Dashboard HTML / JSON
        Nginx-->>Browser: HTTP 200 OK (Grafana Dashboard)
    else User is Unauthenticated (Missing/Expired Session)
        ControlPlane-->>Nginx: HTTP 401 Unauthorized
        Nginx-->>Browser: HTTP 401 Unauthorized (Redirect to /login)
    else User Lacks DEV_ADMIN (e.g. ROLE_ADMIN or ROLE_USER)
        ControlPlane-->>Nginx: HTTP 403 Forbidden
        Nginx-->>Browser: HTTP 403 Forbidden (Redirect to /unauthorized)
    end
```

#### Security Implementation Guarantees:
1. **Header Stripping**: Nginx unconditionally purges incoming client-supplied `X-WEBAUTH-USER` and `X-WEBAUTH-ROLE` headers before evaluating `auth_request`, eliminating spoofing vectors.
2. **Grafana Auth Proxy Configuration (`grafana.ini`)**:
   ```ini
   [auth.proxy]
   enabled = true
   header_name = X-WEBAUTH-USER
   header_property = username
   auto_sign_up = false
   whitelist = 172.28.0.0/16
   headers = Role:X-WEBAUTH-ROLE
   enable_login_token = false

   [auth.anonymous]
   enabled = false
   ```
3. **Network Isolation**: Grafana OSS publishes zero host ports. It communicates exclusively over internal Docker network `telemetry-net` with Nginx and Prometheus/Loki.
4. **No Credential Exposure**: No Grafana administrative service tokens or passwords ever reach the browser.
5. **Immediate Session Revocation**: When an operator is deactivated or demoted, the Control Plane evicts their session from the Redis revocation cache. The next subrequest to `/api/v1/auth/verify-dev-admin` returns `401/403`, immediately revoking Grafana access within $\le 30$ seconds.

### 2.4 Server-Side Loki Log Proxy Engine (`LokiLogProxyService`) & 14-Scenario Matrix

The Centralized Log Explorer replaces legacy disk file tailing with an internal Control Plane proxy (`GET /api/v1/admin/logs/query`) querying Grafana Loki over `telemetry-net`. As specified in Phase 07 §6.3, query security is strictly enforced server-side:

- **`ROLE_DEV_ADMIN` Authorization**: Permitted to execute platform-wide queries across all system streams, workers, and projects. Any cross-project query generates a tamper-evident record in `security_audit_events` (`DEV_ADMIN_CROSS_PROJECT_LOG_ACCESS`) recording operator identity, query string, timestamp, and client IP.
- **Project User Authorization (`ROLE_USER`, `ROLE_ADMIN`)**: Bound strictly to `ProjectSecurityService.hasPermission(projectId, VIEW)`.
- **Server-Side LogQL AST Visitor**:
  1. Parses the incoming LogQL query into an abstract syntax tree (AST).
  2. Strips all tenant-supplied `project_id` labels from stream selectors.
  3. Forcibly injects Loki v3.1 Structured Metadata filters (`| project_id = :authorizedProjectId`) into every stream selector pipeline branch across all binary metric operations (`or`, `and`, `unless`) and metric range queries.
  4. Rejects raw log stream unions with `HTTP 400 Bad Request` (LogQL set operations are valid exclusively across metric expressions).
  5. Rejects ambiguous or unsupported AST shapes (e.g. dynamic label modifications, template formatting) with `HTTP 400 Bad Request`.
  6. Fails closed with `HTTP 400 Bad Request` or `HTTP 403 Forbidden` on missing or unauthorized project IDs.
  7. Enforces operational guardrails: Max query range = 7 days; Max returned log lines = 1000; Max response payload = 5 MB; Query timeout = 10s.

#### The Authoritative 14-Scenario LogQL Security Matrix (Phase 07 §6.5):
1. *Single stream valid query*: Rewritten with injected metadata filter; returns `200 OK`.
2. *Tenant attempting cross-project label injection*: Injected label stripped, authorized filter enforced; returns `200 OK` (project isolated).
3. *Tenant supplying mismatched project query*: Rejected with `403 Forbidden`.
4. *Metric query with binary `or` operator*: Filter injected into both left and right operand expressions; returns `200 OK`.
5. *Metric query with binary `and` operator*: Filter injected into both left and right operand expressions; returns `200 OK`.
6. *Metric query with binary `unless` operator*: Filter injected into both left and right operand expressions; returns `200 OK`.
7. *Metric range query over stream*: Filter injected into inner stream selector; returns `200 OK`.
8. *Raw log stream union (`{job="a"} or {job="b"}`)*: Rejected with `400 Bad Request` (invalid LogQL syntax).
9. *Subquery with range vector*: Filter injected into nested stream selector; returns `200 OK`.
10. *Dynamic label formatting (`| label_format`)*: Rejected with `400 Bad Request` (prevents label spoofing).
11. *Missing project context*: Rejected with `400 Bad Request`.
12. *Malformed LogQL syntax*: Rejected with `400 Bad Request`.
13. *Query execution timeout (> 10s)*: Aborted with `504 Gateway Timeout`.
14. *DEV_ADMIN cross-project query*: Evaluated platform-wide; appends `DEV_ADMIN_CROSS_PROJECT_LOG_ACCESS` to `security_audit_events`.

---

## 3. Dead-Letter Queue (DLQ) Management Center & Replay Engine

The DLQ Management Center provides `ROLE_DEV_ADMIN` with non-destructive, auditable tools to inspect, analyze, and replay poison messages that exhausted delivery retries. It directly implements Phase 03 Table 31 (`dlq_archive_records`), Phase 03 §4.1.4/§4.1.6, and deferred dependency `DEP-03-P08-01`.

### 3.1 DLQ Operational Architecture & Sequence Diagram

```mermaid
sequenceDiagram
    autonumber
    participant DA as DEV_ADMIN (React UI)
    participant CP as Control Plane (DLQManagementService)
    participant DB as PostgreSQL 18 HA
    participant Storage as Storage Authority Root
    participant RMQ as RabbitMQ 3.13 Broker

    DA->>CP: GET /api/v1/admin/dlq/records?status=ARCHIVED
    CP->>DB: SELECT * FROM dlq_archive_records WHERE status = 'ARCHIVED' ORDER BY archived_at DESC
    DB-->>CP: Return list of archived DLQ records
    CP-->>DA: Display DLQ records table (ID, original_message_id, routing_key, reason, archived_at)

    DA->>CP: POST /api/v1/admin/dlq/records/{id}/inspect
    CP->>DB: SELECT encrypted_payload_storage_path, payload_sha256 FROM dlq_archive_records WHERE id = :id
    DB-->>CP: Record metadata
    CP->>Storage: Read file (${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/{id}.{claimToken}.enc)
    CP->>CP: Validate path containment (no symlinks / traversal)
    CP->>CP: Decrypt payload using AES-256-GCM
    CP->>CP: Assert SHA-256(plaintext) == payload_sha256
    CP->>CP: Redact sensitive fields (passwords, tokens, secrets)
    CP-->>DA: Return JSON modal (headers, redacted payload, verification status: PASSED)

    alt DEV_ADMIN Selects "Replay Message"
        DA->>CP: POST /api/v1/admin/dlq/records/{id}/replay (Body: { "reason": "Operator fixed worker config" })
        CP->>DB: BEGIN TRANSACTION (ISOLATION LEVEL READ COMMITTED);
        CP->>DB: SELECT * FROM dlq_archive_records WHERE id = :id FOR UPDATE;
        Note over CP,DB: If status != 'ARCHIVED', ROLLBACK and return 409 Conflict
        CP->>DB: INSERT INTO transactional_outbox (id, exchange_name, routing_key, payload, event_timestamp, status, retry_count, claim_generation, replayed_from_dlq_record_id) VALUES (gen_random_uuid(), :exchange, :routingKey, :payload, clock_timestamp(), 'PENDING', 0, 0, :id) RETURNING id;
        CP->>DB: UPDATE dlq_archive_records SET status = 'REPLAY_QUEUED', replayed_at = clock_timestamp(), replayed_as_message_id = :newOutboxId, replayed_by = :userId, replay_reason = :reason WHERE id = :id;
        CP->>DB: INSERT INTO security_audit_events (id, event_type, actor_user_id, actor_username, action, entity_type, entity_id, client_ip, created_at, metadata) VALUES (gen_random_uuid(), 'DLQ_MESSAGE_REPLAY_QUEUED', :userId, :username, 'REPLAY', 'DLQ_RECORD', :id, :clientIp, clock_timestamp(), jsonb_build_object('outbox_id', :newOutboxId, 'reason', :reason));
        CP->>DB: COMMIT;
        CP-->>DA: HTTP 200 OK (Status: REPLAY_QUEUED, newOutboxId: :newOutboxId)
        
        Note over CP,RMQ: Asynchronous Outbox Relay relays message to RabbitMQ...
        CP->>RMQ: basic.publish(exchange, routingKey, payload) with publisher confirm
        RMQ-->>CP: basic.ack from broker
        CP->>DB: Execute Gated CTE (OutboxRelayService):
        Note over CP,DB: UPDATE transactional_outbox SET status = 'PUBLISHED', published_at = clock_timestamp() WHERE id = :newOutboxId;<br/>UPDATE dlq_archive_records SET status = 'REPLAYED' WHERE id = :id AND status = 'REPLAY_QUEUED';<br/>INSERT INTO security_audit_events ('DLQ_MESSAGE_REPLAYED', system actor)...
    else DEV_ADMIN Selects "Discard Message"
        DA->>CP: POST /api/v1/admin/dlq/records/{id}/discard (Body: { "reason": "Malformed payload discarded" })
        CP->>DB: BEGIN TRANSACTION;
        CP->>DB: SELECT * FROM dlq_archive_records WHERE id = :id FOR UPDATE;
        Note over CP,DB: If status != 'ARCHIVED', ROLLBACK and return 409 Conflict
        CP->>DB: UPDATE dlq_archive_records SET status = 'DISCARDED', discarded_at = clock_timestamp(), discarded_by = :userId, discard_reason = :reason WHERE id = :id;
        CP->>DB: INSERT INTO security_audit_events (..., 'DLQ_MESSAGE_DISCARDED', ...);
        CP->>DB: COMMIT;
        CP-->>DA: HTTP 200 OK (Status: DISCARDED)
    end
```

### 3.2 Four-State DLQ Lifecycle & Database Triggers

In accordance with Phase 03 Table 31, every dead-lettered message transitions across a strictly validated 4-state lifecycle:

```mermaid
stateDiagram-v2
    [*] --> ARCHIVED : Failed 5th retry or swept after 10 claims
    ARCHIVED --> REPLAY_QUEUED : Operator initiates replay (Fresh Outbox UUID staged)
    ARCHIVED --> DISCARDED : Operator discards poison message (with mandatory reason)
    REPLAY_QUEUED --> REPLAYED : Outbox relay receives broker ACK (Gated CTE commits)
    REPLAY_QUEUED --> ARCHIVED : Outbox relay exhausts 5 retries (Reverts to ARCHIVED)
    REPLAYED --> [*]
    DISCARDED --> [*]
```

#### Database Protection Triggers:
1. **Evidence Immutability Trigger (`trg_protect_dlq_original_evidence`)**: Prevents any UPDATE mutation to `original_message_id`, `exchange_name`, `routing_key`, `encrypted_payload_storage_path`, `payload_sha256`, `dead_letter_reason`, `retry_count`, or `archived_at`. Any attempt raises exception `DLQ_ORIGINAL_EVIDENCE_IS_IMMUTABLE`.
2. **Deletion Protection Trigger (`trg_prevent_dlq_deletion`)**: Unconditionally rejects `DELETE FROM dlq_archive_records` under application database roles (`openautomate_app`), preserving all historical failure evidence.

### 3.3 Payload Inspection, AES-256-GCM Verification & Privacy Masking

Inspection allows operators to diagnose failure causes without exposing sensitive customer data:
1. **Path Containment Check**: The path in `encrypted_payload_storage_path` is normalized and verified to reside strictly within `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/`. Path traversal sequences (`..`) and symbolic links are rejected with `400 Bad Request`.
2. **AES-256-GCM Decryption**: The payload file `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/{id}.{claimToken}.enc` is decrypted using the platform AES-256-GCM master key. The GCM authentication tag is validated; if authentication fails, an audit event `DLQ_PAYLOAD_INTEGRITY_FAILURE` is emitted and the request is rejected with `500 Internal Server Error`.
3. **Plaintext SHA-256 Digest Verification**: Phase 03 §4.1.4 explicitly defines `payload_sha256` as the SHA-256 digest of the original unencrypted message payload. The decrypted plaintext is hashed and compared against `payload_sha256`. If mismatched, decryption aborts immediately.
4. **UI Privacy Masking**: Before returning the payload JSON to the operator's browser, sensitive keys (including `password`, `token`, `secret`, `authorization`, `apiKey`, `cookie`, `credential`) have their values replaced with `"[REDACTED]"`.
5. **Zero Log Decryption**: Decrypted message payloads are never logged or persisted in unencrypted form.

### 3.4 Fresh-Identity Replay Protocol & Canonical CloudEvents Alignment

When an operator replays an archived message:
1. **Fresh Outbox Message Identity**: A brand new row is created in `transactional_outbox` with a freshly generated UUID (`id = gen_random_uuid()`).
2. **Canonical CloudEvents Timestamp**: `event_timestamp = clock_timestamp()` is set to current time. This guarantees that downstream consumers reading CloudEvents canonical `time` evaluate the message against the 7-day retention horizon legitimately.
3. **Relational Linkage**: The outbox record stores foreign key `replayed_from_dlq_record_id = :id`. The DLQ record stores `replayed_as_message_id = :newOutboxId`.
4. **Idempotency & Concurrency**: The DLQ record is locked `SELECT ... FOR UPDATE`. If the record is already in `REPLAY_QUEUED`, `REPLAYED`, or `DISCARDED`, the transaction is rolled back and the request fails with `409 Conflict`.

### 3.5 Outbox Relay Confirmation, Gated CTE & Dual Audit Trail

When `OutboxRelayService` publishes the staged message and receives an AMQP publisher confirmation (`basic.ack`), it executes an atomic multi-CTE transaction:

```sql
WITH upd_outbox AS (
    UPDATE transactional_outbox
    SET status = 'PUBLISHED',
        published_at = clock_timestamp(),
        updated_at = clock_timestamp()
    WHERE id = :outboxId
      AND status = 'PENDING'
    RETURNING id, replayed_from_dlq_record_id
),
upd_dlq AS (
    UPDATE dlq_archive_records d
    SET status = 'REPLAYED',
        updated_at = clock_timestamp()
    FROM upd_outbox u
    WHERE d.id = u.replayed_from_dlq_record_id
      AND d.status = 'REPLAY_QUEUED'
    RETURNING d.id, d.replayed_by
),
ins_audit AS (
    INSERT INTO security_audit_events (
        id, event_type, actor_user_id, actor_username, action, entity_type, entity_id, client_ip, created_at, metadata
    )
    SELECT
        gen_random_uuid(),
        'DLQ_MESSAGE_REPLAYED',
        NULL,
        'system:outbox-relay',
        'CONFIRM_PUBLICATION',
        'DLQ_RECORD',
        u.id,
        NULL,
        clock_timestamp(),
        jsonb_build_object(
            'outbox_id', :outboxId,
            'initiated_by_user_id', u.replayed_by,
            'confirmed_at', clock_timestamp()
        )
    FROM upd_dlq u
    RETURNING id
)
SELECT
    (SELECT count(*) FROM upd_outbox) AS outbox_count,
    (SELECT count(*) FROM upd_dlq) AS dlq_count,
    (SELECT count(*) FROM ins_audit) AS audit_count;
```

#### Dual Audit Trail Architecture:
- **Initiation Record**: Stored in `security_audit_events` with `event_type = 'DLQ_MESSAGE_REPLAY_QUEUED'`, `actor_user_id = operator.id`, `actor_username = operator.username`, and `client_ip = operator.ip`.
- **Publication Confirmation Record**: Stored in `security_audit_events` with `event_type = 'DLQ_MESSAGE_REPLAYED'`, `actor_username = 'system:outbox-relay'`, `actor_user_id = NULL`, `client_ip = NULL`, preserving the human initiator in `metadata.initiated_by_user_id`.

### 3.6 Error Handling, Retry Exhaustion & Reversion Semantics

If the outbox relay fails to publish the replayed message after 5 attempts:
1. `OutboxRelayService` exhausts retries.
2. The outbox row transitions to `FAILED`.
3. The parent DLQ record transitions from `REPLAY_QUEUED` back to `ARCHIVED`:
   ```sql
   UPDATE dlq_archive_records
   SET status = 'ARCHIVED',
       replay_reason = replay_reason || E'
[System] Replay publication failed after 5 broker retries at ' || to_char(clock_timestamp(), 'YYYY-MM-DD HH24:MI:SS UTC')
   WHERE id = :id
     AND status = 'REPLAY_QUEUED';
   ```
4. Original failure evidence remains 100% immutable. The message becomes eligible for operator remediation and re-replay.

---

## 4. Durable Incident Management Center & Webhook Processing Engine

The Incident Management Center bridges transient Prometheus / Alertmanager alerts with durable operational records in PostgreSQL, enabling post-mortem documentation and SLA tracking.

### 4.1 Schema Conflict Analysis & Reconciliation with Phase 03 Table 32

During technical review of the baseline Phase 08 specification against the canonical Phase 03 schema, four material incompatibilities were identified:

| Dimension | Phase 08 Baseline Specification | Phase 03 Canonical DDL (Table 32 `infrastructure_incidents`) | Conflict Severity | Resolution in Rev 08A |
| :--- | :--- | :--- | :---: | :--- |
| **Field Naming** | `alert_fingerprint`, `alert_name`, `summary`, `first_seen_at`, `last_seen_at`, `post_mortem_notes` | `fingerprint`, `incident_type`, `source_service`, `title`, `description`, `created_at`, `updated_at`, `resolution_notes` | **Critical** (Query syntax failure) | **Reconciled**: Map all service and SQL code to canonical Table 32 column names. |
| **Severity Values** | `P1_CRITICAL`, `P2_WARNING`, `P3_INFO` | Check Constraint: `ck_infrastructure_incidents_severity CHECK (severity IN ('INFO', 'WARNING', 'CRITICAL', 'FATAL'))` | **Critical** (Constraint check violation `23514`) | **Reconciled**: Database persists strictly `'CRITICAL'`, `'WARNING'`, `'INFO'`, `'FATAL'`. UI maps presentation prefixes (`P1_`, `P2_`, `P3_`). |
| **Labels & Resolution Timestamps** | `labels JSONB`, `alertmanager_resolved_at TIMESTAMPTZ` | Columns do NOT exist in canonical Table 32 DDL | **Material** (Missing columns) | **Reconciled**: In immediate SQL, serialize labels into `description` text. Register downstream migration `DEP-03-P08-02` to add typed columns. |
| **Unique Constraint vs. Partial Index** | Assumed partial unique index: `uq_incident_active_fingerprint (alert_fingerprint) WHERE status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING')` | Global unique constraint: `CONSTRAINT uk_infrastructure_incidents_fingerprint UNIQUE (fingerprint)` | **Architectural Blocker** (Constraint prevents recurring flare-ups after incident closure) | **Reconciled**: Formulate working immediate SQL. Register downstream Flyway migration `DEP-03-P08-02` for partial index replacement. |

### 4.2 Immediate Executable SQL against Phase 03 Canonical DDL

The following SQL statements are 100% executable against the canonical Phase 03 Table 32 schema as approved today:

#### 4.2.1 Ingest Firing Alert (Atomic UPSERT)
```sql
INSERT INTO infrastructure_incidents (
    id,
    fingerprint,
    incident_type,
    severity,
    source_service,
    title,
    description,
    status,
    created_at,
    updated_at
) VALUES (
    gen_random_uuid(),
    :fingerprint,
    'ALERTMANAGER_ALERT',
    :severity, -- 'CRITICAL', 'WARNING', 'INFO', or 'FATAL'
    :sourceService,
    :title,
    :descriptionAndLabels,
    'OPEN',
    clock_timestamp(),
    clock_timestamp()
)
ON CONFLICT (fingerprint) DO UPDATE SET
    updated_at = clock_timestamp(),
    severity = EXCLUDED.severity,
    title = EXCLUDED.title,
    description = EXCLUDED.description
WHERE infrastructure_incidents.status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING');
```

#### 4.2.2 Ingest Resolved Alert (Automated Clear)
```sql
-- Case A: Incident is in OPEN or ACKNOWLEDGED status -> Transition to RESOLVED
UPDATE infrastructure_incidents
SET status = 'RESOLVED',
    resolved_at = clock_timestamp(),
    updated_at = clock_timestamp(),
    resolution_notes = COALESCE(resolution_notes, '') || E'
[System] Automatically marked resolved by Alertmanager webhook at ' || to_char(clock_timestamp(), 'YYYY-MM-DD HH24:MI:SS UTC')
WHERE fingerprint = :fingerprint
  AND status IN ('OPEN', 'ACKNOWLEDGED');

-- Case B: Operator is currently INVESTIGATING -> Preserve INVESTIGATING status, record clear note
UPDATE infrastructure_incidents
SET updated_at = clock_timestamp(),
    resolution_notes = COALESCE(resolution_notes, '') || E'
[System] Alertmanager reported alert firing cleared at ' || to_char(clock_timestamp(), 'YYYY-MM-DD HH24:MI:SS UTC') || ' (Operator investigation retained)'
WHERE fingerprint = :fingerprint
  AND status = 'INVESTIGATING';
```

### 4.3 Schema Evolution & Registration of Dependency `DEP-03-P08-02`

Under Phase 03's global unique constraint `uk_infrastructure_incidents_fingerprint UNIQUE (fingerprint)`, an alert that recurs after an earlier incident was marked `CLOSED` cannot insert a new record without violating the unique constraint. Overwriting a `CLOSED` incident is forbidden because it destroys the historical post-mortem audit trail.

Because Phase 03 is protected and immutable, Phase 08 registers a concrete downstream database evolution dependency in `migration/DEFERRED-CROSS-PHASE-DEPENDENCIES.md`:

- **Dependency ID**: `DEP-03-P08-02`
- **Originating Phase**: Phase 08 §4.3
- **Target Downstream Phase**: **Phase 08** / **Phase 09** (Executed in Flyway cutover)
- **Obligation**: Implement Flyway migration `V15__update_infrastructure_incidents_partial_unique.sql`:
  ```sql
  -- Drop global unique constraint that blocks recurring historical incidents
  ALTER TABLE infrastructure_incidents DROP CONSTRAINT uk_infrastructure_incidents_fingerprint;

  -- Create partial unique index covering only active incident states
  CREATE UNIQUE INDEX uq_incident_active_fingerprint
  ON infrastructure_incidents (fingerprint)
  WHERE status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING');

  -- Add typed structured metadata and Alertmanager timestamp columns
  ALTER TABLE infrastructure_incidents
  ADD COLUMN labels JSONB,
  ADD COLUMN alertmanager_resolved_at TIMESTAMPTZ;
  ```
- **Lifecycle Status**: `OPEN` (Pending Flyway execution in deployment cutover).

### 4.4 Five-State Incident Lifecycle

```mermaid
stateDiagram-v2
    [*] --> OPEN : Alertmanager Webhook firing alert
    OPEN --> ACKNOWLEDGED : DEV_ADMIN acknowledges triage
    OPEN --> INVESTIGATING : DEV_ADMIN begins root-cause analysis
    ACKNOWLEDGED --> INVESTIGATING : DEV_ADMIN begins root-cause analysis
    OPEN --> RESOLVED : Alertmanager webhook resolved (auto-clear)
    ACKNOWLEDGED --> RESOLVED : Alertmanager webhook resolved (auto-clear)
    INVESTIGATING --> RESOLVED : Operator verifies mitigation & resolves
    RESOLVED --> CLOSED : Operator completes post-mortem notes
    CLOSED --> [*]
```

#### Lifecycle State Rules:
1. `OPEN`: Newly ingested firing alert. Unacknowledged by humans.
2. `ACKNOWLEDGED`: Operator has acknowledged receipt; triage is active.
3. `INVESTIGATING`: DEV_ADMIN is diagnosing root cause. Automated resolve webhooks will NOT demote or alter this state.
4. `RESOLVED`: Root cause mitigated. Transitioned either automatically by Alertmanager (if `OPEN` or `ACKNOWLEDGED`) or manually by an operator.
5. `CLOSED`: Post-mortem analysis complete. Post-mortem notes recorded in `resolution_notes`. Record becomes permanently immutable.

### 4.5 Alertmanager Webhook Delivery, Event Ordering & Grouped Ingestion

The webhook ingestion endpoint `POST /api/v1/incidents/webhook` processes Alertmanager v4 JSON payloads:
1. **Webhook Authentication**: Header `X-OpenAutomate-Webhook-Token` is verified using constant-time equality check against configured environment secret `OPENAUTOMATE_INCIDENT_WEBHOOK_SECRET`. Unauthenticated requests return `401 Unauthorized`.
2. **Event Ordering Contract**: Alertmanager payload contains `alerts[]`, each with `status` (`"firing"` or `"resolved"`), `startsAt` (ISO 8601), and `endsAt` (ISO 8601). The Control Plane evaluates event order strictly using alert `startsAt` and `endsAt` timestamps, **never** webhook arrival timestamp.
3. **Out-of-Order / Delayed Deliveries**:
   - Delayed Firing: If `alert.status == 'firing'` but `alert.startsAt <= existing_incident.resolved_at`, the notification is discarded as stale.
   - Out-of-Order Resolved: If `alert.status == 'resolved'` arrives for an incident where `resolved_at >= alert.endsAt`, it is ignored idempotently.
   - Resolved with No Active Incident: Logs an informational audit record without creating spurious rows.
4. **Grouped Alert Batch Atomicity**: A grouped notification containing multiple alerts is processed in a single transaction with per-alert savepoints. If processing one alert encounters a schema or data parsing error, that alert's savepoint is rolled back and recorded in audit logs, while remaining valid alerts in the group commit successfully.

### 4.6 Operator Investigation, Tempo/Loki Linkage & Durable Post-Mortem Records

When DEV_ADMIN investigates an incident in `/admin/incidents`:
- **Observability Deep-Linking**: Incident drawer renders deep-links to:
  - Tempo Distributed Traces: URL formatted as `/grafana/explore?left={"datasource":"tempo","queries":[{"query":"${traceId}"}]}`.
  - Loki Centralized Logs: URL formatted as `/grafana/explore?left={"datasource":"loki","queries":[{"expr":"{job=\"openautomate-control-plane\"} |= \"${fingerprint}\""}]}`.
- **Post-Mortem Documentation**: Transitioning to `CLOSED` requires non-empty `resolution_notes` documenting: (1) Root Cause; (2) Immediate Remediation; (3) Preventative Actions. Once closed, the incident record is locked against further edits.

---

## 5. Grid Workers Management Center & Graceful Draining Engine

The Grid Workers Management Center provides real-time visibility into the distributed Playwright browser execution fleet and executes coordinated graceful node draining, implementing Phase 06 §3.3 and deferred dependency `DEP-02-P06-03`.

### 5.1 Worker Inventory, Telemetry & Browser Capabilities Display

The React UI (`/admin/grid-workers`) presents real-time worker fleet telemetry:
- **Identity & Incarnation**: Worker ID (`worker_id`), Worker Incarnation UUID (`worker_incarnation_id`), Hostname, Container ID, IP Address.
- **Fleet Status**: `ONLINE`, `BUSY`, `DRAINING`, `OFFLINE`, `FENCED`.
- **Browser Capabilities Matrix**: Supported browser engines (`CHROMIUM`, `FIREFOX`, `WEBKIT`), headless modes, maximum concurrent worker sessions (`max_concurrency`).
- **Load Telemetry**: Active browser contexts (`active_concurrency`), CPU utilization, memory utilization, disk buffer consumption.
- **Lease & Heartbeat Health**: Last heartbeat timestamp, monotonic lease expiration timestamp (`claim_expires_at`). Workers failing to heartbeat within 30s transition visually to `UNHEALTHY`; after 60s, `StaleExecutionAssignmentSweeperTask` marks them `OFFLINE`.
- **Active Task Assignments**: Live table of running executions (`execution_id`, `claim_generation`, duration, test suite name, project ID).

### 5.2 Graceful Draining Protocol (`SIGUSR1`, AMQP `basicCancel`, 120s Timeout)

```mermaid
sequenceDiagram
    autonumber
    participant DA as DEV_ADMIN (UI)
    participant CP as Control Plane (GridWorkerAdminService)
    participant Redis as Redis 7.2 State
    participant RMQ as RabbitMQ (Exchange: openautomate.control.fanout)
    participant Worker as Worker Runtime Daemon (openautomate-worker.jar)
    participant Browser as Playwright Browser Contexts

    DA->>CP: POST /api/v1/admin/workers/{workerId}/drain (Body: { "reason": "Host maintenance" })
    CP->>Redis: Atomic CAS: Update worker status to DRAINING
    CP->>CP: Emit audit event WORKER_DRAIN_INITIATED
    CP->>RMQ: Publish WorkerDrainCommand(workerId, incarnationId)
    CP-->>DA: HTTP 202 Accepted (Worker state: DRAINING)

    Worker->>Worker: Intercepts AMQP Drain Command (or OS SIGUSR1)
    Worker->>RMQ: channel.basicCancel(taskConsumerTag)
    Note over Worker,RMQ: Worker stops consuming from openautomate.execution.worker.<workerId>.<br/>Dispatch queue retains unconsumed messages.
    Worker->>Worker: Sets internal state = DRAINING
    
    loop While active_concurrency > 0
        Browser-->>Worker: Active execution completes naturally (PASSED / FAILED)
        Worker->>CP: Submit execution results with current claim_generation
        Worker->>Worker: active_concurrency = active_concurrency - 1
    end

    Worker->>RMQ: Publish WorkerDrainCompletedEvent(workerId, incarnationId)
    Worker->>Worker: Close AMQP connections, flush logs, exit(0)
    CP->>Redis: Update worker status to OFFLINE
    CP->>DA: WebSocket pushes WORKER_OFFLINE update
```

#### Detailed Protocol Steps:
1. **Drain Initiation**: DEV_ADMIN triggers drain via UI or `POST /api/v1/admin/workers/{workerId}/drain`.
2. **State Transition**: Control Plane atomically sets worker status to `DRAINING` in Redis and PostgreSQL.
3. **Consumer Cancellation**: Control Plane issues AMQP drain command (and Host Agent signals `SIGUSR1`). The worker invokes `channel.basicCancel(taskConsumerTag)` on its private dispatch queue (`openautomate.execution.worker.<workerId>`). The queue remains intact with messages safely buffered.
4. **Natural Execution Drain**: In-flight browser executions are allowed to run to natural completion up to their configured test timeout.
5. **Clean Termination**: When `active_concurrency == 0`, the worker daemon publishes `WorkerDrainCompletedEvent`, flushes telemetry, and shuts down cleanly (`exit(0)`).

### 5.3 Stale Worker Incarnation & Monotonic Claim Fencing

To prevent split-brain conditions or zombied workers from submitting results after losing their lease:
1. Every worker instance registers with a unique `worker_incarnation_id` UUID.
2. Every task dispatch assigns a strictly monotonic `claim_generation` integer.
3. When result submissions or cancellation acknowledgements arrive at the Control Plane, `GridWorkerAdminService` asserts:
   ```sql
   UPDATE executions
   SET status = :resultStatus, ...
   WHERE id = :executionId
     AND assigned_worker_id = :workerId
     AND worker_incarnation_id = :incarnationId
     AND claim_generation = :expectedClaimGeneration;
   ```
   If zero rows are updated, the submission is rejected with `409 Conflict` and discarded.

### 5.4 Timeout Handling, Sweeper Reclamation & `OUTCOME_UNKNOWN` Semantics

If a draining worker fails to terminate within 120 seconds:
1. **Supervisor SIGKILL**: The host supervisor / container orchestrator sends `SIGKILL` to force process termination.
2. **Sweeper Fencing**: `StaleExecutionAssignmentSweeperTask` detects lease expiration (`claim_expires_at <= clock_timestamp()`). The worker is forcibly transitioned to `FENCED`.
3. **Zero Blind Redispatch**: For any execution that was actively `RUNNING` on the terminated worker:
   - The execution is transitioned to `FAILED` with failure category `OUTCOME_UNKNOWN`.
   - **Mandatory Safety Invariant**: The Control Plane **NEVER** automatically redispatches an interrupted execution. Because browser automation may have triggered irrevocable external side-effects (e.g. database mutations, payment submissions, third-party API calls), automated blind re-execution is strictly forbidden. The suite execution is paused or marked failed according to its suite failure policy.

---

## 6. Dispatch Queue Inspector & Broker Health Engine

The Dispatch Queue Inspector provides non-destructive, read-only operational visibility into the messaging substrate, directly implementing Phase 04 §2.1, §2.2.

### 6.1 Observational Topology vs. PostgreSQL System of Record

A clear distinction is maintained between broker observations and authoritative system state:

```
┌────────────────────────────────────────────────────────┐
│   RabbitMQ 3.13 Quorum Queues (Observational Layer)   │
│   - Queue Depth, Message Rates, Consumer Counts        │
│   - Unacknowledged Messages, Redelivery Rates         │
│   - Ephemeral Telemetry (via RabbitMQ Management API) │
└───────────────────────────▲────────────────────────────┘
                            │ Telemetry Poll (Read-Only)
┌───────────────────────────┴────────────────────────────┐
│      Control Plane Dispatch Queue Inspector           │
│      (GridQueueAdminService)                           │
└───────────────────────────▲────────────────────────────┘
                            │ Authoritative Reconciliation
┌───────────────────────────┴────────────────────────────┐
│     PostgreSQL 18 HA Cluster (Authoritative State)     │
│     - transactional_outbox (Pending / Published)       │
│     - executions (Dispatched / Running / Completed)    │
│     - dlq_archive_records (Poison Message Archive)     │
└────────────────────────────────────────────────────────┘
```

### 6.2 Inspection Contracts across 8 Canonical Quorum Queues

The inspector monitors the 8 canonical Quorum Queues established in Phase 04 §2.1:
1. `openautomate.execution.dispatch`: Global test execution dispatch backlog.
2. `openautomate.execution.worker.<workerId>`: Worker-dedicated single-active-consumer queues.
3. `openautomate.execution.results`: Task completion callbacks from workers.
4. `openautomate.execution.cancellations`: Execution cancellation command stream.
5. `openautomate.worker.registration`: Worker discovery and registration requests.
6. `openautomate.worker.heartbeats`: High-frequency worker node heartbeat stream.
7. `openautomate.worker.lease-renewal`: Task lease extension requests.
8. `openautomate.dead-letter`: Broker dead-letter destination exchange and queue.

The inspector exposes: Ready message count, Unacknowledged message count, Active consumer count, Consumer channel state, and Oldest message timestamp.

### 6.3 Absolute Prohibition of `queue.purge` & Destructive Message Deletions

1. **Purge Prohibited**: Invoking AMQP `queue.purge` or HTTP `DELETE /api/queues/{vhost}/{name}/contents` is strictly disabled and blocked in production code. Any administrative attempt returns `403 Forbidden`.
2. **No Manual Acknowledgements**: Operators cannot manually ACK or NACK messages through the inspector.
3. **No Out-of-Band Message Injection**: Messages can only enter queues via the transactional outbox pattern. Direct publishing through the RabbitMQ management interface is prohibited by broker permissions.

---

## 7. Safe Diagnostic, Workspace & Artifact Maintenance Engine

The Workspace Maintenance Center gives DEV_ADMIN safe, auditable tools to reclaim storage while strictly preventing data loss or disruption to active test executions.

### 7.1 Orphaned Git Workspace Pruning & 6 Non-Bypassable Pre-Checks

Orphaned workspace pruning reclaims disk space on the Control Plane host by cleaning directories in `${OPENAUTOMATE_WORKSPACE_ROOT}` that have no associated project in PostgreSQL.

#### The 6 Non-Bypassable Pre-Checks:
Every candidate directory must pass all 6 checks sequentially before any filesystem mutation occurs:
1. **Primary Database Online Check**: PostgreSQL must be fully accessible and verified. If the database is unreachable or in read-only recovery mode, pruning fails closed immediately.
2. **Active Project Registry Check**: Directory name must match UUID regex (`^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$`). The Control Plane executes `SELECT id FROM projects WHERE id = :uuid`. If a matching project exists, pruning is aborted immediately.
3. **Active Concurrency & Lock Check**: `ProjectConcurrencyLockService` is queried. If any git lock, sync lock, or execution lease is held for the directory, pruning is rejected.
4. **Quarantine Age Grace Period Check**: Directory modification timestamp (`mtime`) must be older than 24 hours (`clock_timestamp() - mtime >= INTERVAL '24 hours'`). This prevents race conditions where a project workspace is actively being initialized during project creation.
5. **Path Containment & Symlink Traversal Rejection**: Real path resolution asserts that the target resolves strictly within `${OPENAUTOMATE_WORKSPACE_ROOT}`. Any symbolic links, relative paths (`..`), or external junction points cause immediate rejection.
6. **Atomic Quarantine Movement (Quarantine-First)**: The directory is **never** deleted directly. It is atomically moved (`Files.move`) into `${OPENAUTOMATE_WORKSPACE_ROOT}/.quarantine/{uuid}_{timestamp}`. Hard deletion is deferred to a secondary background sweeper that purges quarantined files after 7 days of inactivity.

### 7.2 Filesystem Safety, Path Containment & Symlink Traversal Rejection

All administrative file operations must enforce strict containment guarantees:
- **Canonical Storage Configuration**: Storage roots are obtained exclusively from configured properties `${OPENAUTOMATE_WORKSPACE_ROOT}` and `${OPENAUTOMATE_ARTIFACTS_DIR}`. Hard-coded file paths are prohibited.
- **Normalization & Symlink Validation**: Target paths are normalized via `Path.normalize().toRealPath()`. If `!realPath.startsWith(configuredRootPath)`, the operation raises `SecurityException` and logs a security violation.

### 7.3 Corrupted Artifact Detection & Active Execution Isolation

The Corrupted Artifact Sweeper scans `${OPENAUTOMATE_ARTIFACTS_DIR}` to detect integrity defects:
1. **Integrity Validation**: Computes streaming SHA-256 over files in `${OPENAUTOMATE_ARTIFACTS_DIR}` and compares them against `execution_artifacts.sha256_checksum` in PostgreSQL. Files with size 0 bytes or mismatched checksums are flagged as `CORRUPTED`.
2. **Active Execution Protection**: Before taking any action on an artifact, the Control Plane joins against `executions`:
   ```sql
   SELECT e.status FROM executions e JOIN execution_artifacts ea ON e.id = ea.execution_id WHERE ea.id = :artifactId;
   ```
   If execution status is `DISPATCHED` or `RUNNING`, the file is locked and cannot be moved or quarantined.
3. **Forensic Quarantine**: Corrupted files are moved to `${OPENAUTOMATE_ARTIFACTS_DIR}/.quarantine/{id}_{timestamp}.corrupt` for post-mortem forensics.

### 7.4 Disk Quota Thresholds, Per-Project Consumption & Retention Policy Governance

The maintenance engine provides storage governance across projects:
- **Per-Project Storage Calculation**: Aggregates `SUM(file_size_bytes)` from `execution_artifacts` grouped by `project_id`.
- **Configurable Retention Windows**: DEV_ADMIN can adjust per-project artifact retention:
  - Execution Summaries / JSON Reports: Minimum retention enforced = 90 days.
  - Screenshots / Har Logs: Minimum retention enforced = 14 days.
  - Video Recordings / Trace Bundles: Minimum retention enforced = 7 days.
- **Retention Hard Floors**: The API rejects any configuration that attempts to set retention below the mandatory minimum hard floors.
- **Auditability**: Modifying any retention policy appends `STORAGE_RETENTION_POLICY_MODIFIED` to `security_audit_events`.

---

## 8. Authoritative Administrative REST API & Audit Ledger Contracts

The Admin Operations Center exposes 22 authoritative REST endpoints. All endpoints require an active session and CSRF token (`X-XSRF-TOKEN`).

### 8.1 Administrative REST API Specifications (22 Endpoints)

| # | HTTP Method | Endpoint URI | Permitted Authority | Description | Audit Event Emitted |
| :-: | :--- | :--- | :---: | :--- | :--- |
| 1 | `GET` | `/api/v1/admin/workers` | `ROLE_DEV_ADMIN` | List all workers, statuses, concurrency, and lease health | None (Read-only) |
| 2 | `GET` | `/api/v1/admin/workers/{workerId}` | `ROLE_DEV_ADMIN` | Retrieve detailed telemetry and active tasks for a worker | None (Read-only) |
| 3 | `POST` | `/api/v1/admin/workers/{workerId}/drain` | `ROLE_DEV_ADMIN` | Initiate graceful draining of a worker node | `WORKER_DRAIN_INITIATED` |
| 4 | `GET` | `/api/v1/admin/queues` | `ROLE_DEV_ADMIN` | List all 8 Quorum Queues, depths, and message rates | None (Read-only) |
| 5 | `GET` | `/api/v1/admin/queues/{queueName}` | `ROLE_DEV_ADMIN` | Inspect detailed consumer channels and message backlog | None (Read-only) |
| 6 | `GET` | `/api/v1/admin/dlq/records` | `ROLE_DEV_ADMIN` | List archived dead-letter records with status filter | None (Read-only) |
| 7 | `GET` | `/api/v1/admin/dlq/records/{id}` | `ROLE_DEV_ADMIN` | Retrieve DLQ record metadata and lifecycle timestamps | None (Read-only) |
| 8 | `POST` | `/api/v1/admin/dlq/records/{id}/inspect` | `ROLE_DEV_ADMIN` | Decrypt (AES-256-GCM), verify SHA-256, and return redacted payload | `DLQ_MESSAGE_INSPECTED` |
| 9 | `POST` | `/api/v1/admin/dlq/records/{id}/replay` | `ROLE_DEV_ADMIN` | Replay dead-letter record into transactional outbox | `DLQ_MESSAGE_REPLAY_QUEUED` |
| 10 | `POST` | `/api/v1/admin/dlq/records/{id}/discard` | `ROLE_DEV_ADMIN` | Discard dead-letter record with mandatory reason | `DLQ_MESSAGE_DISCARDED` |
| 11 | `GET` | `/api/v1/admin/incidents` | `ROLE_DEV_ADMIN` | List durable incidents filtered by status and severity | None (Read-only) |
| 12 | `GET` | `/api/v1/admin/incidents/{id}` | `ROLE_DEV_ADMIN` | Retrieve incident details, logs/traces links, post-mortem notes | None (Read-only) |
| 13 | `POST` | `/api/v1/incidents/webhook` | `ANONYMOUS` (Webhook Token) | Alertmanager webhook notification receiver | None (System Ingestion) |
| 14 | `POST` | `/api/v1/admin/incidents/{id}/acknowledge`| `ROLE_DEV_ADMIN` | Acknowledge active incident | `INCIDENT_ACKNOWLEDGED` |
| 15 | `POST` | `/api/v1/admin/incidents/{id}/investigate`| `ROLE_DEV_ADMIN` | Mark incident under active operator investigation | `INCIDENT_INVESTIGATION_STARTED`|
| 16 | `POST` | `/api/v1/admin/incidents/{id}/resolve` | `ROLE_DEV_ADMIN` | Mark incident resolved with mitigation summary | `INCIDENT_RESOLVED` |
| 17 | `POST` | `/api/v1/admin/incidents/{id}/close` | `ROLE_DEV_ADMIN` | Close incident and record final post-mortem notes | `INCIDENT_CLOSED` |
| 18 | `GET` | `/api/v1/admin/logs/query` | `ROLE_DEV_ADMIN` | Execute platform-wide LogQL query via Loki Proxy | `DEV_ADMIN_CROSS_PROJECT_LOG_ACCESS` |
| 19 | `GET` | `/api/v1/auth/verify-dev-admin` | `ROLE_DEV_ADMIN` | Nginx edge subrequest verification for Grafana access | None (Read-only) |
| 20 | `GET` | `/api/v1/admin/maintenance/workspaces/orphans` | `ROLE_DEV_ADMIN` | Scan filesystem for orphaned project workspaces | None (Read-only) |
| 21 | `POST` | `/api/v1/admin/maintenance/workspaces/quarantine` | `ROLE_DEV_ADMIN` | Atomically quarantine verified orphaned workspace | `WORKSPACE_QUARANTINED` |
| 22 | `GET` | `/api/v1/admin/maintenance/storage/quotas` | `ROLE_DEV_ADMIN` | View per-project disk consumption and retention policies | None (Read-only) |

### 8.2 Standardized ProblemDetail Error Response Matrix

All error responses strictly adhere to RFC 7807 (`application/problem+json`):

```json
{
  "type": "https://openautomate.io/errors/ineligible-dlq-state",
  "title": "Conflict",
  "status": 409,
  "detail": "DLQ record 'a7b8c9d0-...' is in status 'REPLAY_QUEUED' and cannot be replayed.",
  "instance": "/api/v1/admin/dlq/records/a7b8c9d0-.../replay",
  "code": "DLQ_RECORD_NOT_ARCHIVED",
  "timestamp": "2026-11-08T18:45:00.123456Z",
  "correlation_id": "req-1a2b3c4d5e"
}
```

- **`400 Bad Request`**: Validation failure (missing required operator reason, malformed UUID, invalid LogQL syntax).
- **`401 Unauthorized`**: Unauthenticated request (missing or expired session cookie, invalid webhook token).
- **`403 Forbidden`**: Insufficient privileges (authenticated as `ROLE_ADMIN` or `ROLE_USER` attempting to invoke DEV_ADMIN API).
- **`404 Not Found`**: Target entity not found in PostgreSQL.
- **`409 Conflict`**: State machine concurrency collision (concurrent replay/discard, stale worker incarnation lease submission).
- **`422 Unprocessable Entity`**: Semantic validation failure (retention policy set below minimum threshold, active workspace quarantine attempted).
- **`429 Too Many Requests`**: Rate limit exceeded on log query proxy or webhook receiver.
- **`500 Internal Server Error`**: Unexpected system failure (AES-256-GCM integrity failure, file I/O corruption).
- **`503 Service Unavailable`**: Downstream dependency unavailable (RabbitMQ cluster unreachable, Loki daemon offline).

### 8.3 Append-Only Audit Logging in `security_audit_events`

Every mutating administrative action appends an immutable event to `security_audit_events` using the canonical schema from Phase 03 Table 26:
- `id`: Newly generated UUID (`gen_random_uuid()`).
- `event_type`: Categorical action string (e.g. `DLQ_MESSAGE_REPLAY_QUEUED`, `WORKER_DRAIN_INITIATED`, `INCIDENT_CLOSED`).
- `actor_user_id`: UUID of the authenticated DEV_ADMIN operator (or `NULL` for background system tasks).
- `actor_username`: Username of the operator (or `'system:outbox-relay'`, `'system:sweeper'`).
- `action`: High-level verb (`REPLAY`, `DRAIN`, `RESOLVE`, `QUARANTINE`).
- `entity_type`: Target entity (`DLQ_RECORD`, `WORKER`, `INCIDENT`, `WORKSPACE`).
- `entity_id`: UUID or string identifier of the target entity.
- `client_ip`: Client IPv4/IPv6 address extracted from request headers.
- `created_at`: `clock_timestamp()`.
- `metadata`: JSONB containing execution parameters, justification reasons, and correlation identifiers. **Strict Invariant**: Decrypted message payloads, passwords, and secrets are **NEVER** serialized into audit metadata.

---

## 9. Comprehensive Acceptance Scenarios & Design-Readiness Matrix

The following 22 acceptance scenarios define the exhaustive testing contracts required to verify Phase 08 implementation readiness.

| Scenario ID | Domain | Test Condition & Trigger | Expected System Behavior | Verification Assertion |
| :---: | :--- | :--- | :--- | :--- |
| **SCEN-08-01** | Authorization | Unauthenticated request to `GET /api/v1/admin/workers` | Intercepted by Spring Security filter chain | HTTP `401 Unauthorized`; empty response body. |
| **SCEN-08-02** | Authorization | User with `ROLE_ADMIN` attempts `POST /api/v1/admin/workers/{id}/drain` | Rejected by `@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")` | HTTP `403 Forbidden`; audit security warning emitted. |
| **SCEN-08-03** | Authorization | Direct REST invocation bypassing React frontend guards | Backend security filters independently assert `ROLE_DEV_ADMIN` | HTTP `403 Forbidden`; no UI bypass possible. |
| **SCEN-08-04** | Authorization | STOMP client sends `SUBSCRIBE` to `/topic/admin/workers` lacking DEV_ADMIN | `StompSecurityChannelInterceptor` intercepts frame | Frame dropped; STOMP `ERROR` frame sent; socket closed. |
| **SCEN-08-05** | Authorization | User attempts to subscribe to another user's session queue `/user/queue/task-1` | Inbound STOMP interceptor checks principal equality | Rejected with `403 Forbidden`; cross-user eavesdropping prevented. |
| **SCEN-08-06** | Worker Grid | DEV_ADMIN initiates drain on active worker (`POST .../drain`) | CAS updates worker status to `DRAINING`; AMQP drain command issued | HTTP `202 Accepted`; worker cancels dispatch consumer; active executions complete. |
| **SCEN-08-07** | Worker Grid | Worker active concurrency reaches zero during drain | Worker publishes `WorkerDrainCompletedEvent` and exits | Worker transitions to `OFFLINE` in Redis/PostgreSQL; exit code 0. |
| **SCEN-08-08** | Worker Grid | Draining worker exceeds 120s timeout with stuck browser | Host supervisor sends `SIGKILL`; lease sweeper detects timeout | Worker marked `FENCED`; in-flight executions marked `FAILED` with `OUTCOME_UNKNOWN` (zero blind redispatch). |
| **SCEN-08-09** | Worker Grid | Concurrent drain requests for same worker from two operators | Database conditional CAS serializes update | First request returns `202 Accepted`; second returns `200 OK` (already draining). |
| **SCEN-08-10** | DLQ Replay | Successful replay of archived poison message | Staged into outbox with new UUID & timestamp; DLQ marked `REPLAY_QUEUED` | HTTP `200 OK`; broker ACK triggers gated CTE marking `PUBLISHED` & `REPLAYED`. |
| **SCEN-08-11** | DLQ Replay | Concurrent replay requests for same DLQ record | Row locking `FOR UPDATE` serializes access | First request succeeds (`REPLAY_QUEUED`); second request receives `409 Conflict`. |
| **SCEN-08-12** | DLQ Replay | Concurrent replay and discard for same DLQ record | Row locking `FOR UPDATE` serializes access | Winner transitions record; loser receives `409 Conflict`. |
| **SCEN-08-13** | DLQ Replay | Replay publication exhausts 5 retries | Outbox relay failure handler catches exhaustion | Outbox marked `FAILED`; parent DLQ record reverts to `ARCHIVED`; failure appended to reason. |
| **SCEN-08-14** | Incidents | Duplicate firing alert received via Alertmanager webhook | Atomic UPSERT on `fingerprint` updates `updated_at` | HTTP `200 OK`; single incident record maintained without duplicates. |
| **SCEN-08-15** | Incidents | Alertmanager sends resolved alert while incident is `INVESTIGATING` | Control Plane detects status == `INVESTIGATING` | Status remains `INVESTIGATING`; resolution note appended; operator workflow preserved. |
| **SCEN-08-16** | Incidents | Grouped webhook containing 1 malformed alert and 4 valid alerts | Transaction executes with per-alert savepoints | Malformed alert rolled back and audited; 4 valid alerts ingested successfully (`200 OK`). |
| **SCEN-08-17** | Incidents | Delayed firing alert received (`startsAt <= existing.resolved_at`) | Timestamp comparison detects stale delivery | Alert safely discarded; audit note logged; incident status unmodified. |
| **SCEN-08-18** | Grafana Edge | Request to `/grafana/` with forged `X-WEBAUTH-USER: admin` header | Nginx edge proxy strips client headers before `auth_request` | Forged header erased; upstream receives verified identity from Control Plane. |
| **SCEN-08-19** | Grafana Edge | DEV_ADMIN user session revoked in Redis; operator navigates `/grafana/` | Nginx `auth_request` calls `/api/v1/auth/verify-dev-admin` | Control Plane returns `401 Unauthorized`; Nginx redirects browser to `/login`. |
| **SCEN-08-20** | Loki Proxy | Tenant user executes cross-project query via `GET .../logs/query` | Server-side LogQL AST visitor rewrites query | Tenant filters stripped; `| project_id = :authorizedId` injected; zero cross-project leakage. |
| **SCEN-08-21** | Maintenance | DEV_ADMIN attempts to quarantine directory of active project | 6 Pre-checks execute; Check 2 detects UUID exists in `projects` | Quarantine aborted; HTTP `422 Unprocessable Entity`; directory untouched. |
| **SCEN-08-22** | Maintenance | Path traversal attack (`/admin/maintenance/workspaces/quarantine?path=../../etc`) | Real path resolution checks containment within storage root | SecurityException raised; HTTP `400 Bad Request`; path rejected. |

---

## 10. Cross-Phase Dependencies & Phase 08 Completion Verdict

### 10.1 Upstream Contracts & Deferred Dependency Reconciliation

Phase 08 honors all upstream architectural contracts established in Phases 00–07 without requiring modifications to any protected documents:

1. **Phase 02 / 05 (`ROLE_DEV_ADMIN` Governance & STOMP Interceptors)**:
   - Fully satisfies `DEP-02-P08-01`: Replaced `@PreAuthorize("hasRole(...)")` with `@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")` across all endpoints; specified `StompSecurityChannelInterceptor` rules.
   - Fully satisfies `DEP-02-P08-02`: Specified React `<DevAdminRoute>` guard and UI navigation restrictions.
   - Fully satisfies `DEP-02-P08-03`: Specified `OutboundMessageSecurityInterceptor` and `AuthoritativeStompSessionRevalidationTask` with monotonic outage tracking.
2. **Phase 03 / 04 (DLQ Replay & Outbox Alignment)**:
   - Fully satisfies `DEP-03-P08-01`: Preserved 4-state lifecycle, AES-256-GCM verification, SHA-256 plaintext digest check, fresh outbox message generation, gated CTE broker ACK confirmation, and dual audit trail.
3. **Phase 03 (Incident Schema Reconciliation & Registration of `DEP-03-P08-02`)**:
   - Reconciled Phase 08 incident ingestion with canonical Phase 03 Table 32 DDL.
   - Formulated working immediate SQL that runs without errors against Phase 03.
   - Registered concrete downstream migration dependency `DEP-03-P08-02` in `migration/DEFERRED-CROSS-PHASE-DEPENDENCIES.md` for Flyway migration `V15__update_infrastructure_incidents_partial_unique.sql` (dropping global unique constraint, creating partial index `uq_incident_active_fingerprint`, and adding `labels JSONB`).

### 10.2 Final Design Completion Statement & Verdict

Phase 08 design specification is fully completed, cross-phase reconciled, and implementation-ready.

**Authoritative Phase 08 Verdict**:
> **`DESIGN COMPLETE WITH EXPLICIT DEFERRED DEPENDENCIES`**
>
> Phase 08 architectural design is complete. All operational interfaces, security gates, lifecycle engines, API contracts, and acceptance scenarios are fully specified. One explicit downstream dependency (`DEP-03-P08-02`) is registered in `migration/DEFERRED-CROSS-PHASE-DEPENDENCIES.md` to evolve the `infrastructure_incidents` unique constraint during database migration cutover. Phase 08 provides full operational and security clearance for **Phase 09: Docker & Deployment Architecture**.
