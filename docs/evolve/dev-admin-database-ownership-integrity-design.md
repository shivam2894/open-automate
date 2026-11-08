# OpenAutomate — DEV_ADMIN Database Ownership and Session Integrity Design
## Relational Invariants, First-User Bootstrap, Atomic Ownership Transfer & Durable Session Epochs (Revision 3.5, Step 1A)

> **Document Version**: 3.5.1 (Step 1A Corrective Specification)  
> **Status**: APPROVED TECHNICAL SPECIFICATION (STRICT DESIGN-ONLY — PENDING IMPLEMENTATION AUTHORIZATION)  
> **Scope**: Database-Level Invariants for Single Technical Platform Owner, Race-Safe First-User Bootstrap Anchor (`platform_bootstrap_state`), 5-Case Edge-Safe Ownership Transfer Transaction & PostgreSQL `session_revocation_epoch` Engine  
> **Author**: OpenAutomate Core Architecture Group  
> **Date**: November 2026  

---

## 1. Problem Statement & Historical Governance Flaws

In early revisions of the platform administration design, several critical integrity risks were identified:
1. **Unsafe Bootstrap Concurrency**: Initial administration bootstrap relied on in-memory or un-locked counts (`userRepository.count() == 0`). Under concurrent startup or simultaneous browser registrations, race conditions could assign administrative privileges to multiple users or result in an inconsistent ownership state.
2. **At-Most-One vs. Exactly-One Fallacy**: A PostgreSQL partial unique index (`uk_single_active_dev_admin`) guarantees that at most one account holds `ROLE_DEV_ADMIN`, but cannot enforce that a valid active owner exists once the platform enters operational mode. Earlier documents conflated this partial index with an active status check.
3. **Destructive Ownership Transfer & PK Collision**: Earlier drafts proposed `DELETE FROM user_platform_roles WHERE user_id = :targetUserId`, which inadvertently destroyed the target user's existing `ROLE_USER` and unrelated project access rights. Furthermore, simply executing `UPDATE user_platform_roles SET role = 'ROLE_ADMIN' WHERE role = 'ROLE_DEV_ADMIN'` causes a duplicate key violation if the former DEV_ADMIN already holds `ROLE_ADMIN`.
4. **SQL Discrepancies with Canonical DDL**: Bootstrap and transfer SQL scripts referenced non-existent columns (`id`, `created_at`, `updated_at` on `user_platform_roles`, and `target_user_id` on `security_audit_events`).
5. **Lossy Session Revocation**: Relying on ephemeral Redis Pub/Sub for session eviction created a severe vulnerability: a temporary network disruption could drop the eviction message, allowing a demoted former `DEV_ADMIN` to continue invoking privileged developer APIs using an old session.

Revision 3.5 Step 1A establishes a complete, DDL-synchronized database ownership integrity model.

---

## 2. Database Invariant Architecture

To provide an airtight ownership guarantee, OpenAutomate combines PostgreSQL relational constraints with transaction-level lifecycle invariants:

```mermaid
erDiagram
    platform_bootstrap_state ||--|| users : "anchors_owner"
    users ||--o{ user_platform_roles : "assigned"
    users ||--o{ dev_admin_transfer_history : "audits_transfer"

    platform_bootstrap_state {
        varchar id PK "GLOBAL_PLATFORM_STATE"
        boolean is_bootstrapped "NOT NULL DEFAULT FALSE"
        uuid dev_admin_user_id FK "REFERENCES users(id) ON DELETE RESTRICT"
        varchar bootstrap_token_hash "Salted Hash"
        timestamptz bootstrapped_at
    }

    users {
        uuid id PK
        varchar email UK "Unique Email"
        varchar status "ACTIVE, SUSPENDED, DEACTIVATED"
        bigint session_revocation_epoch "Monotonic Epoch"
    }

    user_platform_roles {
        uuid user_id PK, FK
        varchar role PK "ROLE_DEV_ADMIN, ROLE_ADMIN, ROLE_USER"
        timestamptz assigned_at
    }
```

### 2.1 Database Constraints vs. Operational Guarantees

It is critical to distinguish what PostgreSQL database constraints enforce from what transactional and application rules enforce:

1. **What the Partial Unique Index Guarantees**:
   ```sql
   CREATE UNIQUE INDEX uk_single_active_dev_admin 
   ON user_platform_roles (role) 
   WHERE role = 'ROLE_DEV_ADMIN';
   ```
   - **Enforcement**: Guarantees that across the entire `user_platform_roles` table, **at most one** row can exist where `role = 'ROLE_DEV_ADMIN'`. Concurrent transactions attempting to insert or update a second `ROLE_DEV_ADMIN` will immediately collide on this index tuple and abort with PostgreSQL error `23505: unique_violation`.
   - **Limitation**: The index filters **only** on `role = 'ROLE_DEV_ADMIN'`. It does **not** evaluate `users.status = 'ACTIVE'` (PostgreSQL index predicates cannot evaluate join conditions against referenced tables). Nor does it prevent the row from being deleted, leaving zero owners.
2. **How User Account Status Is Validated**:
   - The transfer and bootstrap transactions explicitly assert that the designated owner account has `users.status = 'ACTIVE'`.
   - In `UserService` and `UserPlatformRoleService`, any request to suspend (`SUSPENDED`) or deactivate (`DEACTIVATED`) a user whose ID equals `platform_bootstrap_state.dev_admin_user_id` is **strictly rejected** with `403 Forbidden: CANNOT_DEACTIVATE_CURRENT_DEV_ADMIN`. The DEV_ADMIN role must be transferred to another active user before deactivation is permitted.
3. **How Bootstrap Owner Pointer Consistency Is Maintained**:
   - `platform_bootstrap_state.dev_admin_user_id` references `users(id) ON DELETE RESTRICT`. A database administrator or cascading operation cannot delete the user account while it remains designated as the platform owner.
   - The ownership transfer transaction updates both `user_platform_roles` and `platform_bootstrap_state.dev_admin_user_id` atomically in the same database transaction.
4. **How Exactly-One Operational Ownership Is Maintained**:
   - Platform startup verifies that `platform_bootstrap_state.is_bootstrapped = TRUE` implies a non-null `dev_admin_user_id` whose account in `users` is `ACTIVE` and whose entry in `user_platform_roles` is `ROLE_DEV_ADMIN`. If any invariant is violated, Control Plane refuses to start and alerts the operator.
5. **Emergency Recovery Procedure**:
   - If the sole DEV_ADMIN is incapacitated (e.g. lost credentials, departure), an authorized infrastructure operator executes the emergency CLI recovery tool: `openautomate-admin emergency-dev-admin-recovery --target-user=<email>`.
   - This executes the exact same transfer transaction with `transfer_type = 'EMERGENCY_CLI_RECOVERY'`, re-pointing the ownership anchor to the specified active user and logging the emergency transfer in `dev_admin_transfer_history` and `security_audit_events`.

---

## 3. Mandatory First-User Bootstrap Workflow

### 3.1 Initial Deployment Lifecycle
When OpenAutomate starts on a clean PostgreSQL 18 database:
1. `platform_bootstrap_state` contains exactly one row with `is_bootstrapped = FALSE` and `dev_admin_user_id = NULL`.
2. The platform generates a cryptographically secure 256-bit token (`OPENAUTOMATE_BOOTSTRAP_TOKEN` or writes to root-protected `/data/open-automate/secrets/bootstrap.token`). Its salted BCrypt hash is stored in `platform_bootstrap_state.bootstrap_token_hash`.
3. While `is_bootstrapped == FALSE`, all operational APIs (test suites, executions, workspaces) reject traffic with `503 Service Unavailable (PLATFORM_NOT_INITIALIZED)`. Only the bootstrap endpoint is accessible.

### 3.2 Atomic First-Registration Transaction (Canonical DDL Aligned)
The first user completes registration via `POST /api/v1/auth/bootstrap-dev-admin`:

```sql
BEGIN;

-- Step 1: Acquire exclusive mutex lock on singleton bootstrap state row
SELECT * FROM platform_bootstrap_state 
WHERE id = 'GLOBAL_PLATFORM_STATE' 
FOR UPDATE;

-- Step 2: Validate is_bootstrapped == FALSE; verify bootstrap token in constant time
-- If is_bootstrapped is already TRUE, roll back and return 410 Gone

-- Step 3: Insert user into users table matching canonical schema
INSERT INTO users (
    id, email, full_name, password_hash, status, session_revocation_epoch,
    failed_login_attempts, must_change_password, created_at, updated_at
) VALUES (
    :userId, :email, :fullName, :passwordHash, 'ACTIVE', 1,
    0, FALSE, clock_timestamp(), clock_timestamp()
);

-- Step 4: Assign BOTH DEV_ADMIN and base USER roles
-- Notice: Matches canonical DDL PRIMARY KEY (user_id, role) with assigned_at; no surrogate id column
INSERT INTO user_platform_roles (user_id, role, assigned_at)
VALUES 
    (:userId, 'ROLE_DEV_ADMIN', clock_timestamp()),
    (:userId, 'ROLE_USER', clock_timestamp());

-- Step 5: Commit ownership anchor and permanently close bootstrap
UPDATE platform_bootstrap_state 
SET is_bootstrapped = TRUE,
    dev_admin_user_id = :userId,
    bootstrap_token_hash = NULL,
    bootstrapped_at = clock_timestamp(),
    client_ip = :clientIp,
    user_agent = :userAgent
WHERE id = 'GLOBAL_PLATFORM_STATE';

-- Step 6: Record immutable audit log matching canonical DDL (actor_username, target_resource, target_id)
INSERT INTO security_audit_events (
    event_type, actor_user_id, actor_username, target_resource, target_id,
    client_ip, user_agent, description, created_at
) VALUES (
    'DEV_ADMIN_INITIAL_BOOTSTRAP', :userId, :email, 'platform_bootstrap_state', 'GLOBAL_PLATFORM_STATE',
    :clientIp, :userAgent, 'Initial platform owner registered successfully via bootstrap token', clock_timestamp()
);

COMMIT;
```

#### Concurrency Race Analysis:
- User A acquires `FOR UPDATE` lock on `platform_bootstrap_state`.
- User B blocks waiting for the row lock.
- User A commits, setting `is_bootstrapped = TRUE`.
- User B unblocks, reads `is_bootstrapped == TRUE`, and is immediately rejected with `410 Gone (PLATFORM_ALREADY_BOOTSTRAPPED)`.
- Concurrent registrations can never result in multiple `DEV_ADMIN` accounts.

---

## 4. Atomic Ownership Transfer with Role Preservation

### 4.1 Complete 5-Case Role-Transfer Matrix

When ownership is transferred from the current `DEV_ADMIN` to a target user, the transaction must handle all combinations of existing roles without violating the `(user_id, role)` composite primary key, without violating the `uk_single_active_dev_admin` partial unique index, and without destroying unrelated roles (such as `ROLE_USER`) or project memberships (`project_memberships`):

| Case # | Former DEV_ADMIN Initial Roles | Target User Initial Roles | Transition Action Taken | Resulting Former Roles | Resulting Target Roles |
| :---: | :--- | :--- | :--- | :--- | :--- |
| **Case 1** | `ROLE_DEV_ADMIN` only | `ROLE_USER` only | Former: update `ROLE_DEV_ADMIN -> ROLE_ADMIN`.<br/>Target: insert `ROLE_DEV_ADMIN`. | `ROLE_ADMIN` | `ROLE_DEV_ADMIN`, `ROLE_USER` |
| **Case 2** | `ROLE_DEV_ADMIN`, `ROLE_ADMIN` | `ROLE_USER` only | Former: delete `ROLE_DEV_ADMIN` (retains `ROLE_ADMIN`).<br/>Target: insert `ROLE_DEV_ADMIN`. | `ROLE_ADMIN` | `ROLE_DEV_ADMIN`, `ROLE_USER` |
| **Case 3** | `ROLE_DEV_ADMIN` only | `ROLE_ADMIN` only | Former: update `ROLE_DEV_ADMIN -> ROLE_ADMIN`.<br/>Target: update `ROLE_ADMIN -> ROLE_DEV_ADMIN`. | `ROLE_ADMIN` | `ROLE_DEV_ADMIN` |
| **Case 4** | `ROLE_DEV_ADMIN`, `ROLE_ADMIN` | `ROLE_ADMIN`, `ROLE_USER` | Former: delete `ROLE_DEV_ADMIN` (retains `ROLE_ADMIN`).<br/>Target: update `ROLE_ADMIN -> ROLE_DEV_ADMIN`. | `ROLE_ADMIN` | `ROLE_DEV_ADMIN`, `ROLE_USER` |
| **Case 5** | `ROLE_DEV_ADMIN` only | `ROLE_ADMIN`, `ROLE_USER` | Former: update `ROLE_DEV_ADMIN -> ROLE_ADMIN`.<br/>Target: update `ROLE_ADMIN -> ROLE_DEV_ADMIN`. | `ROLE_ADMIN` | `ROLE_DEV_ADMIN`, `ROLE_USER` |

### 4.2 Authoritative Transfer Transaction

```sql
BEGIN;

-- Step 1: Acquire exclusive row locks on users in deterministic ascending order (Order Position 1)
-- Eliminates reciprocal transfer deadlocks between concurrent requests
SELECT id, email, status, session_revocation_epoch
FROM users 
WHERE id IN (:formerUserId, :targetUserId) 
ORDER BY id ASC 
FOR UPDATE;

-- Step 2: Lock current role mappings for both users
SELECT user_id, role 
FROM user_platform_roles 
WHERE user_id IN (:formerUserId, :targetUserId) 
FOR UPDATE;

-- Step 3: Validate preconditions in application logic:
-- - :formerUserId holds ROLE_DEV_ADMIN
-- - :targetUserId status == 'ACTIVE'
-- - :formerUserId != :targetUserId

-- Step 4: Demote or relieve former owner of ROLE_DEV_ADMIN FIRST
-- (Must happen before elevating target user to respect uk_single_active_dev_admin index)
-- If former owner already holds ROLE_ADMIN, delete ROLE_DEV_ADMIN to avoid PK collision on (user_id, role)
-- Otherwise, update ROLE_DEV_ADMIN to ROLE_ADMIN
IF former_already_has_admin THEN
    DELETE FROM user_platform_roles 
    WHERE user_id = :formerUserId AND role = 'ROLE_DEV_ADMIN';
ELSE
    UPDATE user_platform_roles 
    SET role = 'ROLE_ADMIN', assigned_at = clock_timestamp() 
    WHERE user_id = :formerUserId AND role = 'ROLE_DEV_ADMIN';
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

-- Step 6: Update singleton bootstrap anchor to target user
UPDATE platform_bootstrap_state 
SET dev_admin_user_id = :targetUserId 
WHERE id = 'GLOBAL_PLATFORM_STATE';

-- Step 7: Increment session revocation epochs for BOTH users
-- Guarantees immediate session invalidation across all nodes
UPDATE users 
SET session_revocation_epoch = session_revocation_epoch + 1, 
    updated_at = clock_timestamp() 
WHERE id IN (:formerUserId, :targetUserId);

-- Step 8: Record immutable transfer history
INSERT INTO dev_admin_transfer_history (
    prior_dev_admin_id, new_dev_admin_id, initiated_by, transfer_type, reason, client_ip, created_at
) VALUES (
    :formerUserId, :targetUserId, :formerUserId, 'USER_INITIATED', :reason, :clientIp, clock_timestamp()
);

-- Step 9: Record immutable security audit event matching canonical DDL
INSERT INTO security_audit_events (
    event_type, actor_user_id, actor_username, target_resource, target_id,
    client_ip, user_agent, description, created_at
) VALUES (
    'DEV_ADMIN_OWNERSHIP_TRANSFERRED', :formerUserId, :formerUserEmail, 'users', :targetUserId::text,
    :clientIp, :userAgent, :reason, clock_timestamp()
);

COMMIT;
```

---

## 5. Durable PostgreSQL Session Revocation Epochs

To guarantee multi-node session invalidation even under complete Redis network isolation:
1. Every user in `users` has `session_revocation_epoch BIGINT NOT NULL DEFAULT 1`.
2. When a user authenticates, their session captures `authenticated_epoch = user.session_revocation_epoch`.
3. During ownership transfer, role modification, or account suspension:
   ```sql
   UPDATE users SET session_revocation_epoch = session_revocation_epoch + 1 WHERE id = :userId;
   ```
4. On every incoming request, `AccountStatusFilter` reads the user's current epoch from Redis (sub-millisecond O(1) cache lookup) with immediate fallback to PostgreSQL if the cache key is missing.
5. If `session.authenticated_epoch < user.current_epoch`, the request is **rejected with 401 Unauthorized** and the session is destroyed.
6. A demoted former `DEV_ADMIN` cannot make even a single privileged API call following ownership transfer.
