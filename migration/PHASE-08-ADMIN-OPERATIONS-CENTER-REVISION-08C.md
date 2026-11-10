# OpenAutomate — Migration Phase 08
## Application-Native Admin Operations Center & DEV_ADMIN Operational Experience
### Revision 08C (Authoritative Corrected Design Specification)

> **Phase**: 08  
> **Revision**: 08C (Focused Technical Corrections: Incident Generation Ordering, TOCTOU Filesystem Hardening, Worker Drain AMQP Lifecycle, Client-IP Proxy Boundary & Scenario Reconciliation)  
> **Status**: DESIGN COMPLETE — READY FOR INDEPENDENT DESIGN REVIEW  
> **Target Baseline**: OpenJDK 21 LTS | Spring Boot 4.1.2 GA (Spring Boot 3.3.5 Baseline) | PostgreSQL 18.3 | RabbitMQ 3.13+ | Redis 7.2+ | Playwright 1.49+  
> **Observability Stack**: Prometheus v3.13.5 LTS | Grafana 11.3.0 | Grafana Loki v3.2.0 (TSDB v13 store) | Grafana Tempo v2.6.0 | Grafana Alloy v1.21.3 Stable | Alertmanager v0.28.0  
> **Author**: OpenAutomate Architecture Group  
> **Date**: November 2026  

---

## 1. Executive Summary, System Architecture & Operational Scope Separation

Phase 08 defines the native administrative operational interface inside OpenAutomate. Operating strictly under the `ROLE_DEV_ADMIN` governance model established in Phase 02 (§7) and the PostgreSQL state foundation established in Phase 03 (§4, §5), the Admin Operations Center provides deep application-level control, real-time remediation, and incident post-mortems while maintaining a clean functional separation from external observability tooling:

- **Grafana's Role**: External infrastructure telemetry, long-term metric visualization, time-series analysis, and cluster resource aggregation.
- **OpenAutomate Operations Center Role**: Application-native operational interventions: draining workers, managing active dispatch queues, inspecting and replaying dead-letter messages, resolving durable incidents, and executing safe storage maintenance.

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
        subgraph TenantDashboards["Standard Project/Tenant Management (/management/*, /projects/*)"]
            A1["Users & Roles Management"]
            A2["Projects Provisioning"]
            A3["Teams & Memberships"]
            A4["Project Log Explorer (/projects/{id}/logs)"]
        end
    end

    subgraph SecurityGate["Security & Access Gate"]
        AuthFilter["Spring Security Filter Chain
(Browser Session + CSRF Protection)"]
        WebhookAuth["Alertmanager Webhook Auth Filter
(Token Header + CSRF Exception)"]
        StompInbound["StompSecurityChannelInterceptor
(Inbound CONNECT, SUBSCRIBE, SEND)"]
        StompOutbound["OutboundMessageSecurityInterceptor
& StompSessionRevalidationTask"]
        GrafanaVerify["Nginx auth_request Edge Gate
(GET /api/v1/auth/verify-dev-admin)"]
        LokiAstProxy["LokiLogProxyService
(Server-Side LogQL AST Visitor)"]
        TomcatValve["Tomcat RemoteIpValve
(Trusted Proxy Header Sanitizer)"]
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
(8 Canonical Quorum Queues)"]
        RedisCluster["Redis 7.2 Cluster
(Session Revocation & Worker Heartbeats)"]
        Storage["Storage Authority Root
(${OPENAUTOMATE_WORKSPACE_ROOT}
${OPENAUTOMATE_ARTIFACTS_DIR})"]
        GrafanaLoki["Grafana OSS & Loki v3.2.0
(Internal Docker Network telemetry-net)"]
    end

    DevAdminDashboards -->|Requires ROLE_DEV_ADMIN + CSRF| AuthFilter
    TenantDashboards -->|Requires ROLE_USER / ROLE_ADMIN + CSRF| AuthFilter
    UI -->|WebSocket STOMP| StompInbound
    StompInbound --> AuthFilter

    TomcatValve --> AuthFilter
    AuthFilter --> WorkerMgmtSvc
    AuthFilter --> QueueMgmtSvc
    AuthFilter --> DLQSvc
    AuthFilter --> IncidentSvc
    AuthFilter --> MaintSvc
    AuthFilter --> LokiAstProxy

    WebhookAuth -->|Alertmanager Machine Webhook| IncidentSvc

    WorkerMgmtSvc -->|1. Commit State & Outbox Command| Postgres
    WorkerMgmtSvc -.->|2. Async Outbox Relay| Rabbit
    WorkerMgmtSvc -.->|3. Derived Cache Update| RedisCluster

    QueueMgmtSvc -->|Authoritative Reconciliation| Postgres
    QueueMgmtSvc -.->|Read-Only Inspection| Rabbit

    DLQSvc -->|State & Outbox Transitions| Postgres
    DLQSvc -->|Encrypted Payloads| Storage

    IncidentSvc -->|Advisory Lock & Historical Check| Postgres
    MaintSvc --> Storage
    MaintSvc --> Postgres

    GrafanaVerify --> AuthFilter
    GrafanaVerify -.->|Injects X-WEBAUTH-USER / ROLE: Editor| GrafanaLoki
    LokiAstProxy -.->|Rewritten LogQL over telemetry-net| GrafanaLoki
```

### 1.1 Core Operational Invariants

1. **Strict Authority Isolation (`ROLE_DEV_ADMIN`)**: No administrative operational endpoint or STOMP destination can be accessed by standard platform administrators (`ROLE_ADMIN`) or standard users (`ROLE_USER`). All 21 administrative operational endpoints require `@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")` as mandated by Phase 02 §7.2 and deferred dependency `DEP-02-P08-01`. The Alertmanager webhook is an explicitly documented token-authenticated machine exception, and project log queries enforce tenant-scoped project authorization.
2. **PostgreSQL as Sole Authoritative State**: RabbitMQ queues and Redis telemetry provide observational and transient acceleration signals only. In-progress executions, worker leases, dead-letter records, and incident histories are authoritatively maintained in PostgreSQL 18 with full transactional ACID guarantees. Redis is never updated prior to PostgreSQL commit.
3. **Immutability of Evidence & Audit Trail**: Original failure evidence in DLQ records and security audit logs is physically protected by PostgreSQL database triggers (`trg_protect_dlq_original_evidence`, `trg_prevent_dlq_deletion`, `trg_prevent_audit_tampering`) and strict role permission revocations (`REVOKE UPDATE, DELETE, TRUNCATE ... FROM openautomate_app`).
4. **Zero Destructive Blind Interventions**: Destructive operations such as production queue purging (`queue.purge`), blind task redispatch on worker failure, or direct workspace deletion without pre-validation and quarantine are strictly prohibited.
5. **Fail-Closed Perimeter Defense**: Direct external network access to Grafana OSS, Grafana Loki, or RabbitMQ Management APIs is blocked. All external interaction flows through authenticated Control Plane proxies or Nginx edge authentication gates with strict trusted-proxy boundaries.

---

## 2. Dashboard Transition, Centralized Authorization Registry & Security Gate

OpenAutomate enforces strict operational segregation between tenant/business administration (`/management/*`), project workspace features (`/projects/*`), and infrastructure/developer operations (`/admin/*`). The 5 platform-level operational dashboards transition as follows:

| Dashboard Name | Former URL | Transition Decision | Permitted Role | Enforcement Mechanism |
| :--- | :--- | :---: | :---: | :--- |
| **Grid Workers** | `/admin/grid-workers` | **RETAIN & ENHANCE** | `ROLE_DEV_ADMIN` ONLY | Backend `@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")`; React `<DevAdminRoute>`. Standard `ROLE_ADMIN` access revoked with `403 Forbidden`. |
| **Dispatch Queue** | `/admin/grid-queue` | **RETAIN & ENHANCE** | `ROLE_DEV_ADMIN` ONLY | Backend `@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")`; React `<DevAdminRoute>`. Standard `ROLE_ADMIN` access revoked with `403 Forbidden`. |
| **Application Log Explorer** | `/admin/logs` | **REPLACE (with Loki Proxy)** | `ROLE_DEV_ADMIN` ONLY | Replaces legacy disk log tailing with Control Plane proxy to Grafana Loki v3.2.0 over `telemetry-net`. Platform-wide query scope with mandatory audit logging. |
| **Workspace Maintenance** | `/admin/maintenance` | **RETAIN** | `ROLE_DEV_ADMIN` ONLY | Prunes orphaned workspaces, quarantines corrupted artifacts, manages per-project retention floors. Standard `ROLE_ADMIN` access revoked with `403 Forbidden`. |
| **System Health & Incidents** | `/admin/incidents` | **MERGE & ENHANCE** | `ROLE_DEV_ADMIN` ONLY | Merged into Unified Health & Incident Center bridging Alertmanager webhooks with durable PostgreSQL records. Standard `ROLE_ADMIN` access revoked with `403 Forbidden`. |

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
- **WebSocket Handshake**: Validates the HTTP session cookie (`JSESSIONID`) or Bearer token, enforces same-origin validation, and checks CSRF handshake headers.
- **CONNECT Frame**: Validates authentication credentials and establishes principal context.
- **SUBSCRIBE Frame**: Implements destination-based authorization:
  - Destination `/topic/admin/**`: Strictly requires `ROLE_DEV_ADMIN`. Subscription from standard users is rejected with a STOMP `ERROR` frame and immediate socket termination.
  - Destination `/topic/project/{projectId}/**`: Checks tenant authorization; user must have `VIEW` access to the project.
  - Destination `/user/queue/**`: Strictly scoped to the authenticated session's unique principal name.
- **SEND Frame**: Operators cannot publish directly to arbitrary broadcast topics. Command destinations (`/app/admin/**`) require `ROLE_DEV_ADMIN` and validate payload schemas.

#### 2.2.2 Outbound Channel Security & Active Session Revalidation (`DEP-02-P08-03`)
Configured on `clientOutboundChannel` to prevent cross-tenant data leaks and enforce mid-session role revocations:
- **Pre-Send Verification**: Inspects outbound messages and verifies that destination tokens or user identifiers match the target session principal.
- **`AuthoritativeStompSessionRevalidationTask`**: Periodic background task (runs every 30 seconds):
  1. Queries PostgreSQL database for active session credentials and assigned platform authorities.
  2. If an operator's `ROLE_DEV_ADMIN` authority was revoked, the task immediately sends a STOMP disconnect frame, destroys the WebSocket session, and emits `DEV_ADMIN_SESSION_TERMINATED_ROLE_REVOCATION` to `security_audit_events`.
  3. **Database Outage Resilience**: Uses monotonic elapsed time (`System.nanoTime()`). If PostgreSQL is temporarily unreachable for <= 15 seconds, existing active STOMP sessions are preserved. If the database outage exceeds 15 seconds, all administrative STOMP sessions are closed defensively (*fail-closed*).

### 2.3 Hardened Grafana Auth Proxy & Least-Privilege Role Mapping

To provide deep telemetry exploration without exposing Grafana OSS administrative interfaces or credentials:

1. **Least-Privilege Role Mapping**: When DEV_ADMIN operators access `/grafana/`, Nginx verifies authentication via internal subrequest (`auth_request /api/v1/auth/verify-dev-admin`). Upon HTTP 200 OK, Nginx injects:
   - `X-WEBAUTH-USER: <operator_username>`
   - `X-WEBAUTH-ROLE: Editor`
   Operators are strictly granted Grafana **`Editor`** role (dashboard creation, viewing, query exploration) rather than Grafana `Admin`. This prevents DEV_ADMIN operators from modifying Grafana data sources, user directories, or alerting engine configurations.
2. **Nginx Header Sanitization**: Untrusted external requests arriving at the Nginx edge proxy have all client-supplied `X-WEBAUTH-*` headers completely stripped and overwritten:
   ```nginx
   location /grafana/ {
       auth_request /api/v1/auth/verify-dev-admin;
       auth_request_set $auth_user $upstream_http_x_auth_user;
       
       # Strip untrusted client headers
       proxy_set_header X-WEBAUTH-USER "";
       proxy_set_header X-WEBAUTH-ROLE "";
       
       # Inject verified identity from Control Plane subrequest
       proxy_set_header X-WEBAUTH-USER $auth_user;
       proxy_set_header X-WEBAUTH-ROLE "Editor";
       
       proxy_pass http://openautomate-grafana:3000/;
   }
   ```
3. **Perimeter Network Isolation**: Grafana port 3000 is **not** published to the host or external networks; it is bound exclusively to the internal Docker network `telemetry-net`.

### 2.4 Server-Side Loki AST Rewriter & Dual Endpoint Architecture

OpenAutomate integrates Grafana Loki v3.2.0 (TSDB v13 store) through a secure server-side proxy (`LokiLogProxyService`) over `telemetry-net`. To balance platform-wide operational diagnostics with tenant data isolation:

1. **Dual REST Endpoint Strategy**:
   - **`POST /api/v1/admin/logs/query` (Platform-Wide Explorer)**:
     - Access restricted to `ROLE_DEV_ADMIN`.
     - Permits cross-project log queries across all services (`openautomate-backend`, `openautomate-worker`, `openautomate-engine`).
     - Every execution logs an audit event: `DEV_ADMIN_CROSS_PROJECT_LOG_ACCESS` in `security_audit_events` recording query parameters, duration, and target time range.
   - **`POST /api/v1/projects/{projectId}/logs/query` (Tenant-Scoped Explorer)**:
     - Available to standard tenant users possessing `ROLE_USER` or `ROLE_ADMIN` with `VIEW` project permissions.
     - Enforces project boundary at the parser level via AST rewriting.
2. **LogQL AST Parser & Forced Scope Injection**:
   - Client LogQL queries are parsed into an Abstract Syntax Tree (AST) before transmission to Loki.
   - For tenant queries, the AST visitor walks the filter stream and forcibly injects label matchers:
     `{project_id="<authorizedProjectId>"}`.
   - Any client attempt to inject conflicting project matchers (`project_id="other"`), regex bypasses (`project_id=~".*"`), or strip project labels is stripped and replaced with the authorized tenant project ID.
   - Queries exceeding 30-day time spans or requesting over 5,000 log lines are capped automatically.

---

## 3. Dead-Letter Queue (DLQ) Management & High-Assurance Replay Engine

The DLQ Replay Center provides safe diagnostic inspection, privacy redaction, and transactional replay of failed messages, fully satisfying Phase 03 §4.2 and deferred dependency `DEP-03-P08-01`.

### 3.1 Operator Workflow & Sequence Diagram

```mermaid
sequenceDiagram
    autonumber
    participant DA as DEV_ADMIN (UI)
    participant CP as Control Plane (DLQManagementService)
    participant DB as PostgreSQL 18 HA
    participant Storage as Storage Authority (${OPENAUTOMATE_ARTIFACTS_DIR}/dlq)
    participant RMQ as RabbitMQ (Exchange: openautomate.execution.control)

    DA->>CP: GET /api/v1/admin/dlq/records?status=ARCHIVED
    CP->>DB: SELECT * FROM dlq_archive_records WHERE status = 'ARCHIVED' ORDER BY created_at DESC;
    DB-->>CP: List of archived records
    CP-->>DA: HTTP 200 OK (Metadata, failure_reason, payload_sha256)

    DA->>CP: POST /api/v1/admin/dlq/records/{id}/inspect
    CP->>DB: SELECT * FROM dlq_archive_records WHERE id = :id FOR UPDATE;
    CP->>Storage: Read encrypted payload file ({id}.{claimToken}.enc)
    CP->>CP: AES-256-GCM Decrypt + Verify GCM Tag
    CP->>CP: SHA-256(plaintext) == payload_sha256 Verification
    CP->>CP: Recursive Privacy Visitor (Redact passwords, tokens, API keys)
    CP->>DB: INSERT INTO security_audit_events (event_type, target_resource, target_id, ...) VALUES ('DLQ_MESSAGE_INSPECTED', 'dlq_archive_records', :id, ...);
    CP-->>DA: HTTP 200 OK (Redacted JSON Payload, headers, provenance)

    alt DEV_ADMIN Selects "Replay Message"
        DA->>CP: POST /api/v1/admin/dlq/records/{id}/replay (Body: { "reason": "Worker bug patched" })
        CP->>DB: BEGIN TRANSACTION (SERIALIZABLE / READ COMMITTED);
        CP->>DB: SELECT * FROM dlq_archive_records WHERE id = :id FOR UPDATE;
        Note over CP,DB: If status != 'ARCHIVED', ROLLBACK and return 409 Conflict
        CP->>DB: INSERT INTO transactional_outbox (id, aggregate_type, aggregate_id, event_type, exchange_name, routing_key, payload, event_timestamp, status, created_at, replayed_from_dlq_record_id) VALUES (:newOutboxId, :aggType, :aggId, :eventType, :exchange, :routingKey, :payloadBytes, clock_timestamp(), 'PENDING', clock_timestamp(), :id);
        CP->>DB: UPDATE dlq_archive_records SET status = 'REPLAY_QUEUED', replayed_at = clock_timestamp(), replayed_by = :userId, replay_reason = :reason, replayed_as_message_id = :newOutboxId WHERE id = :id;
        CP->>DB: INSERT INTO security_audit_events (id, event_type, actor_user_id, actor_username, target_resource, target_id, client_ip, user_agent, description, metadata, created_at) VALUES (gen_random_uuid(), 'DLQ_MESSAGE_REPLAY_QUEUED', :userId, :username, 'dlq_archive_records', :id, :clientIp, :userAgent, 'DLQ message replay queued by operator', jsonb_build_object('outbox_id', :newOutboxId, 'reason', :reason), clock_timestamp());
        CP->>DB: COMMIT;
        CP-->>DA: HTTP 200 OK (Status: REPLAY_QUEUED, newOutboxId: :newOutboxId)
        
        Note over CP,RMQ: Asynchronous Outbox Relay relays message to RabbitMQ...
        CP->>RMQ: basic.publish(exchange, routingKey, payload) with publisher confirm
        RMQ-->>CP: basic.ack from broker
        CP->>DB: Execute Gated CTE with Pre-Commit Count Validation (OutboxRelayService):
        Note over CP,DB: Atomically updates outbox to PUBLISHED, parent DLQ to REPLAYED,<br/>and inserts DLQ_MESSAGE_REPLAYED audit record.<br/>Asserts outbox_count == 1 AND dlq_count == 1 AND audit_count == 1.
    else DEV_ADMIN Selects "Discard Message"
        DA->>CP: POST /api/v1/admin/dlq/records/{id}/discard (Body: { "reason": "Malformed payload discarded" })
        CP->>DB: BEGIN TRANSACTION;
        CP->>DB: SELECT * FROM dlq_archive_records WHERE id = :id FOR UPDATE;
        Note over CP,DB: If status != 'ARCHIVED', ROLLBACK and return 409 Conflict
        CP->>DB: UPDATE dlq_archive_records SET status = 'DISCARDED', discarded_at = clock_timestamp(), discarded_by = :userId, discard_reason = :reason WHERE id = :id;
        CP->>DB: INSERT INTO security_audit_events (id, event_type, actor_user_id, actor_username, target_resource, target_id, client_ip, user_agent, description, metadata, created_at) VALUES (gen_random_uuid(), 'DLQ_MESSAGE_DISCARDED', :userId, :username, 'dlq_archive_records', :id, :clientIp, :userAgent, 'DLQ message discarded by operator', jsonb_build_object('reason', :reason), clock_timestamp());
        CP->>DB: COMMIT;
        CP-->>DA: HTTP 200 OK (Status: DISCARDED)
    end
```

### 3.2 Four-State DLQ Lifecycle & Semantics of `REPLAYED`

In accordance with Phase 03 Table 31, every dead-lettered message transitions across a strictly validated 4-state lifecycle:

```mermaid
stateDiagram-v2
    [*] --> ARCHIVED : Failed 5th retry (Outbox) or swept after 10 claims (Lease) or delivery-limit exhausted (RabbitMQ)
    ARCHIVED --> REPLAY_QUEUED : Operator initiates replay (Fresh Outbox UUID staged)
    ARCHIVED --> DISCARDED : Operator discards poison message (with mandatory reason)
    REPLAY_QUEUED --> REPLAYED : Outbox relay receives broker ACK (Gated CTE commits)
    REPLAY_QUEUED --> ARCHIVED : Outbox relay exhausts 5 retries (Reverts to ARCHIVED)
    REPLAYED --> [*]
    DISCARDED --> [*]
```

#### Operational Meaning of `REPLAYED` vs. Execution Semantics:
In OpenAutomate, `REPLAYED` strictly denotes that the event was **republished and durably accepted by the RabbitMQ broker** (confirmed broker ACK received). It does **not** denote that downstream test execution or Playwright browser actions have completed:
- **`REPLAYED` (DLQ Record)**: Certifies that the replayed message has been handed off to RabbitMQ and acknowledged by the broker.
- **`PUBLISHED` (Transactional Outbox)**: Certifies that the outbox row has completed relay to the broker.
- **`inbox_consumed_events`**: Tracks whether the downstream consumer received and claimed the message.
- **`executions.status` (`RUNNING`, `PASSED`, `FAILED`, `ERROR`)**: Tracks the actual business outcome of browser automation.

#### Database Protection Triggers:
1. **Evidence Immutability Trigger (`trg_protect_dlq_original_evidence`)**: Prevents any UPDATE mutation to `id`, `original_message_id`, `exchange_name`, `routing_key`, `failure_reason`, `encrypted_payload_storage_path`, `payload_sha256`, or `created_at`. Any attempt raises exception `dlq_archive_records original evidence columns are strictly immutable`.
2. **Deletion Protection Trigger (`trg_prevent_dlq_deletion`)**: Unconditionally rejects `DELETE FROM dlq_archive_records` under application database roles (`openautomate_app`), preserving all historical failure evidence.

### 3.3 Payload Inspection, AES-256-GCM Verification & Recursive Privacy Masking

Inspection allows operators to diagnose failure causes without exposing sensitive customer data:
1. **Path Containment Check**: The path in `encrypted_payload_storage_path` is normalized and verified to reside strictly within `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/`. Path traversal sequences (`..`) and symbolic links are rejected with `400 Bad Request`.
2. **AES-256-GCM Decryption**: The payload file `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/{id}.{claimToken}.enc` is decrypted using the platform AES-256-GCM master key. The GCM authentication tag is validated; if authentication fails, an audit event `DLQ_PAYLOAD_INTEGRITY_FAILURE` is emitted and the request is rejected with `500 Internal Server Error`.
3. **Plaintext SHA-256 Digest Verification**: Phase 03 §4.1.4 explicitly defines `payload_sha256` as the SHA-256 digest of the original unencrypted message payload. The decrypted plaintext is hashed and compared against `payload_sha256`. If mismatched, decryption aborts immediately.
4. **Recursive Privacy Masking**: Before returning payload JSON to the operator's browser, a recursive JSON visitor inspects all keys across objects, nested arrays, and transport headers using a case-insensitive regex pattern:
   `(?i).*(password|token|secret|authorization|apikey|cookie|credential|private_key).*`
   Any matching key has its value masked with `"[REDACTED]"`.
5. **Zero Log Decryption**: Decrypted message payloads are never logged or persisted in unencrypted form.

### 3.4 Fresh-Identity Replay Protocol & Canonical CloudEvents Alignment

When an operator replays an archived message:
1. **Fresh Outbox Message Identity**: A brand new row is created in `transactional_outbox` with a freshly generated UUID (`id = gen_random_uuid()`).
2. **Canonical CloudEvents Timestamp**: `event_timestamp = clock_timestamp()` is set to current time. This guarantees that downstream consumers reading CloudEvents canonical `time` evaluate the message against the 7-day retention horizon legitimately.
3. **Payload Fidelity & Metadata Preservation**:
   - The message payload body is preserved with 100% byte fidelity.
   - Core correlation identifiers (`correlationid`, `datacontenttype`) are preserved.
   - W3C trace context (`traceparent`, `tracestate`) is preserved if valid, with a new span ID generated for the replay dispatch.
   - Replay provenance is added: `replayedFromMessageId = original_message_id`.
   - Stale transport headers (e.g. dead-letter headers, delivery counts, previous consumer tags) are stripped.
4. **Relational Linkage**: The outbox record stores foreign key `replayed_from_dlq_record_id = :id`. The DLQ record stores `replayed_as_message_id = :newOutboxId`.
5. **Idempotency & Concurrency**: The DLQ record is locked `SELECT ... FOR UPDATE`. If the record is already in `REPLAY_QUEUED`, `REPLAYED`, or `DISCARDED`, the transaction is rolled back and the request fails with `409 Conflict`.

### 3.5 Outbox Relay Confirmation, Gated CTE & Atomic Rollback Protocol

When `OutboxRelayService` publishes the staged message and receives an AMQP publisher confirmation (`basic.ack`), it executes an atomic multi-CTE transaction with pre-commit count validation:

```sql
WITH published_outbox AS (
    UPDATE transactional_outbox
    SET status = 'PUBLISHED',
         published_at = clock_timestamp(),
         updated_at = clock_timestamp(),
         claim_expires_at = NULL,
         claim_owner = NULL,
         last_error = NULL
    WHERE id = :outboxId
      AND claim_token = :claimToken
      AND claim_owner = :relayNodeId
    RETURNING id, replayed_from_dlq_record_id
),
updated_dlq AS (
    UPDATE dlq_archive_records d
    SET status = 'REPLAYED'
    FROM published_outbox p
    WHERE d.id = p.replayed_from_dlq_record_id
      AND d.status = 'REPLAY_QUEUED'
    RETURNING d.id, d.replayed_by, d.original_message_id
),
ins_audit AS (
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
    CROSS JOIN published_outbox p
    RETURNING id
)
SELECT
    (SELECT count(*) FROM published_outbox) AS outbox_updated_count,
    (SELECT count(*) FROM updated_dlq) AS dlq_updated_count,
    (SELECT count(*) FROM ins_audit) AS audit_inserted_count;
```

#### Pre-Commit Verification & Atomic Rollback Algorithm:
The query executes inside an active Spring `TransactionTemplate` callback before commit:
```java
return transactionTemplate.execute(status -> {
    AckProjection counts = outboxRepository.executeFencedAckTransition(outboxId, claimToken, relayNodeId);

    // Case 1: Fenced Out (Lease expired or claimed by another node)
    if (counts.outboxUpdatedCount() == 0) {
        return RelayAckResult.FENCED_OUT;
    }

    // Case 2: Ordinary Outbox Event (replayed_from_dlq_record_id IS NULL)
    if (replayedFromDlqRecordId == null) {
        if (counts.outboxUpdatedCount() == 1 && counts.dlqUpdatedCount() == 0 && counts.auditInsertedCount() == 0) {
            return RelayAckResult.SUCCESS;
        }
        status.setRollbackOnly();
        throw new InconsistentLifecycleStateException(
            "Ordinary outbox ACK touched unexpected DLQ or audit records: " + counts);
    }

    // Case 3: Replayed Outbox Event (replayed_from_dlq_record_id IS NOT NULL)
    if (counts.outboxUpdatedCount() == 1 && counts.dlqUpdatedCount() == 1 && counts.auditInsertedCount() == 1) {
        return RelayAckResult.SUCCESS;
    }

    // Failsafe Rollback: If parent DLQ record was not in REPLAY_QUEUED or audit insert failed
    status.setRollbackOnly();
    throw new InconsistentLifecycleStateException(
        "Replayed outbox ACK failed to transition parent DLQ to REPLAYED or insert audit record: " + counts);
});
```

#### Recovery from Lost Publisher Confirmations:
If RabbitMQ accepted the message but the publisher confirmation was lost, or the relay node crashed before committing the transaction:
1. The outbox row remains in PostgreSQL with `claim_expires_at`.
2. When the lease expires, `OutboxExpiredClaimSweeper` reclaims the row and resets `status = 'PENDING'`.
3. The relay republishes the event with the **same stable outbox ID**.
4. Downstream consumers employ the idempotent inbox pattern (`inbox_consumed_events`, Phase 03 Table 30). If the message ID was already consumed, the duplicate message is acknowledged and discarded safely without duplicate business execution.

### 3.6 Publication Retry Exhaustion vs. Abandoned Claims

OpenAutomate clearly distinguishes between active publication failure retries and abandoned claim lease sweeps:
1. **Active Publication Failure Retries (`retry_count >= 5`)**:
   - Managed by `OutboxRelayService`. When AMQP publishing returns a NACK or connection error, `retry_count` is incremented.
   - If `retry_count >= 5`, the outbox row transitions to `FAILED`.
   - The parent DLQ record reverts from `REPLAY_QUEUED` back to `ARCHIVED`:
     ```sql
     UPDATE dlq_archive_records
     SET status = 'ARCHIVED',
         replay_reason = replay_reason || E'\n[System] Replay publication failed after 5 broker retries at ' || to_char(clock_timestamp(), 'YYYY-MM-DD HH24:MI:SS UTC')
     WHERE id = :id
       AND status = 'REPLAY_QUEUED';
     ```
   - Original failure evidence remains 100% immutable. The message becomes eligible for operator re-triage.
2. **Abandoned Claim Sweeps (`attempt_count >= 10`)**:
   - Managed by `OutboxExpiredClaimSweeper`. When a relay node claims an outbox row but crashes before completing publication, the lease expires.
   - If an outbox row's lease expires and is reclaimed 10 times (`attempt_count >= 10`), it is classified as a poison outbox message. The sweeper transitions the outbox row to `DEAD_LETTER` and creates a corresponding record in `dlq_archive_records`.
3. **RabbitMQ Delivery Limit Exhaustion (`x-delivery-limit: 3`)**:
   - Managed by RabbitMQ broker on Quorum Queues. When a worker consumer nacks or crashes during message processing 3 times, RabbitMQ routes the message to `openautomate.dead-letter.direct`, which enqueues to `queue.platform.dead-letter`. `DLQArchiverService` encrypts the payload to disk and creates an initial `ARCHIVED` record in `dlq_archive_records`.

---

## 4. Durable Incident Management Center & Webhook Processing Engine

The Incident Management Center bridges transient Prometheus / Alertmanager alerts with durable operational records in PostgreSQL, enabling post-mortem documentation and SLA tracking.

### 4.1 Schema Evolution & Dependency `DEP-03-P08-02` Reconciliation

Phase 08 incident management operates across two distinct schema milestones:

#### Pre-Migration Milestone (Canonical Phase 03 Table 32 DDL):
Table `infrastructure_incidents` exists with columns: `id`, `fingerprint`, `incident_type`, `severity`, `source_service`, `title`, `description`, `status`, `acknowledged_by`, `acknowledged_at`, `resolved_by`, `resolved_at`, `resolution_notes`, `created_at`, `updated_at`, with global unique constraint `uk_infrastructure_incidents_fingerprint UNIQUE (fingerprint)`.
- Firing alert upserts serialize alert labels and timestamps into `description`.
- Global unique constraint requires immediate SQL:
  ```sql
  INSERT INTO infrastructure_incidents (
      id, fingerprint, incident_type, severity, source_service, title, description, status, created_at, updated_at
  ) VALUES (
      gen_random_uuid(), :fingerprint, 'ALERTMANAGER_ALERT', :severity, :sourceService, :title, :descriptionAndLabels, 'OPEN', clock_timestamp(), clock_timestamp()
  )
  ON CONFLICT (fingerprint) DO UPDATE SET
      updated_at = clock_timestamp(),
      severity = EXCLUDED.severity,
      title = EXCLUDED.title,
      description = EXCLUDED.description
  WHERE infrastructure_incidents.status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING');
  ```

#### Post-Migration Milestone (`DEP-03-P08-02` Flyway Migration `V15`):
To allow recurring alert flare-ups across time without overwriting closed post-mortems, Phase 08 authoritatively owns and executes Flyway migration `V15__update_infrastructure_incidents_partial_unique.sql` during deployment cutover:
```sql
-- Step 1: Add columns as NULLable first
ALTER TABLE infrastructure_incidents
    ADD COLUMN IF NOT EXISTS labels JSONB,
    ADD COLUMN IF NOT EXISTS first_seen_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS last_seen_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS alertmanager_resolved_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS post_mortem_notes TEXT;

-- Step 2: Backfill historical timestamps from Phase 03 columns
UPDATE infrastructure_incidents
    SET first_seen_at = created_at,
        last_seen_at = updated_at
    WHERE first_seen_at IS NULL;

-- Step 3: Apply NOT NULL constraints and defaults for future inserts
ALTER TABLE infrastructure_incidents
    ALTER COLUMN first_seen_at SET NOT NULL,
    ALTER COLUMN first_seen_at SET DEFAULT clock_timestamp(),
    ALTER COLUMN last_seen_at SET NOT NULL,
    ALTER COLUMN last_seen_at SET DEFAULT clock_timestamp();

-- Step 4: Drop table-wide unique constraint to allow multi-generation incidents
ALTER TABLE infrastructure_incidents
    DROP CONSTRAINT IF EXISTS uk_infrastructure_incidents_fingerprint;

-- Partial Unique Index: Guarantees at most ONE active incident per alert fingerprint
CREATE UNIQUE INDEX IF NOT EXISTS idx_infrastructure_incidents_active_fingerprint
    ON infrastructure_incidents (fingerprint)
    WHERE status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING');
```

### 4.2 Separation of Event Timestamps vs. Processing Timestamps

Phase 08 strictly separates event timestamps from database processing timestamps:
- **`startsAt` (Event Timestamp)**: Alert start time parsed from Alertmanager payload ISO 8601 string. Stored in `first_seen_at` (initial) and `last_seen_at` (updates).
- **`endsAt` (Event Timestamp)**: Alert resolution time parsed from Alertmanager payload ISO 8601 string. Stored in `alertmanager_resolved_at`.
- **`created_at` (Processing Timestamp)**: Database record creation time (`clock_timestamp()`).
- **`updated_at` (Processing Timestamp)**: Database record modification time (`clock_timestamp()`).
- **`resolved_at` (Operator Timestamp)**: Timestamp when an operator or system manually transitions status to `RESOLVED`.
- **`effective_resolution_ts` (Evaluation Timestamp)**: Highest authoritative resolution boundary of an incident generation:
  `COALESCE(alertmanager_resolved_at, resolved_at, updated_at)`.

### 4.3 High-Assurance Alert Generation Ordering & Historical Stale-Event Rejection

#### 4.3.1 The Stale Firing Generation Race Condition
The partial unique index `idx_infrastructure_incidents_active_fingerprint` only indexes rows where `status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING')`. When an incident transitions to `RESOLVED` or `CLOSED`, it falls outside the index predicate.
If a network delay or queue retry causes an old firing alert packet (e.g. `startsAt = 09:00`) to arrive **after** that generation was already resolved (e.g. at `10:00`), an unconstrained UPSERT would observe zero active rows, find no conflict in the partial unique index, and erroneously insert a brand-new `OPEN` incident for an event that has already been remediated.

#### 4.3.2 Transactionally Safe Ordering Architecture
To eliminate race conditions, out-of-order deliveries, and accidental resurrections of resolved alert generations, the Control Plane executes a 4-step coordinated ordering protocol:

```mermaid
flowchart TD
    Start["Incoming Alertmanager Notification (fingerprint, status, startsAt/endsAt)"] --> AdvLock["Step 1: Acquire Transaction Advisory Lock
pg_advisory_xact_lock(hashtext(:fingerprint))"]
    AdvLock --> QueryHist["Step 2: Query Latest Historical Incident
(across ALL statuses, ordered by resolution/activity DESC)"]
    QueryHist --> Decision{"Latest Incident Exists?"}

    Decision -- No --> FreshInsert["Step 4A: Genuinely New Incident
INSERT INTO infrastructure_incidents (status = 'OPEN', first_seen_at = startsAt...)"]
    
    Decision -- Yes --> CheckStatus{"Latest Status IN
('RESOLVED', 'CLOSED')?"}

    CheckStatus -- Yes --> EvalGen{"Incoming Notification
is FIRING AND
startsAt <= effective_resolution_ts?"}
    EvalGen -- True (Delayed Stale Firing) --> DiscardStale["Step 3A: Discard Stale Notification
Log diagnostic audit event; Return HTTP 200 OK.
Zero database rows mutated; No incident created."]
    EvalGen -- False (New Generation) --> InsertNewGen["Step 3B: Genuinely New Alert Generation
INSERT INTO infrastructure_incidents (status = 'OPEN', first_seen_at = startsAt...)
Partial index guarantees no active conflict."]

    CheckStatus -- No (Active Incident Exists) --> HandleActive["Step 3C: Active Incident Progression
If FIRING: Update last_seen_at = GREATEST(last_seen_at, startsAt); Preserve ACKNOWLEDGED/INVESTIGATING.
If RESOLVED: Set alertmanager_resolved_at = endsAt.
If INVESTIGATING: Preserve operator status.
If OPEN/ACKNOWLEDGED: Transition to RESOLVED."]

    FreshInsert --> Commit["Step 4: Commit Transaction & Release Advisory Lock"]
    DiscardStale --> Commit
    InsertNewGen --> Commit
    HandleActive --> Commit
```

#### 4.3.3 Coordinated 4-Step Ordering Algorithm:

1. **Step 1: Transaction-Scoped Per-Fingerprint Advisory Lock**:
   Every webhook transaction immediately executes:
   ```sql
   SELECT pg_advisory_xact_lock(hashtext(:fingerprint));
   ```
   This serializes all concurrent firing and resolved notifications for the exact same fingerprint at the database engine level without creating table-wide locks or deadlocks across different alerts. The lock is automatically released upon transaction COMMIT or ROLLBACK.
2. **Step 2: Historical Generation Query**:
   Under the advisory lock, the Control Plane queries the latest generation for this fingerprint across **all** historical lifecycle states:
   ```sql
   SELECT id, status, first_seen_at, last_seen_at, alertmanager_resolved_at, resolved_at, created_at, updated_at
   FROM infrastructure_incidents
   WHERE fingerprint = :fingerprint
   ORDER BY GREATEST(last_seen_at, COALESCE(alertmanager_resolved_at, '-infinity'::timestamptz)) DESC, created_at DESC
   LIMIT 1;
   ```
3. **Step 3: Stale Generation vs. New Generation Evaluation**:
   - **Case A: Latest Incident is `RESOLVED` or `CLOSED`**:
     Compute `effective_resolution_ts = COALESCE(alertmanager_resolved_at, resolved_at, updated_at)`.
     - **Delayed Stale Firing Notification (`startsAt <= effective_resolution_ts`)**: The alert start time predates or equals the latest resolution boundary. It represents a delayed network packet belonging to the past generation. The Control Plane **safely discards the notification**, logs a diagnostic warning (`ALERTMANAGER_STALE_FIRING_DISCARDED`), and returns HTTP 200 OK without creating any new incident row.
     - **Genuinely New Alert Generation (`startsAt > effective_resolution_ts`)**: The alert start time is strictly newer than the previous resolution. It represents a genuine recurring flare-up. The Control Plane executes an `INSERT` creating a fresh incident with `status = 'OPEN'`, `first_seen_at = startsAt`, `last_seen_at = startsAt`, and `alertmanager_resolved_at = NULL`.
     - **Delayed Resolution Notification (`endsAt <= effective_resolution_ts`)**: Duplicate or delayed resolution packet. Discarded idempotently with HTTP 200 OK.
   - **Case B: Latest Incident is Active (`status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING')`)**:
     - **Incoming Firing Notification**:
       - If `startsAt < first_seen_at` and `startsAt <= COALESCE(previous_resolution_ts, '-infinity')`: Discarded as stale jitter.
       - Otherwise: Updates `last_seen_at = GREATEST(infrastructure_incidents.last_seen_at, :startsAt)`, refreshes `severity`, `title`, `description`, `labels`, and sets `updated_at = clock_timestamp()`. **Operator triage state (`ACKNOWLEDGED` or `INVESTIGATING`) is strictly preserved**.
     - **Incoming Resolved Notification**:
       - If `endsAt < last_seen_at`: Discarded as stale resolution (newer firing already registered).
       - If `status == 'INVESTIGATING'`: Updates `alertmanager_resolved_at = endsAt`, appends a system audit note, and **strictly preserves operator status `INVESTIGATING`** to protect the engineer's active diagnostic workflow.
       - If `status IN ('OPEN', 'ACKNOWLEDGED')`: Transitions `status = 'RESOLVED'`, `alertmanager_resolved_at = endsAt`, `resolved_at = clock_timestamp()`.
4. **Step 4: Concurrency-Safe Atomic Upsert Coordination**:
   For active updates and new generations, the partial unique index `idx_infrastructure_incidents_active_fingerprint` serves as the authoritative database-level invariant guarantee:
   ```sql
   INSERT INTO infrastructure_incidents (
       id, fingerprint, incident_type, severity, source_service, title, description, status, labels, first_seen_at, last_seen_at, created_at, updated_at
   ) VALUES (
       gen_random_uuid(), :fingerprint, :incidentType, :severity, :sourceService, :title, :description, 'OPEN', :labels, :startsAt, :startsAt, clock_timestamp(), clock_timestamp()
   )
   ON CONFLICT (fingerprint) WHERE status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING')
   DO UPDATE SET
       last_seen_at = GREATEST(infrastructure_incidents.last_seen_at, EXCLUDED.last_seen_at),
       updated_at = clock_timestamp(),
       severity = EXCLUDED.severity,
       title = EXCLUDED.title,
       description = EXCLUDED.description,
       labels = EXCLUDED.labels,
       alertmanager_resolved_at = NULL;
   ```
   Because the transaction advisory lock guarantees sequential processing per fingerprint, the `INSERT` will only be executed when no active record exists and the notification has been certified as a genuinely new generation. If any anomalous race occurs, the partial unique index guarantees that two active incidents can never exist concurrently for the same fingerprint.

### 4.4 Alertmanager Webhook Machine-to-Machine Security Contract

Endpoint `POST /api/v1/incidents/webhook` handles automated machine notifications:
- **CSRF Exemption**: Explicitly exempt from Spring Security CSRF filter (`csrf.ignoringRequestMatchers("/api/v1/incidents/webhook")`).
- **Independent Machine Authentication**: Does not accept or require a browser session (`JSESSIONID`). Authenticates via header `X-OpenAutomate-Webhook-Token: <token>` (or `Authorization: Bearer <token>`).
- **Constant-Time Secret Comparison**: Token bytes are compared using `MessageDigest.isEqual()` against `OPENAUTOMATE_INCIDENT_WEBHOOK_SECRET` to prevent timing attacks.
- **Payload Size & Rate Limits**: Maximum request body size = 2 MB; rate limit = 60 requests/minute per source IP.
- **Audit Logging**: Authentication failures emit `ALERTMANAGER_WEBHOOK_AUTH_FAILURE` to `security_audit_events`.

---

## 5. Grid Workers Management Center & Graceful Draining Engine

The Grid Workers Management Center provides real-time visibility into the distributed Playwright browser execution fleet and executes coordinated graceful node draining, implementing Phase 06 §3.3 and deferred dependency `DEP-02-P06-03`.

### 5.1 Worker Inventory, Telemetry & Browser Capabilities Display

The React UI (`/admin/grid-workers`) presents real-time worker fleet telemetry:
- **Identity & Incarnation**: Worker ID (`worker_id`), Worker Incarnation UUID (`worker_incarnation_id`), Hostname, Container ID, IP Address.
- **Fleet Status**: `REGISTERED`, `ONLINE`, `BUSY`, `DRAINING`, `OFFLINE`, `TERMINATED`.
- **Browser Capabilities Matrix**: Supported browser engines (`CHROMIUM`, `FIREFOX`, `WEBKIT`), headless modes, maximum concurrent worker sessions (`max_concurrency`).
- **Load Telemetry**: Active browser contexts (`active_concurrency`), CPU utilization, memory utilization, disk buffer consumption.
- **Lease & Heartbeat Health**: Last heartbeat timestamp, database wall-clock lease expiration timestamp (`claim_expires_at`). Workers failing to heartbeat within 30s transition visually to `UNHEALTHY`; after 60s, `StaleExecutionAssignmentSweeperTask` marks them `OFFLINE`.
- **Active Task Assignments**: Live table of running executions (`execution_id`, `claim_generation`, duration, test suite name, project ID).

### 5.2 PostgreSQL-Authoritative Graceful Draining Protocol & Complete AMQP Lifecycle

To maintain PostgreSQL as the sole durable authority, drain initiation is committed in PostgreSQL **before** any messaging or Redis cache updates occur:

```mermaid
sequenceDiagram
    autonumber
    participant DA as DEV_ADMIN (UI)
    participant CP as Control Plane (GridWorkerAdminService)
    participant DB as PostgreSQL 18 HA
    participant RMQ as RabbitMQ (Exchange: openautomate.execution.control / Quorum Queue: queue.controlplane.worker-lifecycle)
    participant Redis as Redis 7.2 State (Cache)
    participant Worker as Worker Runtime Daemon (openautomate-worker.jar)
    participant Browser as Playwright Browser Contexts

    DA->>CP: POST /api/v1/admin/workers/{workerId}/drain (Body: { "reason": "Host maintenance" })
    CP->>DB: BEGIN TRANSACTION (READ COMMITTED);
    CP->>DB: SELECT * FROM execution_workers WHERE worker_id = :workerId FOR UPDATE;
    Note over CP,DB: Verify worker is in ('REGISTERED', 'ONLINE', 'BUSY').<br/>If already DRAINING, return 202 Accepted.<br/>If OFFLINE or TERMINATED, return 409 Conflict.
    CP->>DB: UPDATE execution_workers SET status = 'DRAINING', updated_at = clock_timestamp() WHERE worker_id = :workerId;
    CP->>DB: INSERT INTO transactional_outbox (aggregate_type, aggregate_id, event_type, exchange_name, routing_key, payload, event_timestamp) VALUES ('WORKER', :workerId, 'WORKER_DRAIN_COMMAND', 'openautomate.execution.control', 'worker.control.' || :workerId, :payload, clock_timestamp());
    CP->>DB: INSERT INTO security_audit_events (event_type, target_resource, target_id, description, ...) VALUES ('WORKER_DRAIN_INITIATED', 'execution_workers', :workerId, 'Graceful drain initiated by operator', ...);
    CP->>DB: COMMIT;
    CP-->>DA: HTTP 202 Accepted (Worker state: DRAINING)

    par Asynchronous Relay & Cache Update
        CP->>RMQ: Outbox relay publishes WorkerDrainCommand to openautomate.execution.control
        CP->>Redis: Update derived cache: HSET worker:{workerId} status DRAINING
    end

    Worker->>Worker: Intercepts AMQP Drain Command (or OS SIGUSR1)
    Worker->>RMQ: channel.basicCancel(taskConsumerTag)
    Note over Worker,RMQ: Worker cancels consumer on openautomate.execution.worker.{workerId}.<br/>Unconsumed tasks remain buffered in Quorum Queue.
    Worker->>Worker: Sets internal state = DRAINING

    loop While active_concurrency > 0
        Browser-->>Worker: Active execution completes naturally (PASSED / FAILED)
        Worker->>CP: Submit execution results with current claim_generation
        Worker->>Worker: active_concurrency = active_concurrency - 1
    end

    Note over Worker,RMQ: Phase 04 / §6.2 Quorum Queue Lifecycle
    Worker->>RMQ: basic.publish(exchange='openautomate.execution.events', routingKey='worker.drain.completed', payload=WorkerDrainCompletedEvent) with Publisher Confirms
    RMQ-->>Worker: basic.ack (Broker confirms durable disk write to Quorum Queue)
    Note over Worker: Upon ACK received: Worker closes AMQP channel & cleanly exits (System.exit(0))

    Note over CP,RMQ: Control Plane WorkerClusterCoordinator consumes from queue.controlplane.worker-lifecycle (Manual ACK)
    RMQ->>CP: Delivery of WorkerDrainCompletedEvent(worker_id, worker_incarnation_id)
    CP->>DB: BEGIN TRANSACTION (READ COMMITTED);
    CP->>DB: UPDATE execution_workers SET status = 'OFFLINE', updated_at = clock_timestamp(), decommissioned_at = clock_timestamp() WHERE worker_id = :workerId AND worker_incarnation_id = :incarnationId AND status = 'DRAINING';
    CP->>DB: INSERT INTO security_audit_events (event_type, target_resource, target_id, description...) VALUES ('WORKER_DRAIN_COMPLETED', 'execution_workers', :workerId, 'Worker drain completed cleanly', ...);
    CP->>DB: COMMIT;
    CP->>RMQ: channel.basicAck(deliveryTag, false) (Only acknowledged AFTER PostgreSQL commit!)
    
    par Asynchronous Post-Commit Cache & Broadcast
        CP->>Redis: Update derived cache: HSET worker:{workerId} status OFFLINE
        CP->>DA: WebSocket pushes WORKER_OFFLINE update
    end
```

#### 5.2.1 Detailed Worker Publication & Confirmation Contract
1. **Quorum Queue Routing**: The worker publishes `WorkerDrainCompletedEvent` to topic exchange `openautomate.execution.events` with routing key `worker.drain.completed`. This routing key matches binding `worker.*` on the canonical quorum queue `queue.controlplane.worker-lifecycle` (Phase 04 Table 2.1).
2. **Synchronous Broker Confirmation**: The worker enables AMQP publisher confirms (`channel.confirmSelect()`) and synchronously awaits broker confirmation:
   `channel.waitForConfirmsOrDie(10000)` (or `CompletableFuture.get(10, TimeUnit.SECONDS)`).
   The worker **never** assumes that invoking `basicPublish` denotes durable delivery.
3. **Publisher Error Handling & Retries**:
   - If RabbitMQ returns a `basic.nack` or the confirmation times out: The worker retries publication up to 3 times with exponential backoff (1s, 2s, 4s).
   - If broker remains unreachable after 3 attempts: The worker logs a critical error (`WORKER_DRAIN_COMPLETION_AMQP_UNREACHABLE`) and terminates (`System.exit(0)`).
   - **Failsafe Reclaim**: The Control Plane's `StaleExecutionAssignmentSweeperTask` monitors database leases (`claim_expires_at <= clock_timestamp()`). If a worker stopped heartbeating while in `DRAINING` status, the sweeper reclaims the worker and transitions it to `TERMINATED`/`OFFLINE` safely in PostgreSQL.
4. **Clean Worker Shutdown**: Only after broker `basic.ack` is received does the worker runtime close AMQP channels, flush Micrometer metrics, and terminate cleanly with exit code 0.

#### 5.2.2 Control Plane Consumption & Post-Commit Acknowledgement
1. **Manual Acknowledgement Mode**: The Control Plane's `WorkerClusterCoordinator` listens on `queue.controlplane.worker-lifecycle` using `AcknowledgeMode.MANUAL`.
2. **Conditional Database CAS**: Upon receiving `WorkerDrainCompletedEvent`:
   ```sql
   UPDATE execution_workers
   SET status = 'OFFLINE',
       updated_at = clock_timestamp(),
       decommissioned_at = clock_timestamp()
   WHERE worker_id = :workerId
     AND worker_incarnation_id = :workerIncarnationId
     AND status = 'DRAINING';
   ```
3. **Commit-Before-ACK Invariant**: The RabbitMQ `channel.basicAck(deliveryTag, false)` is executed **strictly after** the PostgreSQL transaction has committed. If the database transaction rolls back, the message is not acknowledged and is redelivered according to quorum queue retry semantics.
4. **Idempotency & Failure Recovery Matrix**:
   - **Duplicate completion events**: The update matches `status = 'DRAINING'`. If the worker is already `OFFLINE`, the query updates 0 rows; the consumer basicAcks the message as an idempotent duplicate.
   - **Lost publisher confirmation (Worker -> Broker)**: Worker retries; broker receives duplicate; consumer processes first and basicAcks duplicate idempotently.
   - **Control Plane crash before commit**: Unacknowledged message in RabbitMQ quorum queue is redelivered to another Control Plane replica.
   - **Control Plane crash after commit but before basicAck**: Upon restart or redelivery, consumer runs conditional update (affects 0 rows because status is already `OFFLINE`), recognizes idempotent completion, and issues `basicAck`.
   - **Worker exits without publishing completion**: Control Plane lease sweeper reclaims worker upon lease expiry (`claim_expires_at`).
   - **Delayed completion from old incarnation**: Conditional `WHERE worker_incarnation_id = :incarnationId` fails to match current active incarnation (affects 0 rows); message basicAcked and discarded without impacting active fleet.
   - **Redis cache failure**: PostgreSQL state is committed; Redis failure is logged, and periodic sweeper synchronizes Redis from PostgreSQL.

### 5.3 Clock Terminology, Drain Timeout & `OUTCOME_UNKNOWN` Semantics

- **Clock Terminology**:
  - `claim_expires_at` in PostgreSQL is a wall-clock `TIMESTAMPTZ` evaluated against `clock_timestamp()`.
  - In-memory worker drain timeout (120s) uses monotonic elapsed time (`System.nanoTime()`), preventing premature timeout if system wall clocks slew.
- **Drain Timeout Handling (120s)**:
  - If a draining worker exceeds 120s with stuck browser contexts, the host supervisor terminates the container with `SIGKILL`.
  - `StaleExecutionAssignmentSweeperTask` detects lease expiration (`claim_expires_at <= clock_timestamp()`). The worker is transitioned to `TERMINATED` / `OFFLINE`.
  - **Zero Blind Redispatch Invariant**: For any execution running on the terminated worker, status transitions to `FAILED` with category `OUTCOME_UNKNOWN`. The Control Plane **never** automatically redispatches an interrupted execution, as browser automation may have executed non-idempotent external mutations.

---

## 6. Dispatch Queue Inspector & Broker Health Engine

The Dispatch Queue Inspector provides non-destructive, read-only operational visibility into the messaging substrate, directly implementing Phase 04 §2.1.

### 6.1 Observational Topology vs. PostgreSQL System of Record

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

Reconciled with Phase 04 Table 2.1, the inspector monitors the 8 canonical Quorum Queues:

| Queue Name | Bound Exchange | Routing Key Pattern | Queue Type | Delivery Semantics | Consumer Ownership |
| :--- | :--- | :--- | :---: | :--- | :--- |
| **`openautomate.execution.worker.{workerId}`** | `openautomate.worker.dispatch` (direct) | `execution.dispatch.{workerId}` | Quorum | Single active consumer, delivery limit 3 | Dedicated Worker Daemon (`{workerId}`) |
| **`openautomate.control.worker.{workerId}`** | `openautomate.execution.control` (topic) | `execution.cancel.{workerId}`, `worker.fence.{workerId}` | Quorum | Single active consumer, delivery limit 3 | Dedicated Worker Control Watchdog |
| **`queue.controlplane.worker-lifecycle`** | `openautomate.execution.events` (topic) | `worker.*` (`registered`, `heartbeat`, `drain.completed`) | Quorum | Multi-consumer, delivery limit 5 | Control Plane `WorkerClusterCoordinator` |
| **`queue.controlplane.execution-telemetry`** | `openautomate.execution.events` (topic) | `execution.started`, `execution.progress` | Quorum | Multi-consumer, delivery limit 5 | Control Plane `ExecutionTelemetryConsumer` |
| **`queue.controlplane.execution-terminal`** | `openautomate.execution.events` (topic) | `execution.completed`, `execution.failed` | Quorum | Multi-consumer, delivery limit 5 | Control Plane `ExecutionTerminalConsumer` |
| **`queue.scheduler.triggers`** | `openautomate.scheduler.topic` (topic) | `suite.schedule.fire` | Quorum | Single leader consumer, delivery limit 3 | Control Plane `SuiteOrchestrator` Leader |
| **`queue.background.tasks`** | `openautomate.background.direct` (direct) | `task.dataset.parse`, `task.git.sync` | Quorum | Worker pool, delivery limit 3 | Control Plane Background Worker Pool |
| **`queue.platform.dead-letter`** | `openautomate.dead-letter.direct` (direct) | `dlq.poison` | Quorum | Dedicated archiver consumer | Control Plane `DLQArchiverService` |

> [!NOTE]
> `openautomate.dead-letter.direct` is an **AMQP Exchange**, whereas `queue.platform.dead-letter` is the **Quorum Queue** holding poison messages.

### 6.3 Absolute Prohibition of `queue.purge` & Destructive Operations

1. **Purge Prohibited**: Invoking AMQP `queue.purge` or HTTP `DELETE /api/queues/{vhost}/{name}/contents` is strictly blocked in production code. Any administrative attempt returns `403 Forbidden`.
2. **No Manual Acknowledgements**: Operators cannot manually ACK or NACK messages through the inspector.
3. **No Out-of-Band Message Injection**: Messages can only enter queues via the transactional outbox pattern.

### 6.4 Read-Only RabbitMQ Management API Inspector Contract

- **Internal Connection**: Communicates over `telemetry-net` to `http://openautomate-rabbitmq:15672/api/` using dedicated read-only credentials (`openautomate_monitor`).
- **Allowed Operations**: `GET /api/queues/{vhost}`, `GET /api/overview`, `GET /api/connections`. All PUT, POST, and DELETE calls are disabled.
- **Circuit Breaker**: If the management API is slow (>2s) or unavailable, the inspector fails safe, returning cached telemetry or `503 Service Unavailable` without impacting application message processing.

---

## 7. Safe Diagnostic, Workspace & Artifact Maintenance Engine

The Workspace Maintenance Center gives DEV_ADMIN safe, auditable tools to reclaim storage while strictly preventing data loss or disruption to active test executions.

### 7.1 Orphaned Git Workspace Pruning & 6 Non-Bypassable Pre-Checks

Orphaned workspace pruning cleans directories in `${OPENAUTOMATE_WORKSPACE_ROOT}` that have no associated project in PostgreSQL. Every candidate directory must pass all 6 checks sequentially before any filesystem mutation occurs:

1. **Primary Database Online Check**: PostgreSQL must be fully accessible and verified. If the database is unreachable or in read-only recovery mode, pruning fails closed immediately.
2. **Active Project Registry Check**: Directory name must match UUID regex (`^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$`). The Control Plane executes `SELECT id FROM projects WHERE id = :uuid`. If a matching project exists, pruning is aborted immediately.
3. **Active Concurrency & Lock Check**: `ProjectConcurrencyLockService` is queried. If any git lock, sync lock, or execution lease is held for the directory, pruning is rejected.
4. **Quarantine Age Grace Period Check**: Directory modification timestamp (`mtime`) must be older than 24 hours (`clock_timestamp() - mtime >= INTERVAL '24 hours'`). This prevents race conditions where a project workspace is actively being initialized during project creation.
5. **Path Containment & Symlink Traversal Rejection**: Real path resolution asserts that the target resolves strictly within `${OPENAUTOMATE_WORKSPACE_ROOT}` without traversing symlinks.
6. **Atomic Quarantine Movement (Quarantine-First)**: The directory is **never** deleted directly. It is atomically moved into `${OPENAUTOMATE_WORKSPACE_ROOT}/.quarantine/{uuid}_{timestamp}` using race-resistant verification.

### 7.2 Hardened Filesystem Safety, Race Resistance & Defense-in-Depth

#### 7.2.1 Analysis of Filesystem TOCTOU Limitations
In filesystem operations, invoking `Files.move(..., ATOMIC_MOVE)` guarantees that the namespace directory entry switch is atomic at the kernel level (via `rename(2)`). However, `ATOMIC_MOVE` does **not** independently guarantee that the source path still refers to the exact filesystem object validated during earlier pre-checks. If an untrusted process can concurrently alter directory entries or substitute symbolic links between the pre-check validation and the mutation call, a Time-Of-Check to Time-Of-Use (TOCTOU) vulnerability exists.
Similarly, passing `LinkOption.NOFOLLOW_LINKS` to `Files.readAttributes` validates attributes at a single instant but does not prevent concurrent path substitution immediately thereafter.

#### 7.2.2 Multi-Layered Race-Resistant Strategy
To establish robust, defense-in-depth protection against TOCTOU races, symlink substitution, and directory replacement attacks, OpenAutomate combines operating system boundary defense, handle-relative traversal, object identity verification, and fail-closed capability detection:

```
┌────────────────────────────────────────────────────────────────────────┐
│ 1. Operating System DAC Boundary Defense                               │
│    - Storage root owned by openautomate:openautomate (0750 / 0700)      │
│    - Untrusted worker/sandbox users have ZERO write access to parent   │
│    - Creation/replacement of entries inside root is physically BLOCKED  │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │
┌───────────────────────────────────▼────────────────────────────────────┐
│ 2. Path Containment & Strict Name Validation                           │
│    - Directory name strictly matches UUID regex (no '/', '\', '..')     │
│    - Path normalization and containment within configured root         │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │
┌───────────────────────────────────▼────────────────────────────────────┐
│ 3. Object Identity & Symlink Rejection (Pre-Check)                     │
│    - NOFOLLOW_LINKS asserts !isSymbolicLink() && isDirectory()         │
│    - Record initial fileKey (POSIX device st_dev & inode st_ino)       │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │
┌───────────────────────────────────▼────────────────────────────────────┐
│ 4. Race-Resistant Traversal & Handle-Relative Mutation                 │
│    - SecureDirectoryStream (handle-relative directory descriptors)     │
│    - Linux openat2(RESOLVE_NO_SYMLINKS) / renameat2                    │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │
┌───────────────────────────────────▼────────────────────────────────────┐
│ 5. Immediate Pre-Mutation Revalidation & Same-Mount ATOMIC_MOVE        │
│    - Re-read fileKey immediately before move; assert exact match       │
│    - Same-mount verification (st_dev matches); Execute ATOMIC_MOVE     │
│    - Fail-Closed: If any guarantee fails, abort mutation & audit       │
└────────────────────────────────────────────────────────────────────────┘
```

1. **Operating System Boundary Defense (Discretionary Access Control)**:
   - Untrusted processes, Playwright browser containers, and background worker sandboxes execute under dedicated, unprivileged system users (e.g. `openautomate_worker`, UID 10001) or container namespaces.
   - The authoritative workspace root `${OPENAUTOMATE_WORKSPACE_ROOT}` and its `.quarantine` subdirectory are owned strictly by the Control Plane service account (`openautomate:openautomate`, UID 10000) with permissions `0750` or `0700`.
   - In POSIX filesystems, replacing or deleting an existing directory entry (or substituting it with a symlink) requires **write and execute permissions on the parent directory**. Because untrusted processes possess zero write permissions on `${OPENAUTOMATE_WORKSPACE_ROOT}`, concurrent path substitution by untrusted local users is physically prevented by the Linux kernel.
2. **Directory Name & Containment Validation**:
   - Candidate names must match strict UUID regex (`^[0-9a-fA-F-]{36}$`). Any path separators (`/`, `\`), null bytes (`\0`), or relative navigation segments (`..`) are rejected immediately with `400 Bad Request`.
   - Containment is asserted:
     ```java
     Path realRoot = configuredRoot.toRealPath(LinkOption.NOFOLLOW_LINKS);
     Path realTarget = targetPath.toRealPath(LinkOption.NOFOLLOW_LINKS);
     if (!realTarget.startsWith(realRoot) || realTarget.equals(realRoot)) {
         throw new SecurityException("Path containment violation: " + targetPath);
     }
     ```
3. **Object Identity Capture (`fileKey`)**:
   - On POSIX filesystems, the operating system assigns an immutable identity pair to every physical inode: device ID (`st_dev`) and inode number (`st_ino`).
   - Before any operational action, the Control Plane captures the candidate's unique `fileKey`:
     ```java
     BasicFileAttributes preAttrs = Files.readAttributes(targetPath, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
     if (preAttrs.isSymbolicLink() || !preAttrs.isDirectory()) {
         throw new SecurityException("Target is a symbolic link or not a directory: " + targetPath);
     }
     Object initialFileKey = preAttrs.fileKey();
     ```
4. **Race-Resistant Directory Traversal (`SecureDirectoryStream`)**:
   - Where supported by the underlying Java `FileSystemProvider`, directory enumeration and traversal operate via `SecureDirectoryStream`.
   - Unlike standard path-string traversal, `SecureDirectoryStream` operates on underlying file descriptors (open directory handles). Directory-relative lookups and movements bypass path-string resolution, rendering concurrent parent-path substitution ineffective.
   - On Linux systems with native POSIX integration, the Control Plane utilizes directory descriptor operations (`openat2(2)` with `RESOLVE_BENEATH | RESOLVE_NO_SYMLINKS` and `renameat2(2)`).
5. **Pre-Mutation Identity Revalidation & Same-Mount ATOMIC_MOVE**:
   - Immediately prior to invoking the namespace move, the Control Plane re-reads attributes using `NOFOLLOW_LINKS` and verifies that `currentAttrs.fileKey().equals(initialFileKey)`. If the inode or device ID has changed (indicating concurrent replacement), the mutation aborts immediately.
   - **Same-Mount Requirement**: The quarantine directory `${OPENAUTOMATE_WORKSPACE_ROOT}/.quarantine` MUST reside on the exact same physical mount point (`st_dev`) as the workspace root. Cross-filesystem moves cannot execute via `rename(2)` and are strictly rejected.
   - Mutation executes via atomic namespace movement:
     ```java
     Files.move(targetPath, quarantinePath, StandardCopyOption.ATOMIC_MOVE);
     ```
6. **Filesystem Capability Detection & Fail-Closed Behavior**:
   - At application startup, `AdminMaintenanceService` inspects the filesystem provider backing `${OPENAUTOMATE_WORKSPACE_ROOT}` and `${OPENAUTOMATE_ARTIFACTS_DIR}`.
   - The service asserts: (1) underlying store supports `ATOMIC_MOVE`; (2) store supports `BasicFileAttributeView` and `fileKey()`; (3) permissions on storage roots are `0750` or `0700` owned by `openautomate`.
   - **Fail-Closed Invariant**: If any required capability is missing (e.g. an unsupported network filesystem that cannot provide atomic renames, lacks POSIX identity attributes, or has insecure world-writable permissions), maintenance mutation endpoints are **disabled immediately** (`503 Service Unavailable`, logging `WORKSPACE_MAINTENANCE_DISABLED_UNSUPPORTED_FS`).

### 7.3 Bidirectional Artifact Integrity Reconciliation

The Corrupted Artifact Sweeper performs bidirectional reconciliation between PostgreSQL and storage:
1. **Database-to-Filesystem Scan**:
   - Queries active `execution_artifacts` in PostgreSQL.
   - For each record, verifies that the file exists at `storage_path`, is readable, matches `file_size_bytes`, and matches `sha256_checksum`.
   - Missing or unreadable files are flagged as `MISSING_ON_DISK` and generate security audit alerts.
2. **Filesystem-to-Database Scan**:
   - Scans files in `${OPENAUTOMATE_ARTIFACTS_DIR}` (excluding `.quarantine/`).
   - Checks file age against the 24-hour grace period to protect in-progress uploads.
   - Joins against `executions`: if the associated execution is `DISPATCHED` or `RUNNING`, the file is locked and preserved.
   - If a file has no corresponding record in `execution_artifacts`, it is atomically moved to `.quarantine/{id}_{timestamp}.orphan`.
3. **Forensic Quarantine & Recovery**:
   - Files in `.quarantine/` can be inspected and restored by `ROLE_DEV_ADMIN` within 7 days.
   - A secondary background sweeper permanently deletes quarantined files after 7 days of inactivity, re-verifying containment and database absence before deletion.

### 7.4 Disk Quota Thresholds & Retention Policy Mutation API

- **Per-Project Storage Calculation**: Aggregates `SUM(file_size_bytes)` from `execution_artifacts` grouped by `project_id`.
- **Retention Hard Floors**:
  - Execution Summaries / JSON Reports: Minimum hard floor = 90 days.
  - Screenshots / Har Logs: Minimum hard floor = 14 days.
  - Video Recordings / Trace Bundles: Minimum hard floor = 7 days.
- **Authoritative Mutation API (`PUT /api/v1/admin/maintenance/projects/{projectId}/retention-policy`)**:
  - Allows `ROLE_DEV_ADMIN` to update retention policies per project.
  - Rejects any values below mandatory minimum hard floors with `422 Unprocessable Entity`.
  - Appends `STORAGE_RETENTION_POLICY_MODIFIED` to `security_audit_events`.

---

## 8. Authoritative Administrative REST API & Audit Ledger Contracts

The Admin Operations Center exposes 23 authoritative REST endpoints. All 21 DEV_ADMIN administrative endpoints require an active browser session, `ROLE_DEV_ADMIN`, and CSRF protection (`X-XSRF-TOKEN`). The 2 documented exceptions are:
1. `/api/v1/incidents/webhook`: An automated machine-to-machine webhook from Alertmanager authenticated via secret token header and exempt from CSRF.
2. `/api/v1/projects/{projectId}/logs/query`: A tenant-scoped log query endpoint authorized through standard project `VIEW` permissions with server-side AST project isolation.

### 8.1 Administrative REST API Specifications (23 Endpoints)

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
| 13 | `POST` | `/api/v1/incidents/webhook` | `ANONYMOUS` (Webhook Token) | Alertmanager webhook notification receiver (CSRF exempt) | `ALERTMANAGER_WEBHOOK_AUTH_FAILURE` (on fail) |
| 14 | `POST` | `/api/v1/admin/incidents/{id}/acknowledge`| `ROLE_DEV_ADMIN` | Acknowledge active incident | `INCIDENT_ACKNOWLEDGED` |
| 15 | `POST` | `/api/v1/admin/incidents/{id}/investigate`| `ROLE_DEV_ADMIN` | Mark incident under active operator investigation | `INCIDENT_INVESTIGATION_STARTED`|
| 16 | `POST` | `/api/v1/admin/incidents/{id}/resolve` | `ROLE_DEV_ADMIN` | Mark incident resolved with mitigation summary | `INCIDENT_RESOLVED` |
| 17 | `POST` | `/api/v1/admin/incidents/{id}/close` | `ROLE_DEV_ADMIN` | Close incident and record final post-mortem notes | `INCIDENT_CLOSED` |
| 18 | `POST` | `/api/v1/admin/logs/query` | `ROLE_DEV_ADMIN` | Execute platform-wide LogQL query via Loki Proxy | `DEV_ADMIN_CROSS_PROJECT_LOG_ACCESS` |
| 19 | `POST` | `/api/v1/projects/{projectId}/logs/query` | `ROLE_USER` / `ROLE_ADMIN` (VIEW) | Execute project-scoped LogQL query with AST forced project filter | None (Standard tenant query) |
| 20 | `GET` | `/api/v1/auth/verify-dev-admin` | `ROLE_DEV_ADMIN` | Nginx edge subrequest verification for Grafana access | None (Read-only) |
| 21 | `GET` | `/api/v1/admin/maintenance/workspaces/orphans` | `ROLE_DEV_ADMIN` | Scan filesystem for orphaned project workspaces | None (Read-only) |
| 22 | `POST` | `/api/v1/admin/maintenance/workspaces/quarantine` | `ROLE_DEV_ADMIN` | Atomically quarantine verified orphaned workspace | `WORKSPACE_QUARANTINED` |
| 23 | `PUT` | `/api/v1/admin/maintenance/projects/{projectId}/retention-policy` | `ROLE_DEV_ADMIN` | Update per-project artifact retention windows (above hard floors) | `STORAGE_RETENTION_POLICY_MODIFIED` |

### 8.2 Standardized ProblemDetail Error Response Matrix

All error responses strictly adhere to RFC 7807 (`application/problem+json`) without exposing internal paths, stack traces, database credentials, or decrypted payloads:
- **`400 Bad Request`**: Validation failure (missing required operator reason, malformed UUID, invalid LogQL syntax).
- **`401 Unauthorized`**: Unauthenticated request (missing or expired session cookie, invalid webhook token).
- **`403 Forbidden`**: Insufficient privileges (authenticated as `ROLE_ADMIN` or `ROLE_USER` attempting to invoke DEV_ADMIN API, or CSRF token missing).
- **`404 Not Found`**: Target entity not found in PostgreSQL.
- **`409 Conflict`**: State machine concurrency collision (concurrent replay/discard, stale worker incarnation lease submission).
- **`422 Unprocessable Entity`**: Semantic validation failure (retention policy set below minimum threshold, active workspace quarantine attempted).
- **`429 Too Many Requests`**: Rate limit exceeded on log query proxy or webhook receiver.
- **`500 Internal Server Error`**: Unexpected system failure (AES-256-GCM integrity failure, file I/O corruption).
- **`503 Service Unavailable`**: Downstream dependency unavailable (RabbitMQ cluster unreachable, Loki daemon offline).

### 8.3 Append-Only Audit Logging & Complete Client-IP Trust Boundary

Every mutating administrative action appends an immutable event to `security_audit_events` using the canonical schema from Phase 03 Table 26:
- `id`: Newly generated UUID (`gen_random_uuid()`).
- `event_type`: Categorical action string (e.g. `DLQ_MESSAGE_REPLAY_QUEUED`, `WORKER_DRAIN_INITIATED`, `INCIDENT_CLOSED`).
- `actor_user_id`: UUID of the authenticated DEV_ADMIN operator (or `NULL` for background system tasks).
- `actor_username`: Username of the operator (or `'system:outbox-relay'`, `'system:sweeper'`).
- `target_resource`: Target entity category (`dlq_archive_records`, `execution_workers`, `infrastructure_incidents`, `workspaces`, `retention_policies`).
- `target_id`: Identifier of the target entity.
- `client_ip`: Trusted client IPv4/IPv6 address extracted from the verified proxy boundary.
- `user_agent`: Client user agent string.
- `description`: Plaintext summary of the action.
- `metadata`: JSONB containing execution parameters, justification reasons, and correlation identifiers. **Strict Invariant**: Decrypted message payloads, passwords, and secrets are **NEVER** serialized into audit metadata.
- `created_at`: `clock_timestamp()`.

#### 8.3.1 Client-IP Trust Boundary Architecture
To ensure audit records cannot be spoofed using forged client HTTP headers (`X-Forwarded-For`, `X-Real-IP`, `Client-IP`), OpenAutomate defines a multi-tier proxy trust boundary:

1. **Perimeter Network Isolation**:
   - The Spring Boot backend container does not bind its port 8080 to the host network interface. It is accessible exclusively through the internal Docker bridge network (`app-net`) from the Nginx reverse proxy. Direct untrusted external TCP connections to port 8080 are dropped by kernel packet filters.
2. **Nginx Header Sanitization & Upstream Trust**:
   - The Nginx edge proxy receives client connections and explicitly sanitizes identity headers before forwarding to the backend:
     ```nginx
     # Overwrite any incoming client-forged headers with actual TCP remote socket address
     proxy_set_header X-Real-IP $remote_addr;
     proxy_set_header X-Forwarded-For $remote_addr;
     proxy_set_header X-Forwarded-Proto $scheme;
     proxy_set_header X-Forwarded-Host $host;
     ```
   - If Nginx operates behind an upstream infrastructure load balancer (e.g. AWS ALB, GCP Cloud Load Balancing), Nginx employs `ngx_http_realip_module` with explicit CIDR trust:
     ```nginx
     set_real_ip_from 10.0.0.0/8;       # Upstream trusted load balancer subnet
     set_real_ip_from 172.16.0.0/12;
     real_ip_header X-Forwarded-For;
     real_ip_recursive on;
     ```
     This ensures `$remote_addr` in Nginx reflects the genuine client IP before being set into `X-Forwarded-For`.
3. **Tomcat `RemoteIpValve` Enforcement in Spring Boot**:
   - Rather than relying on `ForwardedHeaderFilter` (which processes headers but does not provide robust proxy allowlist validation), Spring Boot configures Tomcat's native `RemoteIpValve`:
     ```properties
     server.forward-headers-strategy=native
     server.tomcat.remoteip.remote-ip-header=X-Forwarded-For
     server.tomcat.remoteip.protocol-header=X-Forwarded-Proto
     server.tomcat.remoteip.internal-proxies=10\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|172\\.(1[6-9]|2\\d|3[01])\\.\\d{1,3}\\.\\d{1,3}|192\\.168\\.\\d{1,3}\\.\\d{1,3}|127\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|::1
     ```
   - `RemoteIpValve` inspects the incoming request. It only processes `X-Forwarded-For` if the immediate TCP socket connection originates from an IP matching `internal-proxies` (the Nginx gateway). If a connection arrives from an untrusted IP, forwarding headers are ignored and the TCP remote address is enforced.
4. **Canonical Client Address Extraction**:
   - `SecurityAuditLogger` and Spring Security extract client IP exclusively via:
     `HttpServletRequest.getRemoteAddr()`.
   - Once `RemoteIpValve` validates the trusted proxy chain, `request.getRemoteAddr()` returns the sanitized, genuine client IP. Raw `request.getHeader("X-Forwarded-For")` calls are strictly prohibited in application code.
5. **IPv4 and IPv6 Support**:
   - Both IPv4 and IPv6 client addresses (including canonical loopback `::1` and IPv4-mapped IPv6) are supported and properly recorded in `security_audit_events.client_ip`.

---

## 9. Comprehensive Acceptance Scenarios & Design-Readiness Matrix

The following 62 acceptance scenarios define the exhaustive testing contracts required to verify Phase 08 implementation readiness.

| Scenario ID | Domain | Test Condition & Trigger | Expected System Behavior | Verification Assertion |
| :---: | :--- | :--- | :--- | :--- |
| **SCEN-08-01** | Authorization | Unauthenticated request to `GET /api/v1/admin/workers` | Intercepted by Spring Security filter chain | HTTP `401 Unauthorized`; empty response body. |
| **SCEN-08-02** | Authorization | User with `ROLE_ADMIN` attempts `POST /api/v1/admin/workers/{id}/drain` | Rejected by `@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")` | HTTP `403 Forbidden`; security audit warning emitted. |
| **SCEN-08-03** | Authorization | Direct REST invocation bypassing React frontend guards | Backend security filters independently assert `ROLE_DEV_ADMIN` | HTTP `403 Forbidden`; no UI bypass possible. |
| **SCEN-08-04** | Authorization | STOMP client sends `SUBSCRIBE` to `/topic/admin/workers` lacking DEV_ADMIN | `StompSecurityChannelInterceptor` intercepts frame | Frame dropped; STOMP `ERROR` frame sent; socket closed. |
| **SCEN-08-05** | Authorization | User attempts to subscribe to another user's session queue `/user/queue/task-1` | Inbound STOMP interceptor checks principal equality | Rejected with `403 Forbidden`; cross-user eavesdropping prevented. |
| **SCEN-08-06** | Worker Grid | DEV_ADMIN initiates drain on active worker (`POST .../drain`) | PostgreSQL transaction commits DRAINING state, stages outbox command, and logs audit record. Outbox relay publishes to AMQP asynchronously; Redis updated asynchronously as derived cache. | HTTP `202 Accepted`; worker cancels dispatch consumer; active executions complete naturally; Redis failure does not invalidate committed DB state. |
| **SCEN-08-07** | Worker Grid | Worker active concurrency reaches zero during drain | Worker publishes `WorkerDrainCompletedEvent`, awaits broker confirm, and exits | Worker transitions to `OFFLINE` in PostgreSQL/Redis; exit code 0. |
| **SCEN-08-08** | Worker Grid | Draining worker exceeds 120s timeout with stuck browser | Host supervisor sends `SIGKILL`; lease sweeper detects timeout | Worker marked `TERMINATED`; in-flight executions marked `FAILED` with `OUTCOME_UNKNOWN` (zero blind redispatch). |
| **SCEN-08-09** | Worker Grid | Concurrent drain requests for same worker from two operators | Database conditional CAS serializes update | First request returns `202 Accepted`; second returns `202 Accepted` (idempotent no-op). |
| **SCEN-08-10** | DLQ Replay | Successful replay of archived poison message | Staged into outbox with new UUID & timestamp; DLQ marked `REPLAY_QUEUED` | HTTP `200 OK`; broker ACK triggers gated CTE marking `PUBLISHED` & `REPLAYED`. |
| **SCEN-08-11** | DLQ Replay | Concurrent replay requests for same DLQ record | Row locking `FOR UPDATE` serializes access | First request succeeds (`REPLAY_QUEUED`); second request receives `409 Conflict`. |
| **SCEN-08-12** | DLQ Replay | Concurrent replay and discard for same DLQ record | Row locking `FOR UPDATE` serializes access | Winner transitions record; loser receives `409 Conflict`. |
| **SCEN-08-13** | DLQ Replay | Replay publication exhausts 5 retries | Outbox relay failure handler catches exhaustion | Outbox marked `FAILED`; parent DLQ record reverts to `ARCHIVED`; failure appended to reason. |
| **SCEN-08-14** | DLQ Replay | Gated CTE execution when parent DLQ row is not in `REPLAY_QUEUED` | Pre-commit count validation detects `dlq_updated_count == 0` | Transaction rolls back completely; outbox row remains in its pre-transaction persisted state (e.g. `PENDING`/claimed); parent DLQ remains in pre-transaction state; no `DLQ_MESSAGE_REPLAYED` audit record persisted. |
| **SCEN-08-15** | DLQ Replay | Audit insert failure during Gated CTE execution | Pre-commit count validation detects `audit_inserted_count == 0` | Transaction rolls back completely; no partial state committed. |
| **SCEN-08-16** | DLQ Replay | Broker accepts message but publisher ACK is lost | Outbox lease expires; sweeper resets outbox row to `PENDING` | Relay republishes with same stable ID; consumer deduplicates via `inbox_consumed_events`. |
| **SCEN-08-17** | DLQ Replay | Replayed message payload inspection with nested secrets | Recursive privacy visitor sanitizes keys | JSON returned with passwords, tokens, API keys masked as `"[REDACTED]"`. |
| **SCEN-08-18** | DLQ Replay | Payload tampering detected during inspection (SHA-256 mismatch) | Plaintext hash asserted against `payload_sha256` | Request aborted; HTTP `500 Internal Server Error`; integrity failure audited. |
| **SCEN-08-19** | Incidents | Firing alert received via Alertmanager webhook | Advisory lock serializes fingerprint; UPSERT on `fingerprint` updates `last_seen_at` | HTTP `200 OK`; single active incident maintained. |
| **SCEN-08-20** | Incidents | Alertmanager sends resolved alert while incident is `INVESTIGATING` | Control Plane detects status == `INVESTIGATING` | Sets `alertmanager_resolved_at = endsAt`; operator status `INVESTIGATING` strictly preserved. |
| **SCEN-08-21** | Incidents | Grouped webhook containing 1 malformed alert and 4 valid alerts | Transaction executes with per-alert savepoints | Malformed alert rolled back and audited; 4 valid alerts ingested successfully (`200 OK`). |
| **SCEN-08-22** | Incidents | Delayed firing alert received (`startsAt <= alertmanager_resolved_at`) | Timestamp comparison detects stale delivery | Alert safely discarded; audit note logged; incident status unmodified. |
| **SCEN-08-23** | Incidents | Webhook delivered without `X-OpenAutomate-Webhook-Token` | Webhook security filter rejects request | HTTP `401 Unauthorized`; failure logged to `security_audit_events`. |
| **SCEN-08-24** | Incidents | Webhook delivered with valid token but without browser CSRF token | Machine-to-machine CSRF exemption matches URI | Processed successfully (`200 OK`); CSRF token not required. |
| **SCEN-08-25** | Incidents | Firing alert arrives for fingerprint whose prior incident is `CLOSED` and `startsAt > effective_resolution_ts` | Advisory lock verifies new generation; matches outside partial unique index filter | Fresh incident row inserted with `status = 'OPEN'`; historical closed record intact. |
| **SCEN-08-26** | Grafana Edge | Request to `/grafana/` with forged `X-WEBAUTH-USER: admin` header | Nginx edge proxy strips client headers before `auth_request` | Forged header erased; upstream receives verified identity from Control Plane. |
| **SCEN-08-27** | Grafana Edge | DEV_ADMIN user session revoked in Redis; operator navigates `/grafana/` | Nginx `auth_request` calls `/api/v1/auth/verify-dev-admin` | Control Plane returns `401 Unauthorized`; Nginx redirects browser to `/login`. |
| **SCEN-08-28** | Grafana Edge | Valid DEV_ADMIN requests `/grafana/` | Role mapped to least privilege (`Editor`) | Nginx injects `X-WEBAUTH-ROLE: Editor`; Grafana grants dashboard/explore access without admin rights. |
| **SCEN-08-29** | Grafana Edge | Direct external TCP connection attempted to Grafana port 3000 | Port unpublished on host; bound strictly to `telemetry-net` | Connection refused; perimeter defense verified. |
| **SCEN-08-30** | Loki Proxy | Tenant user executes query via `POST /api/v1/projects/{id}/logs/query` | AST visitor injects `\| project_id = "{id}"` | Queries executed strictly within tenant project; cross-project data inaccessible. |
| **SCEN-08-31** | Loki Proxy | Tenant user attempts cross-project query by injecting foreign project ID in LogQL | AST visitor strips client label and enforces authorized ID | Query rewritten with authorized project ID; zero cross-project leakage. |
| **SCEN-08-32** | Loki Proxy | DEV_ADMIN executes platform-wide query via `POST /api/v1/admin/logs/query` | Query permitted across all projects | Platform query executes; `DEV_ADMIN_CROSS_PROJECT_LOG_ACCESS` recorded in audit ledger. |
| **SCEN-08-33** | Maintenance | DEV_ADMIN attempts to quarantine directory of active project | Pre-checks execute; Check 2 detects UUID exists in `projects` | Quarantine aborted; HTTP `422 Unprocessable Entity`; directory untouched. |
| **SCEN-08-34** | Maintenance | Path traversal attack (`/admin/maintenance/workspaces/quarantine?path=../../etc`) | Real path resolution checks containment within storage root | SecurityException raised; HTTP `400 Bad Request`; path rejected. |
| **SCEN-08-35** | Maintenance | Candidate workspace directory is a symlink | `LinkOption.NOFOLLOW_LINKS` asserts `!isSymbolicLink()` | SecurityException raised; HTTP `400 Bad Request`; mutation rejected. |
| **SCEN-08-36** | Maintenance | Candidate workspace directory modified 2 hours ago | Check 4 verifies `mtime < 24h` | Pruning aborted; 24-hour grace period prevents race with new project creation. |
| **SCEN-08-37** | Maintenance | Corrupted artifact file detected on disk (SHA-256 mismatch) | DB-to-filesystem sweep detects integrity defect | Artifact flagged as `CORRUPTED`; file moved to `.quarantine/`. |
| **SCEN-08-38** | Maintenance | Expected artifact file missing on disk | DB-to-filesystem sweep detects absent file | Artifact record flagged as `MISSING_ON_DISK`; audit alert generated. |
| **SCEN-08-39** | Maintenance | Unreferenced artifact file detected on disk | Filesystem-to-DB sweep verifies absence in PostgreSQL | File older than 24h moved to `.quarantine/` as orphan. |
| **SCEN-08-40** | Maintenance | Sweeper encounters artifact for active running execution | Check verifies execution status in `('DISPATCHED', 'RUNNING')` | Sweeper skips file; active execution preserved untouched. |
| **SCEN-08-41** | Maintenance | Operator updates retention policy via `PUT .../retention-policy` | Hard floor validator asserts `summaries >= 90, screenshots >= 14, videos >= 7` | HTTP `200 OK`; `STORAGE_RETENTION_POLICY_MODIFIED` recorded in audit log. |
| **SCEN-08-42** | Maintenance | Operator attempts to set screenshot retention to 5 days | Value violates 14-day mandatory minimum hard floor | HTTP `422 Unprocessable Entity`; policy update rejected. |
| **SCEN-08-43** | Audit Ledger | Direct UPDATE attempted on `security_audit_events` | `trg_prevent_audit_tampering` intercepts operation | PostgreSQL raises exception `table is append-only`; UPDATE aborted. |
| **SCEN-08-44** | Audit Ledger | Direct DELETE attempted on `security_audit_events` | Role permissions and triggers intercept operation | PostgreSQL raises exception; DELETE aborted. |
| **SCEN-08-45** | Queue Inspector | Operator attempts to purge queue via management API | Production code blocks `queue.purge` | HTTP `403 Forbidden`; destructive operation prevented. |
| **SCEN-08-46** | Worker Grid | Stale worker incarnation submits completion result | Verification asserts `worker_incarnation_id` matches current active | Submission rejected with `409 Conflict`; split-brain execution prevented. |
| **SCEN-08-47** | Worker Grid | Drain completion arrives after worker reincarnated | DB update matches `(worker_id, worker_incarnation_id)` | Affects 0 rows; new active worker incarnation remains `ONLINE`. |
| **SCEN-08-48** | Maintenance | Quarantined workspace restored by DEV_ADMIN within 7 days | Target moved back from `.quarantine/` to active root | Restored successfully; audit event `WORKSPACE_RESTORED` emitted. |
| **SCEN-08-49** | Incidents | Delayed firing notification received after prior incident is `RESOLVED` (`startsAt <= effective_resolution_ts`) | Advisory lock serializes check; evaluates historical resolution timestamp | Discarded safely with HTTP 200 OK; audit note emitted; zero new incidents created. |
| **SCEN-08-50** | Incidents | Delayed firing notification received after prior incident is `CLOSED` (`startsAt <= effective_resolution_ts`) | Advisory lock serializes check; evaluates historical resolution timestamp | Discarded safely with HTTP 200 OK; closed post-mortem evidence preserved untouched. |
| **SCEN-08-51** | Incidents | Genuinely new firing generation (`startsAt > effective_resolution_ts`) for previously resolved/closed fingerprint | Advisory lock checks timestamp; identifies genuine recurring generation | Fresh incident row created (`status = 'OPEN'`); prior resolved/closed record preserved. |
| **SCEN-08-52** | Incidents | Concurrent firing and resolved notifications delivered simultaneously for same fingerprint | PostgreSQL `pg_advisory_xact_lock(hashtext(fingerprint))` serializes transactions | Executed strictly in serialization order without deadlocks or split-brain state. |
| **SCEN-08-53** | Incidents | Duplicate delivery of firing notification belonging to older generation | Advisory lock acquired; timestamp comparison confirms `startsAt <= effective_resolution_ts` | Idempotently discarded with HTTP 200 OK; database unmodified. |
| **SCEN-08-54** | Maintenance | Candidate workspace directory is replaced with symlink during traversal | Pre-mutation revalidation compares `fileKey` (inode/dev ID) | Identity mismatch detected; mutation aborted; SecurityException raised; fails closed. |
| **SCEN-08-55** | Maintenance | Parent-directory symlink substitution attempt between validation and mutation | `SecureDirectoryStream` / descriptor-relative operations assert root containment | Handle-relative move rejects traversal bypass; fails closed; directory untouched. |
| **SCEN-08-56** | Maintenance | Storage root resides on unsupported filesystem lacking POSIX permissions or atomic move | Startup capability detector checks `FileStore` attributes | Maintenance operations disabled defensively; HTTP `503 Service Unavailable`; fails closed. |
| **SCEN-08-57** | Maintenance | Cross-filesystem move attempt between workspace root and quarantine directory | Check asserts identical device ID (`st_dev`) | Cross-device move rejected; HTTP `422 Unprocessable Entity`; fails closed. |
| **SCEN-08-58** | Worker Grid | Worker drain completion published to `queue.controlplane.worker-lifecycle` with Publisher Confirms | Broker issues `basic.ack` confirming disk write | Worker receives confirmation, flushes metrics, and terminates cleanly with exit code 0. |
| **SCEN-08-59** | Worker Grid | Worker drain completion broker confirmation timeout / NACK | Worker retries 3 times; if broker offline, worker logs diagnostic error and exits | Control Plane lease sweeper detects lease expiry (`claim_expires_at <= now()`); marks worker `OFFLINE`. |
| **SCEN-08-60** | Worker Grid | Control Plane consumes `WorkerDrainCompletedEvent` from Quorum Queue | Database transaction commits `status = 'OFFLINE'` before AMQP acknowledgement | Transaction commits in PostgreSQL; `channel.basicAck` issued strictly post-commit. |
| **SCEN-08-61** | Worker Grid | Control Plane crash after database commit but before `basicAck` | RabbitMQ redelivers message to surviving replica | Consumer executes conditional update (affects 0 rows), detects idempotent completion, and basicAcks cleanly. |
| **SCEN-08-62** | Audit / Security | Client sends forged `X-Forwarded-For: 8.8.8.8` through Nginx reverse proxy | Nginx overwrites header with `$remote_addr`; Tomcat `RemoteIpValve` validates trusted proxy | `request.getRemoteAddr()` returns genuine client IP; `security_audit_events` logs verified IP. |

---

## 10. Cross-Phase Dependencies, Governance & Revision History

### 10.1 Upstream Contracts & Deferred Dependency Reconciliation

Phase 08 honors all upstream architectural contracts established in Phases 00–07 without requiring modifications to any protected documents:

1. **Phase 02 / 05 (`ROLE_DEV_ADMIN` Governance & STOMP Interceptors)**:
   - Fully satisfies `DEP-02-P08-01`: Replaced `@PreAuthorize("hasRole(...)")` with `@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")` across all 21 administrative operational endpoints; specified `StompSecurityChannelInterceptor` rules. The Alertmanager webhook and tenant log queries are explicitly documented, isolated exceptions.
   - Fully satisfies `DEP-02-P08-02`: Specified React `<DevAdminRoute>` guard and UI navigation restrictions.
   - Fully satisfies `DEP-02-P08-03`: Specified `OutboundMessageSecurityInterceptor` and `AuthoritativeStompSessionRevalidationTask` with monotonic outage tracking.
2. **Phase 03 / 04 (DLQ Replay & Outbox Alignment)**:
   - Fully satisfies `DEP-03-P08-01`: Preserved 4-state lifecycle, AES-256-GCM verification, SHA-256 plaintext digest check, fresh outbox message generation, gated CTE broker ACK confirmation with pre-commit return count validation, and dual audit trail using canonical Table 26 columns.
3. **Phase 03 (Incident Schema Reconciliation & Ownership of `DEP-03-P08-02`)**:
   - Reconciled Phase 08 incident ingestion with canonical Phase 03 Table 32 DDL.
   - Formulated working pre-migration immediate SQL compatible with global unique constraint.
   - Authoritatively establishes that **Phase 08 owns and executes `DEP-03-P08-02`** via Flyway migration `V15__update_infrastructure_incidents_partial_unique.sql` during deployment cutover.

### 10.2 Authoritative Governance Status Classifications

- **Phase 08 Design Specification**: `DESIGN COMPLETE — READY FOR INDEPENDENT DESIGN REVIEW`
- **Phase 08 Application Implementation**: `NOT STARTED`
- **Phase 08 Deployment Qualification**: `BLOCKED PENDING IMPLEMENTATION AND FLYWAY MIGRATION V15 EXECUTION`
- **Phase 09 Clearance**: **GRANTED TO BEGIN ARCHITECTURAL DESIGN**. (Phase 09 Docker & Container Deployment Architecture design may proceed independently; deployment execution remains gated on Phase 08 verification).

### 10.3 Revision History

| Revision | Date | Author | Summary of Changes |
| :---: | :---: | :--- | :--- |
| **08A** | 2026-11-08 | Architecture Group | Initial authoritative baseline specification for Admin Operations Center, DLQ replay, incidents, worker drain, and maintenance. |
| **08B** | 2026-11-10 | Architecture Group | **Comprehensive Technical Correction & Hardening Pass**: (1) Fixed DLQ Gated CTE atomicity with explicit dependency joining and Java pre-commit return count validation; (2) Reconciled Alertmanager event timestamps (`startsAt`, `endsAt`) vs processing timestamps; (3) Added explicit machine-to-machine CSRF exception and token auth for `/api/v1/incidents/webhook`; (4) Separated platform-wide (`POST /api/v1/admin/logs/query`) and tenant-scoped (`POST /api/v1/projects/{id}/logs/query`) log query endpoints; (5) Reconciled partial unique index UPSERT syntax with PostgreSQL standards; (6) Pinned Grafana Loki consistently to v3.2.0; (7) Mapped Grafana Auth Proxy role to least-privilege `Editor` with hardened Nginx header stripping; (8) Reordered worker drain sequence around PostgreSQL durable authority before messaging/cache; (9) Hardened worker drain completion and incarnation fencing; (10) Added TOCTOU protection and `LinkOption.NOFOLLOW_LINKS` to filesystem maintenance; (11) Established bidirectional artifact integrity reconciliation (DB-to-FS and FS-to-DB); (12) Reconciled 5 publication retries vs 10 sweeper claim limits; (13) Added missing retention policy mutation API (`PUT .../retention-policy`, 23 endpoints total); (14) Specified audit immutability triggers and anti-spoofed client IP extraction; (15) Reconciled RabbitMQ queue taxonomy against Phase 04 Table 2.1 across 8 canonical Quorum Queues; (16) Expanded acceptance matrix from 22 to 48 comprehensive scenarios; (17) Resolved `DEP-03-P08-02` ownership ambiguity. |
| **08C** | 2026-11-10 | Architecture Group | **Focused Technical Correction Pass**: (1) Designed transactionally safe alert-generation ordering mechanism using PostgreSQL transaction-scoped advisory locks (`pg_advisory_xact_lock(hashtext(fingerprint))`) and historical resolution evaluation (`startsAt <= effective_resolution_ts`), eliminating stale firing generation resurrections; (2) Revised filesystem security contract to distinguish path containment, symlink rejection, object identity (`fileKey`), `SecureDirectoryStream` descriptor-relative traversal, DAC permissions (`0750`/`0700`), pre-mutation revalidation, and fail-closed capability detection, removing overstated atomic move TOCTOU claims; (3) Formulated complete AMQP worker drain lifecycle with publisher confirms on `queue.controlplane.worker-lifecycle`, synchronous broker ACK, post-commit consumer basicAck, and failure recovery matrix; (4) Precisely defined client-IP trust boundary using Nginx `$remote_addr` sanitization, Tomcat native `RemoteIpValve` with internal-proxy allowlists, and `request.getRemoteAddr()` extraction; (5) Corrected SCEN-08-06 to enforce PostgreSQL-first durable authority with asynchronous Redis cache update; (6) Corrected SCEN-08-14 to assert that outbox and DLQ records retain pre-transaction persisted state upon Gated CTE rollback; (7) Reconciled endpoint authorization claim in correction report to reflect the 21 DEV_ADMIN endpoints, machine webhook exception, and tenant log query; (8) Expanded acceptance test matrix from 48 to 62 comprehensive scenarios (`SCEN-08-01` through `SCEN-08-62`). |

