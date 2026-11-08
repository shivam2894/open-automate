# OpenAutomate — Dashboard Authorization and Lifecycle Matrix
## Role Visibility, API Security, Frontend Routing & Future Registration Governance (Revision 3.4)

> **Document Version**: 3.4.0 (Authoritative Technical Specification)  
> **Status**: APPROVED TECHNICAL SPECIFICATION (STRICT DESIGN-ONLY — PENDING IMPLEMENTATION AUTHORIZATION)  
> **Scope**: Complete Platform Dashboard Inventory, Role-Based Access Matrix, Frontend Route Guards, Backend REST/WebSocket Security, Dashboard Retention/Retirement Decisions & Future Dashboard Default-Deny Policy  
> **Author**: OpenAutomate Core Architecture Group  
> **Date**: November 2026  

---

## 1. Executive Summary & Authorization Architecture

In OpenAutomate Revision 3.4, all platform interfaces are strictly partitioned across user roles. 

Administrative dashboards are divided into:
1. **Business Administration Dashboards**: User management, project governance, audit logs, and compliance reporting. Accessible to both `ROLE_ADMIN` and `ROLE_DEV_ADMIN`.
2. **Developer & Infrastructure Consoles**: Worker nodes, queue topologies, raw Loki log streams, workspace Git filesystem reconcilers, and system health metrics. **Strictly restricted to `ROLE_DEV_ADMIN`.**
3. **Project Workspaces**: Test authoring, execution, Web Spy, Web Recorder, object repositories. Accessible to project members (`ROLE_USER`, `ROLE_ADMIN`, `ROLE_DEV_ADMIN`) subject to project RBAC (`VIEWER`, `TESTER`, `MAINTAINER`, `OWNER`).

```mermaid
flowchart TD
    subgraph Users["Platform Users"]
        U["ROLE_USER"]
        A["ROLE_ADMIN"]
        DA["ROLE_DEV_ADMIN"]
    end

    subgraph BusinessAdminDashboards["Business Administration (Admin Console)"]
        D_Users["User Directory & Provisioning\n(/admin/users)"]
        D_Projects["Project Governance & Quotas\n(/admin/projects)"]
        D_Audit["Audit Log Explorer\n(/admin/audit)"]
    end

    subgraph RestrictedDeveloperConsoles["Restricted Developer Consoles (DEV_ADMIN Only)"]
        R1["Grid Workers Management\n(/admin/grid/workers)"]
        R2["Dispatch Queue & DLQ Monitor\n(/admin/grid/dispatch)"]
        R3["Application Log Explorer (Loki)\n(/admin/logs)"]
        R4["Workspace Maintenance & Disk Tools\n(/admin/workspace)"]
        R5["System Health & Metrics (Grafana)\n(/admin/system/health)"]
    end

    DA -->|Full Access| BusinessAdminDashboards
    DA -->|Full Access| RestrictedDeveloperConsoles
    
    A -->|Full Access| BusinessAdminDashboards
    A -.->|STRICTLY DENIED 403| RestrictedDeveloperConsoles

    U -.->|STRICTLY DENIED 403| BusinessAdminDashboards
    U -.->|STRICTLY DENIED 403| RestrictedDeveloperConsoles

    style DA fill:#1e293b,stroke:#3b82f6,stroke-width:2px,color:#fff
    style A fill:#1e293b,stroke:#10b981,stroke-width:2px,color:#fff
    style U fill:#1e293b,stroke:#64748b,stroke-width:2px,color:#fff
    style RestrictedDeveloperConsoles fill:#0f172a,stroke:#ef4444,stroke-width:2px,color:#fff
```

---

## 2. Complete Dashboard Inventory & Access Matrix

| Dashboard Name | Route Path | DEV_ADMIN | ADMIN | USER | Backend API Endpoints | Security Enforcement Method |
| :--- | :--- | :---: | :---: | :---: | :--- | :--- |
| **User Directory** | `/admin/users` | **ALLOWED** | **ALLOWED** | DENIED (403) | `GET /api/v1/admin/users`<br/>`POST /api/v1/admin/users` | `@PreAuthorize("hasAnyRole('ADMIN', 'DEV_ADMIN')")` |
| **Project Governance** | `/admin/projects` | **ALLOWED** | **ALLOWED** | DENIED (403) | `GET /api/v1/admin/projects`<br/>`PUT /api/v1/admin/projects/{id}/quota` | `@PreAuthorize("hasAnyRole('ADMIN', 'DEV_ADMIN')")` |
| **Audit Log Explorer** | `/admin/audit` | **ALLOWED** | **ALLOWED** | DENIED (403) | `GET /api/v1/admin/audit-logs` | `@PreAuthorize("hasAnyRole('ADMIN', 'DEV_ADMIN')")` |
| **Grid Workers** *(Restricted 1)* | `/admin/grid/workers` | **ALLOWED** | **DENIED (403)** | DENIED (403) | `GET /api/v1/admin/grid/workers`<br/>`POST /api/v1/admin/grid/workers/{id}/drain`<br/>`POST /api/v1/admin/grid/workers/{id}/restart` | `@PreAuthorize("hasRole('DEV_ADMIN')")` |
| **Dispatch Queue** *(Restricted 2)* | `/admin/grid/dispatch` | **ALLOWED** | **DENIED (403)** | DENIED (403) | `GET /api/v1/admin/grid/queues`<br/>`POST /api/v1/admin/grid/dlq/replay`<br/>`POST /api/v1/admin/grid/dlq/archive` | `@PreAuthorize("hasRole('DEV_ADMIN')")` |
| **Application Log Explorer** *(Restricted 3)* | `/admin/logs` | **ALLOWED** | **DENIED (403)** | DENIED (403) | `GET /api/v1/admin/logs/query`<br/>`GET /api/v1/admin/logs/stream` (SSE/WS) | `@PreAuthorize("hasRole('DEV_ADMIN')")` |
| **Workspace Maintenance** *(Restricted 4)* | `/admin/workspace` | **ALLOWED** | **DENIED (403)** | DENIED (403) | `GET /api/v1/admin/workspace/integrity`<br/>`POST /api/v1/admin/workspace/reconcile`<br/>`POST /api/v1/admin/workspace/prune-git-locks` | `@PreAuthorize("hasRole('DEV_ADMIN')")` |
| **System Health & Metrics** *(Restricted 5)* | `/admin/system/health` | **ALLOWED** | **DENIED (403)** | DENIED (403) | `GET /api/v1/admin/system/health`<br/>`GET /api/v1/admin/system/metrics-deep-links` | `@PreAuthorize("hasRole('DEV_ADMIN')")` |
| **DEV_ADMIN Ownership Transfer** | `/admin/dev-admin/transfer` | **ALLOWED** | **DENIED (403)** | DENIED (403) | `POST /api/v1/admin/dev-admin/transfer` | `@PreAuthorize("hasRole('DEV_ADMIN')")` |
| **Project Workspace Explorer** | `/workspace/:id/*` | Project Member | Project Member | Project Member | `/api/v1/projects/{id}/*` | `ProjectSecurityService.hasPermission(id, ...)` |

---

## 3. Detailed Evaluation of the 5 Restricted Dashboards

### 3.1 Dashboard 1: Grid Workers (`/admin/grid/workers`)
- **Lifecycle Decision**: **RETAIN AS DEV_ADMIN-ONLY CONSOLE**.
- **Justification**:
  - Displays live worker daemons, OS specs, active concurrency slot utilization (e.g., `0/2`, `2/2`), registered browser engines (`CHROMIUM`, `FIREFOX`, `WEBKIT`), and heartbeat timeliness.
  - Allows operational actions: **Drain Worker** (stop accepting new assignments), **Fence Stale Worker**, and **Request Worker Container Restart** via Host Operations Agent.
  - Exposing drain or restart controls to business administrators risks disrupting scheduled regression suites or parallel QA pipelines.
- **Enforcement**:
  - UI Sidebar: Hidden from non-DEV_ADMIN users.
  - Route Guard: `ProtectedRoute requiredRole="ROLE_DEV_ADMIN"`.
  - Backend: All controller methods annotated with `@PreAuthorize("hasRole('DEV_ADMIN')")`.

### 3.2 Dashboard 2: Dispatch Queue (`/admin/grid/dispatch`)
- **Lifecycle Decision**: **RETAIN & UPGRADE AS DEV_ADMIN AMQP CONSOLE**.
- **Justification**:
  - In Milestone 11, this dashboard exposed database-backed `SKIP LOCKED` rows. In Revision 3.4, it is refactored to monitor RabbitMQ exchange/queue topologies: `test.dispatch.chromium`, `test.dispatch.firefox`, `test.dispatch.webkit`, and `test.dispatch.dlq`.
  - Exposes queue depths, unacked message counts, consumer channel saturation, and dead-letter queue records.
  - Provides DLQ batch inspection, payload decryption, and controlled outbox replay.
  - Standard administrators have no technical context to evaluate AMQP routing keys or replay dead-letter messages.
- **Enforcement**:
  - Direct URL access by `ADMIN` triggers React 403 Forbidden screen.
  - Controller endpoints require `ROLE_DEV_ADMIN`.

### 3.3 Dashboard 3: Application Log Explorer (`/admin/logs`)
- **Lifecycle Decision**: **RETAIN AS DEV_ADMIN-ONLY LOKI / TELEMETRY VIEWER**.
- **Justification**:
  - Integrates with Grafana Loki over authenticated internal gRPC/HTTP proxy to provide real-time log querying via LogQL.
  - Displays low-cardinality container stream logs (Control Plane, Worker Daemons, RabbitMQ broker logs, Redis logs).
  - Contains low-level stack traces, database query timeouts, and diagnostic metadata.
  - High risk of operational confusion or sensitive data exposure if accessed by non-technical administrators.
- **Enforcement**:
  - Backend proxy endpoint `/api/v1/admin/logs/query` enforces `@PreAuthorize("hasRole('DEV_ADMIN')")`.
  - SSE/WebSocket log tailing endpoint `/api/v1/admin/logs/stream` validates Spring Security Principal on handshake and immediately terminates non-`DEV_ADMIN` connections.

### 3.4 Dashboard 4: Workspace Maintenance (`/admin/workspace`)
- **Lifecycle Decision**: **RETAIN AS DEV_ADMIN-ONLY FILESYSTEM & REPO RECONCILER**.
- **Justification**:
  - Exposes project Git workspaces on the host filesystem (`~/openautomate-workspace/`).
  - Provides disk consumption breakdowns, orphaned branch discovery, and atomic cleanup tools.
  - Exposes **JGit Lock Reconciler**: Clears dangling `index.lock` files caused by unexpected host power loss or worker kill signals.
  - These are destructive, low-level filesystem operations. An unauthorized or mistaken invocation could corrupt active Git worktrees.
- **Enforcement**:
  - Strictly restricted to `ROLE_DEV_ADMIN`.

### 3.5 Dashboard 5: System Health & Metrics (`/admin/system/health`)
- **Lifecycle Decision**: **MERGE APPLICATION HEALTH WITH GRAFANA METRICS DEEP-LINKS (DEV_ADMIN ONLY)**.
- **Justification**:
  - While raw infrastructure metrics (CPU, RAM, disk I/O, network packets) belong in Prometheus and Grafana, OpenAutomate maintains critical **application-internal health diagnostics** that Prometheus cannot fully represent in real time:
    1. Active DB connection pool exhaustion (`HikariCP` active vs idle vs waiting threads).
    2. Redis cluster responsiveness, ping latency, and memory fragmentation ratio.
    3. RabbitMQ channel count and connection heartbeat health.
    4. License state, workspace storage volume quotas, and active session counts.
    5. Direct SSO links to Grafana dashboards for deep-dive telemetry.
  - Merging these internal checks into a unified DEV_ADMIN System Health console preserves vital application observability without duplicating Grafana's graphing engine.
- **Enforcement**:
  - Route `/admin/system/health` is DEV_ADMIN-only.
  - Standard `ADMIN` users view high-level project quota consumption under Project Governance instead.

---

## 4. Future Dashboard Access Policy (Default-Deny for ADMIN)

### 4.1 The Governance Rule
To prevent gradual privilege creep or inadvertent exposure of new technical consoles:
1. **Default-Allow for `ROLE_DEV_ADMIN`**: Any newly created administrative or developer console registered in OpenAutomate is accessible to `DEV_ADMIN` by default.
2. **Default-Deny for `ROLE_ADMIN`**: Any newly created dashboard is **STRICTLY DENIED to `ROLE_ADMIN` by default**.
3. **Explicit Whitelist Procedure**: An `ADMIN` may only be granted access to a new dashboard if:
   - A formal architecture decision record (ADR) justifies that the dashboard serves non-technical business or quality governance.
   - The route and backing API are explicitly annotated with `@PreAuthorize("hasAnyRole('ADMIN', 'DEV_ADMIN')")`.
   - The dashboard is registered in the frontend navigation registry with `permittedRoles: ['ROLE_ADMIN', 'ROLE_DEV_ADMIN']`.

### 4.2 Dashboard Registration Schema & Code Contract

#### Frontend Registry Specification:
```typescript
// frontend/src/admin/registry/dashboardRegistry.ts
export interface DashboardDefinition {
  id: string;
  name: string;
  path: string;
  component: React.ComponentType;
  icon: LucideIcon;
  permittedRoles: Array<'ROLE_DEV_ADMIN' | 'ROLE_ADMIN'>;
  category: 'BUSINESS' | 'DEVELOPER_INFRASTRUCTURE';
  isFutureDashboard?: boolean;
}

export const ADMIN_DASHBOARDS: DashboardDefinition[] = [
  // Business Dashboards (Default: Admin + DevAdmin)
  {
    id: 'users',
    name: 'User Directory',
    path: '/admin/users',
    component: UserDirectoryView,
    permittedRoles: ['ROLE_ADMIN', 'ROLE_DEV_ADMIN'],
    category: 'BUSINESS'
  },
  {
    id: 'projects',
    name: 'Project Governance',
    path: '/admin/projects',
    component: ProjectGovernanceView,
    permittedRoles: ['ROLE_ADMIN', 'ROLE_DEV_ADMIN'],
    category: 'BUSINESS'
  },
  {
    id: 'audit',
    name: 'Audit Log Explorer',
    path: '/admin/audit',
    component: AuditLogView,
    permittedRoles: ['ROLE_ADMIN', 'ROLE_DEV_ADMIN'],
    category: 'BUSINESS'
  },

  // Restricted Developer Dashboards (DEV_ADMIN ONLY)
  {
    id: 'grid-workers',
    name: 'Grid Workers',
    path: '/admin/grid/workers',
    component: GridWorkersView,
    permittedRoles: ['ROLE_DEV_ADMIN'], // ADMIN strictly excluded
    category: 'DEVELOPER_INFRASTRUCTURE'
  },
  {
    id: 'dispatch-queue',
    name: 'Dispatch Queue',
    path: '/admin/grid/dispatch',
    component: DispatchQueueView,
    permittedRoles: ['ROLE_DEV_ADMIN'], // ADMIN strictly excluded
    category: 'DEVELOPER_INFRASTRUCTURE'
  },
  {
    id: 'logs',
    name: 'Application Log Explorer',
    path: '/admin/logs',
    component: LogExplorerView,
    permittedRoles: ['ROLE_DEV_ADMIN'], // ADMIN strictly excluded
    category: 'DEVELOPER_INFRASTRUCTURE'
  },
  {
    id: 'workspace',
    name: 'Workspace Maintenance',
    path: '/admin/workspace',
    component: WorkspaceMaintenanceView,
    permittedRoles: ['ROLE_DEV_ADMIN'], // ADMIN strictly excluded
    category: 'DEVELOPER_INFRASTRUCTURE'
  },
  {
    id: 'system-health',
    name: 'System Health & Metrics',
    path: '/admin/system/health',
    component: SystemHealthView,
    permittedRoles: ['ROLE_DEV_ADMIN'], // ADMIN strictly excluded
    category: 'DEVELOPER_INFRASTRUCTURE'
  }
];

// Security Helper: Guarantees future dashboards are DEV_ADMIN-only unless explicitly configured
export function getAuthorizedDashboards(userRole: string): DashboardDefinition[] {
  return ADMIN_DASHBOARDS.filter(dashboard => {
    if (userRole === 'ROLE_DEV_ADMIN') {
      return true; // Dev Admin accesses everything by default
    }
    if (userRole === 'ROLE_ADMIN') {
      // Default-deny: must be explicitly in permittedRoles
      return dashboard.permittedRoles.includes('ROLE_ADMIN');
    }
    return false; // ROLE_USER denied all admin dashboards
  });
}
```

---

## 5. Defense-in-Depth Enforcement Layers

```mermaid
flowchart LR
    Req["Incoming User Action / Request"] --> L1["Layer 1: UI Navigation\n(Sidebar Filter)"]
    L1 --> L2["Layer 2: React Router Guard\n(Client-Side 403 / Redirect)"]
    L2 --> L3["Layer 3: Network Gateway / Nginx\n(TLS & Edge Routing)"]
    L3 --> L4["Layer 4: Spring Security Filter Chain\n(Session & AccountStatusFilter)"]
    L4 --> L5["Layer 5: Method-Level PreAuthorize\n(@PreAuthorize('hasRole(...)'))"]
    L5 --> L6["Layer 6: WebSocket/SSE Channel Interceptor\n(Stomp/WebSocket Handshake Guard)"]

    style L1 fill:#1e293b,stroke:#3b82f6,color:#fff
    style L2 fill:#1e293b,stroke:#3b82f6,color:#fff
    style L4 fill:#1e293b,stroke:#10b981,color:#fff
    style L5 fill:#1e293b,stroke:#10b981,color:#fff
    style L6 fill:#1e293b,stroke:#10b981,color:#fff
```

### 5.1 Layer 1: UI Navigation Sidebar Filtering
The frontend sidebar component calls `getAuthorizedDashboards(currentUser.platformRole)`. Non-permitted navigation links are entirely omitted from the DOM, preventing accidental discovery or clutter.

### 5.2 Layer 2: React Client Route Guard
If a non-`DEV_ADMIN` user manually enters a restricted URL into the browser address bar (e.g., `https://egov-oam.pune.cdac.in/admin/grid/workers`), `AdminRouteGuard` intercepts the route:
- Evaluates `currentUser.platformRole`.
- Halts component mounting (no network requests dispatched).
- Renders an explicit **Access Denied (HTTP 403)** screen: *"Developer-Level Permissions Required. This console is restricted to the platform DEV_ADMIN."*

### 5.3 Layer 3 & 4: Spring Security Filter Chain & Session Validation
Requests reaching the backend Control Plane pass through `SecurityFilterChain`. `AccountStatusFilter` validates:
1. Is the session valid in Redis?
2. Has the user's role changed since session creation?
3. If revoked or demoted, the session is invalidated immediately (`401 Unauthorized`).

### 5.4 Layer 5: Method-Level Security (`@PreAuthorize`)
Every controller method backing developer consoles is annotated with `@PreAuthorize("hasRole('DEV_ADMIN')")`. Attempted calls by `ROLE_ADMIN` or `ROLE_USER` throw `AccessDeniedException`, mapped by `GlobalExceptionHandler` to a standardized RFC 7807 problem detail:
```json
{
  "type": "https://openautomate.local/errors/forbidden",
  "title": "Access Denied",
  "status": 403,
  "detail": "Action requires platform role 'ROLE_DEV_ADMIN'. User possesses ['ROLE_ADMIN'].",
  "instance": "/api/v1/admin/grid/workers",
  "timestamp": "2026-11-06T19:50:00Z"
}
```

### 5.5 Layer 6: Real-Time Stream Authorization (WebSocket & SSE)
SSE log endpoints (`/api/v1/admin/logs/stream`) and WebSocket STOMP broker subscriptions (e.g., `/topic/grid.workers`) evaluate user authorities during handshake and subscription:
```java
@Configuration
public class WebSocketSecurityConfig {
    @Bean
    public ChannelInterceptor authorizationInterceptor() {
        return new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
                if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
                    String destination = accessor.getDestination();
                    Authentication auth = (Authentication) accessor.getUser();
                    if (destination != null && destination.startsWith("/topic/dev-admin/")) {
                        if (auth == null || !auth.getAuthorities().contains(new SimpleGrantedAuthority("ROLE_DEV_ADMIN"))) {
                            throw new AccessDeniedException("Subscription to developer streams requires ROLE_DEV_ADMIN");
                        }
                    }
                }
                return message;
            }
        };
    }
}
```

---

## 6. Audit & Verification Compliance

1. **Role Downgrade Protection**: Any `ADMIN` attempting to access restricted APIs produces an immediate `SECURITY_ACCESS_DENIED` audit record in PostgreSQL `security_audit_events`.
2. **Zero Route Leaks**: Automated Vitest suite executes test suite `adminRouteGuard.test.tsx` verifying that every restricted route redirects or displays 403 when rendered under `ROLE_ADMIN`.
3. **Zero API Leaks**: Automated MockMvc suite executes `RestrictedAdminEndpointSecurityTest` verifying that every endpoint in Section 2 returns `403 Forbidden` when invoked with `ROLE_ADMIN` authentication.

