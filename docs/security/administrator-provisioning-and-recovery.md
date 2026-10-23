# OpenAutomate — Administrator Provisioning & Operator Recovery Guide (Stage 8E3)

## 1. Overview and Invariants

OpenAutomate Stage 8E3 establishes the core persistence foundation for user identity, role-based access control (RBAC), and platform administration.

Key Security Invariants:
1. **Zero Hardcoded Credentials**: No default or fallback passwords exist in code, configuration files, or database migrations.
2. **First-Administrator Bootstrap**: On application startup, `AdminBootstrapService` evaluates `userRepository.count()`. If and only if zero users exist in the platform, it provisions the initial administrator account.
3. **Cryptographically Secure Temporary Password**: When no explicit password is provided via environment variables, the system generates a 16-character URL-safe random password using `java.security.SecureRandom`.
4. **Enforced Password Change**: Any account created with a generated temporary password is marked with `must_change_password = true`, requiring a password change immediately upon first login.
5. **Single Console Output**: The temporary password is printed exactly once to the standard console output during application initialization and is never persisted to application log files or database records.
6. **No Silent Re-Bootstrap**: If any user exists, bootstrap is permanently disabled. Privileges cannot be silently escalated or overwritten.
7. **Concurrency Safety**: Synchronized application-level execution combined with a database-level unique constraint (`uq_users_email_lower` on `LOWER(email)`) guarantees single-admin creation even under multi-node or multi-threaded concurrent application boot.
8. **Mandatory Project Ownership**: Every project in PostgreSQL requires an authoritative `owner_id UUID NOT NULL REFERENCES users(id)` and a corresponding `OWNER` role entry in `project_memberships`. Projects can never be orphaned.

---

## 2. Initial Administrator Provisioning Configuration

Platform operators can configure initial credentials via environment variables or Spring configuration properties:

| Environment Variable | Property Key | Default / Fallback | Description |
| :--- | :--- | :--- | :--- |
| `OPENAUTOMATE_INITIAL_ADMIN_EMAIL` | `openautomate.initial-admin.email` | `admin@openautomate.local` | Email address of the first administrator account. |
| `OPENAUTOMATE_INITIAL_ADMIN_PASSWORD` | `openautomate.initial-admin.password` | *Generated* | Initial password. If unset or blank, a cryptographically secure 16-character temporary password is generated. |

### Startup Output Example (Generated Password)

```text
================================================================================
  [OPENAUTOMATE] INITIAL ADMINISTRATOR ACCOUNT PROVISIONED
  Email:               admin@openautomate.local
  Temporary Password:  DCT3TtApnCDB6sxI
  Action Required:     Password change is REQUIRED upon first login.
================================================================================
```

---

## 3. Secure Administrator Recovery Procedure (Break-Glass)

If platform administrators lose their credentials or lockout occurs, operators with direct administrative access to the PostgreSQL database host can safely recover or reset access using the following break-glass procedures.

### Option A: Reset an Existing Administrator's Password

To reset an existing administrator's password, generate a BCrypt hash (cost factor 12) and update the user record directly in PostgreSQL:

1. Generate a BCrypt hash (cost 12) using `htpasswd`, Python, or OpenSSL:
   ```bash
   python3 -c "import bcrypt; print(bcrypt.hashpw(b'NewSecureAdminPass123!', bcrypt.gensalt(12)).decode())"
   ```
   *Example output: `$2b$12$K1d0/JvWvH8HjGjO2pYlE.kI7sV9T0yK3qJ9s7kM3a7dZ7nQ2r8hG`*

2. Connect to the PostgreSQL database with administrative credentials:
   ```bash
   psql -U postgres -d openautomate
   ```

3. Update the password hash, force password change, and record the administrative intervention in the security audit log:
   ```sql
   BEGIN;

   -- Update password hash and enforce change on login
   UPDATE users
   SET password_hash = '$2b$12$K1d0/JvWvH8HjGjO2pYlE.kI7sV9T0yK3qJ9s7kM3a7dZ7nQ2r8hG',
       must_change_password = TRUE,
       status = 'ACTIVE',
       updated_at = NOW()
   WHERE email = 'admin@openautomate.local';

   -- Log the break-glass event
   INSERT INTO security_audit_events (event_type, user_email, details)
   VALUES (
       'ADMIN_PASSWORD_RESET_BREAK_GLASS',
       'admin@openautomate.local',
       '{"reason": "Operator break-glass credential reset", "initiated_by": "database_admin"}'::jsonb
   );

   COMMIT;
   ```

### Option B: Promote an Existing User to Administrator

If an active user account exists that needs platform administrative privileges:

```sql
BEGIN;

INSERT INTO user_platform_roles (user_id, role)
SELECT id, 'ROLE_ADMIN'
FROM users
WHERE email = 'user@example.com'
ON CONFLICT (user_id, role) DO NOTHING;

INSERT INTO security_audit_events (event_type, user_email, details)
VALUES (
    'ADMIN_ROLE_GRANT_BREAK_GLASS',
    'user@example.com',
    '{"reason": "Operator granted ROLE_ADMIN via database direct access"}'::jsonb
);

COMMIT;
```

### Option C: Complete Disaster Recovery (Empty Database)

If the entire database has been cleared or reset:
1. Ensure the PostgreSQL schema is managed by Flyway (`V1__baseline_openautomate_schema.sql`).
2. Start the OpenAutomate backend application with:
   ```bash
   OPENAUTOMATE_INITIAL_ADMIN_EMAIL=admin@company.com \
   OPENAUTOMATE_INITIAL_ADMIN_PASSWORD=MyStrongInitialPassword123! \
   mvn spring-boot:run
   ```
3. `AdminBootstrapService` will detect `userRepository.count() == 0`, provision `admin@company.com` with `ROLE_ADMIN` and `ROLE_USER`, and log completion without printing the explicit password.

---

## 4. Mandatory Project Ownership Invariant

In OpenAutomate, projects cannot exist in an unowned state:
- Table `projects` defines `owner_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT`.
- Table `project_memberships` defines `(project_id, user_id, role) UNIQUE (project_id, user_id)` with `role = 'OWNER'`.
- Deleting an owner user while projects reference them is blocked by PostgreSQL foreign key constraints to prevent orphaned project resources.
- Project ownership transfer (Stage 8E5) requires assigning a new owner before removing the existing owner.

---

## 5. In-App User Provisioning & Lifecycle Administration (Stage 8E10)

Following initial bootstrap, platform administrators (`ROLE_ADMIN`) manage platform users directly through the web application or REST APIs without requiring direct database access.

### 5.1 Platform Administration REST Endpoints

All endpoints are rooted at `/api/v1/admin/users` and protected by `@PreAuthorize("hasRole('ROLE_ADMIN')")`:

| Method | Endpoint | Description | Constraints & Safeguards |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/admin/users` | Provision new platform user | Random 16-char temporary password, `mustChangePassword=true`, duplicate email check (409). Returned once. |
| `GET` | `/api/v1/admin/users` | Directory of platform users | Search (`query`), filter (`status`), pagination (`page`, `size`). Includes project counts. |
| `GET` | `/api/v1/admin/users/{id}` | Inspect individual user | Returns profile, roles, lockout status, timestamps, owned project count. |
| `PATCH`| `/api/v1/admin/users/{id}/status` | Update account status | `ACTIVE`, `SUSPENDED`, `DEACTIVATED`. Rejects self-deactivation (400), last admin (409), project owners (409). |
| `POST` | `/api/v1/admin/users/{id}/reset-password` | Admin-initiated password reset | Generates 16-char temporary password, sets `mustChangePassword=true`. |
| `POST` | `/api/v1/admin/users/{id}/unlock` | Clear account lockout | Clears failed login counter and lockout expiration timestamp. |

### 5.2 Security Safeguards & Invariants

1. **Separation of Platform and Project Roles**:
   - `ROLE_ADMIN` grants authority over platform operations (user provisioning, lifecycle management, system auditing).
   - `ROLE_ADMIN` does **NOT** grant implicit membership or access to project assets (test cases, object repositories, execution results).
   - Platform administrators access projects only when explicitly granted project membership (`OWNER`, `MAINTAINER`, or `VIEWER`) via `ProjectMembershipService`.
2. **Protection of the Last Active Administrator**:
   - Deactivating, suspending, or revoking `ROLE_ADMIN` from the last active administrator is strictly rejected (HTTP 409 Conflict).
3. **No Self-Deactivation or Self-Suspension**:
   - Platform administrators cannot deactivate or suspend their own account (HTTP 400 Bad Request).
4. **Mandatory Project Ownership Preservation**:
   - Deactivating a user who owns active projects is rejected (HTTP 409 Conflict) with a message instructing that project ownership must be transferred first.
5. **Immediate Session Revocation on Deactivation/Suspension**:
   - The existing `AccountStatusFilter` inspects user status on every incoming request. Deactivated or suspended accounts immediately lose session validity with HTTP 403 Forbidden (structured codes `ACCOUNT_DEACTIVATED` or `ACCOUNT_SUSPENDED`), and the session is invalidated. Requests without credentials or with an expired/missing session return HTTP 401 Unauthorized.
6. **Zero Plaintext Password Leakage**:
   - Temporary credentials are generated with `SecureRandom`, hashed with BCrypt, returned in the immediate response payload only, never logged or stored in audit events, and cleared from frontend React state upon modal dismissal.

---

## 6. Administrative Project Governance & Ownership Override (Stage 8E11)

To prevent governance deadlock when a project owner departs the organization or is placed under disciplinary hold, platform administrators (`ROLE_ADMIN`) possess a centralized project governance registry and explicit ownership reassignment capabilities without requiring direct database mutation or manual SQL scripts.

### 6.1 Administrative Project Governance Endpoints

All governance endpoints are rooted at `/api/v1/admin/projects` and protected by `@PreAuthorize("hasRole('ROLE_ADMIN')")`:

| Method | Endpoint | Description | Constraints & Safeguards |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/admin/projects` | Global project governance registry | Search (`search` across name and owner email), filter (`ownerStatus`: `ALL`, `ACTIVE`, `SUSPENDED`, `DEACTIVATED`), bounded pagination (`page`, `size` bounded to 50, default 15). Returns metadata only without exposing project definitions. |
| `GET` | `/api/v1/admin/projects/{id}` | Inspect project governance detail | Returns project governance summary (ID, name, description, owner details, status, timestamps, member count). Returns 404 if project not found. |
| `GET` | `/api/v1/admin/projects/{id}/members` | Project membership inspection | Lists project members (`membershipId`, `userId`, `email`, `fullName`, `role`, `status`) to identify eligible transfer targets. Excludes test cases, scripts, and repository definitions. |
| `POST` | `/api/v1/admin/projects/{id}/transfer-ownership` | Administrative ownership override | Atomic ownership transfer to an eligible active member. Requires exactly one identifier (`targetUserId` or `targetEmail`) and mandatory `reason` (1–500 characters). |

### 6.2 Security Safeguards & Invariants

1. **Authorization Separation & Zero Content Bypass**:
   - `ROLE_ADMIN` grants authority over project governance and ownership reassignment.
   - Platform administrators do **NOT** inherit implicit access to project content (test cases, object repositories, test suites, execution artifacts, or Git branches). Content access continues to require explicit project membership evaluated via `ProjectSecurityService`.
2. **Pessimistic Concurrency & Atomicity**:
   - Ownership transfers acquire a pessimistic database row lock (`findByIdForUpdate`) on the target project.
   - The transaction verifies that the target member exists, is in `ACTIVE` account status, and is not already the owner.
   - Atomically updates `projects.owner_id`, demotes the former owner to `MAINTAINER`, and promotes the target to `OWNER`.
   - Maintains the absolute invariant of exactly one `OWNER` membership row corresponding to `owner_id`.
3. **Target Validation & Conflict Detection**:
   - Supplying an inactive user as target returns HTTP 400 Bad Request (`TARGET_USER_INACTIVE`).
   - Supplying a non-member as target returns HTTP 400 Bad Request (`TARGET_USER_NOT_MEMBER`).
   - Supplying the existing owner as target returns HTTP 409 Conflict (`TARGET_ALREADY_OWNER`).
   - Providing both `targetUserId` and `targetEmail`, or neither, returns HTTP 400 Bad Request (`INVALID_TARGET_IDENTIFIER`).
   - Omitting or supplying a blank reason returns HTTP 400 Bad Request.
4. **Transactional Audit Consistency**:
   - Override actions record an audit event (`ADMIN_PROJECT_OWNERSHIP_OVERRIDE`) via `SecurityAuditService.recordProjectAuditEventTransactional` using `Propagation.REQUIRED`.
   - The audit event is inserted within the same database transaction as the ownership transfer. If the transfer fails or rolls back, the audit event rolls back atomically, eliminating phantom override records.
5. **Resolution of Deactivation Blocks**:
   - Resolves the Stage 8E10 constraint where users owning projects cannot be deactivated (`PROJECT_OWNER_CANNOT_BE_DEACTIVATED`). Platform administrators can transfer ownership away from departed or suspended users and subsequently deactivate their platform accounts cleanly.

