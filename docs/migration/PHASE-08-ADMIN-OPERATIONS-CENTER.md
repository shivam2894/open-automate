# OpenAutomate — Migration Phase 08
## Application-Native Admin Operations Center & DEV_ADMIN Operational Experience
### Canonical Phase 08 Design Specification & Historical Architecture Archive
#### Revision 08H (Targeted Corrections Canonical Specification & Design Closure Submission)

> **Phase**: 08  
> **Document Type**: Canonical Main Specification (Targeted Corrections Baseline)  
> **Authoritative Specification Path**: `migration/PHASE-08-ADMIN-OPERATIONS-CENTER.md`  
> **Current Status**: `REVISION 08H — TARGETED CORRECTIONS COMPLETE — READY FOR FINAL APPROVAL`  
> **Target Baseline**: OpenJDK 21 LTS | Spring Boot 4.1.2 GA (Spring Boot 3.3.5 Baseline) | PostgreSQL 18.3 | RabbitMQ 3.13+ | Redis 7.2+ | Playwright 1.49+  
> **Observability Stack**: Prometheus v3.13.5 LTS | Grafana 11.3.0 | Grafana Loki v3.2.0 (TSDB v13 store) | Grafana Tempo v2.6.0 | Grafana Alloy v1.21.3 Stable | Alertmanager v0.28.0  
> **Author**: OpenAutomate Architecture Group  
> **Consolidation & Revision Date**: November 2026  

---

> [!IMPORTANT]
> **NORMATIVE PRIMACY AND SINGLE-DOCUMENT CONSOLIDATION NOTICE**  
> This document (`migration/PHASE-08-ADMIN-OPERATIONS-CENTER.md`) is the **sole current normative source** for OpenAutomate Migration Phase 08. It consolidates, supersedes, and archives all prior revision-specific specifications (`PHASE-08-ADMIN-OPERATIONS-CENTER-AND-DEV-ADMIN-EXPERIENCE.md` [08A], `PHASE-08-ADMIN-OPERATIONS-CENTER-REVISION-08B.md` [08B], and `PHASE-08-ADMIN-OPERATIONS-CENTER-REVISION-08C.md` [08C]) along with their respective correction and reconciliation reports.  
> 
> Historical decisions, defect analyses, and superseded approaches are preserved in **Section 11 (Historical Analysis, Defect Audit & Traceability Archive)** for full engineering provenance. Sections 1 through 10 define the **Current Authoritative Requirements**.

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
        TomcatValve["Tomcat RemoteIpValve
(Trusted Proxy Header Sanitizer: Dedicated CIDR)"]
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

    IncidentSvc -->|Advisory Lock & Historical Resolution Evaluation| Postgres
    MaintSvc -->|Handle-Relative SecureDirectoryStream| Storage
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

To provide deep operational telemetry exploration without exposing Grafana OSS administrative interfaces or credentials, Phase 08 establishes a hardened, fail-closed reverse-proxy authentication contract between Nginx, the Control Plane, and Grafana:

1. **End-to-End Authentication & Identity Header Contract**:
   - **Endpoint Contract (`GET /api/v1/auth/verify-dev-admin`)**:
     - **Invocation**: Triggered as an internal HTTP subrequest by Nginx prior to proxying any request to `/grafana/`.
     - **Authentication & Authority Assertion**: The Spring Security filter chain validates the operator's session cookie or Bearer JWT token and evaluates `@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")`.
     - **Success Response (HTTP 200 OK)**: Returns an empty body with two canonical, cryptographically verified identity headers:
       - `X-Auth-User: <operator_username>` (where `<operator_username>` is the sanitized, authenticated principal matching `^[a-zA-Z0-9._-]+$`).
       - `X-Auth-Role: Editor` (conveys the enforced least-privilege role).
     - **Rejection Responses**:
       - Unauthenticated requests return HTTP `401 Unauthorized`.
       - Authenticated users lacking `ROLE_DEV_ADMIN` return HTTP `403 Forbidden`.
       - Unexpected backend failures return HTTP `500 Internal Server Error`.
2. **Nginx Edge Ingress Configuration & Fail-Closed Enforcement**:
   - External requests arriving at the Nginx edge proxy have all client-supplied identity headers completely stripped before subrequest execution.
   - In Nginx, `$upstream_http_<header>` captures response headers from the `auth_request` subrequest:
     ```nginx
     # Dedicated internal subrequest endpoint
     location = /api/v1/auth/verify-dev-admin {
         internal;
         proxy_pass http://openautomate-backend:8080/api/v1/auth/verify-dev-admin;
         proxy_pass_request_body off;
         proxy_set_header Content-Length "";
         proxy_set_header X-Original-URI $request_uri;
         proxy_set_header Host $http_host;

         # Strip any client-forged authentication headers
         proxy_set_header X-Auth-User "";
         proxy_set_header X-Auth-Role "";
     }

     location /grafana/ {
         # 1. Immediately strip all untrusted client identity headers
         proxy_set_header X-WEBAUTH-USER "";
         proxy_set_header X-WEBAUTH-ROLE "";

         # 2. Execute internal verification subrequest against Control Plane
         auth_request /api/v1/auth/verify-dev-admin;
         auth_request_set $auth_user $upstream_http_x_auth_user;
         auth_request_set $auth_role $upstream_http_x_auth_role;

         # 3. Fail-Closed Validation: If username header is missing or empty, reject with 403
         if ($auth_user = "") {
             return 403;
         }

         # 4. Inject verified identity and forced least-privilege Editor role into upstream Grafana
         proxy_set_header X-WEBAUTH-USER $auth_user;
         proxy_set_header X-WEBAUTH-ROLE "Editor";

         # 5. Reverse proxy to Grafana OSS internal service
         proxy_pass http://openautomate-grafana:3000/;
         
         # 6. Error handling: Redirect unauthenticated operators to platform login
         error_page 401 = @grafana_login_redirect;
     }

     location @grafana_login_redirect {
         return 302 /login?redirect_to=$request_uri;
     }
     ```
3. **Subrequest Error & Malformed Header Handling**:
   - If the Control Plane returns HTTP `401 Unauthorized`, Nginx executes the `@grafana_login_redirect` named location, redirecting the browser to `/login`.
   - If the Control Plane returns HTTP `403 Forbidden`, Nginx drops the request and emits HTTP 403; Grafana is never contacted.
   - If the subrequest returns HTTP `200 OK` but the `X-Auth-User` response header is missing, empty, or whitespace, Nginx evaluates `$auth_user = ""` and terminates the request with HTTP `403 Forbidden` (*fail-closed*), preventing anonymous escalation in Grafana.
4. **Least-Privilege Role Mapping (`Editor` vs. `Admin`)**:
   - Operators are strictly mapped to the Grafana **`Editor`** role (`proxy_set_header X-WEBAUTH-ROLE "Editor"`).
   - In Grafana 11+, `[auth.proxy]` is explicitly configured to consume this header for role assignment via `headers = Role:X-WEBAUTH-ROLE` and `auto_assign_org_role = Editor`.
   - This grants comprehensive dashboard creation, dashboard editing, and Explore query execution (Loki/Prometheus/Tempo), but strictly denies Grafana `Admin` capabilities (data source reconfiguration, user administration, organization deletion, alerting engine mutation). The role is enforced by Grafana's internal engine rather than merely transmitted as an unparsed header.
5. **Dual-Tier Perimeter Network Isolation & Direct Access Prevention**:
   - Grafana port 3000 is **not** exposed or published on the Docker host interface. It is bound exclusively to the internal Docker bridge network `telemetry-net`.
   - **Docker Network Architecture & Strict Proxy Whitelist**:
     - The Nginx reverse proxy gateway attaches to both `app-net` (for Spring Boot backend communication) and `telemetry-net` (for Grafana/Prometheus/Tempo/Loki telemetry routing).
     - On `telemetry-net`, the Nginx gateway is assigned a dedicated, pinned container IP (`172.29.0.2`).
     - Unrelated application components, including execution workers (isolated on `worker-net`), have zero Layer 3 network routing to `telemetry-net`.
     - Grafana configuration (`grafana.ini`) enforces strict IP allowlisting on its authentication proxy, restricting access strictly to the Nginx reverse proxy IP:
       ```ini
       [auth.proxy]
       enabled = true
       header_name = X-WEBAUTH-USER
       header_property = username
       headers = Role:X-WEBAUTH-ROLE
       auto_sign_up = false
       sync_ttl = 60
       whitelist = 172.29.0.2
       enable_login_token = false
       ```
   - **Orthogonal Dual-Tier Defense Model & Test Distinction**:
     - *Tier 1 (Kernel Network Isolation Barrier)*: External clients and untrusted execution workers on `worker-net` possess zero Layer 3 routing to `telemetry-net`. Any direct TCP connection attempt to Grafana port 3000 fails at the Linux network/iptables packet filtering layer with a TCP-layer error (`Connection Refused` or `Network Unreachable`). No HTTP response code is generated because TCP handshake never completes. Verified independently by `SCEN-08-100`.
     - *Tier 2 (Application-Layer Proxy Whitelist Barrier)*: If an adjacent container located directly on `telemetry-net` (or an attacker with compromised bridge network access) attempts a direct TCP connection to Grafana port 3000 with forged `X-WEBAUTH-USER: admin` and `X-WEBAUTH-ROLE: Admin` headers, Grafana's internal `[auth.proxy]` engine inspects the incoming client socket address. Because the remote socket IP does not match `whitelist = 172.29.0.2`, Grafana terminates the request deterministically with HTTP `407 Proxy Authentication Required`. Verified independently by `SCEN-08-85`.
     - *Nginx Gateway Fail-Closed Boundary*: If an operator navigates through Nginx but the Control Plane subrequest `/api/v1/auth/verify-dev-admin` returns an empty or missing `X-Auth-User` header, Nginx terminates the connection before forwarding to Grafana with HTTP `403 Forbidden` (`if ($auth_user = "") { return 403; }`). Verified by `SCEN-08-80`.
     - The specification strictly separates network reachability failure (TCP drop, zero HTTP response), gateway subrequest failure (Nginx HTTP 403), and application proxy whitelist rejection (Grafana HTTP 407). An HTTP error is never erroneously described where network-level connection failure occurs. Direct backend bypass is physically impossible.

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
    ADD COLUMN IF NOT EXISTS closed_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS closed_by UUID REFERENCES users(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS post_mortem_notes TEXT;

-- Step 2: Backfill historical timestamps from Phase 03 columns
UPDATE infrastructure_incidents
    SET first_seen_at = created_at,
        last_seen_at = updated_at
    WHERE first_seen_at IS NULL;

UPDATE infrastructure_incidents
    SET closed_at = updated_at
    WHERE status = 'CLOSED' AND closed_at IS NULL;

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

-- Step 5: Chronological index for advisory-locked historical generation lookups
CREATE INDEX IF NOT EXISTS idx_infrastructure_incidents_chronology
    ON infrastructure_incidents (fingerprint, first_seen_at DESC, created_at DESC);

-- Step 6: Worker Grid Durable Drain Deadline Column (P1-02 Reconciliation)
ALTER TABLE execution_workers
    ADD COLUMN IF NOT EXISTS drain_started_at TIMESTAMPTZ;
```

#### 4.1.1 Column-to-Query Compatibility Matrix & Lifecycle Semantics of `closed_at`

Phase 03 Table 32 DDL established columns for incident acknowledgment (`acknowledged_at`, `acknowledged_by`) and resolution (`resolved_at`, `resolved_by`), but omitted administrative closure tracking. Phase 08 Flyway migration `V15` explicitly introduces `closed_at TIMESTAMPTZ` and `closed_by UUID REFERENCES users(id) ON DELETE SET NULL`.

##### Lifecycle Semantics of `closed_at` and `closed_by`:
1. **Population Boundary**: Populated exclusively when an operator possessing `ROLE_DEV_ADMIN` executes administrative post-mortem closure (`POST /api/v1/admin/incidents/{id}/close`). The endpoint executes:
   ```sql
   UPDATE infrastructure_incidents
   SET status = 'CLOSED',
       closed_at = clock_timestamp(),
       closed_by = :authenticatedUserId,
       post_mortem_notes = :notes,
       updated_at = clock_timestamp()
   WHERE id = :incidentId AND status = 'RESOLVED';
   ```
2. **Distinction from Resolution**: `resolved_at` records the timestamp of operational remediation (either human or automated via `alertmanager_resolved_at`). `closed_at` records the final administrative review and sign-off.
3. **State Machine Invariant**: Transition to `CLOSED` is permanent and terminal for that record UUID. A `CLOSED` incident cannot be transitioned back to `OPEN` or `RESOLVED`. If a new alert notification arrives with the exact same fingerprint and `startsAt > effective_resolution_ts`, the Control Plane creates a brand-new row with a new UUID and `status = 'OPEN'`, ensuring the closed incident's post-mortem notes and forensic timestamps remain 100% immutable.
4. **Historical Backfill**: Step 2 of migration `V15` backfills `closed_at = updated_at` for pre-existing records where `status = 'CLOSED' AND closed_at IS NULL`.

##### Comprehensive Column-to-Query Compatibility Matrix:

| Column Name | Data Type | Schema Origin | Pre-Migration Upsert (Phase 03 Only) | Webhook Step 2 (Historical Query) | Webhook Step 4A (Fresh Insert) | Webhook Step 4B (Active Update) | Operator Actions (Ack / Inv / Res / Close) |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| `id` | UUID | Phase 03 Table 32 | Referenced | Referenced | Referenced | - | Referenced (Path param) |
| `fingerprint` | VARCHAR(128) | Phase 03 Table 32 | Referenced | Filter (`WHERE`) | Referenced | Filter (`WHERE`) | - |
| `incident_type` | VARCHAR(64) | Phase 03 Table 32 | Referenced | - | Referenced | - | - |
| `severity` | VARCHAR(32) | Phase 03 Table 32 | Referenced | - | Referenced | Referenced | - |
| `source_service` | VARCHAR(128) | Phase 03 Table 32 | Referenced | - | Referenced | - | - |
| `title` | VARCHAR(255) | Phase 03 Table 32 | Referenced | - | Referenced | Referenced | - |
| `description` | TEXT | Phase 03 Table 32 | Referenced | - | Referenced | Referenced | - |
| `status` | VARCHAR(32) | Phase 03 Table 32 | Referenced | Referenced | Referenced | Referenced | Referenced (`SET status = ...`) |
| `acknowledged_by` | UUID | Phase 03 Table 32 | - | - | - | - | Referenced (Ack action) |
| `acknowledged_at` | TIMESTAMPTZ | Phase 03 Table 32 | - | - | - | - | Referenced (Ack action) |
| `resolved_by` | UUID | Phase 03 Table 32 | - | - | - | - | Referenced (Resolve action) |
| `resolved_at` | TIMESTAMPTZ | Phase 03 Table 32 | - | Referenced | - | - | Referenced (Resolve action) |
| `resolution_notes`| TEXT | Phase 03 Table 32 | - | - | - | - | Referenced (Resolve action) |
| `created_at` | TIMESTAMPTZ | Phase 03 Table 32 | Referenced | Referenced | Referenced | - | - |
| `updated_at` | TIMESTAMPTZ | Phase 03 Table 32 | Referenced | Referenced | Referenced | Referenced | Referenced |
| `labels` | JSONB | **Phase 08 V15** | - (Not in Phase 03)| - | Referenced | Referenced | - |
| `first_seen_at` | TIMESTAMPTZ | **Phase 08 V15** | - (Not in Phase 03)| Referenced | Referenced | - | - |
| `last_seen_at` | TIMESTAMPTZ | **Phase 08 V15** | - (Not in Phase 03)| Referenced | Referenced | Referenced | - |
| `alertmanager_resolved_at` | TIMESTAMPTZ | **Phase 08 V15** | - (Not in Phase 03)| Referenced | - | Referenced (endsAt)| - |
| `closed_at` | TIMESTAMPTZ | **Phase 08 V15** | - (Not in Phase 03)| Referenced | - | - | Referenced (Close action) |
| `closed_by` | UUID | **Phase 08 V15** | - (Not in Phase 03)| - | - | - | Referenced (Close action) |
| `post_mortem_notes` | TEXT | **Phase 08 V15** | - (Not in Phase 03)| - | - | - | Referenced (Close action) |

> **P0 Verification Guarantee**: Every single column referenced in any normative SQL query or operator action is fully accounted for above. The Pre-Migration SQL relies strictly on Phase 03 Table 32 columns. Post-migration queries utilize the extended columns introduced by Phase 08 Flyway migration `V15`. No normative query references an unmigrated or fictitious column.

### 4.2 Nine Distinct Incident Timestamps, Generation Identity & Event Chronology Architecture

Phase 08 strictly separates Alertmanager automated event chronology from human operator remediation workflows, administrative post-mortem archiving, and PostgreSQL database processing timestamps. It defines an unambiguous nine-tier timestamp architecture across the incident lifecycle:

| # | Timestamp Field | Storage Representation | Authoritative Producer | Time Domain Classification | Participates in Generation ID? | Participates in Stale Event Comparison? | Operator Controlled? | Administrative Only? | Operational Invariant & Semantic Purpose |
| :-: | :--- | :---: | :--- | :---: | :---: | :---: | :---: | :---: | :--- |
| **1** | **`startsAt`** | Alertmanager Webhook JSON | Alertmanager Alerting Engine | Event-time (Fault Onset) | **YES** | NO | NO | NO | Wire-level event onset timestamp emitted by Alertmanager. Indicates the exact moment the alerting condition evaluated to true. Anchors generation identity. |
| **2** | **`endsAt`** | Alertmanager Webhook JSON | Alertmanager Alerting Engine | Event-time (Fault Clearing) | NO | **YES** | NO | NO | Wire-level event resolution timestamp emitted by Alertmanager when `status = 'resolved'`. Authoritative event clearing boundary. |
| **3** | **`first_seen_at`** | `TIMESTAMPTZ` (Column) | Control Plane Ingestion Engine | Event-time (Persisted Onset) | **YES** | **YES** | NO | NO | Database column persisting initial alert `startsAt`. Immutable once row is inserted. Forms the database anchor of generation tuple `(fingerprint, startsAt)`. |
| **4** | **`last_seen_at`** | `TIMESTAMPTZ` (Column) | Control Plane Ingestion Engine | Event-time (Heartbeat) | NO | NO | NO | NO | Database column tracking latest firing notification onset (`= GREATEST(last_seen_at, startsAt)`). Advances during recurring firings within the same active generation. |
| **5** | **`alertmanager_resolved_at`** | `TIMESTAMPTZ` (Column) | Control Plane Ingestion Engine | Event-time (Persisted Clearing)| NO | **YES** | NO | NO | Database column persisting `endsAt` when Alertmanager resolves an alert. Forms the sole automated event resolution boundary. Remains `NULL` until Alertmanager resolves. |
| **6** | **`resolved_at`** | `TIMESTAMPTZ` (Column) | `ROLE_DEV_ADMIN` Operator | Processing-time (Remediation) | NO | NO | **YES** | NO | Manual human remediation completion timestamp (`POST .../resolve`). Populated strictly by human action (`clock_timestamp()`). **Strict Invariant**: Alertmanager webhooks never write to `resolved_at`; operator resolution NEVER alters or advances Alertmanager event-time boundaries. |
| **7** | **`closed_at`** | `TIMESTAMPTZ` (Column) | `ROLE_DEV_ADMIN` Operator | Processing-time (Closure) | NO | NO | **YES** | **YES** | Post-mortem signoff and record archiving timestamp (`POST .../close`). Strictly administrative; completely excluded from generation matching, ordering, and event boundary evaluation. |
| **8** | **`created_at`** | `TIMESTAMPTZ` (Column) | PostgreSQL Database HA | Processing-time (Row Creation) | NO | Fallback only (pre-V15) | NO | NO | Database physical row insertion timestamp (`clock_timestamp()`). Immutable system record. Serves as fallback event boundary strictly for legacy pre-V15 records. |
| **9** | **`updated_at`** | `TIMESTAMPTZ` (Column) | PostgreSQL Database HA | Processing-time (Row Mutation) | NO | NO | NO | NO | Database row modification timestamp (`clock_timestamp()`). Reflects internal entity mutations; strictly prohibited from being evaluated as an event or resolution boundary. |

#### 4.2.1 Separation of Alertmanager Event Chronology vs. Operator Remediation Workflow (P1-01 Defect A Reconciliation)

A foundational architectural defect in earlier designs was treating operator manual remediation (`resolved_at`) as an automated Alertmanager event-generation boundary. This conflated human operational workflow with external monitoring event chronology.

##### Architectural Separation of Concerns:
1. **Alertmanager Event Chronology (`alertmanager_resolved_at`)**:
   - Governed strictly by the monitoring engine's event-time timestamps (`startsAt`, `endsAt`).
   - Automated event-generation comparisons (identifying stale firing packets vs. fresh flare-up generations) evaluate **strictly Alertmanager event chronology (`alertmanager_resolved_at`)**.
   - Operator resolution time (`resolved_at`) and closure time (`closed_at`) are **completely excluded** from automated event-generation boundary comparisons.
2. **Operator Remediation Workflow (`resolved_at`)**:
   - Represents human operational confirmation that remediation tasks (e.g. database restart, disk cleanup, rollback) have been verified.
   - Populated exclusively via `POST /api/v1/admin/incidents/{id}/resolve`, which sets `status = 'RESOLVED'` and `resolved_at = clock_timestamp()`.
   - **Generation Boundary Invariance**: Manual operator resolution applies strictly to that specific incident generation row. It **never** shifts, advances, or alters Alertmanager's event-time generation boundary.
3. **Illustrative Chronological Workflow (Preventing False Rejections)**:
   - *09:00*: Generation A starts (`startsAt = 09:00`). Control Plane inserts Generation A (`first_seen_at = 09:00`, `status = 'OPEN'`).
   - *10:00*: Prometheus condition clears. Alertmanager resolves Generation A (`endsAt = 10:00`). Control Plane sets `alertmanager_resolved_at = 10:00`, `status = 'RESOLVED'`. `resolved_at` remains `NULL`.
   - *10:20*: A recurring system fault triggers a new flare-up generation B (`startsAt = 10:20`).
   - *10:30*: An engineer completes verification of the earlier Generation A fix and marks Generation A resolved in the UI (`resolved_at = 10:30`).
   - *10:35*: Due to network transit delay, a duplicate or delayed webhook for Generation B arrives.
   - *Evaluation Under Corrected Architecture*:
     Generation B's start time (`startsAt = 10:20`) is compared against Generation A's Alertmanager event resolution (`alertmanager_resolved_at = 10:00`). Because $10:20 > 10:00$, Generation B is recognized as a **valid, fresh alert generation**.
   - *Elimination of the False Rejection Defect*: Under the defective model where operator `resolved_at` was factored into the boundary (`GREATEST(10:00, 10:30) = 10:30`), Generation B's notification ($10:20 \le 10:30$) would have been falsely discarded as stale. Under Revision 08H, human actions on past generations never invalidate or discard active or upcoming monitoring generations.

---

### 4.3 High-Assurance Alert Generation Ordering & Exact Generation Matching (P1-01 Defect B Reconciliation)

#### 4.3.1 Generation Identity & Exact-Match Principles
In OpenAutomate, an alert generation is authoritatively identified by the composite tuple:
$$\text{Generation Identity} = (\text{fingerprint}, \text{startsAt})$$
In PostgreSQL, this maps directly to `(fingerprint, first_seen_at)`.
- A delayed resolution event for Generation A must **never** resolve Generation B merely because both share the same alert `fingerprint`.
- A firing notification must update the exact matching generation if active, discard idempotently if terminal, or create a brand-new generation if `startsAt` represents a fresh fault onset.

#### 4.3.2 Coordinated 4-Step Exact-Generation Ordering Algorithm

```mermaid
flowchart TD
    Start["Incoming Alertmanager Webhook (fingerprint, status, startsAt, endsAt)"] --> AdvLock["Step 1: Acquire Advisory Lock
pg_advisory_xact_lock(hashtext(:fingerprint))"]
    AdvLock --> QueryExact["Step 2: Query Exact Generation
WHERE fingerprint = :fingerprint AND first_seen_at = :startsAt FOR UPDATE"]
    QueryExact --> DecisionStatus{"Webhook Status?"}

    DecisionStatus -- "RESOLVED" --> BranchResolved{"Exact Generation Exists?"}
    BranchResolved -- Yes --> CheckResState{"Generation Status?"}
    CheckResState -- "OPEN / ACKNOWLEDGED" --> MarkResolved["Set status = 'RESOLVED'
alertmanager_resolved_at = endsAt
resolved_at remains NULL"]
    CheckResState -- "INVESTIGATING" --> KeepInvestigating["Set alertmanager_resolved_at = endsAt
Preserve status = 'INVESTIGATING'
Append diagnostic audit note"]
    CheckResState -- "RESOLVED / CLOSED" --> IdempotentResolved["Idempotent duplicate: HTTP 200 OK
Zero rows modified"]
    BranchResolved -- No (Unmatched) --> DiscardUnmatched["Safe Discard: Log ALERTMANAGER_UNMATCHED_RESOLUTION_DISCARDED
HTTP 200 OK. Never resolve other generations!"]

    DecisionStatus -- "FIRING" --> BranchFiring{"Exact Generation Exists?"}
    BranchFiring -- Yes --> CheckFireState{"Generation Status?"}
    CheckFireState -- "OPEN / ACK / INV" --> UpdateActive["Update last_seen_at = GREATEST(last_seen_at, startsAt)
Refresh metadata (severity, labels)
Preserve operator triage state"]
    CheckFireState -- "RESOLVED / CLOSED" --> DiscardDuplicateFire["Delayed duplicate firing packet:
Log ALERTMANAGER_STALE_FIRING_DISCARDED
HTTP 200 OK. Zero rows modified"]
    BranchFiring -- No (Different startsAt) --> QueryLatest["Query Chronologically Latest Incident
WHERE fingerprint = :fingerprint
ORDER BY first_seen_at DESC, created_at DESC LIMIT 1"]
    QueryLatest --> EvalNewGen{"startsAt > COALESCE(latest.alertmanager_resolved_at, latest.first_seen_at)?"}
    EvalNewGen -- True (Fresh Generation) --> InsertFresh["INSERT fresh incident (status = 'OPEN', first_seen_at = startsAt)
Partial unique index guarantees no active conflict"]
    EvalNewGen -- False (Stale / Out of Order) --> DiscardStale["Discard as stale out-of-order packet
Log ALERTMANAGER_STALE_FIRING_DISCARDED
HTTP 200 OK. Zero rows modified"]

    MarkResolved --> Commit["Step 4: Commit Transaction & Release Advisory Lock"]
    KeepInvestigating --> Commit
    IdempotentResolved --> Commit
    DiscardUnmatched --> Commit
    UpdateActive --> Commit
    DiscardDuplicateFire --> Commit
    InsertFresh --> Commit
    DiscardStale --> Commit
```

#### 4.3.3 Detailed Algorithmic Execution Specifications

1. **Step 1: Transaction-Scoped Per-Fingerprint Advisory Lock**:
   Every incoming webhook execution immediately acquires an advisory transaction lock:
   ```sql
   SELECT pg_advisory_xact_lock(hashtext(:fingerprint));
   ```
   Serializes all concurrent notifications for the exact same alert fingerprint at the database engine level, preventing race conditions between concurrent firings and resolutions. Released automatically on COMMIT or ROLLBACK.

2. **Step 2: Exact Generation Identification**:
   Under the advisory lock, the Control Plane searches for the exact generation:
   ```sql
   SELECT id, status, first_seen_at, last_seen_at, alertmanager_resolved_at, resolved_at, closed_at, created_at, updated_at
   FROM infrastructure_incidents
   WHERE fingerprint = :fingerprint
     AND first_seen_at = :startsAt
   FOR UPDATE;
   ```

3. **Step 3: Branching on Notification Status**:

   ##### Path A: Processing Resolved Notifications (`status = 'resolved'`)
   Alertmanager sends `startsAt` (the onset of the alert instance being resolved) and `endsAt` (the clearing time).
   - **Case A.1 (Exact Generation Found)**:
     - If `status IN ('OPEN', 'ACKNOWLEDGED')`: Transition `status = 'RESOLVED'`, `alertmanager_resolved_at = :endsAt`, `updated_at = clock_timestamp()`. `resolved_at` remains `NULL` (strictly isolated to human operator action).
     - If `status == 'INVESTIGATING'`: Operator is actively diagnosing the issue. Update `alertmanager_resolved_at = :endsAt`, `updated_at = clock_timestamp()`, append an audit note, and **strictly preserve operator status `INVESTIGATING`**.
     - If `status IN ('RESOLVED', 'CLOSED')`: Duplicate or delayed resolution packet. Returns HTTP 200 OK idempotently with zero database mutations.
   - **Case A.2 (Exact Generation NOT Found — P1-01 Defect B Invariant)**:
     - If no row matches `WHERE fingerprint = :fingerprint AND first_seen_at = :startsAt`, the resolution belongs to an unknown, pruned, or pre-migration generation.
     - **Safe Policy**: The Control Plane safely discards the notification, logs a diagnostic audit event (`ALERTMANAGER_UNMATCHED_RESOLUTION_DISCARDED`), and returns HTTP 200 OK.
     - **Strict Non-Interference Invariant**: An unmatched resolution's `endsAt` is **NEVER** applied to a newer, active generation sharing the same fingerprint.

   ##### Path B: Processing Firing Notifications (`status = 'firing'`)
   - **Case B.1 (Exact Generation Found)**:
     - If `status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING')`: Subsequent firing notification within the active generation. Updates `last_seen_at = GREATEST(infrastructure_incidents.last_seen_at, :startsAt)`, refreshes `severity`, `title`, `description`, `labels`, and sets `updated_at = clock_timestamp()`. **Operator triage state (`ACKNOWLEDGED` or `INVESTIGATING`) is strictly preserved**.
     - If `status IN ('RESOLVED', 'CLOSED')`: Delayed duplicate firing packet belonging to an already remediated or archived generation. Discarded idempotently with zero row updates; diagnostic audit event (`ALERTMANAGER_STALE_FIRING_DISCARDED`) persisted; returns HTTP 200 OK.
   - **Case B.2 (Exact Generation NOT Found — Different `startsAt`)**:
     The notification onset (`startsAt`) does not match any existing row. Query the chronologically latest historical incident:
     ```sql
     SELECT id, status, first_seen_at, last_seen_at, alertmanager_resolved_at, resolved_at, closed_at, created_at
     FROM infrastructure_incidents
     WHERE fingerprint = :fingerprint
     ORDER BY first_seen_at DESC, created_at DESC
     LIMIT 1;
     ```
     - *Subcase B.2.a (No Historical Incident Exists)*: Brand-new alert family. Execute `INSERT` creating a fresh incident with `status = 'OPEN'`, `first_seen_at = :startsAt`, `last_seen_at = :startsAt`.
     - *Subcase B.2.b (Incoming `startsAt < latest.first_seen_at`)*: Out-of-order delayed firing packet from a superseded historical generation. Discard as stale out-of-order jitter; audit logged; returns HTTP 200 OK.
     - *Subcase B.2.c (Latest Incident is `RESOLVED` or `CLOSED`)*:
       Evaluate strictly against Alertmanager event chronology:
       $$\text{event\_boundary} = \text{COALESCE}(\text{latest.alertmanager\_resolved\_at}, \text{latest.created\_at})$$
       - If `startsAt <= event_boundary`: Firing packet started before or at previous Alertmanager resolution. Discarded as stale firing; audit logged; zero rows mutated.
       - If `startsAt > event_boundary`: Genuinely new recurring alert generation! Execute `INSERT` creating a fresh incident with `status = 'OPEN'`, `first_seen_at = :startsAt`, `last_seen_at = :startsAt`, `alertmanager_resolved_at = NULL`, `resolved_at = NULL`.
     - *Subcase B.2.d (Latest Incident is Active: `OPEN`, `ACKNOWLEDGED`, `INVESTIGATING`)*:
       If incoming `startsAt > latest.first_seen_at`, a new generation flared up before the previous generation's resolution packet was received. Auto-resolve the prior generation with `alertmanager_resolved_at = :startsAt`, and insert the new generation with `status = 'OPEN'`.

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
5. **Step 4: Concurrency-Safe Atomic Upsert Coordination**:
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
- **Lease & Heartbeat Health**: Last heartbeat timestamp, database wall-clock lease expiration timestamp (`claim_expires_at`). Workers failing to heartbeat within 15s transition visually in the UI to `DEGRADED` (or `UNHEALTHY`); after 30s (`INTERVAL '30 seconds'`), the Control Plane's `StaleExecutionAssignmentSweeperTask` marks them `OFFLINE` in PostgreSQL, strictly matching Phase 06 §3.2.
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
    CP->>DB: UPDATE execution_workers SET status = 'DRAINING', drain_started_at = clock_timestamp(), updated_at = clock_timestamp() WHERE worker_id = :workerId;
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

    Note over Worker,RMQ: Phase 04 Table 2.1 & Phase 06 §3.3 Mandatory Event Routing
    Worker->>RMQ: basic.publish(exchange='openautomate.execution.events', routingKey='worker.drain_completed', mandatory=true, payload=WorkerDrainCompletedEvent)
    alt Broker confirms routing and durable disk write to Quorum Queue
        RMQ-->>Worker: basic.ack (Broker confirms message routed and queued; no basic.return received)
        Note over Worker: Worker closes AMQP channel & terminates cleanly (System.exit(0))
    else Routing failure (Unroutable message)
        RMQ-->>Worker: basic.return (NO_ROUTE 312) followed by basic.ack
        Note over Worker: Worker detects unroutable delivery via correlated return listener! Retries up to 3 times.<br/>If unresolved, logs error and terminates with exit code 1.<br/>PostgreSQL lease sweeper reclaims worker as safety backstop.
    end

    Note over CP,RMQ: Control Plane WorkerClusterCoordinator consumes from queue.controlplane.worker-lifecycle (Manual ACK)
    RMQ->>CP: Delivery of WorkerDrainCompletedEvent(worker_id, worker_incarnation_id)
    CP->>DB: BEGIN TRANSACTION (READ COMMITTED);
    CP->>DB: UPDATE execution_workers SET status = 'OFFLINE', drained_at = clock_timestamp() WHERE worker_id = :workerId AND worker_incarnation_id = :incarnationId AND status = 'DRAINING';
    Note over CP,DB: Exact-Once Audit Invariant: If rowsUpdated == 1, insert audit record.<br/>If rowsUpdated == 0 (duplicate delivery or stale incarnation), omit audit insertion!
    CP->>DB: Optional INSERT INTO security_audit_events (if rowsUpdated == 1) VALUES ('WORKER_DRAIN_COMPLETED', 'execution_workers', :workerId, 'Worker drain completed cleanly', ...);
    CP->>DB: COMMIT;
    CP->>RMQ: channel.basicAck(deliveryTag, false) (Only acknowledged AFTER PostgreSQL commit!)
    
    par Asynchronous Post-Commit Cache & Broadcast
        CP->>Redis: Update derived cache: HSET worker:{workerId} status OFFLINE
        CP->>DA: WebSocket pushes WORKER_OFFLINE update
    end
```

#### 5.2.1 Detailed Worker Publication, Confirmation & Routing Contract
1. **Canonical Topic Routing Key Alignment with Phase 04 Table 2.1 & Phase 06 §3.3**:
   - The platform strictly separates two distinct worker lifecycle events:
     - **Drain Initiation / Command**: Published by the Control Plane to topic exchange `openautomate.execution.control` with routing key `worker.control.{workerId}` (or `worker.fence.{workerId}`).
     - **Drain Completion Notification**: Published by the worker daemon when all in-flight executions finish naturally and active concurrency reaches zero. In strict alignment with Phase 06 §3.3 (line 277), this event uses the single canonical routing key:
       `worker.drain_completed`.
   - **Topic Exchange Matching Contract**:
     The queue `queue.controlplane.worker-lifecycle` is bound to topic exchange `openautomate.execution.events` with pattern `worker.*` (Phase 04 Table 2.1 and Phase 06 Table 138).
     In RabbitMQ topic exchanges, the asterisk wildcard `*` matches **exactly one dot-separated word**. Because `drain_completed` is a single word joined by an underscore, `worker.drain_completed` consists of exactly two words and matches `worker.*` precisely.
   - **Prohibition of Multi-Dot Alternatives**: Multi-dot routing keys (such as `worker.drain.completed`, which contains three words and fails to match `worker.*`) or undocumented keys (`worker.drain.#`) are strictly prohibited in normative requirements.
2. **Complete Java 17 Publisher Confirmation, Return Correlation & Timeout Architecture**:
   - The worker channel enables publisher confirms via `channel.confirmSelect()`.
   - To eliminate race conditions between asynchronous broker returns, acknowledgements, and timeouts, the worker daemon correlates publications using a dual-map structure linking message IDs and publisher sequence numbers, backed by a dedicated timeout scheduler:
     ```java
     public class WorkerDrainPublisher {
         public enum PublishOutcome { SUCCESS, ROUTING_FAILED, BROKER_NACK, TIMEOUT, PUBLISH_FAILED, CHANNEL_CLOSED }

         public static final class PendingPublication {
             final long sequenceNumber;
             final String messageId;
             final CompletableFuture<PublishOutcome> future;
             final AtomicBoolean returned = new AtomicBoolean(false);
             final AtomicBoolean terminalStateEntered = new AtomicBoolean(false);
             volatile ScheduledFuture<?> timeoutTask;

             PendingPublication(long sequenceNumber, String messageId, CompletableFuture<PublishOutcome> future) {
                 this.sequenceNumber = sequenceNumber;
                 this.messageId = messageId;
                 this.future = future;
             }

             public boolean isReturned() {
                 return returned.get();
             }

             public void markReturned() {
                 this.returned.set(true);
             }
         }

         // Dual correlation maps: ordered by seqNo for confirm batching; indexed by messageId for basic.return
         private final ConcurrentSkipListMap<Long, PendingPublication> pendingBySeq = new ConcurrentSkipListMap<>();
         private final ConcurrentHashMap<String, PendingPublication> pendingById = new ConcurrentHashMap<>();
         private final ScheduledExecutorService timeoutScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
             Thread t = new Thread(r, "amqp-confirm-timeout-scheduler");
             t.setDaemon(true);
             return t;
         });

         public void init(Channel channel) {
             // 1. ReturnListener handles unroutable mandatory messages (replyCode 312: NO_ROUTE)
             channel.addReturnListener(returnMessage -> {
                 String messageId = returnMessage.getProperties().getMessageId();
                 if (messageId != null) {
                     PendingPublication pub = pendingById.get(messageId);
                     if (pub != null) {
                         pub.markReturned();
                         // Immediate terminal transition to ROUTING_FAILED with dual-map eviction
                         completePublication(pub, PublishOutcome.ROUTING_FAILED, null);
                     }
                 }
             });

             // 2. ConfirmListener handles broker acknowledgements
             channel.addConfirmListener(
                 (deliveryTag, multiple) -> handleAck(deliveryTag, multiple),
                 (deliveryTag, multiple) -> handleNack(deliveryTag, multiple)
             );

             // 3. Channel shutdown handler clears pending publications failsafe
             channel.addShutdownListener(cause -> {
                 shutdownPendingPublications(PublishOutcome.CHANNEL_CLOSED);
             });
         }

         public CompletableFuture<PublishOutcome> publishDrainCompleted(Channel channel, byte[] payload) throws IOException {
             String messageId = UUID.randomUUID().toString();
             CompletableFuture<PublishOutcome> future = new CompletableFuture<>();

             PendingPublication pub;
             synchronized (channel) {
                 long seqNo = channel.getNextPublishSeqNo();
                 pub = new PendingPublication(seqNo, messageId, future);
                 pendingBySeq.put(seqNo, pub);
                 pendingById.put(messageId, pub);

                 // Schedule bounded confirmation timeout (10 seconds)
                 pub.timeoutTask = timeoutScheduler.schedule(() -> {
                     PublishOutcome outcome = pub.isReturned() ? PublishOutcome.ROUTING_FAILED : PublishOutcome.TIMEOUT;
                     completePublication(pub, outcome, null);
                 }, 10, TimeUnit.SECONDS);

                 AMQP.BasicProperties props = new AMQP.BasicProperties.Builder()
                     .messageId(messageId)
                     .deliveryMode(2) // Persistent delivery mode
                     .contentType("application/cloudevents+json")
                     .timestamp(new Date())
                     .build();

                 try {
                     // mandatory=true forces basic.return if unroutable
                     channel.basicPublish("openautomate.execution.events", "worker.drain_completed", true, props, payload);
                 } catch (IOException | RuntimeException ex) {
                     // Defect B Fix: Catch publish exception and immediately clean up maps and timeout task
                     completePublication(pub, PublishOutcome.PUBLISH_FAILED, ex);
                     throw ex;
                 }
             }
             return future;
         }

         /**
          * Centralized, race-safe terminal outcome completion method (P1-03 Reconciliation).
          * Guarantees:
          * 1. Exactly one terminal execution per publication via compareAndSet(false, true).
          * 2. Simultaneous eviction from both pendingBySeq and pendingById maps.
          * 3. Immediate cancellation of scheduled timeout task.
          * 4. A returned publication can never become SUCCESS even if a later ACK arrives.
          * 5. Future completed with definitive terminal outcome.
          */
         private void completePublication(PendingPublication pub, PublishOutcome outcome, Throwable ex) {
             if (pub == null) return;

             if (pub.terminalStateEntered.compareAndSet(false, true)) {
                 if (pub.timeoutTask != null) {
                     pub.timeoutTask.cancel(false);
                 }

                 pendingBySeq.remove(pub.sequenceNumber);
                 pendingById.remove(pub.messageId);

                 PublishOutcome finalOutcome = (pub.isReturned() && outcome == PublishOutcome.SUCCESS)
                     ? PublishOutcome.ROUTING_FAILED
                     : outcome;

                 if (ex != null) {
                     pub.future.completeExceptionally(ex);
                 } else {
                     pub.future.complete(finalOutcome);
                 }
             }
         }

         private void handleAck(long deliveryTag, boolean multiple) {
             if (multiple) {
                 NavigableMap<Long, PendingPublication> head = pendingBySeq.headMap(deliveryTag, true);
                 List<PendingPublication> toComplete = new ArrayList<>(head.values());
                 for (PendingPublication pub : toComplete) {
                     completePublication(pub, pub.isReturned() ? PublishOutcome.ROUTING_FAILED : PublishOutcome.SUCCESS, null);
                 }
             } else {
                 PendingPublication pub = pendingBySeq.get(deliveryTag);
                 if (pub != null) {
                     completePublication(pub, pub.isReturned() ? PublishOutcome.ROUTING_FAILED : PublishOutcome.SUCCESS, null);
                 }
             }
         }

         private void handleNack(long deliveryTag, boolean multiple) {
             if (multiple) {
                 NavigableMap<Long, PendingPublication> head = pendingBySeq.headMap(deliveryTag, true);
                 List<PendingPublication> toComplete = new ArrayList<>(head.values());
                 for (PendingPublication pub : toComplete) {
                     completePublication(pub, PublishOutcome.BROKER_NACK, null);
                 }
             } else {
                 PendingPublication pub = pendingBySeq.get(deliveryTag);
                 if (pub != null) {
                     completePublication(pub, PublishOutcome.BROKER_NACK, null);
                 }
             }
         }

         public void shutdown() {
             timeoutScheduler.shutdown();
             try {
                 if (!timeoutScheduler.awaitTermination(2, TimeUnit.SECONDS)) {
                     timeoutScheduler.shutdownNow();
                 }
             } catch (InterruptedException e) {
                 timeoutScheduler.shutdownNow();
                 Thread.currentThread().interrupt();
             }
             shutdownPendingPublications(PublishOutcome.CHANNEL_CLOSED);
         }

         private void shutdownPendingPublications(PublishOutcome outcome) {
             List<PendingPublication> remaining = new ArrayList<>(pendingById.values());
             for (PendingPublication pub : remaining) {
                 completePublication(pub, outcome, null);
             }
             pendingBySeq.clear();
             pendingById.clear();
         }
     }
     ```
   - **Crucial Invariant & Race-Free Ordering Guarantee**: If a message is unroutable, RabbitMQ emits `basic.return` (reply code `312: NO_ROUTE`) **before** issuing `basic.ack`. Because `addReturnListener` correlates the message via its immutable `messageId` and sets `returned.set(true)` while completing the future with `ROUTING_FAILED`, the subsequent `handleAck` callback will observe `returned == true` and skip marking the publication as successful. Furthermore, standard `CompletableFuture.complete(...)` transitions state exactly once. A broker ACK alone is never mistaken for successful queue delivery. If retrying, a fresh message ID and new sequence number are generated; previous completion state is never reused.
3. **Four-Stage Delivery & Acceptance Hierarchy**:
   The specification strictly distinguishes four separate messaging boundaries:
   - **Publisher Confirmation (`basic.ack`)**: Confirms only that the broker accepted the AMQP frame.
   - **Successful Routing**: Confirmed when a mandatory publish receives `basic.ack` **without** an accompanying `basic.return`.
   - **Durable Quorum Queue Acceptance**: Confirms the message has been written to the Raft quorum log on disk across majority quorum queue replicas.
   - **Consumer Acknowledgement (`basic.ack` from Control Plane)**: Confirms the Control Plane consumed the message and committed the database transaction.
4. **Numerically Consistent Worker Exit Codes**:
   - **Clean Completion (`exit code 0`)**: Concurrency reached 0, message published with `mandatory=true`, publisher confirm ACK received without `basic.return`. Worker cleanly terminates with exit code 0 (`System.exit(0)`). Host orchestrator (Docker/Kubernetes/systemd) infers normal voluntary shutdown.
   - **Failed Publication (`exit code 1`)**: If the broker returns `basic.nack`, confirmation times out ($T > 10\text{s}$), or `basic.return` is received, the worker retries up to 3 times with exponential backoff (1s, 2s, 4s). If publication remains unconfirmed or unroutable, the worker logs `WORKER_DRAIN_COMPLETION_PUBLISH_FAILED` and terminates with **exit code 1** (`System.exit(1)`). It is strictly prohibited from exiting with code 0 on failure. Exit code 1 is never conflated with sysexits `EX_UNAVAILABLE = 69`.
   - **Failsafe Lease Reclaim**: When a worker terminates with exit code 1, the Control Plane's `StaleExecutionAssignmentSweeperTask` detects database lease expiration (`last_heartbeat_at < clock_timestamp() - INTERVAL '30 seconds'`), transitions the worker to `OFFLINE`, and safely reclaims assignments.

#### 5.2.2 Control Plane Consumption & Post-Commit Acknowledgement
1. **Manual Acknowledgement Mode**: The Control Plane's `WorkerClusterCoordinator` listens on `queue.controlplane.worker-lifecycle` using `AcknowledgeMode.MANUAL`.
2. **Conditional Database CAS & Exact-Once Audit Invariant**: Upon receiving `WorkerDrainCompletedEvent`:
   ```sql
   UPDATE execution_workers
   SET status = 'OFFLINE',
       drained_at = clock_timestamp()
   WHERE worker_id = :workerId
     AND worker_incarnation_id = :workerIncarnationId
     AND status = 'DRAINING';
   ```
   - **Exact-Once Audit Invariant**: In Java, `int rowsUpdated = jdbcTemplate.update(...)`:
     - If `rowsUpdated == 1`: The worker cleanly transitioned from `DRAINING` to `OFFLINE`. An immutable audit record (`event_type = 'WORKER_DRAIN_COMPLETED'`) is inserted into `security_audit_events`.
     - If `rowsUpdated == 0`: The worker was already `OFFLINE` (duplicate AMQP delivery or redelivery after commit) or has been superseded/fenced (`TERMINATED`). The consumer **omits audit insertion entirely**, preventing duplicate audit ledger pollution.
3. **Commit-Before-ACK Invariant**: The RabbitMQ `channel.basicAck(deliveryTag, false)` is executed **strictly after** the PostgreSQL transaction has committed. If the database transaction rolls back, the message is unacknowledged and redelivered according to quorum queue delivery limits (up to 5 attempts before dead-lettering).
4. **Idempotency & Failure Recovery Matrix**:
   - **Duplicate completion events**: Conditional CAS updates 0 rows; audit insert skipped; consumer basicAcks cleanly.
   - **Lost publisher confirmation (Worker -> Broker)**: Worker retries; consumer processes first delivery and basicAcks duplicate idempotently with zero duplicate audit events.
   - **Control Plane crash before commit**: Unacknowledged message in Quorum Queue is redelivered to surviving Control Plane replica.
   - **Control Plane crash after commit but before basicAck**: Upon restart or redelivery, consumer runs conditional update (affects 0 rows because status is already `OFFLINE`), recognizes idempotent duplicate, and issues `basicAck`.
   - **Worker exits with code 1 without publishing completion**: Control Plane lease sweeper transitions worker to `OFFLINE` upon lease expiry.
   - **Delayed completion from old incarnation**: Mismatched `worker_incarnation_id` updates 0 rows; message basicAcked without impacting active fleet.
   - **Redis cache failure**: PostgreSQL state is committed; Redis failure is logged, and periodic sweeper synchronizes Redis from PostgreSQL.

#### 5.2.3 Authoritative PostgreSQL Stale DRAINING Worker Sweeper Architecture

While Phase 06 §3.2 specifies an offline sweeper for workers in `ONLINE` and `BUSY` states (`WHERE status IN ('ONLINE', 'BUSY') AND last_heartbeat_at < clock_timestamp() - INTERVAL '30 seconds'`), it does not sweep workers stuck in `DRAINING`. If a worker in `DRAINING` crashes, hangs in browser native code, or encounters an unroutable AMQP broker failure and exits code 1, it could remain in `DRAINING` indefinitely in PostgreSQL.

To eliminate this gap, Phase 08 authoritatively specifies the **Stale DRAINING Worker Recovery Sweeper** (`StaleDrainingWorkerSweeperTask`):

1. **Periodic Sweeper Execution**:
   A scheduled task running on the Control Plane leader evaluates stale DRAINING workers every 10 seconds.
2. **Dual-Condition Sweep Criteria (P1-02 Defect A Reconciliation)**:
   A worker in `status = 'DRAINING'` is eligible for automated recovery if:
   - **Condition A (Lapsed Heartbeats)**: `last_heartbeat_at < clock_timestamp() - INTERVAL '30 seconds'`. (Worker daemon crashed, dropped network connection, or was killed by host supervisor).
   - **Condition B (Durable Drain Deadline Expiration)**: `drained_at IS NULL AND drain_started_at < clock_timestamp() - INTERVAL '150 seconds'`. (Configured 120s drain timeout plus 30s grace period expired evaluated strictly against immutable `drain_started_at`, completely immune to heartbeats or generic `updated_at` mutations).
3. **Fenced Conditional Database CAS**:
   ```sql
   UPDATE execution_workers
   SET status = 'OFFLINE',
       updated_at = clock_timestamp()
   WHERE worker_id = :workerId
     AND worker_incarnation_id = :workerIncarnationId
     AND status = 'DRAINING';
   ```
4. **Multi-Project Execution Reconciliation & Exact-Once Quota Release (P1-02 Defect B Reconciliation)**:
   Within the same PostgreSQL database transaction, the sweeper executes the following atomic sequence:
   - In Java: `int rowsUpdated = jdbcTemplate.update(...)`:
     - If `rowsUpdated == 1`:
       1. **In-Flight Execution Invalidation**:
          Identifies and updates all active executions owned by that exact worker incarnation:
          ```sql
          UPDATE executions
          SET status = 'FAILED',
              failure_category = 'OUTCOME_UNKNOWN',
              is_terminal = TRUE,
              completed_at = clock_timestamp(),
              updated_at = clock_timestamp()
          WHERE claimed_by_worker = :workerId
            AND worker_incarnation_id = :workerIncarnationId
            AND status IN ('DISPATCHED', 'RUNNING')
          RETURNING id, project_id;
          ```
       2. **Multi-Project Concurrency Aggregation**:
          Groups the returned rows by `project_id`, counting released concurrency slots per project. Concurrency is decremented **strictly for executions that were in `DISPATCHED` or `RUNNING`**; executions that previously reached a terminal outcome contribute zero released slots, preventing double decrements.
       3. **Worker-Level Capacity Decrement**:
          Releases worker capacity once for total released slots across all projects:
          ```sql
          CALL openautomate_system.decrement_worker_capacity(p_worker_id := :workerId, p_slots := :totalReleasedSlots);
          ```
       4. **Canonical Project ID Lock Order for Quota Release**:
          To prevent ABBA deadlocks across concurrent sweepers and execution completions, project quotas are released in strictly ascending `project_id` order (`ORDER BY project_id ASC`):
          ```sql
          -- Executed for each affected project in canonical project_id ASC order:
          CALL openautomate_system.decrement_project_quota(p_project_id := proj.project_id, p_slots := proj.released_count);
          ```
       5. **Zero Blind Redispatch**: Executions interrupted by worker timeout or crash are NEVER automatically redispatched to avoid non-idempotent external browser side effects.
       6. **Audit Ledger Logging**: Inserts an audit record into `security_audit_events` with detailed project breakdown metadata:
          ```sql
          INSERT INTO security_audit_events (
              event_type, target_resource, target_id, description, client_ip, metadata, created_at
          ) VALUES (
              'WORKER_DRAIN_TIMEOUT_OFFLINE', 'execution_workers', :workerId,
              'Worker in DRAINING timed out or stopped heartbeating; transitioned to OFFLINE',
              '127.0.0.1',
              jsonb_build_object(
                  'worker_incarnation_id', :workerIncarnationId,
                  'total_released_slots', :totalReleasedSlots,
                  'project_decrements', :projectDecrementsJsonMap
              ),
              clock_timestamp()
          );
          ```
       7. **Post-Commit Asynchronous Cache Sync**: After PostgreSQL transaction commits, updates Redis cache asynchronously: `HSET worker:{workerId} status OFFLINE active_concurrency 0`. If Redis is temporarily down, the PostgreSQL state remains committed and authoritative.
     - If `rowsUpdated == 0`:
       The worker was already transitioned to `OFFLINE` by a concurrent sweeper run or graceful completion event, or was fenced (`TERMINATED`) by a replacement incarnation. The sweeper skips execution updates and skips audit insertion entirely.
5. **Clear Operational Distinction**:
   - **Graceful Drain Completion**: Worker finished all browser executions, published `worker.drain_completed`, recorded `drained_at = clock_timestamp()`, emitted audit event `WORKER_DRAIN_COMPLETED`, and exited code 0.
   - **Stale Drain Recovery**: Worker ceased heartbeating or exceeded drain timeout, `drained_at` remains NULL, sweeper set `status = 'OFFLINE'`, emitted audit event `WORKER_DRAIN_TIMEOUT_OFFLINE`, and marked in-flight executions `FAILED` with `OUTCOME_UNKNOWN`.
   - In both cases, the operational status is `OFFLINE`. The permanent status `TERMINATED` is reserved strictly for superseded incarnations fenced upon re-registration.

### 5.3 Clock Terminology, Drain Timeout & Worker Terminal Lifecycle States

- **Clock Terminology**:
  - `claim_expires_at` in PostgreSQL is a wall-clock `TIMESTAMPTZ` evaluated against `clock_timestamp()`.
  - In-memory worker drain timeout (120s) uses monotonic elapsed time (`System.nanoTime()`), preventing premature timeout if system wall clocks slew.
- **Unambiguous Worker Lifecycle States (`OFFLINE` vs. `TERMINATED`)**:
  Reconciled with Phase 03 Table 22 DDL (`ck_execution_workers_status`) and Phase 06 §3, OpenAutomate strictly separates operational and terminal states:
  1. **`REGISTERED`**: Daemon initialized, AMQP declared, awaiting first heartbeat/dispatch readiness.
  2. **`ONLINE`**: Actively heartbeating ($T \le 10\text{s}$), healthy, active concurrency $< \text{max\_concurrency}$.
  3. **`BUSY`**: Executing tasks at full concurrency capacity ($\text{active\_concurrency} == \text{max\_concurrency}$).
  4. **`DRAINING`**: Received drain command. Dispatch consumer cancelled; completing in-flight browser tasks; rejecting new dispatches.
  5. **`OFFLINE` (Operational Inactive State for Current Incarnation)**:
     - *Graceful Drain Outcome*: Concurrency reaches 0; worker publishes `worker.drain_completed` and exits code 0. Control Plane sets `status = 'OFFLINE'`, `drained_at = clock_timestamp()`.
     - *Heartbeat Timeout / Crash Outcome*: Worker crashes or drops network connection without heartbeats for $> 30\text{s}$. Sweeper sets `status = 'OFFLINE'`.
     - *Forced Drain Timeout Outcome*: Worker exceeds 120s drain timeout; supervisor sends `SIGKILL`. Sweeper sets `status = 'OFFLINE'`.
  6. **`TERMINATED` (Permanent Superseded Incarnation State)**:
     - Occurs **strictly** when a worker daemon re-registers with the same `worker_id` but a **new `worker_incarnation_id`**.
     - Control Plane registration consumer fences out all prior incarnations:
       ```sql
       UPDATE execution_workers
       SET status = 'TERMINATED',
           terminated_at = clock_timestamp(),
           is_fenced = TRUE
       WHERE worker_id = :workerId
         AND worker_incarnation_id != :newIncarnationId;
       ```
     - Incarnations marked `TERMINATED` are permanently dead and can never transition back to `ONLINE` or receive dispatches.
- **Zero Blind Redispatch Invariant**: For any execution running on a worker that transitions to `OFFLINE` due to timeout or crash, status transitions to `FAILED` with category `OUTCOME_UNKNOWN`. The Control Plane **never** automatically redispatches an interrupted execution, as browser automation may have executed non-idempotent external mutations.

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
| **`queue.controlplane.worker-lifecycle`** | `openautomate.execution.events` (topic) | `worker.*` (`worker.registered`, `worker.heartbeat`, `worker.capacity`, `worker.drain_completed`) | Quorum | Multi-consumer, delivery limit 5 | Control Plane `WorkerClusterCoordinator` |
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
6. **Atomic Handle-Relative Quarantine Movement (Quarantine-First)**: The directory is **never** deleted directly. It is atomically moved into `${OPENAUTOMATE_WORKSPACE_ROOT}/.quarantine/{uuid}_{timestamp}` using handle-relative descriptor operations.

### 7.2 Hardened Filesystem Safety, Handle-Relative Mutation & Capability-Probe Contract

#### 7.2.1 Analysis of Filesystem TOCTOU Limitations
In filesystem operations, invoking path-string-based operations like `Files.move(targetPath, quarantinePath, ATOMIC_MOVE)` guarantees that the namespace directory entry switch is atomic at the kernel level (via `rename(2)`). However, path-string moves do **not** eliminate Time-Of-Check to Time-Of-Use (TOCTOU) races. If an attacker or untrusted process can concurrently alter directory entries or substitute symbolic links between the pre-check validation and the mutation call, a path-based move operates on whatever object the path string resolves to at the moment of the call.
Similarly, passing `LinkOption.NOFOLLOW_LINKS` to `Files.readAttributes` validates attributes at a single instant but does not prevent concurrent path substitution immediately thereafter.

#### 7.2.2 Multi-Layered Handle-Relative Strategy
To establish robust, defense-in-depth protection against TOCTOU races, symlink substitution, and directory replacement attacks, OpenAutomate combines operating system boundary defense, handle-relative traversal, object identity verification, and concrete capability probing:

```
┌────────────────────────────────────────────────────────────────────────┐
│ 1. Operating System DAC Boundary Defense                               │
│    - Storage root owned by openautomate:openautomate (0750 / 0700)      │
│    - Untrusted worker/sandbox users have ZERO write access to parent   │
│    - Creation/replacement of entries inside root is physically BLOCKED  │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │
┌───────────────────────────────────▼────────────────────────────────────┐
│ 2. Startup Filesystem Capability Probe Contract                        │
│    - Actively probes SecureDirectoryStream & non-null fileKey()        │
│    - Verifies ATOMIC_MOVE support within quarantine hierarchy          │
│    - Fail-Closed: Disables maintenance if capabilities missing         │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │
┌───────────────────────────────────▼────────────────────────────────────┐
│ 3. Path Containment & Strict Name Validation                           │
│    - Directory name strictly matches UUID regex (no '/', '\', '..')     │
│    - Path normalization and containment within configured root         │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │
┌───────────────────────────────────▼────────────────────────────────────┐
│ 4. Object Identity Capture (NOFOLLOW_LINKS)                            │
│    - Asserts !isSymbolicLink() && isDirectory()                        │
│    - Capture non-null provider-specific fileKey()                      │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │
┌───────────────────────────────────▼────────────────────────────────────┐
│ 5. Handle-Relative Traversal & Atomic Mutation                         │
│    - Open & retain SecureDirectoryStream descriptors on parents        │
│    - Pre-mutation identity revalidation: assert fileKey() matches      │
│    - Execute srcParentStream.move(name, dstParentStream, qName)        │
│    - Same-mount verification (assert identical FileStore)              │
│    - Fail-Closed on any check failure                                  │
└────────────────────────────────────────────────────────────────────────┘
```

1. **Operating System Boundary Defense & Ancestor Discretionary Access Control (DAC)**:
   - Untrusted processes, Playwright browser containers, and background worker sandboxes execute under dedicated, unprivileged system users (e.g. `openautomate_worker`, UID 10001) or container namespaces with strict read-only sandbox mount policies.
   - The authoritative workspace root `${OPENAUTOMATE_WORKSPACE_ROOT}` and all its ancestor directories are strictly governed by Linux DAC ownership and permission boundaries:
     - `/var`: `0755 root:root`
     - `/var/lib`: `0755 root:root`
     - `/var/lib/openautomate`: `0750 openautomate:openautomate` (UID/GID 10000)
     - `${OPENAUTOMATE_WORKSPACE_ROOT}` (`/var/lib/openautomate/workspaces`): `0750 openautomate:openautomate`
     - `.quarantine` (`/var/lib/openautomate/workspaces/.quarantine`): `0700 openautomate:openautomate`
   - In POSIX filesystems, creating, deleting, or substituting a directory entry (including replacing an ancestor with a symlink) requires **write and execute permissions on that directory's parent**. Because untrusted worker or tenant processes possess zero write permissions across `/var`, `/var/lib`, `/var/lib/openautomate`, or `${OPENAUTOMATE_WORKSPACE_ROOT}`, concurrent path or symlink substitution on ancestor paths is physically prevented by the Linux kernel.
2. **Trusted Root Acquisition vs. Retained Handle-Relative Traversal**:
   - **Initial Root Acquisition**: At service initialization, `AdminMaintenanceService` resolves the configured root once via `toRealPath(LinkOption.NOFOLLOW_LINKS)`, actively asserts ancestor directory ownership and permissions, and opens a pinned kernel directory file descriptor:
     ```java
     Path realRootPath = configuredRoot.toRealPath(LinkOption.NOFOLLOW_LINKS);
     SecureDirectoryStream<Path> trustedRootStream = (SecureDirectoryStream<Path>) Files.newDirectoryStream(realRootPath);
     BasicFileAttributes rootAttrs = trustedRootStream.getFileAttributeView(BasicFileAttributeView.class).readAttributes();
     Object pinnedRootKey = rootAttrs.fileKey();
     if (pinnedRootKey == null) {
         throw new SecurityException("Filesystem lacks non-null object identity: " + realRootPath);
     }
     ```
   - **Descriptor-Relative Quarantine Handle Opening**: The quarantine destination directory is opened **relative to the trusted root descriptor** without string-based path resolution:
     ```java
     // Opened relative to trusted root descriptor with NOFOLLOW_LINKS
     SecureDirectoryStream<Path> dstParentStream = (SecureDirectoryStream<Path>) trustedRootStream.newDirectoryStream(
         Path.of(".quarantine"), LinkOption.NOFOLLOW_LINKS
     );
     BasicFileAttributes qAttrs = dstParentStream.getFileAttributeView(BasicFileAttributeView.class).readAttributes();
     Object pinnedQuarantineKey = qAttrs.fileKey();
     if (qAttrs.isSymbolicLink() || !qAttrs.isDirectory() || pinnedQuarantineKey == null) {
         throw new SecurityException("Quarantine directory invalid or lacks object identity");
     }
     ```
   - Both `trustedRootStream` (source parent) and `dstParentStream` (destination parent) are held open throughout validation and mutation. Path lookup races are physically eliminated because subsequent operations execute strictly via kernel file descriptors relative to the retained handles.
3. **Directory Name & Containment Validation**:
   - Candidate names must match strict UUID regex (`^[0-9a-fA-F-]{36}$`). Any path separators (`/`, `\`), null bytes (`\0`), or relative navigation segments (`..`) are rejected immediately with `400 Bad Request`.
   - Real-path containment assertion:
     ```java
     Path realRoot = configuredRoot.toRealPath(LinkOption.NOFOLLOW_LINKS);
     Path realTarget = targetPath.toRealPath(LinkOption.NOFOLLOW_LINKS);
     if (!realTarget.startsWith(realRoot) || realTarget.equals(realRoot)) {
         throw new SecurityException("Path containment violation: " + targetPath);
     }
     ```
4. **Object Identity Verification (`fileKey`) & Provider Limitations**:
   - `BasicFileAttributes.fileKey()` returns an opaque, provider-specific object (typically POSIX `(st_dev, st_ino)` on Unix/Linux).
   - In OpenAutomate, identity verification strictly requires a **usable, non-null `fileKey()`**. If `fileKey() == null` (e.g. non-POSIX filesystems, some tmpfs implementations, or network file shares lacking stable inode numbers), the filesystem cannot guarantee object identity, and the operation fails closed.
   - Pre-check attributes capture the initial key:
     ```java
     BasicFileAttributes preAttrs = Files.readAttributes(targetPath, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
     if (preAttrs.isSymbolicLink() || !preAttrs.isDirectory()) {
         throw new SecurityException("Target is a symbolic link or not a directory: " + targetPath);
     }
     Object initialFileKey = preAttrs.fileKey();
     if (initialFileKey == null) {
         throw new SecurityException("Filesystem does not provide non-null object identity: " + targetPath);
     }
     ```
5. **Handle-Relative Atomic Mutation Contract (`SecureDirectoryStream.move()`)**:
   - Pre-mutation identity revalidation is performed through the pinned directory stream:
     ```java
     // Revalidate candidate attributes relative to trustedRootStream descriptor
     BasicFileAttributes currentAttrs = trustedRootStream.getFileAttributeView(
         candidateName, BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS
     ).readAttributes();

     if (currentAttrs.isSymbolicLink() || !initialFileKey.equals(currentAttrs.fileKey())) {
         throw new SecurityException("Object identity mismatch or symlink substitution detected: " + candidateName);
     }

     // Generate collision-free destination name to prevent accidental overwrite
     Path quarantineEntryName = Path.of(candidateName.toString() + "_" + UUID.randomUUID() + ".orphan");

     // Handle-relative atomic move across retained descriptors
     trustedRootStream.move(candidateName, dstParentStream, quarantineEntryName);
     ```
   - **No Silent Fallback**: The service **never** silently falls back to path-based `Files.move()` if secure streams are unavailable.
6. **Provider Atomicity Guarantees & Linux Capability Reality**:
   - *What Java NIO Guarantees*: On Linux (AlmaLinux 10 kernel 6.x) with ext4 or xfs, Java's `SecureDirectoryStream.move()` maps to POSIX `renameat(2)` via OpenJDK internal native bindings (`sun.nio.fs.UnixDirectoryStream`). POSIX guarantees that directory rename within the same mount point is atomic.
   - *What Java NIO Does Not Provide (Atomicity Limits)*: Standard Java NIO.2 does **not** expose Linux `openat2` flags (`RESOLVE_BENEATH | RESOLVE_NO_SYMLINKS`) or `renameat2` flags (`RENAME_NOREPLACE`) directly. Overwrite mitigation in Java is achieved probabilistically by generating a cryptographically random UUID target name (`candidateName + "_" + UUID.randomUUID() + ".orphan"`) and verifying non-existence before mutation. While this makes collision probability negligible ($2^{-122}$), it does not constitute a formal kernel-enforced atomic no-replace guarantee in standard Java.
   - *Future Native Hardening Path*: If a strict kernel-level no-replace guarantee is mandated in future hardening, it must be introduced via native JNI or Java Foreign Function & Memory (FFM) API calling Linux `renameat2(2)` with `RENAME_NOREPLACE` directly, rather than claiming standard Java NIO supports it.
   - *Same-Mount Requirement*: `${OPENAUTOMATE_WORKSPACE_ROOT}` and its `.quarantine` subdirectory MUST reside on the exact same physical mount point (`FileStore`). Cross-filesystem moves cannot execute atomically and are strictly rejected (`AtomicMoveNotSupportedException`).
7. **Concrete Startup Capability-Probe Contract**:
   At application startup, `AdminMaintenanceService.probeFilesystemCapabilities()` performs an active capability probe against the storage roots:
   - Verifies `FileStore.supportsFileAttributeView(BasicFileAttributeView.class)`.
   - Creates a temporary probe directory `${OPENAUTOMATE_WORKSPACE_ROOT}/.probe_{uuid}`.
   - Opens probe directory using `Files.newDirectoryStream(...)`; verifies that the stream implements `java.nio.file.SecureDirectoryStream`.
   - Reads attributes using `LinkOption.NOFOLLOW_LINKS` and verifies that `attrs.fileKey() != null`.
   - Executes a descriptor-relative test `trustedRootStream.move()` into `.quarantine/` and cleans up.
   - **Fail-Closed Policy**: If `SecureDirectoryStream` is not supported, or if `fileKey()` returns null, or if atomic move fails, maintenance mutation endpoints are **disabled immediately** (`HTTP 503 Service Unavailable`, logging `WORKSPACE_MAINTENANCE_DISABLED_CAPABILITY_PROBE_FAILED`).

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
| 20 | `GET` | `/api/v1/auth/verify-dev-admin` | `ROLE_DEV_ADMIN` | Nginx internal subrequest verification for Grafana. Emits `X-Auth-User: <username>` and `X-Auth-Role: Editor` headers | None (Read-only) |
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
- **`503 Service Unavailable`**: Downstream dependency unavailable (RabbitMQ cluster unreachable, Loki daemon offline, maintenance capabilities unsupported).

### 8.3 Append-Only Audit Logging & Dedicated Client-IP Trust Boundary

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

#### 8.3.1 Dedicated Multi-Tier Client-IP Trust Boundary Architecture
To ensure audit records cannot be spoofed using forged client HTTP headers (`X-Forwarded-For`, `X-Real-IP`, `Client-IP`), OpenAutomate enforces a strict, multi-tiered proxy trust boundary architecture across five distinct physical and logical layers:

```
[Tier 1: External Clients] ── (Untrusted Public Edge: All client-supplied forwarding headers erased)
           │
           ▼
[Tier 2: Upstream Cloud LB] ── (Optional AWS ALB / GCP LB: Trusted strictly via ${OPENAUTOMATE_TRUSTED_LB_CIDR})
           │
           ▼
[Tier 3: Nginx Gateway] ───── (Perimeter Sanitizer: Strips headers, sets X-Forwarded-For to real client socket)
           │
           ▼ (Internal app-net: Isolated Docker Bridge)
[Tier 4: Tomcat RemoteIpValve] (Spring Boot: Trusts ONLY dedicated Nginx IP ${OPENAUTOMATE_TRUSTED_PROXY_REGEX})
           │
           ▼
[Tier 5: Audit Ledger Engine] ─ (request.getRemoteAddr() extracts canonical verified IPv4/IPv6 client IP)
```

1. **Tier 1 (External Clients)**:
   - Untrusted internet clients connecting to the platform edge. All incoming client-supplied forwarding headers (`X-Forwarded-For`, `X-Real-IP`, `X-Forwarded-Proto`, `Forwarded`, `X-Auth-*`) are treated as untrusted adversary inputs and stripped.
2. **Tier 2 (Upstream Cloud Load Balancers — Optional & Explicit Rendering Contract)**:
   - When deployed behind an upstream cloud load balancer (e.g. AWS ALB, GCP Cloud Load Balancing, or corporate ingress), Nginx utilizes `ngx_http_realip_module` to extract the client IP.
   - **Template & Rendering Contract (`envsubst`)**: Nginx configuration is rendered from a source template (`/etc/nginx/templates/default.conf.template`) using the official entrypoint rendering mechanism (`/docker-entrypoint.d/20-envsubst-on-templates.sh`):
     - **Profile A (Deployed Behind Cloud Load Balancer)**:
       The template explicitly renders the trusted load balancer CIDR:
       ```nginx
       # Rendered via envsubst during container startup
       set_real_ip_from ${OPENAUTOMATE_TRUSTED_LB_CIDR};
       real_ip_header X-Forwarded-For;
       real_ip_recursive on;
       ```
       The environment variable `OPENAUTOMATE_TRUSTED_LB_CIDR` must be explicitly provided (e.g. `10.100.0.0/16`). Startup validation scripts verify that the variable is non-empty and syntactically valid.
     - **Profile B (Direct Internet / Standalone Ingress — No Upstream Load Balancer)**:
       When no upstream load balancer is present in the deployment topology, the `set_real_ip_from`, `real_ip_header`, and `real_ip_recursive` directives are **completely omitted** from the Nginx configuration. Nginx natively and authoritatively uses the immediate incoming client TCP socket address as `$remote_addr`. The unconditional use of `127.0.0.1/32` as a fake default is strictly prohibited.
     - **Pre-Flight Validation & Fail-Closed Startup (`nginx -t`)**: After substitution, the entrypoint script executes `nginx -t`. If `${OPENAUTOMATE_TRUSTED_LB_CIDR}` is missing, malformed, or causes a syntax error, Nginx container startup **aborts immediately with exit code 1** (*fail-closed*).
     - **Prohibition of Broad CIDRs**: Nginx is strictly prohibited from configuring broad private networks (such as `10.0.0.0/8`, `172.16.0.0/12`, or `192.168.0.0/16`) as trusted load balancers, as doing so would allow internal adjacent containers to spoof client identities.
3. **Tier 3 (Nginx Reverse Proxy Gateway & Header Sanitization)**:
   - The Nginx edge gateway terminates client TLS, validates requests, and explicitly overwrites all client forwarding headers before passing the request to the Spring Boot backend:
     ```nginx
     # Overwrite incoming client-forged headers with verified client socket address
     proxy_set_header X-Real-IP $remote_addr;
     proxy_set_header X-Forwarded-For $remote_addr;
     proxy_set_header X-Forwarded-Proto $scheme;
     proxy_set_header X-Forwarded-Host $host;
     ```
   - Notice that `proxy_set_header X-Forwarded-For $remote_addr;` completely **overwrites** rather than appends to incoming client headers, preventing any client-supplied spoofed IPs from reaching the backend.
4. **Tier 4 (Tomcat RemoteIpValve Enforcement & WebServerFactoryCustomizer Configuration Contract — P1-04 Reconciliation)**:
   - The Spring Boot backend container does not bind port 8080 to the host network interface. It is accessible exclusively through the internal Docker bridge network (`app-net`) from the dedicated Nginx reverse proxy gateway container. Direct untrusted external TCP connections to port 8080 are dropped by kernel packet filters.
   - **Elimination of Arbitrary Regex Inputs**: Rather than accepting arbitrary, unverified regular expressions or relying on finite sample-IP probe lists, OpenAutomate enforces an exact, narrow configuration contract using the explicit deployment property:
     `OPENAUTOMATE_TRUSTED_PROXY_IP` (mapped to Spring property `openautomate.security.trusted-proxy-ip`).
   - **Lifecycle Guarantee via `WebServerFactoryCustomizer`**: To guarantee that Tomcat's `RemoteIpValve` is configured and validated **strictly before** the embedded Tomcat connector initializes and begins accepting HTTP requests, configuration is managed by a dedicated `WebServerFactoryCustomizer<TomcatServletWebServerFactory>` bean:
     ```java
     @Configuration
     public class TomcatTrustedProxyConfiguration implements WebServerFactoryCustomizer<TomcatServletWebServerFactory> {
         private static final Logger log = LoggerFactory.getLogger(TomcatTrustedProxyConfiguration.class);

         @Value("${openautomate.security.trusted-proxy-ip:#{null}}")
         private String trustedProxyIp;

         @Override
         public void customize(TomcatServletWebServerFactory factory) {
             // 1. Mandatory presence check (reject null or whitespace)
             if (trustedProxyIp == null || trustedProxyIp.trim().isEmpty()) {
                 throw new ApplicationContextException(
                     "FATAL: openautomate.security.trusted-proxy-ip (OPENAUTOMATE_TRUSTED_PROXY_IP) " +
                     "is missing or empty. Application startup aborted to prevent unauthenticated header spoofing."
                 );
             }

             String rawIp = trustedProxyIp.trim();

             // 2. Reject hostnames, wildcards, or CIDR notation in exact-IP profile
             if (rawIp.contains("/") || rawIp.contains("*") || rawIp.contains("?") || rawIp.contains(" ")) {
                 throw new ApplicationContextException(
                     "FATAL: openautomate.security.trusted-proxy-ip must be a literal IPv4 or IPv6 address, " +
                     "not a CIDR, hostname, or wildcard pattern: " + rawIp
                 );
             }

             // 3. Literal IP validation without DNS lookups (fail-closed on invalid syntax)
             InetAddress validatedAddress;
             try {
                 // Pure textual address parsing without network I/O
                 validatedAddress = InetAddresses.forString(rawIp);
             } catch (IllegalArgumentException ex) {
                 throw new ApplicationContextException(
                     "FATAL: openautomate.security.trusted-proxy-ip is not a syntactically valid literal IPv4/IPv6 address: " + rawIp, ex
                 );
             }

             // 4. Construct escaped, fully-anchored exact regex
             String anchoredRegex;
             if (validatedAddress instanceof Inet4Address) {
                 anchoredRegex = "^" + Pattern.quote(rawIp) + "$";
             } else {
                 anchoredRegex = "^" + Pattern.quote(validatedAddress.getHostAddress()) + "$";
             }

             // 5. Configure Tomcat RemoteIpValve BEFORE embedded connector begins request processing
             factory.addContextCustomizers(context -> {
                 RemoteIpValve valve = new RemoteIpValve();
                 valve.setRemoteIpHeader("X-Forwarded-For");
                 valve.setProtocolHeader("X-Forwarded-Proto");
                 valve.setInternalProxies(anchoredRegex);
                 context.getPipeline().addValve(valve);
             });

             log.info("Successfully configured secure Tomcat RemoteIpValve with exact trusted proxy IP: {} (anchored regex: {})", rawIp, anchoredRegex);
         }
     }
     ```
   - **Alternative Dedicated Subnet Profile (`OPENAUTOMATE_TRUSTED_PROXY_CIDR`)**:
     In dynamic orchestrator environments where Nginx ingress containers scale dynamically across a dedicated proxy bridge, the deployment may supply `OPENAUTOMATE_TRUSTED_PROXY_CIDR` (e.g. `172.28.0.0/29`). The customizer:
     1. Validates that the CIDR prefix length is strictly bounded ($\ge /28$, $\le /30$); broad networks (`/8`, `/12`, `/16`) are unconditionally rejected.
     2. Verifies that the subnet is dedicated exclusively to trusted proxy containers.
     3. Converts the CIDR using verified IP arithmetic into an anchored regular expression matching strictly that narrow host range.
   - **Fail-Closed Protection Against Rogue Containers**: `RemoteIpValve` processes `X-Forwarded-For` **if and only if** the immediate TCP socket connection originates from an IP matching the anchored exact proxy pattern. If an adjacent container on `app-net` (e.g. a compromised worker at `172.28.0.5`) attempts a direct TCP connection to backend port 8080 with a forged `X-Forwarded-For: 198.51.100.1` header, `RemoteIpValve` evaluates `172.28.0.5` against `^172\.28\.0\.2$`. Because it does not match, `RemoteIpValve` ignores the header completely and sets `request.getRemoteAddr()` to `172.28.0.5`, failing closed against spoofing.
5. **Tier 5 (Canonical Application Client Address Extraction)**:
   - `SecurityAuditLogger` and Spring Security extract client IP exclusively via:
     `HttpServletRequest.getRemoteAddr()`.
   - Once `RemoteIpValve` validates the trusted proxy chain, `request.getRemoteAddr()` returns the sanitized, genuine client IP. Raw `request.getHeader("X-Forwarded-For")` calls are strictly prohibited in application code.
   - **IPv4 and IPv6 Support**: Both IPv4 and IPv6 client addresses (including canonical loopback `::1`, IPv4-mapped IPv6, and link-local addresses) are fully supported and recorded in `security_audit_events.client_ip`.

---

## 9. Comprehensive Acceptance Scenarios & Design-Readiness Matrix

The following 100 acceptance scenarios define the exhaustive testing contracts required to verify Phase 08 implementation readiness.

| Scenario ID | Domain | Test Condition & Trigger | Expected System Behavior | Verification Assertion |
| :---: | :--- | :--- | :--- | :--- |
| **SCEN-08-01** | Authorization | Unauthenticated request to `GET /api/v1/admin/workers` | Intercepted by Spring Security filter chain | HTTP `401 Unauthorized`; empty response body. |
| **SCEN-08-02** | Authorization | User with `ROLE_ADMIN` attempts `POST /api/v1/admin/workers/{id}/drain` | Rejected by `@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")` | HTTP `403 Forbidden`; security audit warning emitted. |
| **SCEN-08-03** | Authorization | Direct REST invocation bypassing React frontend guards | Backend security filters independently assert `ROLE_DEV_ADMIN` | HTTP `403 Forbidden`; no UI bypass possible. |
| **SCEN-08-04** | Authorization | STOMP client sends `SUBSCRIBE` to `/topic/admin/workers` lacking DEV_ADMIN | `StompSecurityChannelInterceptor` intercepts frame | Frame dropped; STOMP `ERROR` frame sent; socket closed. |
| **SCEN-08-05** | Authorization | User attempts to subscribe to another user's session queue `/user/queue/task-1` | Inbound STOMP interceptor checks principal equality | Rejected with `403 Forbidden`; cross-user eavesdropping prevented. |
| **SCEN-08-06** | Worker Grid | DEV_ADMIN initiates drain on active worker (`POST .../drain`) | PostgreSQL transaction commits DRAINING state, stages outbox command, and logs audit record. Outbox relay publishes to AMQP asynchronously; Redis updated asynchronously as derived cache. | HTTP `202 Accepted`; worker cancels dispatch consumer; active executions complete naturally; Redis failure does not invalidate committed DB state. |
| **SCEN-08-07** | Worker Grid | Worker active concurrency reaches zero during drain | Worker publishes `WorkerDrainCompletedEvent`, awaits broker confirm, and exits | Worker transitions to `OFFLINE` in PostgreSQL/Redis; exit code 0. |
| **SCEN-08-08** | Worker Grid | Draining worker exceeds 120s timeout with stuck browser | Host supervisor sends `SIGKILL`; lease sweeper detects timeout | Worker marked `OFFLINE` in PostgreSQL; in-flight executions marked `FAILED` with `OUTCOME_UNKNOWN` (zero blind redispatch). (`TERMINATED` is reserved strictly for superseded incarnations upon re-registration). |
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
| **SCEN-08-22** | Incidents | Delayed firing alert received (`startsAt <= alertmanager_resolved_at`) | Timestamp comparison detects stale delivery | Alert safely discarded; diagnostic audit note logged; incident status unmodified. |
| **SCEN-08-23** | Incidents | Webhook delivered without `X-OpenAutomate-Webhook-Token` | Webhook security filter rejects request | HTTP `401 Unauthorized`; failure logged to `security_audit_events`. |
| **SCEN-08-24** | Incidents | Webhook delivered with valid token but without browser CSRF token | Machine-to-machine CSRF exemption matches URI | Processed successfully (`200 OK`); CSRF token not required. |
| **SCEN-08-25** | Incidents | Firing alert arrives for fingerprint whose prior incident is `CLOSED` and `startsAt > alertmanager_resolved_at` | Advisory lock verifies new generation; matches outside partial unique index filter | Fresh incident row inserted with `status = 'OPEN'`; historical closed record intact. |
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
| **SCEN-08-49** | Incidents | Delayed firing notification received after prior incident is `RESOLVED` (`startsAt <= alertmanager_resolved_at`) | Advisory lock serializes check; evaluates historical resolution timestamp | Discarded safely with HTTP 200 OK; diagnostic audit note emitted; zero rows mutated in `infrastructure_incidents`. |
| **SCEN-08-50** | Incidents | Delayed firing notification received after prior incident is `CLOSED` (`startsAt <= alertmanager_resolved_at`) | Advisory lock serializes check; evaluates historical resolution timestamp | Discarded safely with HTTP 200 OK; closed post-mortem evidence preserved untouched. |
| **SCEN-08-51** | Incidents | Genuinely new firing generation (`startsAt > alertmanager_resolved_at`) for previously resolved/closed fingerprint | Advisory lock checks timestamp; identifies genuine recurring generation | Fresh incident row created (`status = 'OPEN'`); prior resolved/closed record preserved. |
| **SCEN-08-52** | Incidents | Concurrent firing and resolved notifications delivered simultaneously for same fingerprint | PostgreSQL `pg_advisory_xact_lock(hashtext(fingerprint))` serializes transactions | Executed strictly in serialization order without deadlocks or split-brain state. |
| **SCEN-08-53** | Incidents | Duplicate delivery of firing notification belonging to older generation | Advisory lock acquired; timestamp comparison confirms `startsAt <= alertmanager_resolved_at` | Idempotently discarded with HTTP 200 OK; database unmodified. |
| **SCEN-08-54** | Maintenance | Candidate workspace directory is replaced with symlink during traversal | Pre-mutation revalidation compares `fileKey` (inode/dev ID) | Identity mismatch detected; mutation aborted; SecurityException raised; fails closed. |
| **SCEN-08-55** | Maintenance | Parent-directory symlink substitution attempt between validation and mutation | `SecureDirectoryStream` / descriptor-relative operations assert root containment | Handle-relative move rejects traversal bypass; fails closed; directory untouched. |
| **SCEN-08-56** | Maintenance | Storage root resides on unsupported filesystem lacking POSIX permissions or atomic move | Startup capability detector checks `FileStore` attributes | Maintenance operations disabled defensively; HTTP `503 Service Unavailable`; fails closed. |
| **SCEN-08-57** | Maintenance | Cross-filesystem move attempt between workspace root and quarantine directory | Check asserts identical device ID (`st_dev`) | Cross-device move rejected; HTTP `422 Unprocessable Entity`; fails closed. |
| **SCEN-08-58** | Worker Grid | Worker drain completion published to `queue.controlplane.worker-lifecycle` with Publisher Confirms | Broker issues `basic.ack` confirming disk write; no `basic.return` received | Worker receives confirmation, flushes metrics, and terminates cleanly with exit code 0. |
| **SCEN-08-59** | Worker Grid | Worker drain completion broker confirmation timeout / NACK | Worker retries 3 times; if broker offline, worker logs error and exits with code 1 | Control Plane lease sweeper detects lease expiry (`claim_expires_at <= now()`); marks worker `OFFLINE`. |
| **SCEN-08-60** | Worker Grid | Control Plane consumes `WorkerDrainCompletedEvent` from Quorum Queue | Database transaction commits `status = 'OFFLINE'` before AMQP acknowledgement | Transaction commits in PostgreSQL; `channel.basicAck` issued strictly post-commit. |
| **SCEN-08-61** | Worker Grid | Control Plane crash after database commit but before `basicAck` | RabbitMQ redelivers message to surviving replica | Consumer executes conditional update (affects 0 rows), detects idempotent completion, and basicAcks cleanly. |
| **SCEN-08-62** | Audit / Security | Client sends forged `X-Forwarded-For: 8.8.8.8` through Nginx reverse proxy | Nginx overwrites header with `$remote_addr`; Tomcat `RemoteIpValve` validates trusted proxy | `request.getRemoteAddr()` returns genuine client IP; `security_audit_events` logs verified IP. |
| **SCEN-08-63** | Worker Grid | Worker drain completion published with `mandatory=true`; unroutable routing key | Broker emits `basic.return (NO_ROUTE 312)` before publisher ACK | Worker detects return via correlated return listener, aborts clean exit, retries 3 times, logs error, and terminates with exit code 1. |
| **SCEN-08-64** | Worker Grid | Worker drain completion broker NACK / connection failure after 3 retries | Worker terminates with exit code 1; does not claim clean completion | Control Plane lease sweeper reclaims worker upon lease expiry (`claim_expires_at <= clock_timestamp()`). |
| **SCEN-08-65** | Worker Grid | Publisher ACK received without return; verified queue acceptance | Worker confirms durable queue delivery; closes AMQP | Clean shutdown executed; exit code 0. |
| **SCEN-08-66** | Maintenance | Handle-relative directory mutation via `SecureDirectoryStream.move()` | Source and quarantine parent directory descriptors retained | Directory quarantined atomically via directory handle without path-string resolution. |
| **SCEN-08-67** | Maintenance | Startup filesystem capability probe fails (lacks `SecureDirectoryStream` or non-null `fileKey()`) | Probe asserts capabilities; detects failure | Maintenance mutation endpoints disabled defensively with HTTP 503 Service Unavailable. |
| **SCEN-08-68** | Incidents | Alertmanager resolution at 10:00, operator manual resolution at 10:30; new firing flare-up arrives with `startsAt = 10:15` | Evaluates automated event boundary `alertmanager_resolved_at` (10:00), NOT operator `resolved_at` (10:30); `startsAt 10:15 > 10:00` | Fresh generation correctly accepted (`status = 'OPEN'`); operator signoff never suppresses automated alert ingestion. |
| **SCEN-08-69** | Incidents | Operator resolves incident manually before Alertmanager resolved arrives | Alertmanager resolution matched to generation `(fingerprint, startsAt)`; sets `alertmanager_resolved_at = endsAt` | Event boundary recorded faithfully; operator manual `resolved_at` preserved independently for administrative auditing. |
| **SCEN-08-70** | Audit / Security | Untrusted internal container on Docker network sends forged `X-Forwarded-For` to backend port 8080 | `RemoteIpValve` checks source IP against narrow `internal-proxies` allowlist | Source IP does not match Nginx proxy allowlist; header ignored; TCP socket IP enforced. |
| **SCEN-08-71** | Incidents | Stale Alertmanager firing notification discarded | Stale generation evaluation rejects packet | Zero rows mutated in `infrastructure_incidents`; diagnostic audit record persisted in `security_audit_events`. |
| **SCEN-08-72** | Worker Grid | Duplicate drain completion delivery arriving after worker already marked `OFFLINE` | Conditional CAS matches `status = 'DRAINING'`; affects 0 rows | Consumer basicAcks idempotently without state corruption or duplicate audit event. |
| **SCEN-08-73** | Incidents | Alertmanager resolution event at 10:00 (`endsAt = 10:00`), webhook delivery delayed and processed at 10:05; new generation flare-up arrives with `startsAt = 10:02` | `effective_resolution_ts` evaluates event-time 10:00 (`alertmanager_resolved_at`), NOT processing time 10:05 | New generation correctly accepted (`startsAt 10:02 > 10:00`); fresh incident inserted with `status = 'OPEN'`. |
| **SCEN-08-74** | Incidents | Firing alert with startsAt = 09:55:00 evaluated against legacy incident created at 10:00:00 where both alertmanager_resolved_at and resolved_at are NULL | Fallback boundary evaluates to created_at (10:00:00); startsAt (09:55:00) <= created_at (10:00:00) | Stale firing packet safely discarded; zero rows mutated in infrastructure_incidents; diagnostic audit record logged; HTTP 200 returned. |
| **SCEN-08-75** | Incidents | Operator manually resolves incident at 10:10; Alertmanager resolution arrives with `endsAt = 10:00` | Resolution matched via `(fingerprint, startsAt)`; sets `alertmanager_resolved_at = 10:00` | Event chronology strictly reflects Alertmanager timeline (10:00); operator resolution (`resolved_at = 10:10`) isolated to human post-mortem audit. |
| **SCEN-08-76** | Audit / Security | External attacker injects forged `X-Forwarded-For: 1.2.3.4` through upstream load balancer | Nginx checks upstream source against `${OPENAUTOMATE_TRUSTED_LB_CIDR}`; if untrusted, drops header and uses TCP address | `request.getRemoteAddr()` returns genuine upstream socket IP; forged IP ignored in audit ledger. |
| **SCEN-08-77** | Audit / Security | Missing or malformed `OPENAUTOMATE_TRUSTED_PROXY_IP` configuration at application startup | `TomcatTrustedProxyConfiguration` `WebServerFactoryCustomizer` validates IP syntax during Tomcat factory creation | Application startup aborts immediately with `IllegalStateException` (*fail-closed*); backend never initializes with unvalidated proxy configuration. |
| **SCEN-08-78** | Maintenance | Attacker attempts symlink replacement of `.quarantine` directory during maintenance scan | Destination opened descriptor-relatively via `trustedRootStream.newDirectoryStream(".quarantine", NOFOLLOW_LINKS)` | Symlink detected and rejected; traversal operates strictly on pinned inode; operation aborted with SecurityException. |
| **SCEN-08-79** | Maintenance | Workspace filesystem provider returns `attrs.fileKey() == null` or lacks `SecureDirectoryStream` | Startup capability probe detects unsupported filesystem guarantees | Maintenance mutation endpoints fail closed with HTTP `503 Service Unavailable`; zero unsafe path moves attempted. |
| **SCEN-08-80** | Grafana Edge | DEV_ADMIN requests `/grafana/`; Control Plane subrequest returns 200 OK but omits `X-Auth-User` header | Nginx evaluates `$auth_user = ""` in `if ($auth_user = "") { return 403; }` | Nginx terminates request immediately with HTTP `403 Forbidden`; unauthenticated Grafana access prevented. |
| **SCEN-08-81** | Worker Grid | High-concurrency worker publishes `worker.drain_completed` with `mandatory=true`; unroutable broker return (`312 NO_ROUTE`) followed by broker ACK | Worker publisher confirm listener correlates sequence number; `ReturnListener` sets future to `ROUTING_FAILED` | Future completes with failure despite subsequent `basic.ack`; worker retries up to 3 times and exits code 1. |
| **SCEN-08-82** | Worker Grid | RabbitMQ redelivers `WorkerDrainCompletedEvent` after database commit; worker already `OFFLINE` | Conditional update `WHERE status = 'DRAINING'` affects 0 rows; consumer skips audit insert | Consumer issues `channel.basicAck`; zero duplicate audit records inserted into `security_audit_events`. |
| **SCEN-08-83** | Worker Grid | Worker daemon re-registers with existing `worker_id` but new `worker_incarnation_id` | Control Plane registration consumer executes incarnation fencing update | Prior incarnation transitioned from `OFFLINE`/`DRAINING` to `TERMINATED` with `is_fenced = TRUE`; new incarnation inserted `ONLINE`. |
| **SCEN-08-84** | Incidents | Firing alert with startsAt = 10:05:00 evaluated against legacy incident created at 10:00:00 where both resolution timestamps are NULL | Fallback boundary evaluates to created_at (10:00:00); startsAt (10:05:00) > created_at (10:00:00) | Genuinely new alert generation detected; fresh incident inserted with status = 'OPEN', first_seen_at = 10:05:00, and new UUID. |
| **SCEN-08-85** | Grafana Edge | Unrelated internal container on Docker network attempts direct TCP connection to Grafana port 3000 with forged `X-WEBAUTH-USER` and `X-WEBAUTH-ROLE` | Grafana `[auth.proxy]` checks client socket IP against narrow `whitelist = 172.29.0.2` (exact Nginx container IP) | Client socket IP does not match whitelist; Grafana rejects connection strictly with HTTP `407 Proxy Authentication Required`; forged identity escalation completely prevented. |
| **SCEN-08-86** | Incidents | Concurrent duplicate Alertmanager firing webhooks with identical `startsAt` and `fingerprint` | Handled via transaction-scoped advisory lock `pg_advisory_xact_lock(hashtext(fingerprint))` | First transaction executes `INSERT` (`status = 'OPEN'`); second transaction detects existing generation and executes idempotent `UPDATE` on `last_seen_at` without duplicate row. |
| **SCEN-08-87** | Incidents | Query latest incident for fingerprint with historical closed incident (Incident A: resolved 08:30, closed 11:00) and newer active generation (Incident B: fired 09:00, active) | Query evaluates `ORDER BY first_seen_at DESC, created_at DESC LIMIT 1` (independent of `closed_at`) | Query selects active Incident B; eliminates the historical `closed_at` chronological inversion defect. |
| **SCEN-08-88** | Incidents | Alertmanager resolution arrives with `endsAt = 10:30`, `startsAt = 10:00` | Exact generation lookup `WHERE fingerprint = :fingerprint AND first_seen_at = :startsAt`; updates `status = 'RESOLVED'`, `alertmanager_resolved_at = 10:30` | Targeted generation resolved; `resolved_at` remains `NULL` (strictly isolated to human operator action); unmatched resolution events safely discarded. |
| **SCEN-08-89** | Incidents | Operator manually resolves incident at 12:00 (`resolved_at = 12:00`); Alertmanager resolution recorded at 11:30 (`alertmanager_resolved_at = 11:30`); subsequent flare-up arrives with `startsAt = 11:45` | Generation boundary strictly evaluates `alertmanager_resolved_at = 11:30`; `startsAt 11:45 > 11:30` | Incoming flare-up correctly accepted as a fresh generation (`status = 'OPEN'`); operator signoff never suppresses automated alert ingestion. |
| **SCEN-08-90** | Incidents | Operator marks incident `CLOSED` (`closed_at = 14:00`, `status = 'CLOSED'`); delayed firing alert arrives with `startsAt = 11:00` (prior to `alertmanager_resolved_at = 11:30`) | Stale generation evaluation detects `startsAt <= alertmanager_resolved_at` | Stale packet discarded; zero mutations to `infrastructure_incidents`; audit record `ALERTMANAGER_STALE_FIRING_DISCARDED` inserted; HTTP 200 returned; closed post-mortem preserved. |
| **SCEN-08-91** | Incidents | Flyway migration V15 creates composite index `idx_infrastructure_incidents_chronology` on `(fingerprint, first_seen_at DESC, created_at DESC)` | Database engine executes `EXPLAIN (FORMAT JSON)` on incident generation lookup | Execution plan verifies index scan on composite index with sub-millisecond execution over 100k rows. |
| **SCEN-08-92** | Worker Grid | Worker in `DRAINING` status ceases heartbeating; `last_heartbeat_at < clock_timestamp() - INTERVAL '30 seconds'` | `StaleDrainingWorkerSweeperTask` detects heartbeat timeout on draining worker | Conditional CAS `WHERE status = 'DRAINING'` transitions worker to `OFFLINE`; audit event `WORKER_HEARTBEAT_TIMEOUT_OFFLINE` logged. |
| **SCEN-08-93** | Worker Grid | Worker in `DRAINING` status heartbeats normally but hangs on shutdown; `drained_at IS NULL AND drain_started_at < clock_timestamp() - INTERVAL '150 seconds'` | `StaleDrainingWorkerSweeperTask` detects immutable drain deadline expiration (120s drain + 30s grace) independent of ongoing heartbeats | Worker forcibly transitioned to `OFFLINE` with audit event `WORKER_DRAIN_TIMEOUT_OFFLINE`. |
| **SCEN-08-94** | Worker Grid | Interrupted multi-project in-flight executions on timed-out `DRAINING` worker | `StaleDrainingWorkerSweeperTask` sweeps associated executions in `('DISPATCHED', 'RUNNING')` | Executions transitioned to `status = 'FAILED'`, `OUTCOME_UNKNOWN`; aggregates released slots by `project_id`; calls `decrement_worker_capacity` once and `decrement_project_quota` per project in canonical ascending order (`ORDER BY project_id ASC`) to prevent deadlocks. |
| **SCEN-08-95** | Worker Grid | `StaleDrainingWorkerSweeperTask` commits worker transition to `OFFLINE` in PostgreSQL | Post-commit transaction synchronization hook triggers Redis cluster sync | Redis keys `grid:workers:active` and `grid:capacity:global` synchronized; zero stale worker capacity in Redis cache. |
| **SCEN-08-96** | Worker Grid | Race condition: worker publishes `worker.drain_completed` concurrently with sweeper 150s timeout execution | Handled via PostgreSQL row lock / conditional CAS `WHERE status = 'DRAINING'` | Exactly one transition succeeds; losing transaction affects 0 rows and exits cleanly without double-counting quota decrements. |
| **SCEN-08-97** | Worker Grid | High-concurrency worker finishes all jobs and publishes `worker.drain_completed` with `mandatory = true` to `openautomate.execution.events` | RabbitMQ topic exchange matches two-word key `worker.drain_completed` against binding `worker.*` | Message routed to `queue.controlplane.worker-lifecycle`; confirmed by RabbitMQ broker without `basic.return`. |
| **SCEN-08-98** | Worker Grid | Worker daemon publishes drain completion; RabbitMQ broker drops TCP connection, hangs confirm >10s, or encounters `IOException` | Centralized `completePublication` with `terminalStateEntered.compareAndSet(false, true)` | Completes future with failure, cancels timeout task, evicts simultaneously from `pendingBySeq` and `pendingById`, forces `ROUTING_FAILED` on returned pubs; worker exits code 1 without leak or race. |
| **SCEN-08-99** | Audit / Security | Administrator misconfigures `OPENAUTOMATE_TRUSTED_PROXY_IP` with hostname, broad CIDR, or wildcard | `TomcatTrustedProxyConfiguration` parses literal IP before Tomcat starts | Rejects invalid IP, fails closed with `IllegalStateException` during context initialization; valid literal generates anchored exact-match regex (`^172\.28\.0\.2$`). |
| **SCEN-08-100** | Grafana Edge | Untrusted execution worker daemon on `worker-net` attempts direct TCP connection to Grafana port 3000 | Kernel Docker bridge network isolation lacks Layer 3 routing between `worker-net` and `telemetry-net` | Linux packet filter drops connection (`Connection Refused` / `Network Unreachable`); direct network bypass prevented independently of Grafana HTTP proxy allowlist. |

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

- **Phase 08 Design Specification**: `REVISION 08H — TARGETED CORRECTIONS COMPLETE — READY FOR FINAL APPROVAL`
- **Phase 08 Application Implementation**: `NOT STARTED`
- **Phase 08 Deployment Qualification**: `BLOCKED PENDING IMPLEMENTATION AND FLYWAY MIGRATION V15 EXECUTION`
- **Phase 09 Clearance**: **GRANTED TO BEGIN ARCHITECTURAL DESIGN**. (Phase 09 Docker & Container Deployment Architecture design may proceed independently; deployment execution remains gated on Phase 08 verification).

### 10.3 Chronological Revision History

| Revision | Date | Author | Summary of Changes |
| :---: | :---: | :--- | :--- |
| **08A** | 2026-11-08 | Architecture Group | Initial baseline specification for Admin Operations Center, DLQ replay, incidents, worker drain, and maintenance. |
| **08B** | 2026-11-10 | Architecture Group | **Comprehensive Technical Correction & Hardening Pass**: (1) Fixed DLQ Gated CTE atomicity with explicit dependency joining and Java pre-commit return count validation; (2) Reconciled Alertmanager event timestamps (`startsAt`, `endsAt`) vs processing timestamps; (3) Added explicit machine-to-machine CSRF exception and token auth for `/api/v1/incidents/webhook`; (4) Separated platform-wide (`POST /api/v1/admin/logs/query`) and tenant-scoped (`POST /api/v1/projects/{id}/logs/query`) log query endpoints; (5) Reconciled partial unique index UPSERT syntax with PostgreSQL standards; (6) Pinned Grafana Loki consistently to v3.2.0; (7) Mapped Grafana Auth Proxy role to least-privilege `Editor` with hardened Nginx header stripping; (8) Reordered worker drain sequence around PostgreSQL durable authority before messaging/cache; (9) Hardened worker drain completion and incarnation fencing; (10) Added TOCTOU protection and `LinkOption.NOFOLLOW_LINKS` to filesystem maintenance; (11) Established bidirectional artifact integrity reconciliation (DB-to-FS and FS-to-DB); (12) Reconciled 5 publication retries vs 10 sweeper claim limits; (13) Added missing retention policy mutation API (`PUT .../retention-policy`, 23 endpoints total); (14) Specified audit immutability triggers and anti-spoofed client IP extraction; (15) Reconciled RabbitMQ queue taxonomy against Phase 04 Table 2.1 across 8 canonical Quorum Queues; (16) Expanded acceptance matrix from 22 to 48 comprehensive scenarios; (17) Resolved `DEP-03-P08-02` ownership ambiguity. |
| **08C** | 2026-11-10 | Architecture Group | **Focused Technical Correction Pass**: (1) Designed transactionally safe alert-generation ordering mechanism using PostgreSQL transaction-scoped advisory locks (`pg_advisory_xact_lock(hashtext(fingerprint))`) and historical resolution evaluation (`startsAt <= effective_resolution_ts`), eliminating stale firing generation resurrections; (2) Revised filesystem security contract to distinguish path containment, symlink rejection, object identity (`fileKey`), `SecureDirectoryStream` descriptor-relative traversal, DAC permissions (`0750`/`0700`), pre-mutation revalidation, and fail-closed capability detection, removing overstated atomic move TOCTOU claims; (3) Formulated complete AMQP worker drain lifecycle with publisher confirms on `queue.controlplane.worker-lifecycle`, synchronous broker ACK, post-commit consumer basicAck, and failure recovery matrix; (4) Precisely defined client-IP trust boundary using Nginx `$remote_addr` sanitization, Tomcat native `RemoteIpValve` with internal-proxy allowlists, and `request.getRemoteAddr()` extraction; (5) Corrected SCEN-08-06 to enforce PostgreSQL-first durable authority with asynchronous Redis cache update; (6) Corrected SCEN-08-14 to assert that outbox and DLQ records retain pre-transaction persisted state upon Gated CTE rollback; (7) Reconciled endpoint authorization claim in correction report to reflect the 21 DEV_ADMIN endpoints, machine webhook exception, and tenant log query; (8) Expanded acceptance test matrix from 48 to 62 comprehensive scenarios (`SCEN-08-01` through `SCEN-08-62`). |
| **08D** | 2026-11-10 | Architecture Group | **Single-Document Consolidation & Technical Hardening Pass**: (1) Consolidated all revision history, technical analyses, defect records, and decision rationales into this single canonical specification (`PHASE-08-ADMIN-OPERATIONS-CENTER.md`); (2) Corrected AMQP worker drain completion topic routing mismatch: aligned routing key `worker.drain` with Phase 04 Table 2.1 `worker.*` binding, added mandatory publishing with `basic.return` handling, and differentiated broker ACK from routing confirmation; (3) Enforced executable handle-relative filesystem mutation via `SecureDirectoryStream.move()` with retained directory descriptors, added active startup capability probing, and documented provider-specific `fileKey()` limitations; (4) Corrected incident resolution timestamp precedence to `GREATEST(COALESCE(alertmanager_resolved_at, '-infinity'), COALESCE(resolved_at, '-infinity'))`, removing generic `updated_at`; (5) Narrowed Tomcat `RemoteIpValve.internal-proxies` to dedicated Nginx gateway regex `${OPENAUTOMATE_TRUSTED_PROXY_REGEX}`, preventing internal container spoofing; (6) Reconciled stale-event audit wording: clarified zero rows mutated in `infrastructure_incidents` while diagnostic event is persisted in `security_audit_events`; (7) Differentiated worker exit codes: code 0 on verified clean completion vs code 1 (`EX_UNAVAILABLE`) on publication failure; (8) Expanded acceptance test matrix from 62 to **72 comprehensive scenarios** (`SCEN-08-01` through `SCEN-08-72`). |
| **08E** | 2026-11-10 | Architecture Group | **Focused Technical Correction & Final Specification Reconciliation Pass**: (1) Fixed incident resolution timestamp semantics: automated Alertmanager resolution writes exclusively to `alertmanager_resolved_at`, reserving `resolved_at` strictly for human operator actions; (2) Reconciled `effective_resolution_ts` to `COALESCE(NULLIF(GREATEST(COALESCE(alertmanager_resolved_at, '-infinity'), COALESCE(resolved_at, '-infinity')), '-infinity'), closed_at, created_at)`, resolving the negative-infinity SQL vs. prose fallback contradiction; (3) Added mandatory lifecycle timing example demonstrating that preserving event-time semantics prevents false rejection of fresh flare-ups (10:02 generation following 10:00 resolution processed at 10:05); (4) Eliminated broad private CIDRs (`10/8`, `172.16/12`) from Nginx configuration, replacing them with deployment-specific `${OPENAUTOMATE_TRUSTED_LB_CIDR:127.0.0.1/32}`; (5) Narrowed Tomcat `RemoteIpValve.internal-proxies` to exact dedicated Nginx container gateway IP `${OPENAUTOMATE_TRUSTED_PROXY_REGEX:172\\.28\\.0\\.2}`; (6) Anchored filesystem quarantine handle traversal to retained trusted root directory descriptor, eliminating path-based opening and symlink substitution races; (7) Formulated complete end-to-end contract for `GET /api/v1/auth/verify-dev-admin` emitting `X-Auth-User: <username>` and `X-Auth-Role: Editor` with fail-closed Nginx validation; (8) Standardized on single canonical routing key `worker.drain`, removing all undocumented routing alternatives; (9) Implemented per-publication return and confirmation correlation using sequence number futures, preventing broker ACK from masking unroutable returns; (10) Standardized worker failure exit code strictly to 1, removing `EX_UNAVAILABLE = 69` conflation; (11) Enforced exact-once audit logging on worker drain completion conditioned on `rowsUpdated == 1`; (12) Reconciled worker lifecycle states: `OFFLINE` for voluntary drain, crash, or heartbeat timeout vs. `TERMINATED` strictly for superseded incarnations; (13) Documented Revision 08D report verbal discrepancies; (14) Expanded acceptance matrix from 72 to **83 comprehensive scenarios** (`SCEN-08-01` through `SCEN-08-83`). |
| **08F** | 2026-11-10 | Architecture Group | **P0/P1/P2 Technical Corrections & Final Specification Reconciliation Pass**: (1) **P0 Schema Inconsistency (`closed_at`)**: Added `closed_at TIMESTAMPTZ` and `closed_by UUID` to Flyway migration `V15__update_infrastructure_incidents_partial_unique.sql`; formulated comprehensive 22-column Column-to-Query Compatibility Matrix in §4.1 mapping all referenced columns; defined explicit operator closure semantics; (2) **P1 Nginx Configuration Rendering**: Replaced non-executable placeholder with explicit `envsubst` rendering contract (`/etc/nginx/templates/default.conf.template`), Profile A (Cloud LB) vs. Profile B (direct edge with omitted real-ip directives), pre-flight validation via `nginx -t`, and fail-closed exit code 1; (3) **P1 Tomcat Trusted Proxy Fail-Closed**: Removed default IP fallback in `internal-proxies`; mandated explicit `OPENAUTOMATE_TRUSTED_PROXY_REGEX`; added programmatic `@PostConstruct` startup validation failing application startup if missing or malformed; (4) **P1 Grafana Auth Proxy Whitelist**: Narrowed whitelist from broad `172.28.0.0/16` to exact Nginx gateway IP `172.29.0.2` on `telemetry-net`; documented Grafana 11 `[auth.proxy]` role mapping (`headers = Role:X-WEBAUTH-ROLE`, `org_role = Editor`); (5) **P1 RabbitMQ Publisher Correlation**: Replaced invalid Java example with valid Java 17 design using `ConcurrentSkipListMap` / `ConcurrentHashMap`, correlation via `BasicProperties.getMessageId()`, race-free return vs confirm handling, and distinct delivery boundaries; (6) **P1 Worker Lifecycle Reconciled**: Reconciled heartbeat to 10s and database sweeper timeout to 30s matching Phase 06 §3.2 (eliminating 60s contradiction); corrected SCEN-08-08 to assert transition to `OFFLINE` (reserving `TERMINATED` strictly for superseded incarnations); (7) **P2 Filesystem DAC & Java NIO Limits**: Defined ancestor directory permissions (`0750`/`0700` owned by `openautomate:openautomate`); explicitly acknowledged that UUID naming avoids collisions probabilistically but Java NIO lacks kernel `RENAME_NOREPLACE` without native JNI/FFI `renameat2`; (8) **P2 Deterministic Scenarios**: Replaced ambiguous SCEN-08-74 with deterministic stale rejection (`startsAt <= created_at`) and appended SCEN-08-84 (fresh generation `startsAt > created_at`); added SCEN-08-85 (unrelated container direct Grafana attack rejected by IP whitelist); expanded acceptance matrix to **85 comprehensive scenarios** (`SCEN-08-01` through `SCEN-08-85`). |
| **08G** | 2026-11-10 | Architecture Group | **Full-System Technical Audit, Contract Reconciliation & Design Closure Pass**: (1) **P1-01 Incident Chronology & Lifecycle Semantics**: Formulated generation identity tuple `(fingerprint, startsAt)`, defined 8 distinct incident timestamps, removed `closed_at` from ordering query and `effective_resolution_ts`, added composite index `idx_infrastructure_incidents_chronology` in V15 DDL; (2) **P1-02 Stale DRAINING Worker Sweeper Architecture**: Designed `StaleDrainingWorkerSweeperTask` addressing Phase 06 sweeper gap for `DRAINING` workers with 30s heartbeat loss and 150s grace expiration, conditional CAS, in-flight execution invalidation to `OUTCOME_UNKNOWN`, atomic quota/capacity decrements, and post-commit Redis sync; (3) **P1-03 Canonical RabbitMQ Drain Event**: Reconciled AMQP drain event to canonical `worker.drain_completed` matching topic binding `worker.*` on exchange `openautomate.execution.events`; (4) **P1-04 Java 17 Publisher Confirm Lifecycle**: Formulated complete publisher confirm lifecycle with `ScheduledExecutorService` (10s timeout, dual-map cleanup on all terminal outcomes, shutdown hook); (5) **P1-05 Semantically Safe Trusted Proxy Configuration**: Hardened `TomcatRemoteIpConfigValidator` with semantic rejection of wildcards (`.*`, `.+`, `^.*$`) and probe tests against arbitrary public IPs (`8.8.8.8`, `1.1.1.1`); (6) **P1-06 Dual-Tier Grafana Defense Model**: Differentiated kernel Docker network isolation (L3 drop from `worker-net`) vs Grafana application-layer proxy whitelisting (`whitelist = 172.29.0.2` returning HTTP 407/403); (7) Expanded acceptance matrix from 85 to **100 comprehensive scenarios** (`SCEN-08-01` through `SCEN-08-100`); (8) Added complete 17-subsystem Contract Traceability Matrix (Section 12); (9) Added Final Domain-Classified Acceptance Matrix across 13 technical domains (Section 13). |
| **08H** | 2026-11-10 | Architecture Group | **Final Targeted Corrections & Design Closure Pass**: (1) **P1-01 Incident Boundary Separation & Generation Matching**: Decoupled human operator manual resolution (`resolved_at`) from automated alert boundaries (`alertmanager_resolved_at`), preventing operator signoff from suppressing subsequent alert flare-ups; enforced exact generation tuple matching `WHERE fingerprint = :fingerprint AND first_seen_at = :startsAt` for resolution events, safely discarding unmatched notifications; (2) **P1-02 Durable Drain Deadline & Multi-Project Quota Release**: Added dedicated immutable `drain_started_at TIMESTAMPTZ` to `execution_workers` in Flyway V15 DDL to evaluate drain deadline independently of ongoing heartbeats; updated sweeper to invalidate executions in `('DISPATCHED', 'RUNNING')`, aggregate released concurrency by `project_id`, decrement worker capacity once, and execute `decrement_project_quota` per project in canonical ascending order (`ORDER BY project_id ASC`) to eliminate deadlocks; (3) **P1-03 Race-Safe RabbitMQ Publisher Confirm Lifecycle**: Centralized terminal publication lifecycle via `completePublication` with `AtomicBoolean.compareAndSet(false, true)`, simultaneous eviction across `pendingBySeq` and `pendingById`, active timeout task cancellation, and `channel.basicPublish` try-catch error handling forcing `ROUTING_FAILED` on returned publications; (4) **P1-04 Narrow Trusted-Proxy Configuration Contract**: Replaced loose regex strings and `@PostConstruct` component with dedicated `OPENAUTOMATE_TRUSTED_PROXY_IP` validated via `TomcatTrustedProxyConfiguration implements WebServerFactoryCustomizer<TomcatServletWebServerFactory>`, configuring `RemoteIpValve` before Tomcat starts; (5) **P2-01 Acceptance Matrix Count Reconciliation**: Reconciled Section 9 primary domain distribution (summing to 100 across 10 exclusive domains) with Section 13 cross-cutting capabilities; (6) **P2-02 Deterministic Dual-Tier Grafana Rejections**: Eliminated ambiguous "407 or 403"; Layer 3 network drop produces zero HTTP code, non-whitelisted container request on `telemetry-net` receives HTTP `407 Proxy Authentication Required` from Grafana `[auth.proxy]`, missing header subrequest returns HTTP `403 Forbidden`; (7) **P2-03 Incident Timestamp Inventory Reconciliation**: Reconciled claimed 8 vs actual 9 distinct incident timestamps table; (8) **P2-04 Git Baseline & File-Scope Evidence**: Verified working tree before and after to ensure strict single-file specification modification. |

---

## 11. Historical Analysis, Defect Audit & Traceability Archive

> [!NOTE]
> This section preserves the historical record of technical reviews, defect investigations, rejected approaches, and corrective decisions from Revisions 08A, 08B, 08C, 08D, and 08E to provide complete architectural provenance.

### 11.1 Inventory of Historical Revision Documents
The following documents represent the historical lineage consolidated into this specification:
1. `migration/PHASE-08-ADMIN-OPERATIONS-CENTER-AND-DEV-ADMIN-EXPERIENCE.md` (Revision 08A Baseline) — `HISTORICAL — SUPERSEDED`
2. `migration/PHASE-08-ADMIN-OPERATIONS-CENTER-REVISION-08B.md` (Revision 08B Corrected) — `HISTORICAL — SUPERSEDED`
3. `migration/PHASE-08-REVISION-08B-CORRECTION-AND-RECONCILIATION-REPORT.md` (Revision 08B Report) — `HISTORICAL — SUPERSEDED`
4. `migration/PHASE-08-ADMIN-OPERATIONS-CENTER-REVISION-08C.md` (Revision 08C Corrected) — `HISTORICAL — SUPERSEDED`
5. `migration/PHASE-08-REVISION-08C-CORRECTION-AND-RECONCILIATION-REPORT.md` (Revision 08C Report) — `HISTORICAL — SUPERSEDED`

### 11.2 Historical Defect Evolution & Corrective Analysis

#### 11.2.1 DLQ Gated CTE Atomicity & Pre-Commit Validation (Revision 08A -> 08B)
- **Defect in 08A**: The multi-CTE in §3.5 attempted to update `transactional_outbox`, `dlq_archive_records`, and `security_audit_events` without enforcing a strict dependency chain. If `dlq_archive_records` was not in `REPLAY_QUEUED`, `upd_dlq` updated 0 rows, but `upd_outbox` still committed `transactional_outbox` as `PUBLISHED`, creating an unrecoverable split state. Fictitious columns (`action`, `entity_type`) were referenced.
- **Correction**: Redesigned CTE to join `updated_dlq` directly with `published_outbox` and `ins_audit`. Added programmatic Java pre-commit validation asserting `outbox_count == 1 && dlq_count == 1 && audit_count == 1`, invoking `setRollbackOnly()` on any mismatch.
- **Rejected Alternative**: Staging independent sequential transactions. Rejected because a network failure between outbox update and DLQ update would leave the outbox published without updating the archive record.

#### 11.2.2 Separation of Event Timestamps vs. Processing Timestamps (Revision 08A -> 08B)
- **Defect in 08A**: Claimed event ordering was governed by Alertmanager's `startsAt` and `endsAt`, but recorded `resolved_at = clock_timestamp()` during resolution. This stored server processing time instead of alert resolution time, causing subsequent comparisons (`resolved_at >= alert.endsAt`) to fail.
- **Correction**: Separated `startsAt`/`endsAt` from `created_at`/`updated_at`/`resolved_at`. Added `alertmanager_resolved_at TIMESTAMPTZ` in Flyway migration `V15`.

#### 11.2.3 Machine-to-Machine Webhook CSRF Exception (Revision 08A -> 08B)
- **Defect in 08A**: Asserted all endpoints require browser sessions and CSRF tokens (`X-XSRF-TOKEN`), breaking `/api/v1/incidents/webhook`.
- **Correction**: Explicitly exempted `/api/v1/incidents/webhook` from CSRF; enforced constant-time secret token header authentication (`MessageDigest.isEqual`).

#### 11.2.4 Dual Log Query Endpoints (Revision 08A -> 08B)
- **Defect in 08A**: Only defined `GET /api/v1/admin/logs/query` under `ROLE_DEV_ADMIN`, leaving tenant users with no way to view project logs.
- **Correction**: Established `POST /api/v1/admin/logs/query` (`ROLE_DEV_ADMIN`, platform-wide, audited) and `POST /api/v1/projects/{projectId}/logs/query` (`ROLE_USER`/`ROLE_ADMIN`, AST-enforced project isolation).

#### 11.2.5 Partial Unique Index UPSERT Predicate (Revision 08A -> 08B)
- **Defect in 08A**: Used `ON CONFLICT (fingerprint) DO UPDATE` without matching the partial index predicate. In PostgreSQL, partial unique index conflict inference requires the exact predicate in the `ON CONFLICT` clause.
- **Correction**: Updated clause to `ON CONFLICT (fingerprint) WHERE status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING') DO UPDATE SET ...`.

#### 11.2.6 PostgreSQL Durable Authority for Worker Drain (Revision 08A -> 08B)
- **Defect in 08A**: Initiated drain via Redis CAS before database update.
- **Correction**: Reordered sequence: PostgreSQL transaction commits `status = 'DRAINING'` and outbox command FIRST; Redis updated asynchronously as derived cache.

#### 11.2.7 Stale Alert Firing Resurrecting Resolved Incidents (Revision 08B -> 08C)
- **Defect in 08B**: Because `idx_infrastructure_incidents_active_fingerprint` excludes `RESOLVED` and `CLOSED` rows, a delayed firing notification (`startsAt = 09:00`) arriving after an incident resolved at 10:00 would find no conflict and insert a brand-new `OPEN` incident.
- **Correction**: Introduced per-fingerprint transaction advisory locking (`pg_advisory_xact_lock(hashtext(fingerprint))`), queried latest historical generation across all statuses, and rejected notifications with `startsAt <= effective_resolution_ts`.

#### 11.2.8 AMQP Worker Drain Routing Key Mismatch (Revision 08C -> 08D)
- **Defect in 08C**: Routing key `worker.drain.completed` (3 words) was published to exchange `openautomate.execution.events` where `queue.controlplane.worker-lifecycle` was bound with `worker.*`. In RabbitMQ, `*` matches exactly 1 word, making the message unroutable.
- **Correction**: Aligned routing key with Phase 04 Table 2.1 canonical routing key: `worker.drain`. Added mandatory publishing (`mandatory = true`) with `basic.return` listener. Differentiated broker ACK from routing confirmation.

#### 11.2.9 Handle-Relative Filesystem Mutation (Revision 08C -> 08D)
- **Defect in 08C**: Discussed `SecureDirectoryStream` but code example invoked path-based `Files.move(targetPath, quarantinePath, ATOMIC_MOVE)`, leaving a race window between validation and path resolution.
- **Correction**: Enforced `SecureDirectoryStream.move()` relative to open directory descriptors for source parent and quarantine parent. Specified concrete capability probe at startup and fail-closed behavior.

#### 11.2.10 Incident Resolution Timestamp Precedence (Revision 08C -> 08D)
- **Defect in 08C**: Used `COALESCE(alertmanager_resolved_at, resolved_at, updated_at)`. `COALESCE` returns the first non-null value rather than the latest timestamp, and `updated_at` is generic entity modification time.
- **Correction**: Defined `effective_resolution_ts = GREATEST(COALESCE(alertmanager_resolved_at, '-infinity'), COALESCE(resolved_at, '-infinity'))`, eliminating `updated_at`.

#### 11.2.11 Narrowing Trusted Proxy CIDRs (Revision 08C -> 08D)
- **Defect in 08C**: `RemoteIpValve.internal-proxies` trusted all of `10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`. An unrelated container in the internal network could forge headers.
- **Correction**: Restricted `internal-proxies` to the dedicated Nginx reverse proxy gateway regex `${OPENAUTOMATE_TRUSTED_PROXY_REGEX:172\\.28\\.0\\.[2-9]|127\\.0\\.0\\.1|::1}`.

#### 11.2.12 Stale-Event Audit Wording Reconciliation (Revision 08C -> 08D)
- **Defect in 08C**: Stated zero rows mutated, but also stated diagnostic audit event is logged.
- **Correction**: Clarified zero rows mutated in `infrastructure_incidents`; audit record inserted into `security_audit_events`.

#### 11.2.13 Worker Exit Status Differentiation (Revision 08C -> 08D)
- **Defect in 08C**: Worker exited with `System.exit(0)` on both clean completion and failed publication.
- **Correction**: Differentiated exit codes: code 0 on verified clean completion vs code 1 (`EX_UNAVAILABLE`) on publication failure.

#### 11.2.14 Revision 08D Completion Report Verbal Discrepancy Reconciliation
- **Discrepancy in 08D Verbal Report**: During the verbal reporting of Revision 08D completion, scenario descriptions for `SCEN-08-63`, `SCEN-08-65`, and `SCEN-08-72` were verbally transposed relative to the canonical matrix in `migration/PHASE-08-ADMIN-OPERATIONS-CENTER.md` (e.g. verbally describing SCEN-63 as routing alignment when the canonical table asserted unroutable return handling, and describing SCEN-65 as failure when canonical asserted successful publication).
- **Authoritative Resolution**: The canonical matrix in `migration/PHASE-08-ADMIN-OPERATIONS-CENTER.md` was and remains the sole authoritative source of truth. The verbal discrepancies in the external report summary have been cataloged and reconciled without modifying the canonical scenario assertions.

#### 11.2.15 Precise Event vs. Operator Incident Resolution Semantics (Revision 08D -> 08E)
- **Defect in 08D**: The Alertmanager resolution handler previously wrote `resolved_at = clock_timestamp()`, conflating automated alert clearing with manual human operator resolution. Consequently, the webhook processing time (e.g. 10:05) was written to `resolved_at`, causing a fresh flare-up generation occurring at 10:02 to be falsely rejected as stale (`10:02 <= 10:05`). Furthermore, a contradiction existed between the negative-infinity SQL fallback and prose describing a `created_at` fallback.
- **Correction**: Isolated `resolved_at` strictly to human operator actions (`POST /api/v1/admin/incidents/{id}/resolve`). Automated Alertmanager resolution writes exclusively to `alertmanager_resolved_at = :endsAt`. Formulated `effective_resolution_ts = COALESCE(NULLIF(GREATEST(COALESCE(alertmanager_resolved_at, '-infinity'), COALESCE(resolved_at, '-infinity')), '-infinity'), closed_at, created_at)`, resolving the SQL vs. prose fallback contradiction. Added a mandatory timing example verifying that event-time semantics preserve genuine new alert generations.

#### 11.2.16 Multi-Tier Proxy Trust Boundary & Explicit Gateway Pinning (Revision 08D -> 08E)
- **Defect in 08D**: Nginx configuration included broad private CIDRs (`10.0.0.0/8`, `172.16.0.0/12`), and Tomcat's `RemoteIpValve` had a permissive fallback regex (`172\\.28\\.0\\.[2-9]`), risking spoofing from adjacent containers on internal Docker networks.
- **Correction**: Established a 5-tier architecture. Replaced broad CIDRs in Nginx with deployment placeholder `${OPENAUTOMATE_TRUSTED_LB_CIDR:127.0.0.1/32}`. Narrowed Tomcat's `RemoteIpValve.internal-proxies` to the dedicated Nginx container gateway IP `${OPENAUTOMATE_TRUSTED_PROXY_REGEX:172\\.28\\.0\\.2}` with fail-closed rejection.

#### 11.2.17 Retained Descriptor Root Anchoring for Filesystem Maintenance (Revision 08D -> 08E)
- **Defect in 08D**: Destination stream was opened via path-based `Files.newDirectoryStream(quarantineDir)`, creating a potential TOCTOU symlink substitution window.
- **Correction**: Pinned trusted storage root descriptor at startup (`trustedRootStream`). Opened quarantine directory descriptor-relatively via `trustedRootStream.newDirectoryStream(Path.of(".quarantine"), LinkOption.NOFOLLOW_LINKS)`. Retained both descriptors throughout validation and mutation. Documented Linux POSIX provider guarantees and limitations.

#### 11.2.18 End-to-End Grafana Auth Proxy Identity Header Contract (Revision 08D -> 08E)
- **Defect in 08D**: Subrequest `GET /api/v1/auth/verify-dev-admin` did not explicitly specify the response header name, format, or fail-closed behavior when missing.
- **Correction**: Defined explicit contract: Control Plane returns HTTP 200 with `X-Auth-User: <username>` and `X-Auth-Role: Editor`. Nginx strips client headers, maps `$auth_user`, and fails closed with HTTP 403 if `$auth_user` is empty.

#### 11.2.19 Single Canonical Routing Key & Correlated Publisher Confirms (Revision 08D -> 08E)
- **Defect in 08D**: Specification listed alternative routing keys (`worker.drain-completed`, `worker.drain.#`) and lacked sequence-correlated return handling.
- **Correction**: Standardized on single canonical routing key `worker.drain` matching Phase 04 Table 2.1 binding `worker.*`. Implemented per-publication correlation map (`pendingConfirms`) to ensure an unroutable `basic.return (312)` is never masked by a subsequent broker `basic.ack`.

#### 11.2.20 Exact-Once Audit Invariant on Worker State Transitions (Revision 08D -> 08E)
- **Defect in 08D**: Scenario 72 expected duplicate completions to produce zero audit events, but normative contract did not condition audit insertion on CAS row count.
- **Correction**: Conditioned audit insertion strictly on `rowsUpdated == 1`. Duplicate deliveries or stale incarnations affect 0 rows and omit audit insertion entirely.

#### 11.2.21 Worker Operational OFFLINE vs Permanent TERMINATED Lifecycle Distinction (Revision 08D -> 08E)
- **Defect in 08D**: Conflated `TERMINATED` and `OFFLINE` in recovery descriptions.
- **Correction**: Aligned with Phase 03 Table 22 and Phase 06 §3. `OFFLINE` represents an operational stopped state for the current incarnation (voluntary drain, heartbeat timeout, crash). `TERMINATED` represents a permanently superseded incarnation fenced out during re-registration of that worker ID.

#### 11.2.22 P0 Schema Inconsistency: closed_at Column Addition to Flyway V15 & Column-to-Query Matrix (Revision 08E -> 08F)
- **Defect in 08E**: Section 4.2 and Section 4.3 referenced `closed_at` and `closed_by` in SQL incident resolution queries and operator closure workflows, but Phase 03 Table 32 DDL omitted these columns and Phase 08 Flyway migration `V15` failed to add them, resulting in broken SQL against the database schema.
- **Correction**: Explicitly added `closed_at TIMESTAMPTZ` and `closed_by UUID REFERENCES users(id) ON DELETE SET NULL` to Flyway migration `V15__update_infrastructure_incidents_partial_unique.sql`. Added historical backfill setting `closed_at = updated_at` for legacy closed records. Built a comprehensive 22-column Column-to-Query Compatibility Matrix in §4.1 mapping every column used in pre-migration and post-migration queries to either Phase 03 Table 32 or Phase 08 V15. Defined explicit closure semantics where `closed_at` is populated exclusively upon administrative post-mortem completion (`POST /api/v1/admin/incidents/{id}/close`), establishing a terminal state that never transitions back to active.

#### 11.2.23 P1 Nginx Environment Variable Rendering & Execution Contract (Revision 08E -> 08F)
- **Defect in 08E**: Nginx configuration example used `${OPENAUTOMATE_TRUSTED_LB_CIDR:127.0.0.1/32}` inside directive parameters, which Nginx does not natively evaluate, and defaulted unconditionally to loopback `127.0.0.1/32` even when no load balancer was present.
- **Correction**: Formulated a complete deployment rendering contract using source template `/etc/nginx/templates/default.conf.template` and standard Docker entrypoint `/docker-entrypoint.d/20-envsubst-on-templates.sh`. Delineated Profile A (Behind Cloud LB, explicitly injecting `OPENAUTOMATE_TRUSTED_LB_CIDR`) and Profile B (Direct Edge Ingress, completely omitting real-ip directives and natively using client TCP socket address). Added pre-flight validation via `nginx -t`, failing closed with exit code 1 if configuration is missing or malformed.

#### 11.2.24 P1 Tomcat Trusted Proxy Fail-Closed Startup Validation (Revision 08E -> 08F)
- **Defect in 08E**: Tomcat `RemoteIpValve` configuration contained an implicit IP fallback (`172.28.0.2`), which contradicted the stated requirement of failing closed when configuration is missing.
- **Correction**: Removed the default fallback from application properties (`server.tomcat.remoteip.internal-proxies=${OPENAUTOMATE_TRUSTED_PROXY_REGEX}`). Mandated explicit deployment injection. Added programmatic `@PostConstruct` startup validation (`TomcatRemoteIpConfigValidator`) that verifies presence and regex syntax, throwing `ApplicationContextException` and aborting application startup immediately if missing or invalid (*fail-closed*). Updated `SCEN-08-77`.

#### 11.2.25 P1 Grafana Auth Proxy Whitelist Narrowing & Role Mapping (Revision 08E -> 08F)
- **Defect in 08E**: Grafana `[auth.proxy]` trusted broad subnet `whitelist = 172.28.0.0/16`, which allowed any internal container on that subnet to connect directly to Grafana with forged identity headers, and failed to specify Grafana 11 role mapping configuration.
- **Correction**: Narrowed whitelist strictly to the dedicated Nginx reverse proxy IP `172.29.0.2` on isolated bridge `telemetry-net`. Documented network topology where worker containers on `worker-net` have zero L3 routes to Grafana. Configured Grafana 11 `[auth.proxy]` with `headers = Role:X-WEBAUTH-ROLE` and `auto_assign_org_role = Editor` to actively enforce least privilege. Added `SCEN-08-85` asserting rejection of direct rogue container access.

#### 11.2.26 P1 RabbitMQ Publisher Confirmation & Return Correlation in Java 17 (Revision 08E -> 08F)
- **Defect in 08E**: The Java publisher-confirm code example used invalid Java constructs: called `headMap()` on `ConcurrentMap` (unsupported by `ConcurrentHashMap`), called non-existent `CompletableFuture.completeIfUncompleted()`, and assumed sequence numbers could be extracted from `basic.return` frames.
- **Correction**: Replaced the entire snippet with a valid Java 17 design using `ConcurrentSkipListMap<Long, PendingPublication> pendingBySeq` and `ConcurrentHashMap<String, PendingPublication> pendingById`. Correlated `basic.return` via `properties.getMessageId()`, extracted sequence number via `channel.getNextPublishSeqNo()`, handled single/multiple confirm batches via `NavigableMap.headMap()`, ensured unroutable returns complete with `ROUTING_FAILED` before broker ACK, added channel shutdown cleanup, and clearly separated publisher confirm, routing, quorum disk durability, and consumer commit boundaries.

#### 11.2.27 P1 Worker Lifecycle & Heartbeat Sweeper Threshold Alignment with Phase 06 (Revision 08E -> 08F)
- **Defect in 08E**: Section 5.1 mentioned a 60s sweeper timeout before marking workers `OFFLINE`, contradicting Phase 06 §3.2 which authoritatively specifies 10s heartbeats and 30s lease timeout (`INTERVAL '30 seconds'`). Furthermore, `SCEN-08-08` asserted that forced termination resulted in `TERMINATED`.
- **Correction**: Reconciled §5.1 to 10s heartbeat and 30s database sweeper threshold (`INTERVAL '30 seconds'`). Corrected `SCEN-08-08` to assert transition to `OFFLINE`. Clarified that `TERMINATED` is permanently and exclusively reserved for superseded incarnations fenced out upon re-registration.

#### 11.2.28 P2 Filesystem Root Acquisition DAC & Java NIO Atomicity Limitations (Revision 08E -> 08F)
- **Defect in 08E**: The specification lacked explicit ownership and permission specifications for ancestor directories of the workspace storage root, and risked overclaiming atomic `RENAME_NOREPLACE` guarantees that standard Java NIO cannot provide.
- **Correction**: Defined DAC ownership and permissions across all ancestor directories (`/var` 0755 root, `/var/lib` 0755 root, `/var/lib/openautomate` 0750 openautomate, storage root 0750 openautomate, `.quarantine` 0700 openautomate). Explained initial root acquisition via `toRealPath(LinkOption.NOFOLLOW_LINKS)` followed by pinned descriptor traversal. Explicitly acknowledged that UUID naming reduces collision probability to negligible levels ($2^{-122}$), but does not constitute a formal kernel-enforced atomic no-replace guarantee in standard Java NIO. Documented future native JNI/FFI Linux `renameat2(2)` integration path.

#### 11.2.29 P2 Deterministic Edge-Case Acceptance Scenarios SCEN-08-74, 84, and 85 (Revision 08E -> 08F)
- **Defect in 08E**: `SCEN-08-74` had an ambiguous expected outcome ("stale packet discarded or fresh packet accepted cleanly") without deterministic timestamp inputs.
- **Correction**: Replaced `SCEN-08-74` with a deterministic stale firing scenario (`startsAt = 09:55:00 <= created_at 10:00:00` -> safely discarded, zero rows mutated, diagnostic audit logged). Appended `SCEN-08-84` for deterministic fresh generation acceptance (`startsAt = 10:05:00 > created_at 10:00:00` -> fresh incident inserted with status `OPEN`). Appended `SCEN-08-85` for Grafana Auth Proxy whitelist rejection of rogue internal containers. Total scenario count expanded from 83 to 85.

#### 11.2.30 P1-01 Incident Generation Chronology Tuple & Removal of closed_at from Ordering (Revision 08F -> 08G)
- **Defect in 08F**: The incident ordering query and `effective_resolution_ts` boundary erroneously evaluated `closed_at` (`ORDER BY GREATEST(..., closed_at)`). If an incident A was resolved at 08:30 and closed with post-mortem notes at 11:00, and a new alert generation B fired at 09:00 and remained active, ordering by `closed_at` selected closed incident A instead of active incident B. Furthermore, incident generation identity was implicit rather than explicitly defined as a tuple.
- **Correction**: Formulated the incident generation identity tuple `(fingerprint, startsAt)` and cataloged all 8 distinct incident timestamps. Completely eliminated `closed_at` from `effective_resolution_ts` (now evaluating strictly `GREATEST(alertmanager_resolved_at, resolved_at)` with `created_at` fallback). Updated the latest incident query to `ORDER BY first_seen_at DESC, created_at DESC LIMIT 1`. Added composite index `idx_infrastructure_incidents_chronology` on `(fingerprint, first_seen_at DESC, created_at DESC)` in Flyway migration `V15`.

#### 11.2.31 P1-02 PostgreSQL Stale DRAINING Worker Sweeper Architecture (Revision 08F -> 08G)
- **Defect in 08F**: Phase 06 §3.2 offline sweeper query specifies `WHERE status IN ('ONLINE', 'BUSY')`, completely omitting workers in `DRAINING` status. If a draining worker crashed, lost network connectivity, or hung during browser cleanup, it remained in `DRAINING` status indefinitely without automated recovery.
- **Correction**: Formulated the authoritative PostgreSQL stale draining worker sweeper architecture (`StaleDrainingWorkerSweeperTask`). Checks for (1) heartbeat loss ($> 30\text{s}$) and (2) drain grace expiration ($> 150\text{s}$ elapsed with `drained_at IS NULL`). Executes conditional CAS `WHERE status = 'DRAINING'`, invalidates in-flight executions to `FAILED` with category `OUTCOME_UNKNOWN` and `is_terminal = TRUE`, decrements worker capacity and project quota via stored procedures, emits `WORKER_DRAIN_TIMEOUT_OFFLINE` audit event, and syncs Redis cluster state post-commit.

#### 11.2.32 P1-03 Canonical AMQP Drain Completion Routing Key Alignment (Revision 08F -> 08G)
- **Defect in 08F**: Revision 08F standardized on routing key `worker.drain`, but Phase 04 Table 2.1 specifies that `queue.controlplane.worker-lifecycle` is bound to topic exchange `openautomate.execution.events` with wildcard pattern `worker.*`. In AMQP topic exchanges, `*` matches exactly one dot-separated word.
- **Correction**: Standardized on canonical single-word-suffix routing key `worker.drain_completed`. Because `drain_completed` is a single word joined by an underscore, `worker.drain_completed` consists of exactly two words and matches `worker.*` precisely. Drain command remains routed to dedicated worker control queues via `worker.control.<workerId>`.

#### 11.2.33 P1-04 Complete Java 17 Publisher-Confirm Lifecycle & Timeout Eviction (Revision 08F -> 08G)
- **Defect in 08F**: Worker publisher confirmation lacked active timeout scheduling, shutdown lifecycle management, and explicit memory cleanup across both sequence and message ID maps upon timeout or unroutable return.
- **Correction**: Implemented complete publisher confirm lifecycle with `ScheduledExecutorService` (10s timeout per publication), dual-map registration (`pendingBySeq` and `pendingById`), atomic eviction across all terminal outcomes (`SUCCESS`, `ROUTING_FAILED`, `BROKER_NACK`, `TIMEOUT`, `CHANNEL_CLOSED`), and a dedicated shutdown hook draining pending futures.

#### 11.2.34 P1-05 Semantically Safe Trusted Proxy Configuration & Public IP Probing (Revision 08F -> 08G)
- **Defect in 08F**: `TomcatRemoteIpConfigValidator` checked syntax validity of `OPENAUTOMATE_TRUSTED_PROXY_REGEX` but allowed dangerous wildcards (`.*`, `.+`, `^.*$`) and broad CIDRs (`10.0.0.0/8`), which compile cleanly but completely compromise the proxy trust boundary.
- **Correction**: Updated `TomcatRemoteIpConfigValidator` to reject wildcards and broad subnets, actively probe compiled patterns against public IP addresses (`8.8.8.8`, `1.1.1.1`, `203.0.113.1`, `2001:4860:4860::8888`), log validated patterns at INFO level, and abort application context startup (`ApplicationContextException`) on failure.

#### 11.2.35 P1-06 Orthogonal Dual-Tier Grafana Defense: Network Isolation vs Application Proxy Whitelisting (Revision 08F -> 08G)
- **Defect in 08F**: Conflated Docker bridge network isolation failure with Grafana HTTP proxy whitelist rejection, misidentifying TCP-layer drop as an HTTP 403 error.
- **Correction**: Formulated orthogonal two-tier defense model: Tier 1 is kernel-level Docker network isolation (workers on `worker-net` have zero Layer 3 routing to `telemetry-net`, producing connection failure / drop); Tier 2 is Grafana application-layer proxy whitelisting (`whitelist = 172.29.0.2` on `telemetry-net`, returning HTTP 407/403 for forged headers). Added distinct acceptance scenarios `SCEN-08-85` (Tier 2) and `SCEN-08-100` (Tier 1).

#### 11.2.36 P1-01 Defect A: Decoupling Operator Manual Resolution from Automated Alertmanager Boundaries (Revision 08G -> 08H)
- **Defect in 08G**: In Revision 08G §4.2, `effective_resolution_ts` was evaluated as `GREATEST(COALESCE(alertmanager_resolved_at, '-infinity'), COALESCE(resolved_at, '-infinity'))`. This falsely bound human administrative signoff (`resolved_at`) to the automated alert ingestion window. If an alert cleared at 10:00 (`alertmanager_resolved_at = 10:00`), a human operator performed post-incident verification and signed off at 10:30 (`resolved_at = 10:30`), and an automated alert flared up at 10:15, 08G compared `10:15 <= 10:30` and incorrectly discarded the genuine flare-up as stale.
- **Correction in 08H**: Decoupled human operator signoff (`resolved_at`) from automated alert ingestion. Automated Alertmanager webhook generation boundary evaluation strictly evaluates `alertmanager_resolved_at` (falling back to `created_at` if unresolved). Human operator signoff (`resolved_at`) and administrative closure (`closed_at`) are reserved exclusively for post-mortem auditing and lifecycle state display; they never advance event boundaries or discard subsequent automated alerts.

#### 11.2.37 P1-01 Defect B: Exact Generation Tuple Matching (fingerprint, startsAt) for Resolved Notifications (Revision 08G -> 08H)
- **Defect in 08G**: In Revision 08G §4.3, incoming Alertmanager `resolved` notifications updated the most recent active incident for a fingerprint (`ORDER BY first_seen_at DESC, created_at DESC LIMIT 1`) regardless of whether the incoming resolution matched that specific incident instance. Out-of-order or delayed resolution webhooks from older or cancelled alerts could inadvertently resolve an active, independent flare-up.
- **Correction in 08H**: Established exact generation matching for resolved webhooks. Alertmanager `resolved` payloads carry `startsAt` (the start timestamp of the firing instance that is now resolved) and `endsAt`. The Control Plane targets the specific generation via `WHERE fingerprint = :fingerprint AND first_seen_at = :startsAt`. If no matching generation is found (e.g. already resolved, closed, or never reached firing threshold), the resolution event is safely discarded without mutating any active incident row.

#### 11.2.38 P1-02 Defect A: Immutable Drain Deadline via drain_started_at in Flyway V15 (Revision 08G -> 08H)
- **Defect in 08G**: In Revision 08G §5.2.3, `StaleDrainingWorkerSweeperTask` attempted to enforce a 150-second drain deadline by evaluating `updated_at < clock_timestamp() - INTERVAL '150 seconds'`. However, `updated_at` on `execution_workers` is continuously touched by the worker's periodic heartbeats (every 10 seconds). As long as a hung worker daemon continued heartbeating while stuck in shutdown, its `updated_at` remained fresh, indefinitely postponing the drain timeout sweeper.
- **Correction in 08H**: Added column `drain_started_at TIMESTAMPTZ` to `execution_workers` in Flyway migration `V15` DDL (§4.1 Step 6). When an operator or automation initiates a drain (`POST /api/v1/admin/workers/{id}/drain`), `drain_started_at` is set once to `clock_timestamp()`. `StaleDrainingWorkerSweeperTask` Condition B strictly evaluates `drain_started_at < clock_timestamp() - INTERVAL '150 seconds'`, establishing an immutable, heartbeat-independent drain deadline.

#### 11.2.39 P1-02 Defect B: Deadlock-Free Multi-Project Quota Release in Canonical Ascending Order (Revision 08G -> 08H)
- **Defect in 08G**: In Revision 08G §5.2.3, the sweeper timeout specification assumed that a timed-out worker executed tasks for only a single project, calling `openautomate_system.decrement_project_quota(p_project_id => :projectId, p_amount => :slotCount)` with a single scalar parameter. When a shared worker executes concurrent tasks across multiple distinct tenant projects, a single parameter cannot release quotas accurately. Furthermore, concurrent releases across projects without deterministic locking order introduce ABBA database deadlocks.
- **Correction in 08H**: Updated `StaleDrainingWorkerSweeperTask` Step 4: in-flight executions in `('DISPATCHED', 'RUNNING')` are transitioned to `status = 'FAILED'`, `failure_category = 'OUTCOME_UNKNOWN'`. The sweeper aggregates the released concurrency per distinct `project_id`, decrements worker capacity once via `decrement_worker_capacity`, and executes `openautomate_system.decrement_project_quota` for each affected project sorted in canonical ascending order (`ORDER BY project_id ASC`), eliminating concurrency deadlocks across worker completions and sweepers.

#### 11.2.40 P1-03 Race-Safe RabbitMQ Publisher Confirm Lifecycle & Centralized Completion (Revision 08G -> 08H)
- **Defect in 08G**: In Revision 08G §5.2.1, the Java 17 publisher confirm implementation lacked atomic synchronization between `basic.return` and `basic.ack`. Under RabbitMQ mandatory publishing semantics, an unroutable message triggers `basic.return` immediately before the broker emits `basic.ack`. A race existed where a subsequent `basic.ack` handler could overwrite a `ROUTING_FAILED` outcome with `SUCCESS`. Additionally, `channel.basicPublish` was invoked outside try-catch error handling, risking orphan entries in correlation maps, and timeout tasks were not actively cancelled upon early completion.
- **Correction in 08H**: Implemented centralized `completePublication(PendingPublication pub, PublishOutcome outcome, Throwable ex)` in `WorkerDrainPublisher`. Each pending publication encapsulates `AtomicBoolean terminalStateEntered = new AtomicBoolean(false)` ensuring strictly one terminal outcome. Returned publications force `outcome = PublishOutcome.ROUTING_FAILED` even if a broker ACK subsequently arrives. Early completion actively cancels scheduled timeout tasks (`timeoutTask.cancel(false)`), and `basicPublish` is wrapped in try-catch to immediately evict correlation entries and complete the future on `IOException` or `RuntimeException`.

#### 11.2.41 P1-04 Narrow Trusted-Proxy Configuration Contract via WebServerFactoryCustomizer (Revision 08G -> 08H)
- **Defect in 08G**: In Revision 08G §8.3.4, the trusted proxy configuration accepted arbitrary regex strings (`OPENAUTOMATE_TRUSTED_PROXY_REGEX`) and relied on a Spring `@PostConstruct` validator component with semantic public IP probes. A `@PostConstruct` component executes during regular Spring bean initialization, which does not guarantee configuration of Tomcat's `RemoteIpValve` before embedded Tomcat initializes connectors and valves. Moreover, arbitrary regex configurations are fragile and error-prone in production deployments.
- **Correction in 08H**: Replaced arbitrary regex configuration with a strict, typed IP contract: `OPENAUTOMATE_TRUSTED_PROXY_IP` (e.g. `172.28.0.2` or `fd00:ec2::2`). Implemented `TomcatTrustedProxyConfiguration implements WebServerFactoryCustomizer<TomcatServletWebServerFactory>`, which executes during Tomcat server factory creation before the embedded web server starts and listens for traffic. The customizer validates literal IPv4/IPv6 addresses, rejects hostnames, broad CIDRs, and wildcards, and compiles an exact-match escaped regex (`^172\.28\.0\.2$`). Alternatively, dedicated subnet deployments configure `OPENAUTOMATE_TRUSTED_PROXY_CIDR` with bounded prefix ($\ge /28$).

#### 11.2.42 P2-01 & P2-03 Acceptance Matrix 100-Scenario Count & 9 Timestamp Inventory Reconciliation (Revision 08G -> 08H)
- **Defect in 08G**: (1) Section 9 contained 100 scenarios across 10 primary exclusive domains, but Section 13 presented a conflicting 13-domain breakdown table with misaligned scenario IDs and counts; (2) §4.2 claimed "8 distinct incident timestamps" in prose while defining 9 distinct timestamps in Table 4.2.
- **Correction in 08H**: (1) Reconciled Section 13 into §13.1 Primary Exclusive Domain Distribution (exactly 100 scenarios across the 10 Section 9 domains: Worker Grid: 24, Incidents: 25, Maintenance: 19, DLQ Replay: 9, Grafana Edge: 7, Authorization: 5, Audit / Security: 5, Loki Proxy: 3, Audit Ledger: 2, Queue Inspector: 1) and §13.2 Cross-Cutting Technical Capability Matrix; (2) Updated §4.2 to explicitly specify the complete **9 Distinct Incident Timestamps Table** (`startsAt`, `endsAt`, `first_seen_at`, `last_seen_at`, `alertmanager_resolved_at`, `resolved_at`, `closed_at`, `created_at`, `updated_at`).

#### 11.2.43 P2-02 Deterministic Dual-Tier Grafana Rejection Responses (Revision 08G -> 08H)
- **Defect in 08G**: §2.3 and scenario assertions described Grafana perimeter rejections ambiguously as "HTTP 407 Proxy Authentication Required / HTTP 403 Forbidden", obscuring the distinct protocol and architectural boundaries between network-level packet drops, reverse proxy subrequests, and Grafana auth proxy enforcement.
- **Correction in 08H**: Established deterministic, protocol-accurate rejection outcomes across both tiers: (Tier 1) Direct TCP connection attempts across isolated Docker bridge networks (`worker-net` to `telemetry-net`) are dropped by the Linux kernel packet filter (`Connection Refused` / `Network Unreachable`), generating zero HTTP response; (Tier 2) Direct HTTP requests arriving on `telemetry-net` from non-whitelisted container IPs receive HTTP `407 Proxy Authentication Required` directly from Grafana's `[auth.proxy]`; Nginx auth subrequests lacking the authenticated user header are terminated by Nginx with HTTP `403 Forbidden` (`SCEN-08-80`).

### 11.3 Master Traceability Matrix

| # | Finding & Origin | Severity | Defect & Root Cause | Normative Section in This Document | Associated Acceptance Scenarios | Status |
| :-: | :--- | :---: | :--- | :---: | :--- | :---: |
| **1** | DLQ Gated CTE Atomicity (08A §3.5) | P0 | CTE unlinked; split state if DLQ not `REPLAY_QUEUED`; audit columns wrong. | §3.5 | `SCEN-08-10`, `SCEN-08-14`, `SCEN-08-15` | **RESOLVED** |
| **2** | Event vs Processing Timestamps (08A §4.2) | P0 | Stored server processing time in `resolved_at`, corrupting ordering. | §4.2, §4.3 | `SCEN-08-19`, `SCEN-08-20`, `SCEN-08-22` | **RESOLVED** |
| **3** | Webhook CSRF Exemption (08A §8.1) | P0 | Machine webhook required browser CSRF token, breaking Alertmanager delivery. | §4.4, §8.1 | `SCEN-08-23`, `SCEN-08-24` | **RESOLVED** |
| **4** | Dual Log Endpoints (08A §2.4) | P0 | Tenant users lacked project log API; only platform-wide admin query existed. | §2.4, §8.1 | `SCEN-08-30`, `SCEN-08-31`, `SCEN-08-32` | **RESOLVED** |
| **5** | Partial Unique Index UPSERT (08A §4.2) | P1 | Omitted WHERE predicate in ON CONFLICT, causing PostgreSQL syntax error. | §4.1, §4.3 | `SCEN-08-19`, `SCEN-08-25` | **RESOLVED** |
| **6** | Reconcile Loki Version (08A §1) | P1 | Referenced Loki 3.1 instead of approved Phase 07 baseline Loki v3.2.0. | §1, §2.4 | `SCEN-08-30`, `SCEN-08-32` | **RESOLVED** |
| **7** | Grafana Least Privilege (08A §2.3) | P1 | Mapped DEV_ADMIN to Grafana `Admin`. Sanitization of edge headers missing. | §2.3 | `SCEN-08-26`, `SCEN-08-27`, `SCEN-08-28`, `SCEN-08-29` | **RESOLVED** |
| **8** | Worker Drain DB Authority (08A §5.2) | P1 | Initiated drain in Redis CAS before PostgreSQL commit. | §5.2 | `SCEN-08-06`, `SCEN-08-09` | **RESOLVED** |
| **9** | Worker Incarnation Fencing (08A §5.2) | P1 | Drain completion did not assert active incarnation ID in PostgreSQL. | §5.2, §5.3 | `SCEN-08-07`, `SCEN-08-46`, `SCEN-08-47` | **RESOLVED** |
| **10** | Filesystem Safety & Containment (08A §7.1) | P1 | Normalized paths without asserting real root containment or symlink rejection. | §7.1, §7.2 | `SCEN-08-33`, `SCEN-08-34`, `SCEN-08-35`, `SCEN-08-36` | **RESOLVED** |
| **11** | Artifact Reconciliation (08A §7.3) | P1 | Only scanned FS-to-DB; missing files on disk were undetected. | §7.3 | `SCEN-08-37`, `SCEN-08-38`, `SCEN-08-39`, `SCEN-08-40` | **RESOLVED** |
| **12** | Publication vs Claim Limits (08A §3.2) | P1 | Conflated 5 publication retries with 10 sweeper claim lease sweeps. | §3.2, §3.6 | `SCEN-08-10`, `SCEN-08-13`, `SCEN-08-16` | **RESOLVED** |
| **13** | Retention Policy API (08A §7.4) | P1 | Described per-project retention floors without defining REST endpoint. | §7.4, §8.1 | `SCEN-08-41`, `SCEN-08-42` | **RESOLVED** |
| **14** | Audit Immutability Triggers (08A §8.3) | P1 | Claimed immutability without database triggers or anti-spoofed client IP. | §8.3 | `SCEN-08-43`, `SCEN-08-44` | **RESOLVED** |
| **15** | Canonical Quorum Queues (08A §6.2) | P1 | Listed fictitious queues; conflated exchanges and queues. | §6.2 | `SCEN-08-45` | **RESOLVED** |
| **16** | Stale Alert Resurrecting Incidents (08B §4.1) | P0 | Partial unique index ignored resolved/closed records; delayed firing created new row. | §4.1, §4.2, §4.3 | `SCEN-08-49`, `SCEN-08-50`, `SCEN-08-51`, `SCEN-08-52`, `SCEN-08-53` | **RESOLVED** |
| **17** | Overstated TOCTOU Claims (08B §7.2) | P1 | Claimed `ATOMIC_MOVE` independently solves TOCTOU without handle traversal. | §7.1, §7.2 | `SCEN-08-54`, `SCEN-08-55`, `SCEN-08-56`, `SCEN-08-57` | **RESOLVED** |
| **18** | Incomplete Drain AMQP Contract (08B §5.2) | P1 | Missing exchange, queue, publisher confirms, and commit-before-ack ordering. | §5.2, §6.2 | `SCEN-08-58`, `SCEN-08-59`, `SCEN-08-60`, `SCEN-08-61` | **RESOLVED** |
| **19** | Client IP Filter Imprecision (08B §8.3) | P1 | Relied on `ForwardedHeaderFilter` which lacks proxy IP allowlists. | §8.3 | `SCEN-08-62` | **RESOLVED** |
| **20** | SCEN-08-06 DB Authority (08B SCEN-06) | P1 | Implied Redis updated in same transaction as PostgreSQL. | §9 (SCEN-08-06) | `SCEN-08-06` | **RESOLVED** |
| **21** | SCEN-08-14 Rollback State (08B SCEN-14) | P1 | Described outbox as remaining uncommitted as PUBLISHED. | §9 (SCEN-08-14) | `SCEN-08-14` | **RESOLVED** |
| **22** | AMQP Drain Routing Mismatch (08C §5.2) | P1 | Routing key `worker.drain.completed` did not match binding `worker.*`. | §5.2, §6.2 | `SCEN-08-63`, `SCEN-08-64`, `SCEN-08-65` | **RESOLVED** |
| **23** | Handle-Relative Mutation Contract (08C §7.2) | P1 | Code example used path-based `Files.move`; lacked probe contract. | §7.2 | `SCEN-08-66`, `SCEN-08-67` | **RESOLVED** |
| **24** | Incident Resolution Precedence (08C §4.2) | P1 | `COALESCE` returned first non-null rather than latest; included `updated_at`. | §4.2, §4.3 | `SCEN-08-68`, `SCEN-08-69` | **RESOLVED** |
| **25** | Broad Proxy CIDR Allowlist (08C §8.3) | P1 | Trusted broad `10/8`, `172.16/12`, `192.168/16`, risking container spoofing. | §8.3 | `SCEN-08-70` | **RESOLVED** |
| **26** | Stale Audit Wording (08C §4.3) | P2 | Stated zero rows mutated while logging diagnostic audit event. | §4.3 | `SCEN-08-71` | **RESOLVED** |
| **27** | Worker Exit Code Ambiguity (08C §5.2) | P2 | Worker exited with code 0 on both clean completion and failed publication. | §5.2 | `SCEN-08-64`, `SCEN-08-65`, `SCEN-08-72` | **RESOLVED** |
| **28** | Incident Resolution Timestamp Semantics (08E §4.2, §4.3) | P1 | Automated resolution populated `resolved_at`, causing processing time to reject fresh generations. | §4.2, §4.3 | `SCEN-08-73`, `SCEN-08-74`, `SCEN-08-75` | **RESOLVED** |
| **29** | Broad Nginx CIDRs & Multi-Tier Proxy Boundary (08E §8.3) | P1 | Nginx trusted broad `10/8`, `172.16/12`; Tomcat lacked strict single-proxy pinning. | §8.3 | `SCEN-08-76`, `SCEN-08-77` | **RESOLVED** |
| **30** | Quarantine Handle Root Anchoring (08E §7.2) | P1 | Destination opened by path `Files.newDirectoryStream(quarantineDir)` risking TOCTOU substitution. | §7.2 | `SCEN-08-78`, `SCEN-08-79` | **RESOLVED** |
| **31** | Grafana Auth Proxy Response Header Contract (08E §2.3, §8.1) | P1 | Subrequest response header unspecified; missing fail-closed check if header empty. | §2.3, §8.1 (Endpoint 20) | `SCEN-08-80` | **RESOLVED** |
| **32** | Single Canonical Routing Key & Return Correlation (08E §5.2) | P2 | Spec listed alternative routing keys; lacked sequence-correlated return listener. | §5.2, §6.2 | `SCEN-08-81` | **RESOLVED** |
| **33** | Worker Failure Exit Code Standardization (08E §5.2) | P2 | Conflated exit code 1 with POSIX EX_UNAVAILABLE = 69. | §5.2 | `SCEN-08-63`, `SCEN-08-64` | **RESOLVED** |
| **34** | Revision 08D Report Scenario Discrepancies (08E §9, §11.2.14) | P1 | Report descriptions for SCEN-63, 65, 72 verbally transposed relative to canonical matrix. | §9, §11.2.14 | `SCEN-08-63`, `SCEN-08-65`, `SCEN-08-72` | **RESOLVED** |
| **35** | Duplicate Worker Completion Audit Idempotency (08E §5.2.2) | P2 | Audit insertion not conditioned on rowsUpdated == 1, risking duplicate audit ledger entries. | §5.2.2 | `SCEN-08-72`, `SCEN-08-82` | **RESOLVED** |
| **36** | Worker Terminal Lifecycle State Reconciliation (08E §5.2, §5.3) | P2 | Conflated operational OFFLINE with permanent superseded TERMINATED state. | §5.2, §5.3 | `SCEN-08-83` | **RESOLVED** |
| **37** | Historical Consolidation Completeness Verification (08E §11) | Governance | Unverified whether all 08B/08C analyses were consolidated; verified and archived. | §11.1–§11.4 | Traceability Matrix | **RESOLVED** |
| **38** | Schema Inconsistency: `closed_at` Missing from Phase 03 (08E §4.1) | P0 | Table 32 lacked `closed_at`; added `closed_at` and `closed_by` to V15; added 22-column Compatibility Matrix. | §4.1, §4.1.1 | `SCEN-08-25`, `SCEN-08-74`, `SCEN-08-84` | **RESOLVED** |
| **39** | Nginx Placeholder Non-Executable (08E §8.3) | P1 | Nginx does not parse `${...}`; added `envsubst` rendering contract, Profile A/B, and `nginx -t` validation. | §8.3 | `SCEN-08-76` | **RESOLVED** |
| **40** | Tomcat Trusted Proxy Default Contradiction (08E §8.3) | P1 | Permissive IP fallback contradicted fail-closed; mandated explicit regex and `@PostConstruct` startup validation. | §8.3 | `SCEN-08-77` | **RESOLVED** |
| **41** | Broad Grafana Auth Proxy Whitelist (08E §2.3) | P1 | Whitelist `172.28.0.0/16` trusted broad network; narrowed to `172.29.0.2` on `telemetry-net`; mapped `Role:X-WEBAUTH-ROLE`. | §2.3 | `SCEN-08-80`, `SCEN-08-85` | **RESOLVED** |
| **42** | Invalid RabbitMQ Java Correlation Example (08E §5.2.1) | P1 | Used non-existent methods and invalid structures; replaced with Java 17 `ConcurrentSkipListMap`, `messageId` return correlation. | §5.2.1 | `SCEN-08-81` | **RESOLVED** |
| **43** | Worker Heartbeat & Forced Termination Inconsistency (08E §5.1, §5.3) | P1 | Contradicted Phase 06 30s sweeper timeout; SCEN-08-08 marked TERMINATED instead of OFFLINE. | §5.1, §5.3, §9 | `SCEN-08-07`, `SCEN-08-08`, `SCEN-08-83` | **RESOLVED** |
| **44** | Filesystem Root Acquisition DAC & Atomicity Limits (08E §7.2) | P2 | Lacked ancestor permission specs; overstated Java NIO no-replace capabilities without native JNI `renameat2`. | §7.2 | `SCEN-08-78`, `SCEN-08-79` | **RESOLVED** |
| **45** | Ambiguous Scenario SCEN-08-74 Expected Outcomes (08E §9) | P2 | SCEN-08-74 had ambiguous outcome; split into deterministic SCEN-08-74 (stale rejection) and SCEN-08-84 (fresh generation). | §9 | `SCEN-08-74`, `SCEN-08-84` | **RESOLVED** |
| **46** | Incident Generation Chronology Tuple & closed_at Inversion (08G §4.1, §4.2, §4.3) | P1 | Generation tuple `(fingerprint, startsAt)`; removed `closed_at` from ordering; added composite index in V15 DDL. | §4.1, §4.2, §4.3 | `SCEN-08-86`, `SCEN-08-87`, `SCEN-08-88`, `SCEN-08-89`, `SCEN-08-90`, `SCEN-08-91` | **RESOLVED** |
| **47** | Stale DRAINING Worker Sweeper Gap (08G §5.2.3) | P1 | Phase 06 sweeper skipped `DRAINING` workers; implemented `StaleDrainingWorkerSweeperTask` with 30s heartbeat & 150s grace timeout. | §5.2.3 | `SCEN-08-92`, `SCEN-08-93`, `SCEN-08-94`, `SCEN-08-95`, `SCEN-08-96` | **RESOLVED** |
| **48** | AMQP Drain Routing Key Alignment (08G §5.2.1, §6.2) | P1 | Routing key `worker.drain_completed` aligns with Phase 04 `worker.*` binding. | §5.2.1, §6.2 | `SCEN-08-97` | **RESOLVED** |
| **49** | Java 17 Publisher Confirm Lifecycle & Timeout Eviction (08G §5.2.1) | P1 | Publisher confirm required active timeout cancellation and dual-map eviction across pendingBySeq and pendingById. | §5.2.1 | `SCEN-08-98` | **RESOLVED** |
| **50** | Semantically Safe Trusted Proxy Configuration (08G §8.3) | P1 | `TomcatRemoteIpConfigValidator` lacked semantic checks; added wildcard rejection and public IP probing against `8.8.8.8`. | §8.3 | `SCEN-08-99` | **RESOLVED** |
| **51** | Grafana Proxy Whitelist vs Docker Network Isolation (08G §2.3) | P1 | Differentiated physical L3 network isolation (`worker-net` drop) from application proxy whitelisting (HTTP 407/403). | §2.3 | `SCEN-08-85`, `SCEN-08-100` | **RESOLVED** |
| **52** | Incident Boundary Operator Resolution Decoupling (08H §4.2, §4.3) | P1 | Decoupled operator `resolved_at` from automated alert boundaries; evaluating `alertmanager_resolved_at` prevents false rejection of flare-ups. | §4.2, §4.3 | `SCEN-08-68`, `SCEN-08-89` | **RESOLVED** |
| **53** | Alertmanager Exact Generation Tuple (fingerprint, startsAt) Matching (08H §4.3) | P1 | Webhook resolution matches exact generation tuple `(fingerprint, startsAt)`; unmatched resolutions discarded safely without affecting active fleet. | §4.3 | `SCEN-08-88` | **RESOLVED** |
| **54** | Immutable Worker Drain Deadline via drain_started_at in V15 DDL (08H §4.1, §5.2.3) | P1 | Added `drain_started_at TIMESTAMPTZ` to `execution_workers` in V15 DDL; set once upon entering `DRAINING`; immune to heartbeat updates. | §4.1, §5.2.3 | `SCEN-08-92`, `SCEN-08-93` | **RESOLVED** |
| **55** | Deadlock-Free Multi-Project Quota Release in Canonical Ascending Order (08H §5.2.3) | P1 | Invalidation aggregates released concurrency by `project_id`; calls `decrement_project_quota` ordered by `project_id ASC` preventing ABBA deadlocks. | §5.2.3 | `SCEN-08-94` | **RESOLVED** |
| **56** | Race-Safe Publisher Confirm Lifecycle with Centralized Terminal Eviction (08H §5.2.1) | P1 | AtomicBoolean flag ensures single terminal outcome; simultaneous dual-map eviction; timeout task cancellation; `basicPublish` try-catch error handling. | §5.2.1 | `SCEN-08-98` | **RESOLVED** |
| **57** | Narrow Trusted Proxy IP Contract via WebServerFactoryCustomizer (08H §8.3.4) | P1 | Replaced regex and @PostConstruct with literal IP validation via `WebServerFactoryCustomizer<TomcatServletWebServerFactory>`, configuring RemoteIpValve before Tomcat starts. | §8.3.4 | `SCEN-08-77`, `SCEN-08-99` | **RESOLVED** |
| **58** | Deterministic Dual-Tier Grafana Rejection: L3 Packet Drop vs HTTP 407 (08H §2.3) | P2 | Eliminated ambiguous "407 or 403"; L3 packet drop generates zero HTTP code; direct non-whitelisted container request receives HTTP 407; missing header subrequest receives HTTP 403. | §2.3 | `SCEN-08-85`, `SCEN-08-100` | **RESOLVED** |
| **59** | 9-Timestamp Incident Inventory & 100-Scenario Domain Reconciliation (08H §4.2, §13) | P2 | Reconciled claimed 8 vs actual 9 timestamps; reconciled Section 9 primary domain distribution (summing to 100) with cross-cutting capabilities. | §4.2, §9, §13 | `SCEN-08-01` through `SCEN-08-100` | **RESOLVED** |

### 11.4 Open Technical Limitations & Deferred Items

1. **Native POSIX `openat2` Integration**: Java NIO.2 does not expose Linux `openat2(2)` directly. In production on AlmaLinux 10, descriptor-relative traversal relies on Java's `SecureDirectoryStream`. Native Linux `openat2` with `RESOLVE_BENEATH | RESOLVE_NO_SYMLINKS` may be utilized via JNI/FFI in future performance optimizations, but `SecureDirectoryStream` combined with OS DAC boundary permissions (`0750` on the parent directory) provides the authoritative portable baseline.
2. **Flyway Migration V15 Execution**: Table migration `V15` belongs authoritatively to Phase 08 and remains deferred to Phase 08 deployment cutover.
3. **Deployment Trusted Proxy IP Configuration**: The environment variable `OPENAUTOMATE_TRUSTED_PROXY_IP` (e.g. `172.28.0.2`) must be populated during container deployment by Docker Compose / Helm with the exact allocated IP address of the Nginx reverse proxy container, or `OPENAUTOMATE_TRUSTED_PROXY_CIDR` with a narrow subnet ($\ge /28$).

---

## 12. Complete Contract Traceability Matrix (17 Subsystems)

The following contract matrix maps every subsystem of OpenAutomate Phase 08 to its owning upstream architectural phase, normative contract specification, corresponding Phase 08 specification section, verified acceptance scenario IDs, and remaining deployment dependencies.

| # | Subsystem | Owning Phase | Required Architectural Contract | Phase 08 Section | Acceptance Scenario IDs | Remaining External Dependency |
| :-: | :--- | :---: | :--- | :---: | :--- | :--- |
| **1** | **Relational Persistence & Migration Authority** | Phase 03 | PostgreSQL 18 HA; Tables 22 (`execution_workers`), 26 (`security_audit_events`), 32 (`infrastructure_incidents`); Flyway `V15` DDL with `drain_started_at`, `closed_at`, `closed_by`, partial unique index, and composite chronology index `idx_infrastructure_incidents_chronology`. | §4.1, §4.2, §4.3, §8.3 | `SCEN-08-25`, `SCEN-08-74`, `SCEN-08-84`, `SCEN-08-86`, `SCEN-08-87`, `SCEN-08-91` | Flyway `V15` execution deferred to Phase 08 deployment cutover. |
| **2** | **Messaging & AMQP Event Substrate** | Phase 04 | RabbitMQ 3.13 Quorum Queues; CloudEvents v1.0 schema; topic exchange `openautomate.execution.events` with `worker.*` binding; canonical key `worker.drain_completed`; race-safe publisher confirms with centralized `completePublication` and timeout cancellation. | §5.2.1, §6.1, §6.2 | `SCEN-08-41`–`45`, `SCEN-08-63`–`65`, `SCEN-08-81`, `SCEN-08-97`, `SCEN-08-98` | Phase 04 Quorum Queues and exchanges declared during broker deployment. |
| **3** | **Distributed Caching & Coordination** | Phase 05 | Redis 7.2 dual-instance topology (Cache vs. Live Coordination); post-commit cache synchronization; pub/sub invalidation; atomic CAS lease coordination. | §5.2.3, §8.1 | `SCEN-08-36`–`40`, `SCEN-08-95` | Phase 05 Redis infrastructure deployed and operational. |
| **4** | **Distributed Worker Grid & Lifecycle Engine** | Phase 06 | Worker states (`REGISTERED`, `ONLINE`, `BUSY`, `DRAINING`, `OFFLINE`, `TERMINATED`); incarnation fencing (`worker_incarnation_id`); graceful drain sequence; `drain_started_at` deadline; multi-project quota release in canonical ascending order (`ORDER BY project_id ASC`); zero blind redispatch. | §5.1, §5.2, §5.3 | `SCEN-08-06`–`10`, `SCEN-08-60`–`65`, `SCEN-08-72`, `SCEN-08-82`, `SCEN-08-83`, `SCEN-08-92`–`96` | Phase 06 worker daemon binary deployment. |
| **5** | **Application Log Pipeline & Query Engine** | Phase 07 | Grafana Loki v3.2.0 (TSDB v13 store); dual-endpoint proxy (`/admin/logs/query` vs. `/projects/{id}/logs/query`); LogQL AST visitor with forced project scope injection; 30-day / 5,000-line query capping. | §2.4, §8.1 | `SCEN-08-16`–`20`, `SCEN-08-56`–`59` | Phase 07 Loki service running on `telemetry-net`. |
| **6** | **Platform Metrics & Incident Engine** | Phase 07 | Prometheus & Alertmanager integration; webhook receiver (`POST /api/v1/incidents/webhook`); exact generation matching `(fingerprint, startsAt)`; advisory lock `pg_advisory_xact_lock`; automated event boundary evaluation (`alertmanager_resolved_at`) decoupled from human operator resolution (`resolved_at`). | §4.2, §4.3, §8.1 | `SCEN-08-21`–`25`, `SCEN-08-71`, `SCEN-08-73`–`75`, `SCEN-08-84`, `SCEN-08-86`–`90` | Phase 07 Prometheus / Alertmanager alerting rules configured. |
| **7** | **Distributed Tracing & W3C Context Propagation** | Phase 07 | Grafana Tempo integration; W3C `traceparent` and `tracestate` preservation across DLQ replay; fresh child span ID generation; correlation ID tracing. | §3.4, §7.1 | `SCEN-08-28`, `SCEN-08-48` | Phase 07 OpenTelemetry collector & Tempo pipeline. |
| **8** | **Dead-Letter Queue Archive & Replay Subsystem** | Phase 03 / Phase 08 | 4-state archive lifecycle (`ARCHIVED`, `INSPECTED`, `REPLAY_QUEUED`, `REPLAYED`, `DISCARDED`); AES-256-GCM envelope encryption; SHA-256 digest verification; recursive privacy masking; atomic Gated CTE broker ACK confirmation. | §3.1–§3.5 | `SCEN-08-11`–`15`, `SCEN-08-41`–`45` | Platform AES-256 master key configured in deployment environment. |
| **9** | **Platform Security, RBAC & Principal Boundary** | Phase 02 / Phase 08 | Strict `ROLE_DEV_ADMIN` authority enforcement via `@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")` across 21 endpoints; machine-to-machine bearer token webhook auth; CSRF exemption; React `<DevAdminRoute>` guard. | §2.1, §8.1 | `SCEN-08-01`–`05`, `SCEN-08-51`–`55` | Phase 02 Spring Security filter chain and principal context. |
| **10** | **Perimeter Reverse Proxy & Header Sanitization** | Phase 08 / Phase 09 | Nginx edge gateway; `envsubst` template rendering (`/etc/nginx/templates/default.conf.template`); Profile A (Cloud LB) vs. Profile B (direct edge); `nginx -t` fail-closed preflight; subrequest verification (`/api/v1/auth/verify-dev-admin`). | §2.2, §2.3, §8.3 | `SCEN-08-76`, `SCEN-08-80`, `SCEN-08-85`, `SCEN-08-99`, `SCEN-08-100` | Phase 09 Docker Compose / Kubernetes ingress deployment. |
| **11** | **Grafana Embedded Console & Identity Proxy** | Phase 07 / Phase 08 | Grafana 11 `[auth.proxy]` integration; forced least-privilege `Editor` role (`headers = Role:X-WEBAUTH-ROLE`); IP allowlisting strictly pinned to Nginx container (`whitelist = 172.29.0.2`); isolated Docker bridge `telemetry-net`. | §2.3 | `SCEN-08-26`, `SCEN-08-27`, `SCEN-08-80`, `SCEN-08-85`, `SCEN-08-100` | Phase 07 Grafana container deployment. |
| **12** | **Real-Time Admin Console Telemetry (WebSocket)** | Phase 05 / Phase 08 | Spring WebSocket/STOMP over SockJS; `StompSecurityChannelInterceptor` principal and destination authorization; `AuthoritativeStompSessionRevalidationTask`; monotonic heartbeat sync. | §2.5, §8.1 | `SCEN-08-04`, `SCEN-08-05`, `SCEN-08-49`, `SCEN-08-50` | Phase 05 Redis pub/sub broker relay. |
| **13** | **Filesystem Maintenance & Workspace Quarantine** | Phase 08 | Retained root descriptor pinning (`trustedRootStream`); `SecureDirectoryStream` descriptor-relative operations; `LinkOption.NOFOLLOW_LINKS`; DAC permissions (`0750`/`0700`); active startup capability detection (`fileKey != null`). | §7.1, §7.2, §7.3 | `SCEN-08-31`–`35`, `SCEN-08-78`, `SCEN-08-79` | Linux POSIX filesystem supporting `SecureDirectoryStream` (ext4/XFS). |
| **14** | **Storage Retention Policy & Space Reclamation** | Phase 08 | Project-scoped artifact retention windows; platform minimum hard floors (7d logs/traces, 30d screenshots/DOM); REST mutation endpoint `PUT /api/v1/admin/maintenance/projects/{id}/retention-policy`. | §7.4, §8.1 | `SCEN-08-30`, `SCEN-08-46`, `SCEN-08-47` | Phase 08 background job scheduler. |
| **15** | **Audit Ledger & Anti-Spoofing Immutability Engine** | Phase 03 / Phase 08 | Append-only ledger in `security_audit_events`; PostgreSQL trigger blocking `UPDATE`/`DELETE`; client-IP extraction via `HttpServletRequest.getRemoteAddr()`; zero plain secrets in metadata JSONB. | §8.3 | `SCEN-08-29`, `SCEN-08-66`–`70`, `SCEN-08-76`, `SCEN-08-77`, `SCEN-08-95`, `SCEN-08-99` | Phase 03 Table 26 schema and trigger deployment. |
| **16** | **Stale DRAINING Worker Sweeper Engine** | Phase 08 | `StaleDrainingWorkerSweeperTask` scheduled execution; dual-timeout detection (30s heartbeat loss and immutable 150s `drain_started_at` deadline); conditional CAS; multi-project execution invalidation; atomic quota release in canonical ascending order; post-commit Redis sync. | §5.2.3 | `SCEN-08-92`–`96` | Phase 03 stored procedures (`decrement_worker_capacity`, `decrement_project_quota`). |
| **17** | **Application Context Fail-Closed Configuration** | Phase 08 | `TomcatTrustedProxyConfiguration` `WebServerFactoryCustomizer` validation; literal IP validation (`OPENAUTOMATE_TRUSTED_PROXY_IP`), rejection of hostnames/broad CIDRs/wildcards; anchored regex generation; pre-Tomcat-start configuration; `IllegalStateException` fail-closed abort. | §8.3 | `SCEN-08-77`, `SCEN-08-99` | Spring Boot application bootstrap context. |

---

## 13. Final Domain-Classified Acceptance Matrix (100 Scenarios)

The 100 acceptance scenarios of Phase 08 (`SCEN-08-01` through `SCEN-08-100`) are authoritatively classified across the 10 exclusive primary domains defined in Section 9, supplemented by a cross-cutting technical capability matrix to provide complete test engineering guidance and verification rigor.

### 13.1 Primary Exclusive Domain Distribution (Total: 100 Scenarios)

Every scenario belongs exclusively to exactly one primary domain in Section 9:

| Domain # | Primary Domain | Scenario Count | Scenario IDs | Primary Verification Objective |
| :-: | :--- | :---: | :--- | :--- |
| **1** | **Authorization** | 5 | `SCEN-08-01`, `SCEN-08-02`, `SCEN-08-03`, `SCEN-08-04`, `SCEN-08-05` | Verify strict `ROLE_DEV_ADMIN` authority enforcement across REST endpoints, rejection of `ROLE_ADMIN` and `ROLE_USER`, STOMP channel subscription guards, and cross-user session eavesdropping prevention. |
| **2** | **Worker Grid** | 24 | `SCEN-08-06`, `SCEN-08-07`, `SCEN-08-08`, `SCEN-08-09`, `SCEN-08-46`, `SCEN-08-47`, `SCEN-08-58`, `SCEN-08-59`, `SCEN-08-60`, `SCEN-08-61`, `SCEN-08-63`, `SCEN-08-64`, `SCEN-08-65`, `SCEN-08-72`, `SCEN-08-81`, `SCEN-08-82`, `SCEN-08-83`, `SCEN-08-92`, `SCEN-08-93`, `SCEN-08-94`, `SCEN-08-95`, `SCEN-08-96`, `SCEN-08-97`, `SCEN-08-98` | Verify graceful worker drain sequence, incarnation fencing, `worker.drain_completed` publication with publisher confirms, sequence correlation, broker NACK/return handling, immutable drain deadline (`drain_started_at`), multi-project quota release in canonical ascending order, and clean process exits. |
| **3** | **DLQ Replay** | 9 | `SCEN-08-10`, `SCEN-08-11`, `SCEN-08-12`, `SCEN-08-13`, `SCEN-08-14`, `SCEN-08-15`, `SCEN-08-16`, `SCEN-08-17`, `SCEN-08-18` | Verify DLQ inspection, AES-256-GCM decryption, SHA-256 digest validation, recursive privacy redaction, outbox replay staging, Gated CTE broker ACK confirmation, and atomic rollback on failure. |
| **4** | **Incidents** | 25 | `SCEN-08-19`, `SCEN-08-20`, `SCEN-08-21`, `SCEN-08-22`, `SCEN-08-23`, `SCEN-08-24`, `SCEN-08-25`, `SCEN-08-49`, `SCEN-08-50`, `SCEN-08-51`, `SCEN-08-52`, `SCEN-08-53`, `SCEN-08-68`, `SCEN-08-69`, `SCEN-08-71`, `SCEN-08-73`, `SCEN-08-74`, `SCEN-08-75`, `SCEN-08-84`, `SCEN-08-86`, `SCEN-08-87`, `SCEN-08-88`, `SCEN-08-89`, `SCEN-08-90`, `SCEN-08-91` | Verify Alertmanager webhook processing, 9 distinct timestamps, exact generation tuple matching `(fingerprint, startsAt)`, advisory locking, stale firing discard, decoupling of automated `alertmanager_resolved_at` from operator `resolved_at`, and composite chronology index scan performance. |
| **5** | **Grafana Edge** | 7 | `SCEN-08-26`, `SCEN-08-27`, `SCEN-08-28`, `SCEN-08-29`, `SCEN-08-80`, `SCEN-08-85`, `SCEN-08-100` | Verify dual-tier perimeter defense: Tier 1 kernel Docker network isolation (L3 drop from `worker-net`), Tier 2 Grafana `[auth.proxy]` IP allowlisting (HTTP 407), Nginx least-privilege `Editor` role injection, and fail-closed termination on missing user header (HTTP 403). |
| **6** | **Loki Proxy** | 3 | `SCEN-08-30`, `SCEN-08-31`, `SCEN-08-32` | Verify platform-wide admin log queries, tenant-scoped queries with forced AST project label injection, regex injection prevention, query duration limits, and 5,000-line capping. |
| **7** | **Maintenance** | 19 | `SCEN-08-33`, `SCEN-08-34`, `SCEN-08-35`, `SCEN-08-36`, `SCEN-08-37`, `SCEN-08-38`, `SCEN-08-39`, `SCEN-08-40`, `SCEN-08-41`, `SCEN-08-42`, `SCEN-08-48`, `SCEN-08-54`, `SCEN-08-55`, `SCEN-08-56`, `SCEN-08-57`, `SCEN-08-66`, `SCEN-08-67`, `SCEN-08-78`, `SCEN-08-79` | Verify orphaned workspace discovery, retained root descriptor pinning (`trustedRootStream`), `SecureDirectoryStream` relative traversal, symlink rejection, POSIX DAC permissions (`0750`/`0700`), fail-closed capability detection, artifact integrity sweep, and retention policy floors. |
| **8** | **Audit Ledger** | 2 | `SCEN-08-43`, `SCEN-08-44` | Verify append-only security audit ledger immutability enforced via PostgreSQL triggers blocking `UPDATE` and `DELETE` operations on `security_audit_events`. |
| **9** | **Queue Inspector** | 1 | `SCEN-08-45` | Verify read-only dispatch queue monitoring and administrative blocking of destructive queue operations (e.g. `queue.purge`). |
| **10** | **Audit / Security** | 5 | `SCEN-08-62`, `SCEN-08-70`, `SCEN-08-76`, `SCEN-08-77`, `SCEN-08-99` | Verify multi-tier proxy trust boundary, Nginx `$remote_addr` sanitization, `TomcatTrustedProxyConfiguration` `WebServerFactoryCustomizer` literal IP parsing, rejection of hostnames/broad CIDRs/wildcards, and genuine client-IP logging in `security_audit_events`. |
| **Total** | **All Primary Domains** | **100** | **`SCEN-08-01` through `SCEN-08-100`** | **Exhaustive 100% Phase 08 Acceptance Test Suite Coverage** |

### 13.2 Cross-Cutting Technical Capability Matrix

In addition to primary domain ownership, scenarios validate overlapping cross-cutting functional capabilities:

| Capability Group | Scenario Count | Associated Scenario IDs | Cross-Cutting Verification Objective |
| :--- | :---: | :--- | :--- |
| **Concurrency & Race Safety** | 16 | `SCEN-08-09`, `SCEN-08-11`, `SCEN-08-12`, `SCEN-08-46`, `SCEN-08-47`, `SCEN-08-52`, `SCEN-08-54`, `SCEN-08-55`, `SCEN-08-81`, `SCEN-08-82`, `SCEN-08-86`, `SCEN-08-94`, `SCEN-08-96`, `SCEN-08-98` | Validate serialized row locks (`FOR UPDATE`), advisory locks (`pg_advisory_xact_lock`), CAS updates, and atomic publisher confirm completion preventing split-brain or data corruption. |
| **Process Crash & Failure Recovery** | 12 | `SCEN-08-08`, `SCEN-08-13`, `SCEN-08-16`, `SCEN-08-59`, `SCEN-08-61`, `SCEN-08-64`, `SCEN-08-92`, `SCEN-08-93`, `SCEN-08-94`, `SCEN-08-95`, `SCEN-08-96`, `SCEN-08-98` | Validate recovery from worker crashes, network partitions, broker disconnects, sweeper reclamation, and dead-lettering. |
| **Perimeter Defense & Anti-Spoofing** | 14 | `SCEN-08-01`, `SCEN-08-02`, `SCEN-08-03`, `SCEN-08-26`, `SCEN-08-27`, `SCEN-08-29`, `SCEN-08-62`, `SCEN-08-70`, `SCEN-08-76`, `SCEN-08-77`, `SCEN-08-80`, `SCEN-08-85`, `SCEN-08-99`, `SCEN-08-100` | Validate defence-in-depth across kernel L3 packet drop, Nginx header stripping, Tomcat `RemoteIpValve` literal IP allowlisting, and least-privilege role mapping. |
| **Data Integrity & Immutability** | 15 | `SCEN-08-10`, `SCEN-08-14`, `SCEN-08-15`, `SCEN-08-18`, `SCEN-08-37`, `SCEN-08-38`, `SCEN-08-39`, `SCEN-08-43`, `SCEN-08-44`, `SCEN-08-71`, `SCEN-08-72`, `SCEN-08-82`, `SCEN-08-90`, `SCEN-08-91`, `SCEN-08-95` | Validate append-only ledger triggers, SHA-256 payload digest verification, filesystem integrity sweeps, and composite index execution. |
| **Real-Time Telemetry & Distributed State** | 9 | `SCEN-08-04`, `SCEN-08-05`, `SCEN-08-06`, `SCEN-08-07`, `SCEN-08-48`, `SCEN-08-49`, `SCEN-08-50`, `SCEN-08-60`, `SCEN-08-95` | Validate STOMP destination authorization, SockJS heartbeat tracking, PostgreSQL-to-Redis asynchronous cache sync, and distributed state alignment. |

### 13.3 Sequential Integrity & Traceability Verification
- **Total Defined Scenarios**: Exactly 100 (`SCEN-08-01` through `SCEN-08-100`).
- **Sequential Integrity**: Strictly monotonic numbering from 01 to 100, zero gaps, zero duplicates.
- **Contract Coverage**: Every requirement across Sections 2 through 8 is validated by at least one scenario.
- **Deterministic Assertions**: Every scenario asserts a specific, deterministic protocol-level outcome (HTTP status codes, SQL mutations, AMQP confirmations, or kernel packet drops).


