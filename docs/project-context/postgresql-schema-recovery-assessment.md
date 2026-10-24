# OpenAutomate — PostgreSQL Schema Recovery Assessment

**Document Identifier**: `OA-REP-POSTGRES-SCHEMA-RECOVERY-001`  
**Date**: October 25, 2026  
**Assessment Target**: PostgreSQL 18 Local Database Instance, Flyway Migrations V1–V7, and Application Persistence Configuration  
**Status**: Read-Only Diagnostic Assessment (No schema mutations, role alterations, or Git modifications executed)

---

## 1. Executive Summary

This assessment was conducted in response to a reported incident where the PostgreSQL role `postgres` was believed to have been deleted and OpenAutomate application tables were missing.

### Key Diagnostic Findings:
1. **Role `postgres` Currently Exists**: Empirical querying of `pg_roles` confirms that role `postgres` is present, configured with `rolsuper = true` and `rolcanlogin = true`, and password authentication succeeds against `localhost:5432`.
2. **Root Cause of Missing Tables**: The target databases **`openautomate`** and **`openautomate_test` do not exist** in the running PostgreSQL cluster. The cluster currently contains only the default template and maintenance databases (`postgres`, `template0`, `template1`).
3. **Cluster History Evidence**: Inspection of `/usr/local/var/log/postgresql@18.log` reveals that the PostgreSQL 18.3 cluster was booted at 00:25:12 IST after having been shut down since May 12, 2026. Initially, connections failed because the Homebrew `initdb` default cluster only had the OS user role (`shivam`). Role `postgres` was recreated between 00:36 and 00:40 IST. However, the application databases (`openautomate` and `openautomate_test`) were never initialized or restored in this cluster.
4. **Migration Availability**: All 7 Flyway migration files (`V1` through `V7`) are present in the repository, intact, and sequentially ordered.
5. **Clean Recovery Path**: Because the database does not exist, creating an empty `openautomate` database owned by `postgres` and running standard Flyway migrations (`V1`–`V7`) provides an atomic, clean-room recovery of all tables, indexes, triggers, constraints, and migration history without data corruption or schema collisions.

---

## 2. Observed Database and Role State

### 2.1 Running PostgreSQL Process
Inspection of active system processes (`ps aux | grep postgres`) confirms a single local PostgreSQL 18 instance running via Homebrew:
- **Binary**: `/usr/local/opt/postgresql@18/bin/postgres`
- **Data Directory**: `/usr/local/var/postgresql@18`
- **Port**: `5432`
- **Host**: `localhost` (`127.0.0.1` and `::1`)
- **Version**: PostgreSQL 18.3 (Homebrew, x86_64-apple-darwin23.6.0)

### 2.2 Role Inventory (`pg_roles`)
Querying `SELECT rolname, rolsuper, rolinherit, rolcreaterole, rolcreatedb, rolcanlogin FROM pg_roles;` returned 18 roles:
- `shivam`: Superuser, cluster owner (`rolsuper = t`, `rolcanlogin = t`, `rolcreatedb = t`).
- `postgres`: Superuser (`rolsuper = t`, `rolcanlogin = t`, `rolinherit = t`).
- Internal system roles: `pg_database_owner`, `pg_read_all_data`, `pg_monitor`, etc.

**Connectivity Test**: An empirical read-only connection test using credentials matching application properties:
```bash
PGPASSWORD=*** psql -U postgres -h localhost -p 5432 -d postgres -c "SELECT 1 AS connection_test;"
```
exited with code `0`, confirming that the `postgres` role is operational and authenticates successfully.

### 2.3 Database Inventory (`pg_database`)
Querying `SELECT datname, datdba::regrole AS owner, encoding, datistemplate FROM pg_database;` revealed only 3 databases:
1. `postgres` (Owner: `shivam`, standard default maintenance database)
2. `template1` (Owner: `shivam`, default template)
3. `template0` (Owner: `shivam`, pristine system template)

**Critical Finding**: 
- Database `openautomate`: **DOES NOT EXIST**. Connection attempt returned: `psql: error: connection to server at "localhost" (::1), port 5432 failed: FATAL: database "openautomate" does not exist`.
- Database `openautomate_test`: **DOES NOT EXIST**.

### 2.4 Existing Database Objects in Cluster
Inspection of tables across all existing databases (`postgres`, `template1`):
- `SELECT table_schema, table_name FROM information_schema.tables WHERE table_schema NOT IN ('information_schema', 'pg_catalog');` returned **0 rows** in all databases.
- `flyway_schema_history` table does not exist anywhere in the cluster.

---

## 3. Application Datasource & Flyway Configuration

### 3.1 Primary Configuration ([`backend/src/main/resources/application.properties`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/application.properties#L17-L32))
- **JDBC URL**: `${SPRING_DATASOURCE_URL:jdbc:postgresql://localhost:5432/openautomate}`
- **Username**: `${SPRING_DATASOURCE_USERNAME:postgres}`
- **Password**: `${SPRING_DATASOURCE_PASSWORD:postgres}`
- **Driver Class**: `org.postgresql.Driver`
- **Flyway Enabled**: `spring.flyway.enabled=true`
- **Flyway Locations**: `spring.flyway.locations=classpath:db/migration`
- **Flyway Baseline-on-Migrate**: `spring.flyway.baseline-on-migrate=true`
- **Hibernate DDL Setting**: `spring.jpa.hibernate.ddl-auto=validate` (Hibernate is forbidden from altering or creating schema objects; missing tables cause application boot failure).

### 3.2 Test Configuration ([`backend/src/test/resources/application-test.properties`](file:///Users/shivam/Desktop/open-automate/backend/src/test/resources/application-test.properties#L11-L23))
- **JDBC URL**: `${SPRING_DATASOURCE_URL:jdbc:postgresql://localhost:5432/openautomate_test}`
- **Username**: `${SPRING_DATASOURCE_USERNAME:postgres}`
- **Password**: `${SPRING_DATASOURCE_PASSWORD:postgres}`
- **Driver Class**: `org.postgresql.Driver`
- **Flyway Enabled**: `spring.flyway.enabled=true`
- **Flyway Locations**: `spring.flyway.locations=classpath:db/migration`
- **Flyway Baseline-on-Migrate**: `spring.flyway.baseline-on-migrate=true`
- **Hibernate DDL Setting**: `spring.jpa.hibernate.ddl-auto=validate`

### 3.3 Active Environment Overrides
Inspection of environment variables (`env | grep -E 'SPRING_|PG|POSTGRES|OPENAUTOMATE'`) confirmed that no shell or CI environment variables are currently overriding the datasource properties. The default application properties are active.

---

## 4. Migration Files Found & Expected Schema Coverage

All Flyway migration scripts are located under [`backend/src/main/resources/db/migration/`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/). All files are present, structurally intact, and follow strict sequential version ordering:

| File | Size | Version / Stage | Key Schema Objects Expected |
| :--- | :---: | :--- | :--- |
| [`V1__baseline_openautomate_schema.sql`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V1__baseline_openautomate_schema.sql) | 8,632 B | V1 / Stage 8E Baseline | **12 Core Tables**: `users`, `user_platform_roles`, `projects`, `project_memberships`, `project_git_credentials`, `executions`, `step_execution_results`, `step_locator_attempts`, `suite_executions`, `suite_test_case_executions`, `execution_artifacts`, `security_audit_events`.<br/>Primary keys, foreign keys, unique indexes (`idx_users_email_lower`, `idx_projects_name`, `idx_projects_path`, `uq_project_user_membership`). |
| [`V2__service_accounts_and_api_tokens.sql`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V2__service_accounts_and_api_tokens.sql) | 10,434 B | V2 / Stage 8E12 | **Pre-migration validation DO block**.<br/>**2 New Tables**: `service_accounts`, `api_tokens`.<br/>**Column Alteration**: `security_audit_events.service_account_id`.<br/>**Partial Unique Index**: `uq_project_single_owner` on `project_memberships(project_id) WHERE role = 'OWNER'`.<br/>**Composite Foreign Key**: `fk_projects_owner_membership` on `projects(id, owner_id) REFERENCES project_memberships(project_id, user_id) DEFERRABLE INITIALLY DEFERRED`.<br/>**Functions & Deferred Triggers**: `fn_verify_project_owner_integrity`, `fn_verify_membership_owner_integrity`, `fn_verify_user_owner_status_integrity`, and triggers `trg_verify_project_owner_integrity`, `trg_verify_membership_owner_integrity`, `trg_verify_user_owner_status_integrity`. |
| [`V3__stage_9a_cancellation_and_lifecycle.sql`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V3__stage_9a_cancellation_and_lifecycle.sql) | 1,488 B | V3 / Stage 9A | **Table Alterations**: Adds `cancellation_requested_at`, `cancelled_by_user_id`, `cancellation_reason`, `cleanup_status` to `executions` and `suite_executions`.<br/>Indexes: `idx_executions_cancellation`, `idx_suite_executions_cancellation`. |
| [`V4__stage_9b_parallel_execution.sql`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V4__stage_9b_parallel_execution.sql) | 511 B | V4 / Stage 9B | **Table Alterations**: Adds `parallel_workers` (1..8) and check constraint `chk_suite_executions_parallel_workers` to `suite_executions`. |
| [`V5__stage_9c_heartbeats_and_lease_recovery.sql`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V5__stage_9c_heartbeats_and_lease_recovery.sql) | 1,446 B | V5 / Stage 9C | **Table Alterations**: Adds `claimed_by_worker`, `claim_expires_at`, `claim_generation`, `last_heartbeat_at` to `executions`. Adds `claim_generation` to `step_execution_results` and `execution_artifacts`.<br/>Indexes: `idx_executions_lease`, `idx_executions_claim_gen`, `idx_step_results_fencing`, `idx_artifacts_execution_fencing`. |
| [`V6__stage_9d_data_driven_execution.sql`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V6__stage_9d_data_driven_execution.sql) | 1,790 B | V6 / Stage 9D | **Table Alterations**: Adds iteration tracking (`data_iteration_index`, `total_iterations`, `iteration_data_summary`, `dataset_path`, `dataset_sha256`) across `executions`, `step_execution_results`, `suite_executions`, and `suite_test_case_executions`.<br/>Indexes: `idx_executions_data_iteration`, `idx_step_results_iteration`, `idx_suite_tc_exec_iteration`. |
| [`V7__stage_9e_persistent_suite_scheduling.sql`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V7__stage_9e_persistent_suite_scheduling.sql) | 2,380 B | V7 / Stage 9E | **1 New Table**: `suite_schedules` (cron expression, timezone, misfire policy, trigger lock, author FK).<br/>**Table Alterations**: Adds `schedule_id` and `trigger_idempotency_key UNIQUE` to `suite_executions`.<br/>Indexes & Constraints: `idx_schedules_enabled_next`, `chk_schedule_workers`, `chk_schedule_misfire`. |

---

## 5. Current Migration-History State

Because the `openautomate` and `openautomate_test` databases do not exist, there is **no current `flyway_schema_history` table** to inspect.

In an empty database, Flyway's `baseline-on-migrate=true` and standard migration resolution will:
1. Create the `flyway_schema_history` table.
2. Execute migrations `V1` through `V7` in strict numerical sequence.
3. Record 7 execution rows in `flyway_schema_history` with corresponding checksums.

---

## 6. Diagnosis: Likely Cause vs. Hypotheses

### Verified Empirical Facts:
1. **PostgreSQL Service Fresh Start**: Log file `/usr/local/var/log/postgresql@18.log` documents that the PostgreSQL 18 service was started at `2026-10-25 00:25:12 IST` after having been completely offline since `2026-05-12 14:52:31 IST`.
2. **Initial Missing Role**: From `00:25:32` until `00:36:49 IST`, the database logged continuous `FATAL: role "postgres" does not exist` errors when connection attempts were made. This is standard behavior for Homebrew PostgreSQL installations on macOS, which initialize the cluster (`initdb`) with the current operating system user (`shivam`) and do not create a `postgres` role by default.
3. **Role Remediation**: Role `postgres` was created as a superuser between `00:36` and `00:40 IST`. It currently exists and can connect.
4. **Missing Database**: Neither `openautomate` nor `openautomate_test` exists in this cluster.
5. **No Tables Exist**: The default `postgres` database has 0 application tables and no Flyway schema history.

### Inferred Scenario:
The local PostgreSQL 18 cluster is a clean or freshly activated Homebrew installation. When the user attempted to launch the backend or connect via tools, the connections initially failed because Homebrew had not provisioned the default `postgres` role. While the role was subsequently created, the application database `openautomate` specified in [`application.properties`](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/application.properties#L18) was never created. Because Hibernate is configured with `ddl-auto=validate`, Spring Boot will immediately abort on startup if the database does not exist or if tables are missing.

---

## 7. Recommended Recovery Procedure

Because there is zero existing or corrupt data to preserve in the missing database, the cleanest, safest, and most deterministic recovery path is:

1. **Verify Prerequisites**: Confirm that PostgreSQL is running on port 5432 and role `postgres` is available.
2. **Create Empty Databases**: Create empty `openautomate` and `openautomate_test` databases owned by `postgres`.
3. **Execute Clean Flyway Migration**: Run `V1` through `V7` via Flyway. Flyway will execute all 7 migrations sequentially, creating all 15 tables, 3 triggers, composite foreign keys, partial indexes, and checksum records in `flyway_schema_history`.
4. **Verify First-Admin Bootstrap**: When Spring Boot starts against the freshly migrated database, [`AdminBootstrapService`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/admin/AdminBootstrapService.java) will safely detect 0 users and generate the initial administrator account and break-glass temporary credentials.

---

## 8. Exact Commands for Recovery (Next Phase)

> [!IMPORTANT]
> **DO NOT RUN THESE COMMANDS DURING THIS ASSESSMENT PHASE.**  
> These commands are prepared for the user to authorize and execute in the subsequent recovery phase.

### Step 1: Create the Empty Databases (Prerequisite)
Using the administrative `postgres` role via `psql` or `createdb`:

```bash
# Create the primary application development database
createdb -h localhost -p 5432 -U postgres -O postgres openautomate

# Create the automated test database
createdb -h localhost -p 5432 -U postgres -O postgres openautomate_test
```

*Expected Result*: PostgreSQL creates both empty databases with UTF-8 encoding, owned by `postgres`.

### Step 2: Verify Empty Databases
```bash
psql -h localhost -p 5432 -U postgres -c "\l openautomate*"
```

*Expected Result*:
```text
                                  List of databases
      Name       |  Owner   | Encoding | Locale Provider | Collate | Ctype | Access privileges 
-----------------+----------+----------+-----------------+---------+-------+-------------------
 openautomate     | postgres | UTF8     | libc            | ...     | ...   | 
 openautomate_test| postgres | UTF8     | libc            | ...     | ...   | 
```

### Step 3: Apply Migrations V1–V7 via Flyway
From the `backend/` directory:

```bash
cd backend
mvn flyway:migrate -Dflyway.url=jdbc:postgresql://localhost:5432/openautomate -Dflyway.user=postgres -Dflyway.password=postgres
```

*Expected Result*:
```text
[INFO] Successfully applied 7 migrations to schema "public", now at version v7 (execution time: 00:00.xxx)
```

Alternatively, running the backend service or test suite will automatically trigger Flyway migration because `spring.flyway.enabled=true`.

### Step 4: Verify Schema Objects and Migration History
```bash
# Verify Flyway migration history records
psql -h localhost -p 5432 -U postgres -d openautomate -c "SELECT installed_rank, version, description, type, script, success FROM flyway_schema_history ORDER BY installed_rank;"

# Verify all 15 application tables exist
psql -h localhost -p 5432 -U postgres -d openautomate -c "\dt"
```

*Expected Result*:
- `flyway_schema_history` displays 7 rows (`V1` to `V7`), all with `success = true`.
- `\dt` lists 15 tables (`api_tokens`, `execution_artifacts`, `executions`, `project_git_credentials`, `project_memberships`, `projects`, `security_audit_events`, `service_accounts`, `step_execution_results`, `step_locator_attempts`, `suite_executions`, `suite_schedules`, `suite_test_case_executions`, `user_platform_roles`, `users`).

---

## 9. Risks and Unresolved Questions

1. **Previous Data Recovery**: As stipulated in the task instructions, no attempt was made to recover historical user or execution records, as the PostgreSQL cluster data directory has no prior records of `openautomate`. If historical execution data existed on a different machine, container, or PostgreSQL cluster, it would require restoring from a pg_dump backup file.
2. **Test Database Parity**: Both `openautomate` and `openautomate_test` must be created so that subsequent backend builds (`mvn test`) do not fail with `database "openautomate_test" does not exist`.
3. **Stage 9 Uncommitted Migrations**: Flyway migrations `V3` through `V7` are currently untracked in Git. Migrating against them is safe, but they should eventually be committed as part of Stage 9 closeout.

---

## 10. Confirmation of Safety & Non-Destructive State

- **Database State**: Zero database drop, create, or alter statements were executed.
- **PostgreSQL Roles**: No roles were created, altered, or dropped.
- **Flyway Files**: All files `V1` through `V7` remain unaltered in `backend/src/main/resources/db/migration/`.
- **Git State**: No `git commit`, `git push`, `git reset`, `git clean`, or staging operations were performed.
- **Working Tree Integrity**: All 56 modified files and 50 untracked files representing Stage 9A–9F implementation remain completely intact.

---
*Assessment concluded. Standing by for user authorization to proceed with recovery.*
