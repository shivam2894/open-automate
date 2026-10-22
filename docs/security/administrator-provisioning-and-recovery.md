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
