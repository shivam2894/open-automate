# OpenAutomate — DEV_ADMIN Platform Role, Bootstrap & Ownership Governance
## Architecture, First-User Bootstrap, Database Constraints & Lifecycle Operations (Revision 3.4)

> **Document Version**: 3.4.0 (Authoritative Technical Design)  
> **Status**: APPROVED TECHNICAL DESIGN (STRICT DESIGN-ONLY — PENDING IMPLEMENTATION AUTHORIZATION)  
> **Scope**: Mandatory First-User Bootstrap, Atomic Registration Race Defense, Database Partial Unique Index, Atomic Ownership Transfer Transaction, PostgreSQL-Backed Session Revocation Epochs, Host Emergency CLI Recovery & Threat Model  
> **Author**: OpenAutomate Core Architecture Group  
> **Date**: November 2026  

---

## 1. Executive Summary & Role Mission

Revision 3.4 establishes an authoritative platform governance model centered on the **`DEV_ADMIN` (`ROLE_DEV_ADMIN`)** platform role. 

In enterprise test automation platforms, administrative duties are divided into:
1. **Business/Quality Administrators (`ROLE_ADMIN`)**: Personnel managing test suites, user access, project memberships, reporting compliance, and schedule configurations.
2. **Technical Platform Operators & Developers (`ROLE_DEV_ADMIN`)**: The single authoritative technical platform owner and operator responsible for distributed worker infrastructure, AMQP queue health, Redis cache topologies, Docker execution nodes, Loki/Prometheus/Tempo telemetry pipelines, workspace Git integrity, and deep runtime debugging.

Granting standard `ADMIN` users unrestricted access to developer diagnostic consoles introduces severe operational instability, security exposure, and unauthorized infrastructure manipulation. `ROLE_DEV_ADMIN` formalizes the single technical owner/operator of OpenAutomate with non-bypassable architectural controls.

```mermaid
flowchart TD
    subgraph PlatformRoles["Platform Role Hierarchy"]
        DA["ROLE_DEV_ADMIN\n(Single Technical Platform Owner)"]
        A["ROLE_ADMIN\n(Business & Project Admin)"]
        U["ROLE_USER\n(Standard Test Author)"]
    end

    subgraph PermittedCapabilities["Capability Boundaries"]
        DACap["Full Admin Rights +\nLoki / Tempo / Grafana Links\nWorker Node Lifecycle & Drains\nAMQP Queue Inspection & Replay\nHost Maintenance & Diagnostics\nFuture Developer Consoles (Default)"]
        ACap["User Provisioning (Admin/User only)\nProject Governance & Quotas\nTest Suites & Case Execution\nExecutive Reporting & Analytics\n(Strictly Denied: 5 Developer Consoles)"]
        UCap["Project-Scoped Authoring\nObject Repo / Web Spy / Recorder\nLocal Test Playback & Execution"]
    end

    DA --> DACap
    DA -.->|Inherits All Business Capabilities| A
    A --> ACap
    U --> UCap

    style DA fill:#1e293b,stroke:#3b82f6,stroke-width:2px,color:#fff
    style A fill:#1e293b,stroke:#10b981,stroke-width:2px,color:#fff
    style U fill:#1e293b,stroke:#64748b,stroke-width:2px,color:#fff
```

---

## 2. Mandatory First-User DEV_ADMIN Bootstrap

### 2.1 The First-User Invariant
When OpenAutomate is deployed for the first time and its database is initialized:
**The first user successfully registered through the application's initial registration/bootstrap workflow MUST automatically receive `ROLE_DEV_ADMIN`.**
- The initial user MUST NOT become an ordinary `ROLE_USER` or `ROLE_ADMIN`.
- The first registrant is established as the technical platform owner without requiring a secondary manual role assignment.
- The registration of the user account and the assignment of `ROLE_DEV_ADMIN` must commit atomically within a single database transaction.

### 2.2 Dedicated Platform Bootstrap State Table
To prevent race conditions during initial setup and guarantee that bootstrap can never be reopened accidentally, OpenAutomate defines a dedicated, singleton state table in PostgreSQL:

```sql
CREATE TABLE platform_bootstrap_state (
    id VARCHAR(32) PRIMARY KEY DEFAULT 'GLOBAL_PLATFORM_STATE',
    is_bootstrapped BOOLEAN NOT NULL DEFAULT FALSE,
    dev_admin_user_id UUID REFERENCES users(id),
    bootstrap_token_hash VARCHAR(255),
    bootstrapped_at TIMESTAMPTZ,
    client_ip VARCHAR(45),
    user_agent VARCHAR(512),
    CONSTRAINT ck_single_bootstrap_row CHECK (id = 'GLOBAL_PLATFORM_STATE')
);
```

### 2.3 Registration Race Defense (Zero-TOCTOU Transaction)
Bootstrap MUST NEVER rely on an un-locked check such as `if (userRepository.count() == 0)`. Under concurrent registration attempts, two transactions could both observe zero users and attempt to claim ownership.

The registration is executed via a dedicated endpoint:
`POST /api/v1/auth/bootstrap-dev-admin`
Payload:
```json
{
  "email": "lead-architect@openautomate.local",
  "fullName": "Lead Platform Architect",
  "password": "SecurePassword123!",
  "bootstrapToken": "sec_boot_9f8a3c2e1b4d5e6f7a8b9c0d1e2f3a4b"
}
```

#### Transactional Execution Sequence:
```mermaid
sequenceDiagram
    autonumber
    actor User1 as Registrant 1 (Winner)
    actor User2 as Registrant 2 (Concurrent)
    participant Ctrl as AuthBootstrapController
    participant Svc as DevAdminBootstrapService
    participant DB as PostgreSQL 18
    
    par Concurrent Bootstrap Requests
        User1->>Ctrl: POST /api/v1/auth/bootstrap-dev-admin (User 1)
        User2->>Ctrl: POST /api/v1/auth/bootstrap-dev-admin (User 2)
    end
    
    Note over Svc,DB: BEGIN TRANSACTION (User 1)
    Svc->>DB: SELECT * FROM platform_bootstrap_state WHERE id = 'GLOBAL_PLATFORM_STATE' FOR UPDATE;
    Note over DB: Row locked by User 1
    
    Note over Svc,DB: User 2 blocks on SELECT ... FOR UPDATE
    
    Svc->>Svc: Validate is_bootstrapped == FALSE
    Svc->>Svc: Constant-time verify bootstrapToken against bootstrap_token_hash
    Svc->>DB: INSERT INTO users (id, email, full_name, password_hash, status, session_revocation_epoch, created_at, updated_at) VALUES (...);
    Svc->>DB: INSERT INTO user_platform_roles (user_id, role, assigned_at) VALUES (:userId, 'ROLE_DEV_ADMIN', NOW()), (:userId, 'ROLE_USER', NOW());
    Svc->>DB: UPDATE platform_bootstrap_state SET is_bootstrapped = TRUE, dev_admin_user_id = :userId, bootstrap_token_hash = NULL, bootstrapped_at = NOW();
    Svc->>DB: INSERT INTO security_audit_events (event_type, actor_user_id, actor_username, target_resource, target_id, client_ip, description) VALUES ('DEV_ADMIN_INITIAL_BOOTSTRAP', :userId, :email, 'platform_bootstrap_state', 'GLOBAL_PLATFORM_STATE', :clientIp, 'Initial platform owner registered');
    Svc->>DB: COMMIT TRANSACTION;
    Note over DB: Row lock released. User 1 is DEV_ADMIN.
    
    Note over Svc,DB: User 2 unblocks and reads committed row
    Svc->>Svc: Detects is_bootstrapped == TRUE
    Svc->>Svc: Aborts transaction; throws PlatformAlreadyBootstrappedException
    Ctrl-->>User2: 410 Gone { "error": "Platform has already been bootstrapped." }
    Ctrl-->>User1: 201 Created { "message": "DEV_ADMIN platform owner successfully initialized." }
```

### 2.4 Accidental Reopening Prevention
1. `is_bootstrapped` is strictly immutable from the web application. Once set to `TRUE`, it is **never** toggled back to `FALSE`.
2. Even if the active `DEV_ADMIN` account is suspended, deactivated, or deleted via disaster processes, `platform_bootstrap_state.is_bootstrapped` remains `TRUE`.
3. Subsequent calls to `/api/v1/auth/bootstrap-dev-admin` permanently return `410 Gone`.
4. Normal public user registration (`POST /api/v1/auth/register`), if enabled, strictly assigns only `ROLE_USER`.
5. The application never leaks whether a DEV_ADMIN exists through public unauthenticated probing; all unauthenticated discovery endpoints are disabled.

### 2.5 Bootstrap Security & Token Protection
1. **Deployment-Generated Bootstrap Token**: During deployment, a cryptographically random 256-bit token is generated and stored in a secure root-only file (`/data/open-automate/secrets/bootstrap.token`, mode `0600`) or supplied via `OPENAUTOMATE_BOOTSTRAP_TOKEN`.
2. **BCrypt Token Hashing**: The database stores only the salted hash (`bootstrap_token_hash`). The raw token is NEVER logged.
3. **Immediate Invalidation**: Upon successful bootstrap commit, `bootstrap_token_hash` is updated to `NULL` and the host file is unlinked.

---

## 3. Database Invariants: At-Most-One and Exactly-One Enforcement

A partial unique index enforces **at most one** `ROLE_DEV_ADMIN` row across the entire table, but cannot evaluate cross-table user status or enforce that an owner exists on an empty database:
1. **Database-Level At-Most-One Constraint**:
   ```sql
   CREATE UNIQUE INDEX uk_single_active_dev_admin 
   ON user_platform_roles (role) 
   WHERE role = 'ROLE_DEV_ADMIN';
   ```
   - **Enforcement**: Guarantees that at most one row with `role = 'ROLE_DEV_ADMIN'` exists across all users. Any concurrent transaction attempting to insert or update a second `ROLE_DEV_ADMIN` immediately raises PostgreSQL `23505: unique_violation`.
   - **Limitation**: The index filters **only** on `role = 'ROLE_DEV_ADMIN'`. It does **not** evaluate `users.status = 'ACTIVE'` (PostgreSQL index predicates cannot evaluate join conditions against referenced tables).
2. **Operational Exactly-One Invariant & Status Validation**:
   - `platform_bootstrap_state.is_bootstrapped` governs whether the application is in `BOOTSTRAP_PENDING` or `OPERATIONAL_READY` mode.
   - When `is_bootstrapped == FALSE`, all test execution, suite scheduling, and workspace APIs reject traffic with `503 Service Unavailable (PLATFORM_NOT_INITIALIZED)`.
   - Once bootstrapped, the platform enters `OPERATIONAL_READY` mode.
   - `UserService.suspendUser()` and `deleteUser()` explicitly assert that the target account does NOT match `platform_bootstrap_state.dev_admin_user_id`, preventing accidental removal or suspension of the platform owner. The DEV_ADMIN must transfer ownership to an active user before deactivation is permitted.
   - `platform_bootstrap_state.dev_admin_user_id REFERENCES users(id) ON DELETE RESTRICT` guarantees referential anchor integrity.

---

## 4. Atomic Ownership Transfer Model

### 4.1 Defect Correction: Role-Selective Replacement Across All 5 Role Combinations
In earlier drafts, the transfer query executed `DELETE FROM user_platform_roles WHERE user_id = :targetUserId`. This was a severe defect because it obliterated all existing platform roles (e.g. `ROLE_USER`) held by the target user. Furthermore, simply executing `UPDATE ... SET role = 'ROLE_ADMIN'` causes a duplicate key violation if the former DEV_ADMIN already holds `ROLE_ADMIN`.

Revision 3.5 Step 1A standardizes on **selective role replacement** that safely handles all 5 combinations of existing roles:

| Case # | Former DEV_ADMIN Initial Roles | Target User Initial Roles | Transition Action Taken | Resulting Former Roles | Resulting Target Roles |
| :---: | :--- | :--- | :--- | :--- | :--- |
| **Case 1** | `ROLE_DEV_ADMIN` only | `ROLE_USER` only | Former: update `ROLE_DEV_ADMIN -> ROLE_ADMIN`.<br/>Target: insert `ROLE_DEV_ADMIN`. | `ROLE_ADMIN` | `ROLE_DEV_ADMIN`, `ROLE_USER` |
| **Case 2** | `ROLE_DEV_ADMIN`, `ROLE_ADMIN` | `ROLE_USER` only | Former: delete `ROLE_DEV_ADMIN` (retains `ROLE_ADMIN`).<br/>Target: insert `ROLE_DEV_ADMIN`. | `ROLE_ADMIN` | `ROLE_DEV_ADMIN`, `ROLE_USER` |
| **Case 3** | `ROLE_DEV_ADMIN` only | `ROLE_ADMIN` only | Former: update `ROLE_DEV_ADMIN -> ROLE_ADMIN`.<br/>Target: update `ROLE_ADMIN -> ROLE_DEV_ADMIN`. | `ROLE_ADMIN` | `ROLE_DEV_ADMIN` |
| **Case 4** | `ROLE_DEV_ADMIN`, `ROLE_ADMIN` | `ROLE_ADMIN`, `ROLE_USER` | Former: delete `ROLE_DEV_ADMIN` (retains `ROLE_ADMIN`).<br/>Target: update `ROLE_ADMIN -> ROLE_DEV_ADMIN`. | `ROLE_ADMIN` | `ROLE_DEV_ADMIN`, `ROLE_USER` |
| **Case 5** | `ROLE_DEV_ADMIN` only | `ROLE_ADMIN`, `ROLE_USER` | Former: update `ROLE_DEV_ADMIN -> ROLE_ADMIN`.<br/>Target: update `ROLE_ADMIN -> ROLE_DEV_ADMIN`. | `ROLE_ADMIN` | `ROLE_DEV_ADMIN`, `ROLE_USER` |

### 4.2 Authoritative Transfer Transaction (Canonical DDL Aligned)

```sql
BEGIN;

-- Step 1: Lock dual users in deterministic ascending order (Order Position 1)
SELECT id, email, status, session_revocation_epoch
FROM users 
WHERE id IN (:currentUserId, :targetUserId) 
ORDER BY id ASC 
FOR UPDATE;

-- Step 2: Lock current role mappings for both users
SELECT user_id, role 
FROM user_platform_roles 
WHERE user_id IN (:currentUserId, :targetUserId) 
FOR UPDATE;

-- Step 3: Validate preconditions in application logic:
-- - :currentUserId holds ROLE_DEV_ADMIN
-- - :targetUserId status == 'ACTIVE'
-- - :currentUserId != :targetUserId

-- Step 4: Demote/relieve former owner of ROLE_DEV_ADMIN FIRST (respecting uk_single_active_dev_admin index)
-- If former owner already holds ROLE_ADMIN, delete ROLE_DEV_ADMIN to prevent PK collision on (user_id, role)
-- Otherwise, update ROLE_DEV_ADMIN to ROLE_ADMIN
IF former_already_has_admin THEN
    DELETE FROM user_platform_roles 
    WHERE user_id = :currentUserId AND role = 'ROLE_DEV_ADMIN';
ELSE
    UPDATE user_platform_roles 
    SET role = 'ROLE_ADMIN', assigned_at = clock_timestamp() 
    WHERE user_id = :currentUserId AND role = 'ROLE_DEV_ADMIN';
END IF;

-- Step 5: Elevate target user to ROLE_DEV_ADMIN
-- If target already holds ROLE_ADMIN, update it to ROLE_DEV_ADMIN to avoid duplicate administrative roles
-- Otherwise, insert ROLE_DEV_ADMIN alongside existing ROLE_USER
IF target_already_has_admin THEN
    UPDATE user_platform_roles 
    SET role = 'ROLE_DEV_ADMIN', assigned_at = clock_timestamp() 
    WHERE user_id = :targetUserId AND role = 'ROLE_ADMIN';
ELSE
    INSERT INTO user_platform_roles (user_id, role, assigned_at)
    VALUES (:targetUserId, 'ROLE_DEV_ADMIN', clock_timestamp());
END IF;

-- Step 6: Update bootstrap owner pointer
UPDATE platform_bootstrap_state 
SET dev_admin_user_id = :targetUserId 
WHERE id = 'GLOBAL_PLATFORM_STATE';

-- Step 7: Increment session revocation epochs for BOTH users
UPDATE users 
SET session_revocation_epoch = session_revocation_epoch + 1, updated_at = clock_timestamp() 
WHERE id IN (:currentUserId, :targetUserId);

-- Step 8: Record immutable audit logs matching canonical DDL
INSERT INTO dev_admin_transfer_history (
    prior_dev_admin_id, new_dev_admin_id, initiated_by, transfer_type, reason, client_ip, created_at
) VALUES (
    :currentUserId, :targetUserId, :currentUserId, 'USER_INITIATED', :reason, :clientIp, clock_timestamp()
);

INSERT INTO security_audit_events (
    event_type, actor_user_id, actor_username, target_resource, target_id, client_ip, user_agent, description, created_at
) VALUES (
    'DEV_ADMIN_OWNERSHIP_TRANSFERRED', :currentUserId, :currentUserEmail, 'users', :targetUserId::text, :clientIp, :userAgent, :reason, clock_timestamp()
);

COMMIT;
```

---

## 5. Durable PostgreSQL Session Revocation Epochs

To eliminate reliance on lossy Redis Pub/Sub for security enforcement:
1. Every user row in `users` carries a strictly monotonic `session_revocation_epoch BIGINT NOT NULL DEFAULT 1`.
2. Every issued session (HTTP session or JWT) carries the `authenticated_epoch` captured at login.
3. On every request, `AccountStatusFilter`:
   - Checks Redis cache for user's epoch (`auth:user_epoch:{userId}`).
   - If cache miss or Redis unavailable, reads `users.session_revocation_epoch` directly from PostgreSQL.
   - If `session.authenticated_epoch < user.current_epoch`, the request is **immediately rejected with 401 Unauthorized**.
4. Redis Pub/Sub is used solely as an ephemeral accelerator to evict local in-memory caches. Even if Pub/Sub messages are completely lost, the next request to ANY Control Plane replica fails the database-backed epoch check.

---

## 6. Disaster Recovery via Host Root CLI

If the active `DEV_ADMIN` credentials are lost, ordinary `ADMIN` accounts CANNOT reset or claim the role via any API, UI, or database trick.

Recovery requires host physical or SSH root access to execute the standalone Control Plane CLI tool:

```bash
openautomate-admin cli dev-admin recover \
  --target-user-email "lead-architect@openautomate.local" \
  --authorized-by-host-root \
  --audit-reason "Disaster recovery due to employee offboarding"
```

The CLI tool executes the selective role swap inside a PostgreSQL transaction, increments the session revocation epoch, updates `dev_admin_transfer_history`, and logs the recovery event with the host kernel and OS user details.
