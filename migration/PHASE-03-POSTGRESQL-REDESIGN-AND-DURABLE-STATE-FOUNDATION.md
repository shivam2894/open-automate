# OpenAutomate — Migration Phase 03
## PostgreSQL 18 Redesign, Durable State Foundation & Transactional Integrity

> **Phase**: 03  
> **Status**: AUTHORITATIVE DESIGN SPECIFICATION (REVISION 03I — FINAL AUDIT ACTOR ATTRIBUTION AND DLQ EVIDENCE PROTECTION)  
> **Scope**: Clean-Start Relational Data Architecture, Complete 33-Table Production DDL, Transactional Outbox/Inbox Engines, Atomic Quota Allocation & Release, Zero-Active Reconciler, Canonical Global Lock Order & Domain State Machines  
> **Author**: OpenAutomate Architecture Group  
> **Date**: November 2026  

---

## 1. Executive Summary & Clean-Start Philosophy

Phase 03 establishes PostgreSQL 18 as the sole, durable system of record for OpenAutomate. Operating under clean-start governance, the persistence model completely discards development-era tables, obsolete transitional columns, and legacy migration shims.

Every durable entity—from user identities, RBAC roles, and Git project descriptors to execution records, worker assignments, outbox events, and concurrency reservations—is modeled with strict referential integrity, check constraints, and non-deadlocking transaction boundaries.

### 1.1 Architectural Invariants and Governance Rules

1. **Zero Dual-Write Principle**: Database transactions and external state side-effects (e.g. RabbitMQ dispatches, Redis cache invalidation) are decoupled via the durable Transactional Outbox. State is persisted atomically in PostgreSQL before any external broker interaction.
2. **Canonical Global Lock Hierarchy & Deadlock Handling**: Multi-entity transactions observe a globally defined, ascending lock order, and rows within the same table are locked in ascending primary key order (`ORDER BY id ASC`). While this structure eliminates planned circular waits across known business paths, applications must recognize that implicit database-engine locks (foreign key checks, cascading actions) can still trigger deadlocks under exceptional concurrency. Therefore, applications must handle SQLSTATE `40P01` with bounded exponential backoff retries.
3. **Three-Tier DEV_ADMIN Invariant Enforcement**:
   - **Tier 1 (Serialization BEFORE Triggers)**: Statement-level BEFORE triggers on `user_platform_roles` and `users` lock the singleton `platform_bootstrap_state` anchor (`FOR UPDATE`) prior to row modifications, preventing concurrent ownership races.
   - **Tier 2 (Deferred Constraint Triggers)**: Transaction-end validation via `check_dev_admin_invariants()` verifies that exactly one active DEV_ADMIN exists matching the anchor user ID.
   - **Tier 3 (Privilege Separation & Hardened SECURITY DEFINER)**: Revocation of direct mutation privileges on `platform_bootstrap_state` from the runtime application role `openautomate_app`. Emergency CLI recovery executes through `openautomate_system.emergency_transfer_dev_admin` configured with an immutable, isolated search path (`pg_catalog, pg_temp`), owned by `openautomate_admin`, and granted exclusively to `openautomate_recovery`.
4. **Authoritative Quota Integrity (Sole Authoritative PL/pgSQL Engine)**: Project execution quotas are tracked in `project_concurrency_quotas` and slot reservations in `concurrency_reservations`. Allocations are exclusively governed by `openautomate_system.allocate_concurrency_reservation`, which serializes competing project requests, rechecks existing reservations under lock, and guarantees that quota counters increment if and only if a new active reservation is created. Quota releases are governed by `openautomate_system.release_concurrency_reservation` with exact decrements and zero defensive clamping.
5. **Dual-Counter Capacity Consistency**: Project-level concurrency (`project_concurrency_quotas`) and worker daemon capacity (`execution_workers.active_concurrency`) represent distinct physical limits governed by distinct transaction boundaries. Neither counter acts as an uncoordinated secondary source of truth for the other.
6. **Column-Specific Referential Integrity**: Composite foreign keys with `ON DELETE SET NULL` specify exact target columns (`ON DELETE SET NULL (column_name)`), ensuring that project identity, primary keys, and required execution identifiers are never nulled as a side-effect of deleting child or worker assignment records.
7. **Git-Backed Definition Separation**: Shareable test definitions (test cases, test suites, and object repositories) are versioned in Git-backed project workspaces as declarative YAML files (`<projectId>/tests/<id>.yaml`, `<projectId>/suites/<id>.yaml`, `<projectId>/objects/<id>.yaml`). Relational tables store only execution instances (`suite_executions`, `executions`), worker assignments, and telemetry. Relational row locks do not apply to test definitions.
8. **PostgreSQL 18 Modern Concurrency & Storage Primitives**:
   - Utilizes `pgcrypto` for UUID generation (`gen_random_uuid()`).
   - Leverages enhanced B-tree deduplication and skip scans for multi-column indexes.
   - Employs `FOR UPDATE SKIP LOCKED` for non-blocking queue draining and outbox dispatch.
   - Enforces true wall-clock sequencing via `clock_timestamp()`.
   - Protects multi-tenant isolation via composite foreign keys and composite uniqueness constraints across projects, suites, executions, and assignments.

---

## 2. Canonical Database Object Inventory (33 Relational Tables)

| # | Canonical Table Name | Domain Entity Concept | Primary Key | Key Foreign Keys & Constraints | Subsystem Responsibility | Source Class / Migration Reference |
| :---: | :--- | :--- | :--- | :--- | :--- | :--- |
| **1** | `users` | User Account & Auth Identity | `id UUID` | Unique `email`; `status IN ('ACTIVE', 'SUSPENDED', 'DEACTIVATED')`; `session_revocation_epoch BIGINT NOT NULL DEFAULT 1` | Identity & Authentication | `UserEntity.java` / V1 migration |
| **2** | `user_platform_roles` | Platform-Level RBAC Roles | `(user_id, role)` | FK `users(id)` ON DELETE CASCADE; `role IN ('ROLE_DEV_ADMIN', 'ROLE_ADMIN', 'ROLE_USER')`; Partial Unique Index `uk_single_active_dev_admin` | Platform Authorization | `UserPlatformRoleEntity.java` / V1 migration |
| **3** | `platform_bootstrap_state`| Singleton Deployment Bootstrap Anchor | `id VARCHAR(32)` | `id = 'GLOBAL_PLATFORM_STATE'`; FK `dev_admin_user_id REFERENCES users(id) ON DELETE RESTRICT`; `token_status IN ('UNPROVISIONED', 'ISSUED', 'CONSUMED', 'REVOKED')` | Technical Ownership Bootstrap | *New Design (Phase 02/03)* |
| **4** | `dev_admin_transfer_history`| DEV_ADMIN Audit Trail | `id UUID` | FK `prior_dev_admin_id`, `new_dev_admin_id REFERENCES users(id)`; nullable FK `initiated_by REFERENCES users(id)`; `operator_id VARCHAR(128)`; `transfer_type IN ('USER_INITIATED', 'EMERGENCY_CLI_RECOVERY')` | Governance Audit | *New Design (Phase 02/03)* |
| **5** | `projects` | Project Workspace Anchor | `id VARCHAR(64)` | FK `owner_id REFERENCES users(id)` ON DELETE RESTRICT; Unique `name` | Project Governance | `ProjectEntity.java` / V1 migration |
| **6** | `project_memberships` | Project-Scoped RBAC Roles | `(project_id, user_id)` | FK `projects(id)` ON DELETE CASCADE; FK `users(id)` ON DELETE CASCADE; `role IN ('OWNER', 'MAINTAINER', 'VIEWER')` | Project RBAC | `ProjectMembershipEntity.java` / V1 migration |
| **7** | `project_git_credentials` | Remote Git AES-256 Credentials| `id UUID` | FK `project_id REFERENCES projects(id)` ON DELETE CASCADE; Unique `(project_id, remote_name)`; AES-256-GCM ciphertext + IV | Git Collaboration | `ProjectGitCredentialEntity.java` / V1 migration |
| **8** | `service_accounts` | Non-Human Programmatic Identities| `id UUID` | FK `project_id REFERENCES projects(id)` ON DELETE CASCADE; Unique `client_id` | CI/CD Integration | `ServiceAccountEntity.java` / V2 migration |
| **9** | `api_tokens` | SHA-256 Hashed API Tokens | `id UUID` | FK `user_id REFERENCES users(id)` ON DELETE CASCADE; FK `service_account_id REFERENCES service_accounts(id)` ON DELETE CASCADE | Security & Token Auth | `ApiTokenEntity.java` / V2 migration |
| **10** | `security_audit_events` | Append-Only Security Audit Log | `id UUID` | FK `actor_user_id REFERENCES users(id)` ON DELETE SET NULL; Indexed `created_at`; `client_ip` required for user actors (`ck_security_audit_client_ip`); Append-only trigger & role restrictions | OWASP ASVS Auditability | `SecurityAuditEventEntity.java` / V1 migration |
| **11** | `executions` | Individual & Suite Test Execution| `id VARCHAR(64)` | FK `project_id REFERENCES projects(id)` ON DELETE RESTRICT; Composite FK `(suite_execution_id, project_id) REFERENCES suite_executions ON DELETE SET NULL (suite_execution_id)`; Unique `(id, project_id)`; `current_assignment_id` | Execution Engine | `ExecutionEntity.java` / V1 migration |
| **12** | `step_execution_results` | 6-State Step Lifecycle Results | `id VARCHAR(64)` | FK `execution_id REFERENCES executions(id)` ON DELETE CASCADE; `status IN ('PENDING', 'STARTED', 'COMPLETED', 'FAILED', 'SKIPPED', 'OUTCOME_UNKNOWN')`; Unique `uq_step_results_event_identity` | Execution Telemetry | `StepExecutionResultEntity.java` / V14 migration |
| **13** | `step_locator_attempts` | Smart-Healing Locator Waterfall | `id VARCHAR(64)` | FK `step_result_id REFERENCES step_execution_results(id)` ON DELETE CASCADE; `strategy IN ('CSS', 'XPATH', 'ID', 'NAME', 'DATA_TESTID', ...)` | Self-Healing Locators | `StepLocatorAttemptEntity.java` / V1 migration |
| **14** | `suite_executions` | Test Suite Orchestration Runs | `id VARCHAR(64)` | FK `project_id REFERENCES projects(id)` ON DELETE RESTRICT; Unique `(id, project_id)`; `status IN ('QUEUED', 'RUNNING', 'PASSED', 'FAILED', 'ERROR', 'CANCEL_PENDING', 'CANCELLED')` | Suite Orchestration | `SuiteExecutionEntity.java` / V1 migration |
| **15** | `suite_test_case_executions`| Ordered Suite Child Execution Link| `id VARCHAR(64)` | Composite FK `(suite_execution_id, project_id) REFERENCES suite_executions ON DELETE CASCADE`; Composite FK `(execution_id, project_id) REFERENCES executions ON DELETE SET NULL (execution_id)` | Suite Orchestration | `SuiteTestCaseExecutionEntity.java` / V1 migration |
| **16** | `suite_schedules` | Persistent Cron Suite Schedules | `id VARCHAR(64)` | FK `project_id REFERENCES projects(id)` ON DELETE CASCADE; Unique `(project_id, suite_id)` | Scheduled Triggers | `SuiteScheduleEntity.java` / V7 migration |
| **17** | `datasets` | Centralized Tabular Data Files | `id VARCHAR(64)` | FK `project_id REFERENCES projects(id)` ON DELETE CASCADE; Unique `(id, project_id)`; SHA-256 integrity hash | Data-Driven Testing | `DatasetEntity.java` / V8 migration |
| **18** | `dataset_variable_mappings` | Test Variable to Column Bindings| `id VARCHAR(64)` | FK `project_id REFERENCES projects(id)` ON DELETE CASCADE; Composite FK `(dataset_id, project_id) REFERENCES datasets(id, project_id)` ON DELETE RESTRICT | Data-Driven Testing | `DatasetVariableMappingEntity.java` / V8 migration |
| **19** | `dataset_execution_snapshots`| Immutable Run Dataset Snapshots | `id VARCHAR(64)` | FK `execution_id REFERENCES executions(id)` ON DELETE CASCADE; Application-encrypted JSON snapshot | Audit Compliance | `DatasetExecutionSnapshotEntity.java` / V8 migration |
| **20** | `execution_artifacts` | Traces, Videos, Screenshots Meta | `id VARCHAR(64)` | FK `execution_id REFERENCES executions(id)` ON DELETE CASCADE; SHA-256 integrity; `artifact_type IN ('SCREENSHOT', 'TRACE', 'VIDEO', 'LOG', 'REPORT_JSON', 'REPORT_HTML')` | Centralized Artifact Storage | `ExecutionArtifactEntity.java` / V1 migration |
| **21** | `imported_traces` | Standalone Uploaded Traces | `id VARCHAR(64)` | Standalone trace storage key and SHA-256 hash | Trace Viewer | `ImportedTraceEntity.java` / V9 migration |
| **22** | `execution_workers` | Live & Drained Worker Daemons | `(worker_id, worker_incarnation_id)` | Composite PK; `status IN ('REGISTERED', 'ONLINE', 'BUSY', 'DRAINING', 'OFFLINE', 'TERMINATED')`; `CHECK (active_concurrency >= 0 AND active_concurrency <= max_concurrency)` | Grid Worker Topology | `ExecutionWorkerEntity.java` / V13 migration |
| **23** | `execution_worker_capabilities`| Worker Browser Engines & Versions | `id VARCHAR(64)` | FK `(worker_id, worker_incarnation_id) REFERENCES execution_workers` ON DELETE CASCADE; Unique `(worker_id, worker_incarnation_id, browser_engine, browser_channel)` | Capability Matcher | `WorkerCapabilityEntity.java` / V13 migration |
| **24** | `execution_worker_assignments`| Task Dispatch Assignment Ledger | `assignment_id VARCHAR(64)`| FK `execution_id REFERENCES executions(id)` ON DELETE CASCADE; FK `(worker_id, worker_incarnation_id) REFERENCES execution_workers` ON DELETE RESTRICT; Unique `uq_worker_assignments_fencing` | Task Dispatch & Fencing | `ExecutionWorkerAssignmentEntity.java` / V13 migration |
| **25** | `project_concurrency_quotas` | Authoritative Project Quota Limit| `project_id VARCHAR(64)` | PK & FK `projects(id)` ON DELETE CASCADE; `allocated_executions <= max_concurrent_executions` | Concurrency Governance | `ProjectConcurrencyQuota` |
| **26** | `concurrency_reservations` | Authoritative Slot Reservation | `id UUID` | Composite FK `(execution_id, project_id) REFERENCES executions ON DELETE CASCADE`; Composite FK to suite executions `ON DELETE SET NULL (suite_execution_id)`; Composite FK to assignments `ON DELETE SET NULL (worker_assignment_id, worker_incarnation_id)` | Atomic Quota Release | *New Design* |
| **27** | `cluster_nodes` | Clustered CP Node Heartbeats | `node_id VARCHAR(64)` | Clustered leader election and node liveness | High Availability | `ClusterNodeEntity.java` / V12 migration |
| **28** | `scheduler_leases` | Clustered Scheduler Leader Lease | `name VARCHAR(64)` | FK `owner_node_id REFERENCES cluster_nodes(node_id)` ON DELETE RESTRICT; lease expiration timestamp | Scheduler Coordination | *ADR-14* |
| **29** | `transactional_outbox` | Durable AMQP Event Outbox | `id UUID` | FK `replayed_from_dlq_record_id REFERENCES dlq_archive_records(id)` ON DELETE SET NULL; `status IN ('PENDING', 'IN_FLIGHT', 'PUBLISHED', 'FAILED', 'DEAD_LETTER')`; `attempt_count`, `retry_count`, lease fields | Outbox Pattern Publisher | *ADR-04* |
| **30** | `inbox_consumed_events` | Consumer Message Deduplication | `(message_id, consumer_name)` | Unique composite PK; records consumption timestamp, event timestamp, and payload hash | Consumer Idempotency | *ADR-05* |
| **31** | `dlq_archive_records` | Encrypted Dead-Letter Payloads | `id UUID` | Unique `original_message_id`; FK `replayed_as_message_id REFERENCES transactional_outbox(id)` ON DELETE SET NULL; AES-256-GCM storage path; `status IN ('ARCHIVED', 'REPLAY_QUEUED', 'REPLAYED', 'DISCARDED')` (`REPLAYED` = broker ACK confirmed republished); explicit replay tracking columns; database-enforced immutability trigger `trg_protect_dlq_original_evidence` and delete prevention `trg_prevent_dlq_deletion` | DLQ Governance | *ADR-24* |
| **32** | `infrastructure_incidents` | Alertmanager Incidents & Post-Mortem| `id UUID` | Unique `fingerprint`; `status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING', 'RESOLVED', 'CLOSED')` | Operational Observability | *ADR-20* |
| **33** | `worker_session_leases` | Shared-Session Worker Pinning | `session_id VARCHAR(64)` | FK `(worker_id, worker_incarnation_id) REFERENCES execution_workers` ON DELETE CASCADE; Composite FK to `suite_executions` | Shared Browser Context | *ADR-07* |

---

## 3. Authoritative Clean-Start DDL Specification (PostgreSQL 18)

```sql
-- ==============================================================================
-- OpenAutomate Clean-Start Platform Baseline (V1__init_openautomate_platform.sql)
-- Database Engine: PostgreSQL 18
-- ==============================================================================

CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ------------------------------------------------------------------------------
-- 1. Identity & Platform Access Management
-- ------------------------------------------------------------------------------

CREATE TABLE users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email VARCHAR(255) NOT NULL,
    full_name VARCHAR(128) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    session_revocation_epoch BIGINT NOT NULL DEFAULT 1,
    failed_login_attempts INT NOT NULL DEFAULT 0,
    locked_until TIMESTAMPTZ,
    must_change_password BOOLEAN NOT NULL DEFAULT FALSE,
    last_login_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'SUSPENDED', 'DEACTIVATED'))
);

CREATE TABLE user_platform_roles (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(32) NOT NULL,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (user_id, role),
    CONSTRAINT ck_user_platform_roles_role CHECK (role IN ('ROLE_DEV_ADMIN', 'ROLE_ADMIN', 'ROLE_USER'))
);

CREATE UNIQUE INDEX uk_single_active_dev_admin 
ON user_platform_roles (role) 
WHERE role = 'ROLE_DEV_ADMIN';

CREATE TABLE platform_bootstrap_state (
    id VARCHAR(32) PRIMARY KEY DEFAULT 'GLOBAL_PLATFORM_STATE',
    is_bootstrapped BOOLEAN NOT NULL DEFAULT FALSE,
    dev_admin_user_id UUID REFERENCES users(id) ON DELETE RESTRICT,
    bootstrap_token_hash VARCHAR(255),
    token_status VARCHAR(32) NOT NULL DEFAULT 'UNPROVISIONED',
    token_issued_at TIMESTAMPTZ,
    bootstrapped_at TIMESTAMPTZ,
    client_ip VARCHAR(45),
    user_agent VARCHAR(512),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_platform_bootstrap_singleton CHECK (id = 'GLOBAL_PLATFORM_STATE'),
    CONSTRAINT ck_platform_bootstrap_token_status CHECK (token_status IN ('UNPROVISIONED', 'ISSUED', 'CONSUMED', 'REVOKED'))
);

CREATE TABLE dev_admin_transfer_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    prior_dev_admin_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    new_dev_admin_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    initiated_by UUID REFERENCES users(id) ON DELETE RESTRICT,
    operator_id VARCHAR(128),
    transfer_type VARCHAR(32) NOT NULL DEFAULT 'USER_INITIATED',
    reason TEXT NOT NULL,
    client_ip VARCHAR(45),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_dev_admin_transfer_type CHECK (transfer_type IN ('USER_INITIATED', 'EMERGENCY_CLI_RECOVERY')),
    CONSTRAINT ck_dev_admin_transfer_initiator CHECK (
        (transfer_type = 'USER_INITIATED' AND initiated_by IS NOT NULL) OR
        (transfer_type = 'EMERGENCY_CLI_RECOVERY' AND operator_id IS NOT NULL)
    )
);

-- ------------------------------------------------------------------------------
-- 1.1 Single DEV_ADMIN Invariant Serialization & Deferred Triggers
-- ------------------------------------------------------------------------------

CREATE SCHEMA IF NOT EXISTS openautomate_system;

-- Tier 1: Statement-level serialization triggers forcing global anchor lock
CREATE OR REPLACE FUNCTION openautomate_system.serialize_dev_admin_mutations()
RETURNS TRIGGER AS $$
BEGIN
    -- Acquire exclusive lock on global platform anchor before any mutation proceeds
    PERFORM 1 FROM public.platform_bootstrap_state 
    WHERE id = 'GLOBAL_PLATFORM_STATE' 
    FOR UPDATE;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_serialize_dev_admin_roles
BEFORE INSERT OR UPDATE OR DELETE ON user_platform_roles
FOR EACH STATEMENT EXECUTE FUNCTION openautomate_system.serialize_dev_admin_mutations();

CREATE TRIGGER trg_serialize_user_status_mutations
BEFORE UPDATE OF status ON users
FOR EACH STATEMENT EXECUTE FUNCTION openautomate_system.serialize_dev_admin_mutations();

-- Tier 2: Deferred constraint trigger enforcing invariants at COMMIT
CREATE OR REPLACE FUNCTION check_dev_admin_invariants() 
RETURNS TRIGGER AS $$
DECLARE
    v_is_bootstrapped BOOLEAN;
    v_anchor_user_id UUID;
    v_role_user_id UUID;
    v_role_count INT;
    v_user_status VARCHAR(32);
BEGIN
    SELECT is_bootstrapped, dev_admin_user_id 
    INTO v_is_bootstrapped, v_anchor_user_id
    FROM public.platform_bootstrap_state 
    WHERE id = 'GLOBAL_PLATFORM_STATE';

    -- Platform not bootstrapped yet: bypass check
    IF NOT v_is_bootstrapped THEN
        RETURN NULL;
    END IF;

    -- Invariant 1: Bootstrapped platform must have a non-null dev_admin_user_id
    IF v_anchor_user_id IS NULL THEN
        RAISE EXCEPTION 'DEV_ADMIN invariant violation: platform is bootstrapped but dev_admin_user_id is NULL'
            USING ERRCODE = 'restrict_violation';
    END IF;

    -- Invariant 2: Exactly 1 user must hold ROLE_DEV_ADMIN
    SELECT COUNT(*), MAX(user_id) 
    INTO v_role_count, v_role_user_id
    FROM public.user_platform_roles 
    WHERE role = 'ROLE_DEV_ADMIN';

    IF v_role_count != 1 THEN
        RAISE EXCEPTION 'DEV_ADMIN invariant violation: expected exactly 1 ROLE_DEV_ADMIN, found %', v_role_count
            USING ERRCODE = 'restrict_violation';
    END IF;

    -- Invariant 3: Anchor user ID must match the role holder user ID
    IF v_role_user_id != v_anchor_user_id THEN
        RAISE EXCEPTION 'DEV_ADMIN invariant violation: role user_id (%) does not match anchor user_id (%)',
            v_role_user_id, v_anchor_user_id
            USING ERRCODE = 'restrict_violation';
    END IF;

    -- Invariant 4: Anchor user must have ACTIVE status
    SELECT status INTO v_user_status FROM public.users WHERE id = v_anchor_user_id;
    IF v_user_status != 'ACTIVE' THEN
        RAISE EXCEPTION 'DEV_ADMIN invariant violation: owner user (%) status is %, expected ACTIVE',
            v_anchor_user_id, v_user_status
            USING ERRCODE = 'restrict_violation';
    END IF;

    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER trg_enforce_dev_admin_roles
AFTER INSERT OR UPDATE OR DELETE ON user_platform_roles
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW EXECUTE FUNCTION check_dev_admin_invariants();

CREATE CONSTRAINT TRIGGER trg_enforce_dev_admin_anchor
AFTER UPDATE ON platform_bootstrap_state
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW EXECUTE FUNCTION check_dev_admin_invariants();

CREATE CONSTRAINT TRIGGER trg_enforce_dev_admin_user_status
AFTER UPDATE OF status ON users
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW EXECUTE FUNCTION check_dev_admin_invariants();

-- ------------------------------------------------------------------------------
-- 1.2 Hardened Emergency Transfer Stored Procedure (SECURITY DEFINER)
-- ------------------------------------------------------------------------------

CREATE OR REPLACE PROCEDURE openautomate_system.emergency_transfer_dev_admin(
    p_target_user_id UUID,
    p_reason TEXT,
    p_operator_id VARCHAR(128),
    p_client_ip VARCHAR(45)
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
AS $$
DECLARE
    v_former_user_id UUID;
    v_target_status VARCHAR(32);
    v_former_has_admin BOOLEAN;
    v_target_has_admin BOOLEAN;
    v_first_lock UUID;
    v_second_lock UUID;
BEGIN
    IF p_target_user_id IS NULL OR p_reason IS NULL OR trim(p_reason) = '' OR p_operator_id IS NULL THEN
        RAISE EXCEPTION 'Invalid parameters: target_user_id, reason, and operator_id must be provided'
            USING ERRCODE = 'invalid_parameter_value';
    END IF;

    -- Lock Order Step 1 (Canonical Position 1): platform_bootstrap_state
    SELECT dev_admin_user_id INTO v_former_user_id
    FROM public.platform_bootstrap_state
    WHERE id = 'GLOBAL_PLATFORM_STATE' AND is_bootstrapped = TRUE
    FOR UPDATE;

    IF v_former_user_id IS NULL THEN
        RAISE EXCEPTION 'Platform is not in a valid bootstrapped state'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;

    IF v_former_user_id = p_target_user_id THEN
        RAISE EXCEPTION 'Target user is already the active DEV_ADMIN'
            USING ERRCODE = 'invalid_parameter_value';
    END IF;

    -- Deterministic ascending ID sorting for multi-row user locking
    IF v_former_user_id < p_target_user_id THEN
        v_first_lock := v_former_user_id;
        v_second_lock := p_target_user_id;
    ELSE
        v_first_lock := p_target_user_id;
        v_second_lock := v_former_user_id;
    END IF;

    -- Lock Order Step 2 (Canonical Position 2): users (id ASC)
    PERFORM id FROM public.users WHERE id = v_first_lock FOR UPDATE;
    PERFORM id FROM public.users WHERE id = v_second_lock FOR UPDATE;

    SELECT status INTO v_target_status FROM public.users WHERE id = p_target_user_id;
    IF v_target_status IS NULL OR v_target_status != 'ACTIVE' THEN
        RAISE EXCEPTION 'Target user (%) is not ACTIVE (status: %)', p_target_user_id, v_target_status
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;

    -- Lock Order Step 3 (Canonical Position 3): user_platform_roles (user_id ASC, role ASC)
    PERFORM user_id FROM public.user_platform_roles 
    WHERE user_id IN (v_former_user_id, p_target_user_id) 
    ORDER BY user_id ASC, role ASC FOR UPDATE;

    SELECT EXISTS(SELECT 1 FROM public.user_platform_roles WHERE user_id = v_former_user_id AND role = 'ROLE_ADMIN')
    INTO v_former_has_admin;

    SELECT EXISTS(SELECT 1 FROM public.user_platform_roles WHERE user_id = p_target_user_id AND role = 'ROLE_ADMIN')
    INTO v_target_has_admin;

    -- Demote former DEV_ADMIN to ROLE_ADMIN
    IF v_former_has_admin THEN
        DELETE FROM public.user_platform_roles WHERE user_id = v_former_user_id AND role = 'ROLE_DEV_ADMIN';
    ELSE
        UPDATE public.user_platform_roles SET role = 'ROLE_ADMIN', assigned_at = clock_timestamp()
        WHERE user_id = v_former_user_id AND role = 'ROLE_DEV_ADMIN';
    END IF;

    -- Promote target user to ROLE_DEV_ADMIN
    IF v_target_has_admin THEN
        UPDATE public.user_platform_roles SET role = 'ROLE_DEV_ADMIN', assigned_at = clock_timestamp()
        WHERE user_id = p_target_user_id AND role = 'ROLE_ADMIN';
    ELSE
        INSERT INTO public.user_platform_roles (user_id, role, assigned_at)
        VALUES (p_target_user_id, 'ROLE_DEV_ADMIN', clock_timestamp());
    END IF;

    -- Update singleton anchor
    UPDATE public.platform_bootstrap_state 
    SET dev_admin_user_id = p_target_user_id 
    WHERE id = 'GLOBAL_PLATFORM_STATE';

    -- Invalidate all active sessions for both users immediately
    UPDATE public.users 
    SET session_revocation_epoch = session_revocation_epoch + 1, updated_at = clock_timestamp()
    WHERE id IN (v_former_user_id, p_target_user_id);

    -- Record immutable transfer audit entry
    INSERT INTO public.dev_admin_transfer_history (
        prior_dev_admin_id, new_dev_admin_id, initiated_by, operator_id,
        transfer_type, reason, client_ip, created_at
    ) VALUES (
        v_former_user_id, p_target_user_id, NULL, p_operator_id,
        'EMERGENCY_CLI_RECOVERY', p_reason, p_client_ip, clock_timestamp()
    );

    -- Record security audit event
    INSERT INTO public.security_audit_events (
        event_type, actor_user_id, actor_username, target_resource, target_id,
        client_ip, user_agent, description, created_at
    ) VALUES (
        'DEV_ADMIN_EMERGENCY_RECOVERY', NULL, 'SYSTEM_CLI:' || p_operator_id, 'users', p_target_user_id::text,
        p_client_ip, 'openautomate-admin CLI', p_reason, clock_timestamp()
    );
END;
$$;

-- Tier 3: Permissions hardening, object ownership and least-privilege assignment
ALTER PROCEDURE openautomate_system.emergency_transfer_dev_admin(UUID, TEXT, VARCHAR, VARCHAR) OWNER TO openautomate_admin;
REVOKE ALL ON PROCEDURE openautomate_system.emergency_transfer_dev_admin(UUID, TEXT, VARCHAR, VARCHAR) FROM PUBLIC;
GRANT EXECUTE ON PROCEDURE openautomate_system.emergency_transfer_dev_admin(UUID, TEXT, VARCHAR, VARCHAR) TO openautomate_recovery;

-- Restrict schema creation privileges to trusted administrator role
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
REVOKE CREATE ON SCHEMA public FROM openautomate_app;
REVOKE CREATE ON SCHEMA openautomate_system FROM PUBLIC;
REVOKE CREATE ON SCHEMA openautomate_system FROM openautomate_app;

GRANT USAGE ON SCHEMA openautomate_system TO openautomate_recovery, openautomate_app;
GRANT USAGE ON SCHEMA public TO openautomate_recovery, openautomate_app;

-- Application role restriction: prohibit direct mutation on bootstrap anchor
REVOKE UPDATE, DELETE ON public.platform_bootstrap_state FROM openautomate_app;
GRANT SELECT ON public.platform_bootstrap_state TO openautomate_app;

-- ------------------------------------------------------------------------------
-- 2. Project Governance & Git Collaboration
-- ------------------------------------------------------------------------------

CREATE TABLE projects (
    id VARCHAR(64) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    default_branch VARCHAR(64) NOT NULL DEFAULT 'main',
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_projects_name UNIQUE (name)
);

CREATE TABLE project_memberships (
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(32) NOT NULL DEFAULT 'VIEWER',
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (project_id, user_id),
    CONSTRAINT ck_project_memberships_role CHECK (role IN ('OWNER', 'MAINTAINER', 'VIEWER'))
);

CREATE TABLE project_git_credentials (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    remote_name VARCHAR(64) NOT NULL DEFAULT 'origin',
    remote_url VARCHAR(1024) NOT NULL,
    encrypted_username BYTEA,
    encrypted_token_or_key BYTEA NOT NULL,
    iv BYTEA NOT NULL,
    auth_type VARCHAR(32) NOT NULL DEFAULT 'TOKEN',
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_project_git_credentials_remote UNIQUE (project_id, remote_name),
    CONSTRAINT ck_project_git_auth_type CHECK (auth_type IN ('TOKEN', 'BASIC', 'SSH_KEY'))
);

CREATE TABLE service_accounts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name VARCHAR(128) NOT NULL,
    description TEXT,
    client_id VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_service_accounts_client_id UNIQUE (client_id),
    CONSTRAINT ck_service_accounts_status CHECK (status IN ('ACTIVE', 'REVOKED'))
);

CREATE TABLE api_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID REFERENCES users(id) ON DELETE CASCADE,
    service_account_id UUID REFERENCES service_accounts(id) ON DELETE CASCADE,
    name VARCHAR(128) NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    prefix VARCHAR(16) NOT NULL,
    expires_at TIMESTAMPTZ,
    last_used_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_api_tokens_hash UNIQUE (token_hash),
    CONSTRAINT ck_api_tokens_owner CHECK (
        (user_id IS NOT NULL AND service_account_id IS NULL) OR
        (user_id IS NULL AND service_account_id IS NOT NULL)
    )
);

CREATE TABLE security_audit_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_type VARCHAR(64) NOT NULL,
    actor_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    actor_username VARCHAR(255) NOT NULL,
    target_resource VARCHAR(255),
    target_id VARCHAR(64),
    client_ip VARCHAR(45),
    user_agent VARCHAR(512),
    description TEXT NOT NULL,
    metadata JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_security_audit_client_ip CHECK (
        actor_username LIKE 'system:%' OR client_ip IS NOT NULL
    )
);

CREATE INDEX idx_security_audit_events_created ON security_audit_events (created_at DESC);
CREATE INDEX idx_security_audit_events_actor ON security_audit_events (actor_user_id, created_at DESC);

-- Append-only immutability trigger for audit logs
CREATE OR REPLACE FUNCTION openautomate_system.prevent_audit_tampering()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'security_audit_events table is append-only: updates and deletes are strictly prohibited'
        USING ERRCODE = 'integrity_constraint_violation';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_prevent_audit_tampering
BEFORE UPDATE OR DELETE ON security_audit_events
FOR EACH STATEMENT EXECUTE FUNCTION openautomate_system.prevent_audit_tampering();

REVOKE UPDATE, DELETE, TRUNCATE ON public.security_audit_events FROM openautomate_app;
GRANT SELECT, INSERT ON public.security_audit_events TO openautomate_app;

-- ------------------------------------------------------------------------------
-- 3. Concurrency Quotas & Slot Reservations
-- ------------------------------------------------------------------------------

CREATE TABLE project_concurrency_quotas (
    project_id VARCHAR(64) PRIMARY KEY REFERENCES projects(id) ON DELETE CASCADE,
    max_concurrent_executions INT NOT NULL DEFAULT 4 CHECK (max_concurrent_executions > 0),
    allocated_executions INT NOT NULL DEFAULT 0 CHECK (allocated_executions >= 0),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_quota_allocation_limit CHECK (allocated_executions <= max_concurrent_executions)
);

-- ------------------------------------------------------------------------------
-- 4. Test Suites, Executions & Child Runs
-- ------------------------------------------------------------------------------

CREATE TABLE suite_executions (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE RESTRICT,
    suite_id VARCHAR(128) NOT NULL,
    suite_name VARCHAR(255) NOT NULL,
    execution_mode VARCHAR(32) NOT NULL DEFAULT 'ISOLATED',
    failure_policy VARCHAR(32) NOT NULL DEFAULT 'CONTINUE_ON_FAILURE',
    parallel_workers INT NOT NULL DEFAULT 1 CHECK (parallel_workers >= 1),
    status VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
    total_test_cases INT NOT NULL DEFAULT 0,
    passed_test_cases INT NOT NULL DEFAULT 0,
    failed_test_cases INT NOT NULL DEFAULT 0,
    error_test_cases INT NOT NULL DEFAULT 0,
    skipped_test_cases INT NOT NULL DEFAULT 0,
    start_time TIMESTAMPTZ,
    end_time TIMESTAMPTZ,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    triggered_by VARCHAR(128) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uq_suite_executions_id_project UNIQUE (id, project_id),
    CONSTRAINT ck_suite_executions_status CHECK (
        status IN ('QUEUED', 'RUNNING', 'PASSED', 'FAILED', 'ERROR', 'CANCEL_PENDING', 'CANCELLED')
    ),
    CONSTRAINT ck_suite_executions_mode CHECK (execution_mode IN ('ISOLATED', 'SHARED_SESSION')),
    CONSTRAINT ck_suite_executions_policy CHECK (failure_policy IN ('CONTINUE_ON_FAILURE', 'STOP_ON_FAILURE'))
);

CREATE INDEX idx_suite_executions_project_time ON suite_executions (project_id, created_at DESC);

CREATE TABLE suite_schedules (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    suite_id VARCHAR(128) NOT NULL,
    cron_expression VARCHAR(64) NOT NULL,
    timezone VARCHAR(64) NOT NULL DEFAULT 'UTC',
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    target_browser VARCHAR(32) NOT NULL DEFAULT 'CHROMIUM',
    parallel_workers INT NOT NULL DEFAULT 1,
    next_fire_time TIMESTAMPTZ,
    last_fired_time TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_suite_schedules_suite UNIQUE (project_id, suite_id)
);

CREATE TABLE executions (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE RESTRICT,
    test_case_id VARCHAR(128) NOT NULL,
    test_case_name VARCHAR(255) NOT NULL,
    suite_execution_id VARCHAR(64),
    git_commit_sha VARCHAR(64),
    status VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
    start_time TIMESTAMPTZ,
    end_time TIMESTAMPTZ,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    total_steps INT NOT NULL DEFAULT 0,
    failed_step_index INT,
    error_message TEXT,
    failure_category VARCHAR(64),
    failure_target_object_id VARCHAR(64),
    failure_target_object_name VARCHAR(255),
    screenshot_on_failure BOOLEAN NOT NULL DEFAULT TRUE,
    screenshot_before_step BOOLEAN NOT NULL DEFAULT FALSE,
    screenshot_after_step BOOLEAN NOT NULL DEFAULT FALSE,
    full_page_screenshot BOOLEAN NOT NULL DEFAULT FALSE,
    trace_mode VARCHAR(32) NOT NULL DEFAULT 'ON_FIRST_RETRY',
    trace_id VARCHAR(64),
    json_report_path VARCHAR(512),
    html_report_path VARCHAR(512),
    triggered_by VARCHAR(128) NOT NULL,
    cancellation_requested_at TIMESTAMPTZ,
    cancellation_reason TEXT,
    claimed_by_worker VARCHAR(128),
    worker_incarnation_id VARCHAR(36),
    claim_generation BIGINT NOT NULL DEFAULT 1,
    claim_expires_at TIMESTAMPTZ,
    last_heartbeat_at TIMESTAMPTZ,
    current_assignment_id VARCHAR(64),
    data_iteration_index INT,
    total_iterations INT,
    iteration_data_summary TEXT,
    dataset_path VARCHAR(512),
    dataset_sha256 VARCHAR(64),
    cleanup_status VARCHAR(32),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uq_executions_id_project UNIQUE (id, project_id),
    CONSTRAINT fk_executions_suite_project FOREIGN KEY (suite_execution_id, project_id)
        REFERENCES suite_executions (id, project_id) ON DELETE SET NULL (suite_execution_id),
    CONSTRAINT ck_executions_status CHECK (
        status IN ('QUEUED', 'RUNNING', 'PASSED', 'FAILED', 'ERROR', 'CANCEL_PENDING', 'CANCELLED')
    )
);

CREATE INDEX idx_executions_project_time ON executions (project_id, created_at DESC);
CREATE INDEX idx_executions_suite ON executions (suite_execution_id) WHERE suite_execution_id IS NOT NULL;
CREATE INDEX idx_executions_status ON executions (status) WHERE status IN ('QUEUED', 'RUNNING', 'CANCEL_PENDING');

CREATE TABLE suite_test_case_executions (
    id VARCHAR(64) PRIMARY KEY,
    suite_execution_id VARCHAR(64) NOT NULL,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    run_order INT NOT NULL,
    test_case_id VARCHAR(128) NOT NULL,
    test_case_name VARCHAR(255) NOT NULL,
    execution_id VARCHAR(64),
    status VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
    duration_ms BIGINT NOT NULL DEFAULT 0,
    error_message TEXT,
    CONSTRAINT fk_suite_cases_suite_project FOREIGN KEY (suite_execution_id, project_id)
        REFERENCES suite_executions (id, project_id) ON DELETE CASCADE,
    CONSTRAINT fk_suite_cases_execution_project FOREIGN KEY (execution_id, project_id)
        REFERENCES executions (id, project_id) ON DELETE SET NULL (execution_id),
    CONSTRAINT ck_suite_test_case_executions_status CHECK (
        status IN ('QUEUED', 'RUNNING', 'PASSED', 'FAILED', 'ERROR', 'NOT_RUN', 'CANCEL_PENDING', 'CANCELLED')
    )
);

CREATE INDEX idx_suite_test_case_executions_suite ON suite_test_case_executions (suite_execution_id, run_order ASC);

-- ------------------------------------------------------------------------------
-- 5. Execution Worker Grid & Task Dispatch Ledger
-- ------------------------------------------------------------------------------

CREATE TABLE execution_workers (
    worker_id VARCHAR(64) NOT NULL,
    worker_incarnation_id VARCHAR(36) NOT NULL,
    hostname VARCHAR(255) NOT NULL,
    ip_address VARCHAR(45),
    os VARCHAR(32) NOT NULL,
    os_version VARCHAR(64),
    architecture VARCHAR(32) NOT NULL,
    cpu_cores INTEGER NOT NULL DEFAULT 1,
    memory_mb INTEGER NOT NULL DEFAULT 1024,
    max_concurrency INTEGER NOT NULL DEFAULT 2,
    active_concurrency INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(32) NOT NULL,
    session_token_hash VARCHAR(64),
    session_token_expires_at TIMESTAMPTZ,
    labels JSONB NOT NULL DEFAULT '[]'::jsonb,
    is_fenced BOOLEAN NOT NULL DEFAULT FALSE,
    registered_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    last_heartbeat_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    drained_at TIMESTAMPTZ,
    terminated_at TIMESTAMPTZ,
    metadata JSONB,
    PRIMARY KEY (worker_id, worker_incarnation_id),
    CONSTRAINT ck_execution_workers_status CHECK (
        status IN ('REGISTERED', 'ONLINE', 'BUSY', 'DRAINING', 'OFFLINE', 'TERMINATED')
    ),
    CONSTRAINT ck_workers_concurrency CHECK (active_concurrency >= 0 AND active_concurrency <= max_concurrency)
);

CREATE INDEX idx_execution_workers_status ON execution_workers (status, last_heartbeat_at);

CREATE TABLE execution_worker_capabilities (
    id VARCHAR(64) PRIMARY KEY,
    worker_id VARCHAR(64) NOT NULL,
    worker_incarnation_id VARCHAR(36) NOT NULL,
    browser_engine VARCHAR(32) NOT NULL,
    browser_channel VARCHAR(32),
    browser_version VARCHAR(64) NOT NULL,
    playwright_revision VARCHAR(64) NOT NULL,
    supports_headless BOOLEAN NOT NULL DEFAULT TRUE,
    supports_headed BOOLEAN NOT NULL DEFAULT FALSE,
    executable_path VARCHAR(512),
    detected_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT fk_worker_capabilities_worker FOREIGN KEY (worker_id, worker_incarnation_id)
        REFERENCES execution_workers (worker_id, worker_incarnation_id) ON DELETE CASCADE,
    CONSTRAINT uq_worker_capability UNIQUE (worker_id, worker_incarnation_id, browser_engine, browser_channel)
);

CREATE INDEX idx_worker_capabilities_engine ON execution_worker_capabilities (browser_engine, browser_channel);

CREATE TABLE execution_worker_assignments (
    assignment_id VARCHAR(64) PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    worker_id VARCHAR(64) NOT NULL,
    worker_incarnation_id VARCHAR(36) NOT NULL,
    claim_generation BIGINT NOT NULL DEFAULT 1,
    attempt_number INTEGER NOT NULL DEFAULT 1,
    status VARCHAR(32) NOT NULL DEFAULT 'ASSIGNED',
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    acknowledged_at TIMESTAMPTZ,
    started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    last_heartbeat_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    error_summary TEXT,
    CONSTRAINT fk_worker_assignments_worker FOREIGN KEY (worker_id, worker_incarnation_id)
        REFERENCES execution_workers (worker_id, worker_incarnation_id) ON DELETE RESTRICT,
    CONSTRAINT ck_execution_worker_assignments_status CHECK (
        status IN ('ASSIGNED', 'RUNNING', 'COMPLETED', 'FAILED', 'FENCED', 'CANCELLED')
    ),
    CONSTRAINT uq_worker_assignments_fencing UNIQUE (assignment_id, execution_id, worker_id, worker_incarnation_id, claim_generation),
    CONSTRAINT uq_worker_assignments_triple UNIQUE (assignment_id, execution_id, worker_incarnation_id, claim_generation)
);

CREATE INDEX idx_worker_assignments_worker ON execution_worker_assignments (worker_id, status);
CREATE INDEX idx_worker_assignments_exec ON execution_worker_assignments (execution_id, claim_generation);

-- Cross-reference constraint linking execution claim to authoritative assignment ledger
-- Sets only the assignment link and worker claim columns to NULL on delete, preserving id and claim_generation
ALTER TABLE executions
ADD CONSTRAINT fk_executions_current_assignment 
FOREIGN KEY (current_assignment_id, id, claimed_by_worker, worker_incarnation_id, claim_generation)
REFERENCES execution_worker_assignments (assignment_id, execution_id, worker_id, worker_incarnation_id, claim_generation)
ON DELETE SET NULL (current_assignment_id, claimed_by_worker, worker_incarnation_id);

CREATE TABLE concurrency_reservations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    suite_execution_id VARCHAR(64),
    execution_id VARCHAR(64) NOT NULL,
    worker_assignment_id VARCHAR(64),
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    claim_generation BIGINT NOT NULL DEFAULT 1,
    worker_incarnation_id VARCHAR(36),
    release_reason VARCHAR(64),
    allocated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    released_at TIMESTAMPTZ,
    CONSTRAINT fk_reservations_suite_project FOREIGN KEY (suite_execution_id, project_id)
        REFERENCES suite_executions (id, project_id) ON DELETE SET NULL (suite_execution_id),
    CONSTRAINT fk_reservations_execution_project FOREIGN KEY (execution_id, project_id)
        REFERENCES executions (id, project_id) ON DELETE CASCADE,
    CONSTRAINT fk_reservations_assignment_tuple FOREIGN KEY (worker_assignment_id, execution_id, worker_incarnation_id, claim_generation)
        REFERENCES execution_worker_assignments (assignment_id, execution_id, worker_incarnation_id, claim_generation)
        ON DELETE SET NULL (worker_assignment_id, worker_incarnation_id),
    CONSTRAINT uq_concurrency_reservations_execution UNIQUE (execution_id),
    CONSTRAINT ck_concurrency_reservations_status CHECK (status IN ('ACTIVE', 'RELEASED')),
    CONSTRAINT ck_concurrency_reservations_reason CHECK (
        release_reason IS NULL OR release_reason IN (
            'EXECUTION_PASSED',
            'EXECUTION_FAILED',
            'EXECUTION_ERROR',
            'EXECUTION_CANCELLED',
            'WORKER_CRASHED',
            'LEASE_TIMEOUT',
            'OPERATOR_RELEASE'
        )
    )
);

CREATE INDEX idx_concurrency_reservations_project_status ON concurrency_reservations (project_id, status);
CREATE INDEX idx_concurrency_reservations_suite_status ON concurrency_reservations (suite_execution_id, status);

CREATE TABLE worker_session_leases (
    session_id VARCHAR(64) PRIMARY KEY,
    worker_id VARCHAR(64) NOT NULL,
    worker_incarnation_id VARCHAR(36) NOT NULL,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    suite_execution_id VARCHAR(64) NOT NULL,
    browser_engine VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACQUIRED',
    acquired_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    expires_at TIMESTAMPTZ NOT NULL,
    released_at TIMESTAMPTZ,
    CONSTRAINT fk_worker_session_leases_worker FOREIGN KEY (worker_id, worker_incarnation_id)
        REFERENCES execution_workers (worker_id, worker_incarnation_id) ON DELETE CASCADE,
    CONSTRAINT fk_worker_session_leases_suite FOREIGN KEY (suite_execution_id, project_id)
        REFERENCES suite_executions (id, project_id) ON DELETE CASCADE,
    CONSTRAINT ck_worker_session_leases_status CHECK (status IN ('ACQUIRED', 'ACTIVE', 'RELEASED', 'EXPIRED'))
);

-- ------------------------------------------------------------------------------
-- 6. Step Telemetry, Locators & Artifacts
-- ------------------------------------------------------------------------------

CREATE TABLE step_execution_results (
    id VARCHAR(64) PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    step_id VARCHAR(64),
    step_index INT NOT NULL,
    step_name VARCHAR(255) NOT NULL,
    action VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    claim_generation BIGINT NOT NULL DEFAULT 1,
    data_iteration_index INT NOT NULL DEFAULT 0,
    resolved_object_id VARCHAR(64),
    resolved_object_name VARCHAR(255),
    matched_locator_strategy VARCHAR(32),
    matched_locator_value TEXT,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    error_message TEXT,
    diagnostic TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uq_step_results_event_identity UNIQUE (execution_id, claim_generation, data_iteration_index, step_index),
    CONSTRAINT ck_step_execution_results_status CHECK (
        status IN ('PENDING', 'STARTED', 'COMPLETED', 'FAILED', 'SKIPPED', 'OUTCOME_UNKNOWN')
    )
);

CREATE INDEX idx_step_results_execution ON step_execution_results (execution_id, step_index ASC);

CREATE TABLE step_locator_attempts (
    id VARCHAR(64) PRIMARY KEY,
    step_result_id VARCHAR(64) NOT NULL REFERENCES step_execution_results(id) ON DELETE CASCADE,
    strategy VARCHAR(32) NOT NULL,
    locator_value TEXT NOT NULL,
    matched BOOLEAN NOT NULL DEFAULT FALSE,
    evaluation_duration_ms BIGINT NOT NULL DEFAULT 0,
    error_message TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

CREATE INDEX idx_locator_attempts_step ON step_locator_attempts (step_result_id);

CREATE TABLE execution_artifacts (
    id VARCHAR(64) PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    artifact_type VARCHAR(32) NOT NULL,
    filename VARCHAR(255) NOT NULL,
    storage_key VARCHAR(1024) NOT NULL,
    content_type VARCHAR(64),
    file_size_bytes BIGINT NOT NULL DEFAULT 0,
    sha256_hash VARCHAR(64),
    step_index INT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_execution_artifacts_type CHECK (
        artifact_type IN ('SCREENSHOT', 'TRACE', 'VIDEO', 'LOG', 'REPORT_JSON', 'REPORT_HTML')
    )
);

CREATE INDEX idx_execution_artifacts_exec ON execution_artifacts (execution_id, artifact_type);

CREATE TABLE imported_traces (
    id VARCHAR(64) PRIMARY KEY,
    filename VARCHAR(255) NOT NULL,
    file_size_bytes BIGINT NOT NULL,
    sha256_hash VARCHAR(64) NOT NULL,
    storage_key VARCHAR(1024) NOT NULL,
    uploaded_by VARCHAR(128) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- ------------------------------------------------------------------------------
-- 7. Datasets & Data-Driven Parameterization
-- ------------------------------------------------------------------------------

CREATE TABLE datasets (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    file_type VARCHAR(16) NOT NULL,
    storage_path VARCHAR(1024) NOT NULL,
    file_size_bytes BIGINT NOT NULL,
    sha256_hash VARCHAR(64) NOT NULL,
    row_count INT NOT NULL DEFAULT 0,
    column_count INT NOT NULL DEFAULT 0,
    columns JSONB NOT NULL DEFAULT '[]'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uq_datasets_id_project UNIQUE (id, project_id),
    CONSTRAINT uk_datasets_project_name UNIQUE (project_id, name),
    CONSTRAINT ck_datasets_file_type CHECK (file_type IN ('CSV', 'XLSX', 'XLS', 'JSON', 'YAML', 'XML'))
);

CREATE TABLE dataset_variable_mappings (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    test_case_id VARCHAR(128) NOT NULL,
    dataset_id VARCHAR(64) NOT NULL,
    variable_name VARCHAR(128) NOT NULL,
    column_name VARCHAR(128) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT fk_mappings_dataset_project FOREIGN KEY (dataset_id, project_id)
        REFERENCES datasets (id, project_id) ON DELETE RESTRICT,
    CONSTRAINT uk_dataset_mappings_var UNIQUE (project_id, test_case_id, variable_name)
);

CREATE TABLE dataset_execution_snapshots (
    id VARCHAR(64) PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    dataset_id VARCHAR(64) NOT NULL REFERENCES datasets(id) ON DELETE RESTRICT,
    iteration_index INT NOT NULL,
    row_data_json JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uq_dataset_snapshots_iteration UNIQUE (execution_id, iteration_index)
);

-- ------------------------------------------------------------------------------
-- 8. High Availability, Outbox & Dead-Letter Infrastructure
-- ------------------------------------------------------------------------------

CREATE TABLE cluster_nodes (
    node_id VARCHAR(64) PRIMARY KEY,
    hostname VARCHAR(255) NOT NULL,
    ip_address VARCHAR(45) NOT NULL,
    http_port INT NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    started_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    last_heartbeat_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    metadata JSONB,
    CONSTRAINT ck_cluster_nodes_status CHECK (status IN ('ACTIVE', 'DRAINING', 'SHUTDOWN'))
);

CREATE TABLE scheduler_leases (
    name VARCHAR(64) PRIMARY KEY,
    owner_node_id VARCHAR(64) NOT NULL REFERENCES cluster_nodes(node_id) ON DELETE RESTRICT,
    acquired_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    renewed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE transactional_outbox (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    aggregate_type VARCHAR(64) NOT NULL,
    aggregate_id VARCHAR(64) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    payload JSONB NOT NULL,
    exchange_name VARCHAR(128) NOT NULL,
    routing_key VARCHAR(128) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    retry_count INT NOT NULL DEFAULT 0,
    attempt_count INT NOT NULL DEFAULT 0,
    claim_owner VARCHAR(64),
    claim_token UUID,
    claim_expires_at TIMESTAMPTZ,
    next_retry_at TIMESTAMPTZ,
    replayed_from_dlq_record_id UUID,
    event_timestamp TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    published_at TIMESTAMPTZ,
    last_error TEXT,
    CONSTRAINT ck_outbox_status CHECK (
        status IN ('PENDING', 'IN_FLIGHT', 'PUBLISHED', 'FAILED', 'DEAD_LETTER')
    )
);

CREATE INDEX idx_outbox_dispatch ON transactional_outbox (status, next_retry_at, created_at ASC) 
WHERE status IN ('PENDING', 'IN_FLIGHT', 'FAILED');

CREATE INDEX idx_outbox_expired_claims ON transactional_outbox (status, claim_expires_at, attempt_count)
WHERE status = 'IN_FLIGHT';

CREATE TABLE inbox_consumed_events (
    message_id VARCHAR(128) NOT NULL,
    consumer_name VARCHAR(128) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    payload_hash VARCHAR(64),
    event_timestamp TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    consumed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (message_id, consumer_name)
);

CREATE INDEX idx_inbox_consumed_at ON inbox_consumed_events (consumed_at ASC);

CREATE TABLE dlq_archive_records (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    original_message_id VARCHAR(128) NOT NULL,
    exchange_name VARCHAR(128) NOT NULL,
    routing_key VARCHAR(128) NOT NULL,
    failure_reason TEXT NOT NULL,
    encrypted_payload_storage_path VARCHAR(1024) NOT NULL,
    payload_sha256 VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ARCHIVED',
    replayed_at TIMESTAMPTZ,
    replayed_as_message_id UUID,
    replayed_by UUID REFERENCES users(id) ON DELETE SET NULL,
    replay_reason TEXT,
    discarded_at TIMESTAMPTZ,
    discarded_by UUID REFERENCES users(id) ON DELETE SET NULL,
    discard_reason TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uq_dlq_archive_original_message UNIQUE (original_message_id),
    CONSTRAINT ck_dlq_archive_records_status CHECK (status IN ('ARCHIVED', 'REPLAY_QUEUED', 'REPLAYED', 'DISCARDED'))
);

ALTER TABLE transactional_outbox 
ADD CONSTRAINT fk_outbox_replayed_dlq 
FOREIGN KEY (replayed_from_dlq_record_id) 
REFERENCES dlq_archive_records (id) ON DELETE SET NULL;

CREATE INDEX idx_outbox_replayed_from ON transactional_outbox (replayed_from_dlq_record_id)
WHERE replayed_from_dlq_record_id IS NOT NULL;

ALTER TABLE dlq_archive_records
ADD CONSTRAINT fk_dlq_replayed_as_message
FOREIGN KEY (replayed_as_message_id)
REFERENCES transactional_outbox (id) ON DELETE SET NULL;

-- Database-enforced immutability trigger for DLQ original failure evidence
CREATE OR REPLACE FUNCTION openautomate_system.protect_dlq_original_evidence()
RETURNS TRIGGER AS $$
BEGIN
    IF OLD.id IS DISTINCT FROM NEW.id OR
       OLD.original_message_id IS DISTINCT FROM NEW.original_message_id OR
       OLD.exchange_name IS DISTINCT FROM NEW.exchange_name OR
       OLD.routing_key IS DISTINCT FROM NEW.routing_key OR
       OLD.failure_reason IS DISTINCT FROM NEW.failure_reason OR
       OLD.encrypted_payload_storage_path IS DISTINCT FROM NEW.encrypted_payload_storage_path OR
       OLD.payload_sha256 IS DISTINCT FROM NEW.payload_sha256 OR
       OLD.created_at IS DISTINCT FROM NEW.created_at THEN
        RAISE EXCEPTION 'dlq_archive_records original evidence columns (id, original_message_id, exchange_name, routing_key, failure_reason, encrypted_payload_storage_path, payload_sha256, created_at) are strictly immutable'
            USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_protect_dlq_original_evidence
BEFORE UPDATE ON dlq_archive_records
FOR EACH ROW EXECUTE FUNCTION openautomate_system.protect_dlq_original_evidence();

-- Database-enforced deletion prevention for DLQ archive records
CREATE OR REPLACE FUNCTION openautomate_system.prevent_dlq_deletion()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'dlq_archive_records rows cannot be deleted; records must be resolved by setting status = ''DISCARDED'''
        USING ERRCODE = 'integrity_constraint_violation';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_prevent_dlq_deletion
BEFORE DELETE ON dlq_archive_records
FOR EACH STATEMENT EXECUTE FUNCTION openautomate_system.prevent_dlq_deletion();

-- Role privilege boundary: application role cannot delete or truncate archive records
REVOKE DELETE, TRUNCATE ON public.dlq_archive_records FROM openautomate_app;
GRANT SELECT, INSERT, UPDATE ON public.dlq_archive_records TO openautomate_app;
-- Note: trg_protect_dlq_original_evidence and trg_prevent_dlq_deletion enforce immutability against application roles (openautomate_app), protecting against application-level regressions, rogue services, and SQL injection. As standard in PostgreSQL, they do not prevent superusers (postgres) or schema owners with ALTER TABLE privileges from altering tables or disabling triggers.

CREATE TABLE infrastructure_incidents (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    fingerprint VARCHAR(128) NOT NULL,
    incident_type VARCHAR(64) NOT NULL,
    severity VARCHAR(32) NOT NULL,
    source_service VARCHAR(128) NOT NULL,
    title VARCHAR(255) NOT NULL,
    description TEXT NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'OPEN',
    acknowledged_by UUID REFERENCES users(id) ON DELETE SET NULL,
    acknowledged_at TIMESTAMPTZ,
    resolved_by UUID REFERENCES users(id) ON DELETE SET NULL,
    resolved_at TIMESTAMPTZ,
    resolution_notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_infrastructure_incidents_fingerprint UNIQUE (fingerprint),
    CONSTRAINT ck_infrastructure_incidents_status CHECK (
        status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING', 'RESOLVED', 'CLOSED')
    ),
    CONSTRAINT ck_infrastructure_incidents_severity CHECK (
        severity IN ('INFO', 'WARNING', 'CRITICAL', 'FATAL')
    )
);

CREATE INDEX idx_infrastructure_incidents_status ON infrastructure_incidents (status, severity, created_at DESC);
```

---

## 4. Transactional Outbox & Inbox Engines

### 4.1 Transactional Outbox Pattern & Complete Recoverable Workflow

When a domain state mutation occurs (e.g. execution created, cancelled, or completed), the business record and the corresponding AMQP dispatch event are committed in the **exact same database transaction**:

```sql
BEGIN;
-- 1. Mutate business state
INSERT INTO executions (
    id, project_id, test_case_id, test_case_name, status, created_at
) VALUES (
    :executionId, :projectId, :testCaseId, :testCaseName, 'QUEUED', clock_timestamp()
);

-- 2. Stage AMQP message in transactional outbox
INSERT INTO transactional_outbox (
    aggregate_type, aggregate_id, event_type, exchange_name, routing_key, payload, event_timestamp
) VALUES (
    'EXECUTION', :executionId, 'EXECUTION_DISPATCH',
    'openautomate.execution.direct', 'execution.dispatch.chromium', :eventPayload, clock_timestamp()
);
COMMIT;
```

#### Outbox AMQP Publication Envelope Format:

When staging events into `transactional_outbox`, the payload adheres strictly to the CloudEvents v1.0 JSON specification. The standard CloudEvents `time` attribute (ISO 8601 / RFC 3339 UTC string) serves as the canonical event timestamp in the AMQP envelope, directly mapped 1:1 from `transactional_outbox.event_timestamp` (`TIMESTAMPTZ`). Custom attribute names with underscores (e.g., `event_timestamp`) are prohibited by the CloudEvents v1.0 attribute specification (`^[a-z0-9]+$`) and are not used.

```json
{
  "specversion": "1.0",
  "id": "e4f8b2c1-8d2a-4f5b-9c3e-7a1b2c3d4e5f",
  "source": "https://openautomate.io/control-plane",
  "type": "io.openautomate.execution.dispatch",
  "time": "2026-11-07T12:00:00.000000Z",
  "datacontenttype": "application/json",
  "data": {
    "executionId": "exec-9921",
    "projectId": "proj-alpha",
    "browser": "chromium",
    "replayedFromMessageId": null
  }
}
```

> [!NOTE]
> The `OutboxRelayService` validates that the envelope `time` matches `transactional_outbox.event_timestamp` and sets AMQP `BasicProperties.timestamp` to `Date.from(event_timestamp.toInstant())`. Consumers parse `time` directly from the CloudEvents JSON envelope and evaluate the 7-day message age horizon rule.

#### Outbox Publisher Relay Protocol:

The Control Plane runs a dedicated `OutboxRelayService` on a lightweight virtual thread. To guarantee durability, prevent broker flooding, and decouple database locks from external network latency, the service employs a **non-transactional orchestrator architecture**:

1. **Non-Transactional Orchestration Service**:
   `OutboxRelayService` and `OutboxExpiredClaimSweeper` are non-transactional orchestration beans (annotated with `@Service`, with NO class-level `@Transactional` and NO ambient transaction on the run loop). They coordinate the workflow by delegating short, atomic database operations to a dedicated transactional collaborator (`OutboxTransactionCoordinator` via Spring `TransactionTemplate` or `@Transactional(propagation = Propagation.REQUIRES_NEW)` methods on a separate bean).
2. **Explicit Multi-Transaction Lifecycle**:
   - **Transaction 1 (Claim)**: Atomic batch claim commits immediately, returning detached DTOs and releasing all PostgreSQL row locks before slow external I/O begins.
   - **External I/O (Non-Transactional)**: The orchestrator performs network AMQP dispatch or filesystem encryption with **zero open database transactions, zero active connections, and zero row locks held**. HikariCP connection pool exhaustion is completely prevented.
   - **Transaction 2 (Terminal Transition)**: For each completed operation, the orchestrator invokes a short, independent database transaction that executes fenced transitions and verifies exact CTE return counts.

The relay executes a 7-step recoverable protocol structured across these explicit boundaries:

1. **Single-Statement Atomic Claim with Non-Blocking Selection (Transaction 1: Claim Transaction)**:
   The relay scans for eligible records using `FOR UPDATE SKIP LOCKED`, transitions them to `IN_FLIGHT`, assigns a fresh claim token and lease, increments `attempt_count`, and returns publication fields including the relational `replayed_from_dlq_record_id` in a single atomic SQL statement executed within an isolated, short-lived database transaction:
   ```sql
   BEGIN;
   WITH eligible_events AS (
       SELECT id
       FROM transactional_outbox
       WHERE (status = 'PENDING' AND (next_retry_at IS NULL OR next_retry_at <= clock_timestamp()))
          OR (status = 'FAILED' AND retry_count < 5 AND (next_retry_at IS NULL OR next_retry_at <= clock_timestamp()))
          OR (status = 'IN_FLIGHT' AND claim_expires_at <= clock_timestamp() AND attempt_count < 10)
       ORDER BY created_at ASC
       LIMIT 100
       FOR UPDATE SKIP LOCKED
   )
   UPDATE transactional_outbox o
   SET status = 'IN_FLIGHT',
       claim_owner = :relayNodeId,
       claim_token = gen_random_uuid(),
       claim_expires_at = clock_timestamp() + INTERVAL '30 seconds',
       attempt_count = o.attempt_count + 1
   FROM eligible_events e
   WHERE o.id = e.id
   RETURNING o.id, o.claim_token, o.event_timestamp, o.exchange_name, o.routing_key, o.event_type, 
             o.payload, o.replayed_from_dlq_record_id, o.attempt_count, o.retry_count;
   COMMIT;
   ```
   This claim transaction commits immediately, releasing all PostgreSQL row locks and returning the database connection to the pool before slow external network I/O begins.

2. **Claim Token Retention & Fencing**:
   The relay retains the returned `claim_token` in memory. Every subsequent transition (`PUBLISHED`, `FAILED`, `DEAD_LETTER`) MUST include `WHERE id = :id AND claim_token = :claimToken AND claim_owner = :relayNodeId`. If a lease expires and another relay reclaims the record, a stale relay's late response will affect 0 rows and be safely discarded.

3. **Network AMQP Dispatch & Unroutable Detection (Non-Transactional External I/O)**:
   Executed strictly outside of any database transaction (zero database connections or row locks are held during network I/O). The relay publishes the staged JSON payload with `mandatory = true` using a channel with Publisher Confirms enabled (`channel.confirmSelect()`). The message properties include `messageId` set to outbox `id`, timestamp set to outbox `event_timestamp`, and delivery mode `2` (persistent).
   - **Publisher Confirm vs. Routing**: A broker ACK confirms physical receipt and disk persistence by RabbitMQ. It does **not** prove that the message was routed to an active queue. With `mandatory = true`, if no queue binding matches `routing_key`, RabbitMQ returns a `basic.return` event before issuing ACK.
   - The relay registers a `ReturnListener`. If `basic.return` is triggered, the event is treated as an unroutable failure (`UNROUTABLE_NO_MATCHING_QUEUE`), preventing a false `PUBLISHED` transition.

4. **Fenced Broker Acknowledgment (ACK), Gated DLQ Lifecycle & Transactional Audit (Transaction 2: Completion Transition)**:
   Upon receiving a confirmed broker ACK without unroutable returns, the relay marks the record published in a short, independent database transaction. If the outbox row originated from an operator DLQ replay (`replayed_from_dlq_record_id IS NOT NULL`), the transaction transitions the parent record in `dlq_archive_records` from `REPLAY_QUEUED` to `REPLAYED` and inserts an immutable audit event (`DLQ_MESSAGE_REPLAYED`) into `security_audit_events`.
   
   To eliminate stale-relay corruption, both the parent DLQ transition and the audit record insertion are **strictly gated** on the outbox publication transition succeeding. Furthermore, the transaction boundary is owned by the application service (via Spring `TransactionTemplate` or explicit connection control), so `COMMIT` occurs only **after** the application validates all returned CTE row counts:
   ```sql
   -- Executed within an isolated TransactionTemplate callback:
   WITH published_outbox AS (
       UPDATE transactional_outbox 
       SET status = 'PUBLISHED',
           published_at = clock_timestamp(),
           claim_token = NULL,
           claim_expires_at = NULL,
           claim_owner = NULL,
           last_error = NULL
       WHERE id = :id 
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
   -- Programmatic COMMIT occurs only after count validation passes below
   ```

   - **Programmatic Transaction Boundary & Pre-Commit Count Validation**:
     The query returns a single projection row. The application inspects the counts **inside the active transaction callback before commit**:
     ```java
     return transactionTemplate.execute(status -> {
         AckProjection counts = outboxRepository.executeFencedAckTransition(id, claimToken, relayNodeId);

         // Case 1: Fenced Out (Lease expired or reclaimed by another node)
         if (counts.outboxUpdatedCount() == 0) {
             // Zero rows mutated across all tables. Safe clean return.
             return RelayAckResult.FENCED_OUT;
         }

         // Case 2: Ordinary Outbox Event (replayed_from_dlq_record_id IS NULL)
         if (replayedFromDlqRecordId == null) {
             if (counts.outboxUpdatedCount() == 1 && counts.dlqUpdatedCount() == 0 && counts.auditInsertedCount() == 0) {
                 return RelayAckResult.SUCCESS; // Normal return -> transaction commits
             }
             status.setRollbackOnly();
             throw new InconsistentLifecycleStateException(
                 "Ordinary outbox ACK touched unexpected DLQ or audit records: " + counts);
         }

         // Case 3: Replayed Outbox Event (replayed_from_dlq_record_id IS NOT NULL)
         if (counts.outboxUpdatedCount() == 1 && counts.dlqUpdatedCount() == 1 && counts.auditInsertedCount() == 1) {
             return RelayAckResult.SUCCESS; // Normal return -> transaction commits
         }

         // Inconsistent state: parent DLQ or audit insert failed
         status.setRollbackOnly();
         throw new InconsistentLifecycleStateException(
             "Replayed outbox ACK failed to transition parent DLQ to REPLAYED or insert audit record: " + counts);
     });
     ```
   - **Rollback Guarantee**: If `replayed_from_dlq_record_id IS NOT NULL` and `dlq_updated_count != 1` (e.g. parent DLQ record was not in `REPLAY_QUEUED` status) or `audit_inserted_count != 1`, `status.setRollbackOnly()` is invoked, rolling back the transaction completely. This guarantees that `transactional_outbox` is **never** committed as `PUBLISHED` while the parent DLQ record remains stranded in `REPLAY_QUEUED`.
   - **Audit Gating & Truthful System Actor Attribution**:
     Because `ins_audit` is driven by `FROM updated_dlq u CROSS JOIN published_outbox p`, no audit event is ever created if the relay is fenced out (`published_outbox` = 0) or if the event is an ordinary outbox event (`updated_dlq` = 0). For confirmed replay publications:
     - `actor_user_id`: Set to `NULL` because the network ACK publication is executed autonomously by the relay daemon, not by a human user.
     - `actor_username`: Set to `'system:outbox-relay'` to unambiguously identify the system actor.
     - `client_ip`: Set to `NULL` (truthfully reflecting that no client HTTP connection initiated this background action, satisfying `ck_security_audit_client_ip`).
     - `metadata`: Explicitly preserves `'initiated_by_user_id', u.replayed_by` to maintain complete provenance back to the human operator who initiated the replay without falsely claiming they published the event.
   - **Semantics of `REPLAYED`**: `REPLAYED` status strictly denotes that the replayed event has been **republished and durably accepted by the RabbitMQ broker** (confirmed broker ACK received). It does **not** denote that downstream test execution or Playwright browser actions have completed. End-to-end test execution outcome is tracked independently in `executions.status` (`PASSED`, `FAILED`, `ERROR`).

5. **Publication Retry Exhaustion & Backoff (Failure Handler)**:
   When publishing fails (NACK, timeout, unroutable return), the relay evaluates `retry_count + 1` in an independent transaction:
   - **Case A: Below Retry Threshold (`retry_count + 1 < 5`)**:
     The relay records failure, increments `retry_count`, and schedules exponential backoff:
     ```sql
     BEGIN;
     UPDATE transactional_outbox 
     SET status = 'FAILED',
         retry_count = retry_count + 1,
         next_retry_at = clock_timestamp() + (POWER(2, LEAST(retry_count + 1, 6)) * INTERVAL '1 second'),
         claim_token = NULL,
         claim_expires_at = NULL,
         claim_owner = NULL,
         last_error = :errorMessage
     WHERE id = :id AND claim_token = :claimToken AND claim_owner = :relayNodeId;
     COMMIT;
     ```
   - **Case B: Reached Retry Threshold (`retry_count + 1 >= 5`)**:
     The relay executes the **Shared Durable Archival Contract** immediately in the same failure step, ensuring exhausted events are never left as unclaimable `FAILED` rows.

6. **Shared Durable Archival Contract (Fenced Dead-Letter Transition)**:
   Whenever an outbox event reaches terminal exhaustion (either through 5 failed publication attempts in the relay or through 10 expired claims in the sweeper), the system executes a uniform, secure, 6-stage archival contract:
   - **Stage 1 (Payload Acquisition)**: Extract the raw JSON payload from `transactional_outbox.payload` retained in memory from the claim.
   - **Stage 2 (Streaming Encryption & Collision-Safe Persistent Storage Write)**: Encrypt the payload using AES-256-GCM with the cluster storage root key (loaded securely from Vault/HSM). Stream the encrypted bytes to a unique temporary file at `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/<original_message_id>.<claim_token>.tmp`. Upon complete write and flush, atomically rename (`ATOMIC_MOVE`) the file to its final claim-token-specific path at `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/<original_message_id>.<claim_token>.enc`. Using claim-token-specific filenames ensures that a late write by a stale claimant whose lease expired can never overwrite or corrupt the archive file written by a subsequent winning claimant. The final path `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/<original_message_id>.<claim_token>.enc` is passed directly to Stage 4 to be recorded in `dlq_archive_records.encrypted_payload_storage_path`.
   - **Stage 3 (Streaming SHA-256 Digest Computation)**: Compute the streaming SHA-256 hex digest incrementally over the unencrypted payload bytes during encryption to guarantee data integrity.
   - **Stage 4 (Atomic Fenced Database Transition — Transaction 2)**: Execute an atomic data-modifying CTE query in an independent transaction. If the event is an ordinary outbox event, insert into `dlq_archive_records`. If the event was a replayed event (`replayed_from_dlq_record_id IS NOT NULL`), revert the parent DLQ record from `REPLAY_QUEUED` back to `ARCHIVED` (with failure diagnostics). In all cases, the CTE projects explicit row counts via an outer `SELECT`:
     ```sql
     -- Executed within an isolated TransactionTemplate callback:
     WITH failed_outbox AS (
         UPDATE transactional_outbox
         SET status = 'DEAD_LETTER',
             retry_count = retry_count + 1,
             claim_token = NULL,
             claim_expires_at = NULL,
             claim_owner = NULL,
             last_error = :errorMessage
         WHERE id = :id 
           AND claim_token = :claimToken 
           AND claim_owner = :relayNodeId
         RETURNING id, replayed_from_dlq_record_id, exchange_name, routing_key, event_type
     ),
     ins_dlq AS (
         -- For ordinary outbox events: create a new archive record
         INSERT INTO dlq_archive_records (
             id, original_message_id, exchange_name, routing_key, failure_reason,
             encrypted_payload_storage_path, payload_sha256, status, created_at
         )
         SELECT gen_random_uuid(), f.id::text, f.exchange_name, f.routing_key, :errorMessage,
                :encryptedStoragePath, :payloadSha256, 'ARCHIVED', clock_timestamp()
         FROM failed_outbox f
         WHERE f.replayed_from_dlq_record_id IS NULL
         ON CONFLICT (original_message_id) DO NOTHING
         RETURNING id
     ),
     revert_dlq AS (
         -- For replayed outbox events: revert parent record to ARCHIVED for re-triage
         -- Diagnostics are appended strictly to replay_reason, keeping failure_reason immutable
         UPDATE dlq_archive_records r
         SET status = 'ARCHIVED',
             replay_reason = COALESCE(r.replay_reason, '') || E'\n[Replay Publication Failed]: ' || :errorMessage
         FROM failed_outbox f
         WHERE r.id = f.replayed_from_dlq_record_id
           AND r.status = 'REPLAY_QUEUED'
         RETURNING r.id
     ),
     ins_incident AS (
         INSERT INTO infrastructure_incidents (
             id, fingerprint, incident_type, severity, source_service, title, description, status, created_at, updated_at
         )
         SELECT gen_random_uuid(), 'OUTBOX_DEAD_LETTER:' || f.id::text, 'OUTBOX_DEAD_LETTER', 'WARNING',
                'OutboxRelayService', 'Transactional Outbox Event Dead-Lettered: ' || f.event_type,
                :errorMessage, 'OPEN', clock_timestamp(), clock_timestamp()
         FROM failed_outbox f
         ON CONFLICT (fingerprint) DO UPDATE 
         SET updated_at = clock_timestamp(), description = EXCLUDED.description
         RETURNING id
     )
     SELECT 
         (SELECT count(*) FROM failed_outbox) AS outbox_updated_count,
         (SELECT count(*) FROM ins_dlq) AS dlq_inserted_count,
         (SELECT count(*) FROM revert_dlq) AS dlq_reverted_count,
         (SELECT count(*) FROM ins_incident) AS incident_count;
     -- Programmatic COMMIT occurs only after count validation passes below
     ```
     - **Programmatic Transaction Boundary & Pre-Commit Count Validation Matrix**:
       The query is executed within a programmatic transaction callback (`TransactionTemplate.execute(status -> { ... })`). Commit occurs programmatically only **after** the caller validates the returned count projection:
       ```java
       return transactionTemplate.execute(status -> {
           ArchivalProjection counts = outboxRepository.executeFencedArchivalTransition(
               id, claimToken, relayNodeId, errorMessage, encryptedStoragePath, payloadSha256);

           // Case 1: Fenced Out (Lease expired or reclaimed by another node)
           if (counts.outboxUpdatedCount() == 0) {
               // Zero rows mutated across all tables. Safe clean return.
               return ArchivalResult.FENCED_OUT;
           }

           // Case 2: Ordinary Outbox Event Dead-Lettered (replayed_from_dlq_record_id IS NULL)
           if (replayedFromDlqRecordId == null) {
               // Expect 1 new DLQ archive record (or 0 if idempotent duplicate) and 1 incident record
               if (counts.outboxUpdatedCount() == 1 && counts.dlqRevertedCount() == 0 && counts.incidentCount() == 1) {
                   return ArchivalResult.SUCCESS; // Normal return -> transaction commits
               }
               status.setRollbackOnly();
               throw new InconsistentLifecycleStateException(
                   "Ordinary dead-letter archival violated count expectations: " + counts);
           }

           // Case 3: Replayed Outbox Event Dead-Lettered (replayed_from_dlq_record_id IS NOT NULL)
           // Parent DLQ record MUST revert from REPLAY_QUEUED to ARCHIVED; no new DLQ record is inserted
           if (counts.outboxUpdatedCount() == 1 && counts.dlqInsertedCount() == 0 && 
               counts.dlqRevertedCount() == 1 && counts.incidentCount() == 1) {
               return ArchivalResult.SUCCESS; // Normal return -> transaction commits
           }

           // Rollback Condition: parent DLQ record failed to revert (e.g. not in REPLAY_QUEUED)
           status.setRollbackOnly();
           throw new InconsistentLifecycleStateException(
               "Replayed dead-letter archival failed to revert parent DLQ record: " + counts);
       });
       ```
     - **Immutability of Original Failure Evidence**: In `revert_dlq`, original failure evidence (`failure_reason`, original storage path, SHA-256 digest, creation timestamp) is strictly immutable. Replay failure diagnostics are appended exclusively to `replay_reason`.
   - **Stage 5 (Storage Failure vs. Database Failure Recovery)**:
     - *If disk write fails*: The database transaction is NOT executed; the outbox row remains in `IN_FLIGHT` until lease expiry (or retry backoff); an alert is raised; payload remains intact in PostgreSQL.
     - *If disk write succeeds but database transaction aborts or is fenced out*: The written `<original_message_id>.<claim_token>.enc` file on disk is an unreferenced orphan because no database record references it. The background storage reconciliation service prunes unreferenced `.enc` files older than 24 hours. A subsequent claimant generates a new `claim_token` and writes to `<original_message_id>.<new_claim_token>.enc`, eliminating any file collisions.
     - *Stale relay or concurrent sweeper race*: Protected by `claim_token`, `claim_owner`, and `uq_dlq_archive_original_message`. If the outbox row was already claimed or updated by another node, `failed_outbox` affects 0 rows, resulting in 0 inserts into `dlq_archive_records` and 0 inserts into `infrastructure_incidents`.
   - **Stage 6 (Operator Decryption & Replay Protocol)**: The Admin Operations Center retrieves the archive file using the exact path stored in `dlq_archive_records.encrypted_payload_storage_path` (`${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/<original_message_id>.<claim_token>.enc`), decrypts using AES-256-GCM, validates the decrypted payload's SHA-256 digest against `dlq_archive_records.payload_sha256`, and displays the payload to authorized operators for replay.

7. **Expired Claim Sweeper Protocol (Claim-Attempt Exhaustion & Fenced Recovery)**:
   Records in `IN_FLIGHT` whose lease has expired (`claim_expires_at <= clock_timestamp()`) and whose `attempt_count >= 10` are excluded from ordinary relay queries to prevent crash loops. A dedicated background task (`OutboxExpiredClaimSweeper`) runs every 60 seconds using a strict three-phase batch protocol that guarantees complete lease fencing and releases database locks before storage I/O:
   - **Phase 1: Atomic Durable Sweeper Claim (Transaction 1: Immediate Commit)**:
     The sweeper claims a batch of expired, exhausted records by generating a unique sweeper claim token and advancing the lease under `FOR UPDATE SKIP LOCKED` in an isolated database transaction (`OutboxTransactionCoordinator`). This query commits immediately, releasing row locks before external storage I/O begins:
     ```sql
     BEGIN;
     WITH eligible_expired AS (
         SELECT id
         FROM transactional_outbox
         WHERE status = 'IN_FLIGHT' 
           AND claim_expires_at <= clock_timestamp() 
           AND attempt_count >= 10
         ORDER BY created_at ASC
         LIMIT 100
         FOR UPDATE SKIP LOCKED
     )
     UPDATE transactional_outbox o
     SET claim_token = gen_random_uuid(),
         claim_owner = :sweeperNodeId,
         claim_expires_at = clock_timestamp() + INTERVAL '60 seconds',
         attempt_count = o.attempt_count + 1
     FROM eligible_expired e
     WHERE o.id = e.id
     RETURNING o.id, o.claim_token, o.exchange_name, o.routing_key, o.event_type, 
               o.payload, o.replayed_from_dlq_record_id, o.attempt_count;
     COMMIT;
     ```
   - **Phase 2: External Storage Encryption & Collision-Safe Write (Zero Database Locks Held)**:
     For each claimed record, the sweeper stream-encrypts the raw JSON `payload` using AES-256-GCM directly to a unique temporary file at `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/<id>.<sweeperClaimToken>.tmp` and calculates the streaming SHA-256 digest. Upon completion, the sweeper atomically renames (`ATOMIC_MOVE`) the temporary file to its final claim-token-specific path at `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/<id>.<sweeperClaimToken>.enc`. No database row locks or connections are held during this phase. Because the final destination filename incorporates the unique `:sweeperClaimToken`, concurrent or superseded sweepers never overwrite each other's files.
   - **Phase 3: Conditional Fenced Terminal Database Transition (Transaction 2: Transition Transaction)**:
     With the encrypted payload persisted and hashed, the sweeper executes the fenced terminal transition in an independent database transaction, requiring an exact match on `id`, `claim_token = :sweeperClaimToken`, and `claim_owner = :sweeperNodeId`. The CTE projects exact modified row counts:
     ```sql
     -- Executed within an isolated TransactionTemplate callback:
     WITH dead_letter_claim AS (
         UPDATE transactional_outbox
         SET status = 'DEAD_LETTER',
             claim_token = NULL,
             claim_expires_at = NULL,
             claim_owner = NULL,
             last_error = 'EXCEEDED_MAX_CLAIM_ATTEMPTS_RELAY_CRASH_LOOP (attempt_count=' || attempt_count || ')'
         WHERE id = :id 
           AND claim_token = :sweeperClaimToken
           AND claim_owner = :sweeperNodeId
         RETURNING id, replayed_from_dlq_record_id, exchange_name, routing_key, event_type
     ),
     ins_dlq AS (
         INSERT INTO dlq_archive_records (
             id, original_message_id, exchange_name, routing_key, failure_reason,
             encrypted_payload_storage_path, payload_sha256, status, created_at
         )
         SELECT gen_random_uuid(), d.id::text, d.exchange_name, d.routing_key, 
                'EXCEEDED_MAX_CLAIM_ATTEMPTS_RELAY_CRASH_LOOP', 
                :encryptedStoragePath, :payloadSha256, 'ARCHIVED', clock_timestamp()
         FROM dead_letter_claim d
         WHERE d.replayed_from_dlq_record_id IS NULL
         ON CONFLICT (original_message_id) DO NOTHING
         RETURNING id
     ),
     revert_dlq AS (
         -- For replayed outbox events: revert parent record to ARCHIVED for re-triage
         -- Diagnostics are appended strictly to replay_reason, keeping failure_reason immutable
         UPDATE dlq_archive_records r
         SET status = 'ARCHIVED',
             replay_reason = COALESCE(r.replay_reason, '') || E'\n[Replay Sweeper Crash Loop]: Exceeded 10 claim attempts'
         FROM dead_letter_claim c
         WHERE r.id = c.replayed_from_dlq_record_id
           AND r.status = 'REPLAY_QUEUED'
         RETURNING r.id
     ),
     ins_incident AS (
         INSERT INTO infrastructure_incidents (
             id, fingerprint, incident_type, severity, source_service, title, description, status, created_at, updated_at
         )
         SELECT gen_random_uuid(), 'OUTBOX_DEAD_LETTER:' || d.id::text, 'OUTBOX_DEAD_LETTER', 'WARNING',
                'OutboxExpiredClaimSweeper', 'Transactional Outbox Relay Crash Loop Dead-Lettered: ' || d.event_type,
                'Event exceeded 10 claim attempts without broker ACK', 'OPEN', clock_timestamp(), clock_timestamp()
         FROM dead_letter_claim d
         ON CONFLICT (fingerprint) DO UPDATE 
         SET updated_at = clock_timestamp(), description = EXCLUDED.description
         RETURNING id
     )
     SELECT 
         (SELECT count(*) FROM dead_letter_claim) AS outbox_updated_count,
         (SELECT count(*) FROM ins_dlq) AS dlq_inserted_count,
         (SELECT count(*) FROM revert_dlq) AS dlq_reverted_count,
         (SELECT count(*) FROM ins_incident) AS incident_count;
     -- Programmatic COMMIT occurs only after count validation passes below
     ```
   - **Sweeper Execution Guarantees & Crash Recovery**:
     1. **Precise CTE Row Count Assertion & Programmatic Pre-Commit Validation Matrix**:
        The sweeper executes the CTE query within a programmatic transaction callback (`TransactionTemplate.execute(status -> { ... })`) and validates the returned count projection before commit:
        - **Case 1: Fenced Out (`outbox_updated_count == 0`)**: The sweeper's 60-second lease expired during encryption and another sweeper node reclaimed the row. All CTE counts (`dlq_inserted_count`, `dlq_reverted_count`, `incident_count`) are 0. The transaction exits cleanly without mutation; the unreferenced `.enc` file written to disk is pruned by background orphan cleanup after 24 hours.
        - **Case 2: Ordinary Outbox Event Dead-Lettered (`replayed_from_dlq_record_id IS NULL`)**: Assert `outbox_updated_count == 1`, `dlq_inserted_count == 1` (or 0 if duplicate), `dlq_reverted_count == 0`, and `incident_count == 1`. If `dlq_reverted_count != 0` or `incident_count != 1`, invoke `status.setRollbackOnly()` and throw `InconsistentLifecycleStateException`.
        - **Case 3: Replayed Outbox Event Dead-Lettered (`replayed_from_dlq_record_id IS NOT NULL`)**: Assert `outbox_updated_count == 1`, `dlq_inserted_count == 0`, `dlq_reverted_count == 1`, and `incident_count == 1`.
          **Rollback Condition**: If `dlq_reverted_count != 1` (e.g. parent DLQ record was not in `REPLAY_QUEUED`), invoke `status.setRollbackOnly()` and throw `InconsistentLifecycleStateException`, ensuring the transaction rolls back completely.
        - **Immutability of Original Failure Evidence**: In `revert_dlq`, original failure evidence (`failure_reason`, original payload storage path, SHA-256 digest, creation timestamp) is strictly immutable. Sweeper crash loop diagnostics are appended exclusively to `replay_reason`.
     2. **Crash in Phase 1 (Before Commit)**: PostgreSQL rolls back the claim transaction. The record remains `IN_FLIGHT` with its previous lease.
     3. **Crash in Phase 2 (During Encryption)**: The database claim committed in Phase 1 remains intact. After 60 seconds, `claim_expires_at <= clock_timestamp()` becomes true again, and the next sweeper execution re-claims the row with a new `claim_token`. Any unreferenced `.tmp` files are pruned by the daily storage maintenance task.
     4. **Crash in Phase 2 (After File Write, Before Phase 3 Commit)**: The file exists at `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/<id>.<sweeperClaimToken>.enc`. The outbox row remains in `IN_FLIGHT`. After 60 seconds, the next sweeper reclaims the row with a new token (`<newClaimToken>`), writes to `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/<id>.<newClaimToken>.enc`, and completes Phase 3 referencing the new path. The unreferenced file `<id>.<sweeperClaimToken>.enc` is safely pruned after 24 hours by the background storage reconciler.
     5. **Crash in Phase 3 (During Database Transition)**: The database transaction aborts. The outbox row remains in `IN_FLIGHT` with lease expiry at 60 seconds. The next sweeper run safely reclaims and completes the transition.
     6. **Stale Sweeper File Collision Prevention**: Because storage writes use unique claim-token-specific destination filenames (`<id>.<claim_token>.enc`), a stale sweeper delayed by GC pause or slow I/O that finishes late writes to its own token-specific filename. It can never overwrite or corrupt the winning sweeper's archive file.
     7. **Relay vs. Sweeper Isolation**: Ordinary relays exclusively query records with `attempt_count < 10` or non-expired claims; the sweeper exclusively claims records with `attempt_count >= 10` and `claim_expires_at <= clock_timestamp()`. Neither can supersede the other's active lease.
     8. **Archive Integrity**: The unique constraint `uq_dlq_archive_original_message` on `dlq_archive_records` guarantees that exactly one archive record can ever exist per original outbox message.

---

### 4.2 Inbox Pattern & Idempotent Consumer Workflow

Every AMQP consumer adheres to a strict 7-step transaction boundary to guarantee idempotent business effects within PostgreSQL and clean crash recovery:

```
[AMQP Delivery] ---> [DB Transaction Begin]
                          |
                          v
         [INSERT inbox_consumed_events ON CONFLICT DO NOTHING]
                          |
         +----------------+----------------+
         |                                 |
  [0 Rows Inserted]                 [1 Row Inserted]
  (Duplicate Message)               (New Unique Message)
         |                                 |
  [Commit Empty Tx]                 [Mutate Business Entities]
         |                                 |
         |                          [Commit DB Transaction]
         |                                 |
         +----------------+----------------+
                          |
                          v
                [channel.basicAck]
```

#### Consumer Processing Steps:
1. **Receive AMQP Delivery**: Consumer receives message with `deliveryTag`, `messageId`, `type`, payload, and standard CloudEvents `time` attribute.
2. **Begin Database Transaction**: Open an explicit PostgreSQL transaction (`@Transactional`).
3. **Atomic Consumption Claim**:
   ```sql
   INSERT INTO inbox_consumed_events (
       message_id, consumer_name, event_type, payload_hash, event_timestamp, consumed_at
   ) VALUES (
       :messageId, :consumerName, :eventType, :payloadHash, :eventTimestamp, clock_timestamp()
   ) ON CONFLICT (message_id, consumer_name) DO NOTHING;
   ```
   *(Note: `:eventTimestamp` is parsed from the CloudEvents canonical `time` attribute).*
4. **Evaluate Insertion Count**:
   - **Case A (`rowsUpdated == 0`)**: Message has already been consumed. Commit the empty transaction and immediately call `channel.basicAck(deliveryTag, false)`. Do not execute business mutations.
   - **Case B (`rowsUpdated == 1`)**: Message is new. Proceed to Step 5.
5. **Apply Business Mutations**: Mutate business entities (e.g. updating `executions.status`, recording `step_execution_results`, or updating worker assignments) within the **same transaction**.
6. **Commit Database Transaction**: Commit all business mutations and the inbox entry simultaneously.
7. **Broker Acknowledgment**: Only after the database transaction successfully commits, invoke `channel.basicAck(deliveryTag, false)`.

#### Scope of Delivery Guarantees & Non-Transactional Realities:
- **Idempotency Scope**: The inbox pattern provides idempotent guarantees strictly and exclusively for **relational database mutations within the PostgreSQL transaction**.
- **External Side Effects & Browser Non-Idempotency**: External side effects (e.g. dispatching HTTP webhooks, alerting PagerDuty, or executing Playwright browser actions) are outside the ACID database boundary. Physical browser actions (clicking buttons, submitting forms, navigating URLs) cannot be rolled back if a worker crashes before recording completion.
- **Interrupted Browser Executions (`OUTCOME_UNKNOWN`)**: If an execution worker crashes during an in-flight non-idempotent action (`STARTED`), the step is recorded as `OUTCOME_UNKNOWN` and the execution is transitioned to `ERROR`. Blind re-execution is strictly prohibited.

#### 7-Day Inbox Retention Horizon, DLQ Archive Immutability & Replay Audit Semantics:
- **7-Day Retention Window**: To prevent unbounded table growth, records in `inbox_consumed_events` older than 7 days are pruned during low-traffic windows via scheduled batch deletes or monthly table partitioning.
- **Strict Message Age Validation**: Consumers parse the canonical CloudEvents `time` attribute and reject any incoming message whose age exceeds 7 days (`clock_timestamp() - time > INTERVAL '7 days'`). Such messages are diverted to DLQ as expired (`MESSAGE_EXPIRED_BEYOND_RETENTION`) without executing business mutations. This rule is universally enforced.
- **Duality of DLQ Archive Immutability vs. Mutable Lifecycle Metadata**:
  OpenAutomate rigorously distinguishes immutable evidence from operational lifecycle state:
  1. **Immutable Original Message Evidence (`dlq_archive_records`)**:
     - `original_message_id`: The originating outbox UUID.
     - `exchange_name`, `routing_key`: The target AMQP destination.
     - `failure_reason`: The error or condition that triggered dead-lettering.
     - `encrypted_payload_storage_path`: The permanent filesystem path `${OPENAUTOMATE_ARTIFACTS_DIR}/dlq/<original_message_id>.<claim_token>.enc`.
     - `payload_sha256`: The cryptographic SHA-256 digest of the unencrypted payload.
     - `created_at`: The timestamp when the record entered DLQ.
     *These fields are strictly immutable and protected at the database level by the BEFORE UPDATE trigger `openautomate_system.protect_dlq_original_evidence()` and BEFORE DELETE trigger `openautomate_system.prevent_dlq_deletion()`. Direct modification of these columns or deletion of records by application roles (such as `openautomate_app`) is rejected with SQLSTATE `integrity_constraint_violation`. Note: This database-level enforcement protects against application-layer bugs, rogue microservices, and SQL injection under application roles, but like all PostgreSQL triggers, does not claim protection against superusers (`postgres`) or table owners with `ALTER TABLE` privileges.*
  2. **Mutable Operational Lifecycle Metadata (`dlq_archive_records`)**:
     - `status`: Transitions across a 4-state deterministic lifecycle: `'ARCHIVED'`, `'REPLAY_QUEUED'`, `'REPLAYED'`, `'DISCARDED'`.
       - `ARCHIVED`: Terminal dead-letter reached. Awaiting operator inspection and triage.
       - `REPLAY_QUEUED`: Operator initiates replay. A new outbox row is staged (`status = 'PENDING'`) with relational foreign key `replayed_from_dlq_record_id = :dlqRecordId`. The DLQ row transitions to `REPLAY_QUEUED` with `replayed_at`, `replayed_by`, `replay_reason`, and `replayed_as_message_id = :newOutboxId`. Competing replay or discard requests while in `REPLAY_QUEUED` are rejected with `409 Conflict`.
       - `REPLAYED`: When `OutboxRelayService` receives broker ACK (`channel.confirmSelect()`) and marks the new outbox event `PUBLISHED`, the relay executes a gated transition moving `dlq_archive_records` from `REPLAY_QUEUED` to `REPLAYED`.
         *Operational Meaning of `REPLAYED`*: In OpenAutomate, `REPLAYED` certifies that the event was **durably republished and accepted by the RabbitMQ broker** (confirmed broker ACK received). It does **not** denote that downstream test execution or Playwright browser actions have completed. End-to-end test execution progress and outcome are tracked independently in `executions.status` (`RUNNING`, `PASSED`, `FAILED`, `ERROR`).
       - `DISCARDED`: Operator discards the record with mandatory non-empty reason. Terminal resolution.
       - *Replay Failure Recovery*: If the replayed outbox event fails terminal publication (5 retries exhausted), the relay failure handler transitions `dlq_archive_records` from `REPLAY_QUEUED` back to `ARCHIVED` (appending failure diagnostics to `replay_reason`), allowing operator re-triage.
     - `replayed_at`, `replayed_as_message_id`, `replayed_by`, `replay_reason`: Recorded when replay is queued and completed.
     - `discarded_at`, `discarded_by`, `discard_reason`: Recorded when discarded.
     *These operational fields enable indexed queries, prevent duplicate replay attempts (`409 Conflict`), and link the DLQ row directly to the new outbox message.*
  3. **Append-Only Replay Audit History (`security_audit_events`)**:
     - In addition to updating the operational status on `dlq_archive_records`, every operator replay initiation, confirmed broker publication, and discard action appends an immutable, permanent row into `security_audit_events` (Table 10, protected by append-only database triggers):
       ```sql
       INSERT INTO security_audit_events (
           id, event_type, actor_user_id, actor_username, target_resource, target_id,
           client_ip, user_agent, description, metadata, created_at
       ) VALUES (
           gen_random_uuid(), 'DLQ_MESSAGE_REPLAY_QUEUED', :operatorUserId, :operatorUsername,
           'dlq_archive_records', :dlqRecordId::text,
           :clientIp, :userAgent,
           'Operator initiated DLQ message replay',
           jsonb_build_object(
               'original_message_id', :originalMessageId,
               'new_outbox_id', :newOutboxId,
               'replay_reason', :replayReason
           ),
           clock_timestamp()
       );
       ```
     *This ensures complete compliance auditability: the original DLQ payload evidence is immutable, the operational state tracks current status, and the security audit log records every operator action in an append-only ledger.*
     - **Dual Audit Trail Lifecycle**:
       - `DLQ_MESSAGE_REPLAY_QUEUED`: Logged at operator initiation (Transaction 1, Step 5), capturing human operator credentials (`actor_user_id = :operatorUserId`, `actor_username = :operatorUsername`), HTTP client IP (`client_ip = :clientIp`), timestamp, and justification.
       - `DLQ_MESSAGE_REPLAYED`: Logged transactionally at confirmed broker ACK publication (Transaction 2, §4.1 Step 4 via the `ins_audit` CTE), accurately recording `actor_user_id = NULL`, `actor_username = 'system:outbox-relay'`, `client_ip = NULL` (system daemon without HTTP connection), and preserving `metadata.initiated_by_user_id` for full operator lineage.
       - `DLQ_MESSAGE_DISCARDED`: Logged at operator discard action.
       - Terminal replay publication failure (`revert_dlq` in §4.1 Step 6 and §4.1.7 Phase 3) does NOT log a publication-success audit event; instead, failure diagnostics are appended strictly to `replay_reason` (leaving original `failure_reason` intact under trigger enforcement) and an incident is registered in `infrastructure_incidents`.
- **Operator-Initiated Replay Workflow**:
  1. Operator with `ROLE_DEV_ADMIN` provides a mandatory non-empty text justification (`replay_reason`).
  2. Control Plane queries `dlq_archive_records WHERE id = :id FOR UPDATE`. It verifies `status = 'ARCHIVED'`. If currently `REPLAY_QUEUED`, `REPLAYED`, or `DISCARDED`, it rejects the request immediately with `409 Conflict`.
  3. Control Plane inserts a **NEW event into `transactional_outbox`** (`status = 'PENDING'`) with `id = gen_random_uuid()`, `event_timestamp = clock_timestamp()`, relational foreign key `replayed_from_dlq_record_id = :dlqRecordId`, and CloudEvents payload metadata referencing `replayedFromMessageId = :originalMessageId`.
  4. Control Plane updates `dlq_archive_records` setting `status = 'REPLAY_QUEUED'`, `replayed_at = clock_timestamp()`, `replayed_by = :operatorUserId`, `replay_reason = :replayReason`, and `replayed_as_message_id = :newOutboxId`.
  5. Control Plane appends an immutable audit entry to `security_audit_events` (`event_type = 'DLQ_MESSAGE_REPLAY_QUEUED'`).
  6. The database transaction commits.
  7. When `OutboxRelayService` subsequently claims and publishes the new event and receives confirmed broker ACK, it executes the gated CTE in §4.1 Step 4, marking the outbox event `PUBLISHED`, transitioning `dlq_archive_records` from `REPLAY_QUEUED` to `REPLAYED`, and transactionally inserting `DLQ_MESSAGE_REPLAYED` into `security_audit_events`.
  8. Because the new outbox message carries `event_timestamp = clock_timestamp()` (~0 seconds old), consumers process it through standard inbox deduplication without violating the 7-day retention horizon.

#### RabbitMQ TTL, Quorum Delivery Limits & Monitoring Guarantees:
- **Queue Message TTL (`x-message-ttl: 86400000`)**: Configures RabbitMQ to discard or dead-letter unconsumed messages after 24 hours. This sets an upper expiration ceiling for messages in queues with no active consumers, but does not guarantee messages are consumed within several hours if consumers are backlogged or offline.
- **Quorum Queue Delivery Limits (`x-delivery-limit: 3`)**: Limits redelivery attempts for unacknowledged, rejected, or timed-out messages. Once a message is delivered and rejected 3 times, RabbitMQ moves it to the dead-letter exchange (`openautomate.execution.dlx`). This prevents poison-pill message loops across consumers.
- **Operational Monitoring (Observability Primitives)**: Because queue TTL and delivery limits do not prevent message aging in slowly draining queues, Grafana Alertmanager monitors queue depth and message age thresholds ($T_{\text{age}} > 2\text{ hours}$ triggers warning; $T_{\text{age}} > 12\text{ hours}$ triggers critical alert). This ensures operator intervention well before the 7-day inbox retention horizon is approached.

---

## 5. Authoritative Concurrency Quotas & Slot Reservations

OpenAutomate manages execution concurrency authoritatively in PostgreSQL. Quota allocation, release, and reconciliation enforce exact limits without defensive drift.

### 5.1 Sole Authoritative Quota Allocation Function

To prevent conflicting concurrency logic across client layers, `openautomate_system.allocate_concurrency_reservation` is designated as the **sole authoritative allocation engine**.

```sql
CREATE OR REPLACE FUNCTION openautomate_system.allocate_concurrency_reservation(
    p_project_id VARCHAR(64),
    p_execution_id VARCHAR(64),
    p_suite_execution_id VARCHAR(64) DEFAULT NULL,
    p_claim_generation BIGINT DEFAULT 1
) RETURNS UUID AS $$
DECLARE
    v_reservation_id UUID;
    v_existing_project_id VARCHAR(64);
    v_existing_status VARCHAR(32);
    v_max_concurrency INT;
    v_allocated INT;
BEGIN
    -- Step 1 (Canonical Order Position 4): Explicitly Verify and Lock Project Parent Row (FOR KEY SHARE)
    PERFORM 1 FROM public.projects 
    WHERE id = p_project_id 
    FOR KEY SHARE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Project (%) does not exist', p_project_id
            USING ERRCODE = 'foreign_key_violation';
    END IF;

    -- Step 2 (Canonical Order Position 5): Lock and Serialize on Project Quota Row
    -- Self-heal: insert default quota if missing
    INSERT INTO public.project_concurrency_quotas (project_id, max_concurrent_executions, allocated_executions)
    VALUES (p_project_id, 4, 0)
    ON CONFLICT (project_id) DO NOTHING;

    SELECT max_concurrent_executions, allocated_executions 
    INTO v_max_concurrency, v_allocated
    FROM public.project_concurrency_quotas
    WHERE project_id = p_project_id
    FOR UPDATE;

    -- Step 3: Recheck Existing Reservation UNDER the Serialization Lock
    SELECT id, project_id, status 
    INTO v_reservation_id, v_existing_project_id, v_existing_status
    FROM public.concurrency_reservations
    WHERE execution_id = p_execution_id;

    IF FOUND THEN
        -- Verify that existing reservation belongs to the supplied project
        IF v_existing_project_id != p_project_id THEN
            RAISE EXCEPTION 'Execution (%) belongs to project %, not supplied project %',
                p_execution_id, v_existing_project_id, p_project_id
                USING ERRCODE = 'integrity_constraint_violation';
        END IF;

        -- Idempotent return: if already ACTIVE, return existing reservation WITHOUT incrementing counter
        IF v_existing_status = 'ACTIVE' THEN
            RETURN v_reservation_id;
        ELSE
            RAISE EXCEPTION 'Execution (%) already has a completed reservation with status %',
                p_execution_id, v_existing_status
                USING ERRCODE = 'object_not_in_prerequisite_state';
        END IF;
    END IF;

    -- Step 4 (Canonical Order Position 6): Explicitly Lock Suite Execution Parent Row (FOR KEY SHARE)
    IF p_suite_execution_id IS NOT NULL THEN
        PERFORM 1 FROM public.suite_executions 
        WHERE id = p_suite_execution_id AND project_id = p_project_id
        FOR KEY SHARE;

        IF NOT FOUND THEN
            RAISE EXCEPTION 'Suite execution (%) does not exist in project (%)', p_suite_execution_id, p_project_id
                USING ERRCODE = 'foreign_key_violation';
        END IF;
    END IF;

    -- Step 5 (Canonical Order Position 7): Explicitly Lock Execution Parent Row (FOR KEY SHARE)
    PERFORM 1 FROM public.executions 
    WHERE id = p_execution_id AND project_id = p_project_id
    FOR KEY SHARE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Execution (%) does not exist in project (%)', p_execution_id, p_project_id
            USING ERRCODE = 'foreign_key_violation';
    END IF;

    -- Step 6: Atomically Validate Capacity Limit
    IF v_allocated >= v_max_concurrency THEN
        RAISE EXCEPTION 'Project concurrency quota exceeded for project %: % / % slots allocated',
            p_project_id, v_allocated, v_max_concurrency
            USING ERRCODE = 'check_violation';
    END IF;

    -- Step 7 (Canonical Order Position 9): Insert Active Reservation
    v_reservation_id := gen_random_uuid();
    INSERT INTO public.concurrency_reservations (
        id, project_id, suite_execution_id, execution_id, status, claim_generation, allocated_at
    ) VALUES (
        v_reservation_id, p_project_id, p_suite_execution_id, p_execution_id, 'ACTIVE', p_claim_generation, clock_timestamp()
    );

    -- Step 8: Increment Quota Counter
    UPDATE public.project_concurrency_quotas
    SET allocated_executions = allocated_executions + 1,
        updated_at = clock_timestamp()
    WHERE project_id = p_project_id;

    RETURN v_reservation_id;
END;
$$ LANGUAGE plpgsql;
```

#### Concurrency Behavior & Uniqueness Safeguards:
- **Serialization on Project**: Because `project_concurrency_quotas WHERE project_id = p_project_id FOR UPDATE` is acquired in Step 2 before checking or creating reservations, concurrent allocation requests for the same project are strictly serialized.
- **Recheck Under Lock**: Step 3 re-evaluates `concurrency_reservations` under the serialization lock. If another thread already created the reservation while this thread was waiting, it detects the active row and returns its ID without double-incrementing the quota.
- **Rigorous Lock Hierarchy Proof (Explicit Pre-Locking vs. Implicit Engine Locks)**:
  1. *Query Evaluation Order*: PL/pgSQL executes Step 1 (`projects`), Step 2 (`project_concurrency_quotas`), Step 3 (recheck), Step 4 (`suite_executions`), Step 5 (`executions`), Step 6 (capacity check), Step 7 (`concurrency_reservations` insert), and Step 8 (increment) sequentially within the function call.
  2. *Explicit Row-Lock Acquisition Order*:
     - **Position 4 (`projects`)**: Explicitly locked `FOR KEY SHARE` in Step 1.
     - **Position 5 (`project_concurrency_quotas`)**: Locked `FOR UPDATE` in Step 2.
     - **Position 6 (`suite_executions`)**: Explicitly locked `FOR KEY SHARE` in Step 4 (when `p_suite_execution_id` is supplied).
     - **Position 7 (`executions`)**: Explicitly locked `FOR KEY SHARE` in Step 5.
     - **Position 9 (`concurrency_reservations`)**: New row inserted in Step 7.
     These explicit locks strictly follow the ascending canonical hierarchy (§6).
  3. *Implicit Foreign-Key Validation Behavior*: During row insertion into `concurrency_reservations` (Step 7), PostgreSQL's internal referential integrity triggers (`RI_FKey_check_ins`) check parent tables. In PostgreSQL, constraint triggers fire based on trigger name collation in `pg_trigger`, not SQL DDL declaration order. However, because Step 1, Step 4, and Step 5 explicitly acquired `FOR KEY SHARE` locks on all three parent tables (`projects`, `suite_executions`, and `executions`) in ascending canonical order prior to the child insert, the transaction already holds the necessary share locks on every parent entity; therefore, the engine's internal referential integrity checks find the required locks already held and do not block or escalate locks out-of-order, eliminating lock conversion deadlocks on parent entities.
  4. *Engine Deadlock Boundary*: While explicit `FOR KEY SHARE` parent locking eliminates planned circular wait deadlocks across known paths, engine-level locks during concurrent cascading operations (`ON DELETE CASCADE` on `projects`), trigger-induced serialization (`serialize_dev_admin_mutations`), or concurrent index leaf page contention can still trigger `40P01` under extreme concurrency. All callers must implement bounded retry loops with randomized jitter (3 attempts: 50ms, 150ms, 350ms).
- **Uniqueness Safeguard**: The unique constraint `uq_concurrency_reservations_execution UNIQUE (execution_id)` acts as a final database-level guarantee. If an anomalous cross-project race were attempted, PostgreSQL raises `23505: unique_violation`, rolling back the entire transaction.

---

### 5.2 Quota Release Protocol (Zero Defensive Decrement)

The quota release transaction operates without defensive clamping (`GREATEST(0, ...)`). The quota counter is decremented if and only if the reservation successfully transitions from `ACTIVE` to `RELEASED`.

```sql
CREATE OR REPLACE FUNCTION openautomate_system.release_concurrency_reservation(
    p_reservation_id UUID,
    p_release_reason VARCHAR(64)
) RETURNS BOOLEAN AS $$
DECLARE
    v_project_id VARCHAR(64);
    v_current_status VARCHAR(32);
BEGIN
    -- 1. Identify project and verify existence (MVCC read without row lock)
    SELECT project_id, status 
    INTO v_project_id, v_current_status
    FROM public.concurrency_reservations 
    WHERE id = p_reservation_id;

    IF NOT FOUND THEN
        RETURN FALSE;
    END IF;

    -- If already released, exit idempotently without decrementing
    IF v_current_status = 'RELEASED' THEN
        RETURN FALSE;
    END IF;

    -- 2. Lock project quota row first (Canonical Order Position 5)
    PERFORM 1 FROM public.project_concurrency_quotas 
    WHERE project_id = v_project_id 
    FOR UPDATE;

    -- 3. Lock reservation row (Canonical Order Position 9)
    SELECT status INTO v_current_status 
    FROM public.concurrency_reservations 
    WHERE id = p_reservation_id 
    FOR UPDATE;

    -- 4. Transition ACTIVE -> RELEASED exactly once
    IF v_current_status = 'ACTIVE' THEN
        UPDATE public.concurrency_reservations
        SET status = 'RELEASED',
            released_at = clock_timestamp(),
            release_reason = p_release_reason
        WHERE id = p_reservation_id;

        -- 5. Exact decrement: NO defensive GREATEST(0, ...)
        UPDATE public.project_concurrency_quotas
        SET allocated_executions = allocated_executions - 1,
            updated_at = clock_timestamp()
        WHERE project_id = v_project_id;

        RETURN TRUE;
    END IF;

    RETURN FALSE;
END;
$$ LANGUAGE plpgsql;
```

---

### 5.3 Zero-Active-Safe Quota Reconciler

The Quota Reconciler runs every 15 minutes as a scheduled background task or on-demand via the Admin Operations Center. It synchronizes `project_concurrency_quotas.allocated_executions` against the true count of `ACTIVE` reservations.

```sql
BEGIN;

-- 1. Self-heal: Insert missing quota rows for newly created projects
INSERT INTO project_concurrency_quotas (project_id, max_concurrent_executions, allocated_executions)
SELECT p.id, 4, 0
FROM projects p
LEFT JOIN project_concurrency_quotas q ON p.id = q.project_id
WHERE q.project_id IS NULL
ON CONFLICT (project_id) DO NOTHING;

-- 2. Lock all quota rows in deterministic ascending order
SELECT project_id 
FROM project_concurrency_quotas 
ORDER BY project_id ASC 
FOR UPDATE;

-- 3. Synchronize allocated_executions against the true count of ACTIVE reservations
WITH actual_active_counts AS (
    SELECT p.id AS project_id,
           COALESCE(COUNT(r.id), 0)::INTEGER AS actual_active
    FROM projects p
    LEFT JOIN concurrency_reservations r 
           ON r.project_id = p.id AND r.status = 'ACTIVE'
    GROUP BY p.id
)
UPDATE project_concurrency_quotas q
SET allocated_executions = a.actual_active,
    updated_at = clock_timestamp()
FROM actual_active_counts a
WHERE q.project_id = a.project_id
  AND q.allocated_executions != a.actual_active;

COMMIT;
```

---

## 6. Canonical Global Row-Lock Order & Deadlock Analysis

To prevent planned circular wait cycles across known business transactions, all multi-table operations **MUST acquire row locks strictly in this ascending order**:

```
1.  platform_bootstrap_state (id ASC)
2.  users (id ASC)
3.  user_platform_roles (user_id ASC, role ASC)
4.  projects (id ASC)
5.  project_concurrency_quotas (project_id ASC)
6.  suite_executions (id ASC)
7.  executions (id ASC)
8.  execution_worker_assignments (assignment_id ASC)
9.  concurrency_reservations (id ASC)
10. execution_workers (worker_id ASC, worker_incarnation_id ASC)
11. scheduler_leases (name ASC)
```

> [!IMPORTANT]
> **Git-Backed Test Definitions vs. Relational State**:  
> Test suite and test case definitions are declarative YAML files versioned in Git (`<projectId>/suites/<id>.yaml`, `<projectId>/tests/<id>.yaml`). They are **not** relational database tables, so relational row locks do not apply to them. Suite orchestration runs are tracked relationally in `suite_executions` (Position 6) and individual test runs in `executions` (Position 7).

### 6.1 Multi-Record Primary Key Sorting Rule

When a single transaction touches or locks multiple rows within the **same table** (e.g. canceling multiple executions, aborting batch suite tasks, or transferring DEV_ADMIN ownership between two users), records **MUST be locked in ascending primary key order** (`ORDER BY id ASC`).

Acquiring row locks out of order across concurrent threads creates circular wait cycles and triggers `40P01: deadlock_detected`. Ascending sorting transforms potential circular waits into a linear, wait-free or queue-ordered progression.

### 6.2 Realistic Database Concurrency, Foreign-Key Locks & Deadlock Boundaries

To rigorously evaluate transactional safety under concurrency, the persistence architecture strictly distinguishes four distinct concepts:

1. **Procedural Query Execution Order**: The sequential flow in which statements execute within PL/pgSQL functions or Spring `@Transactional` methods. Query order alone does **not** determine lock acquisition order unless statements explicitly request row locks.
2. **Explicit Row-Lock Acquisition Order**: The deliberate sequence in which a transaction requests row locks from the PostgreSQL lock manager using `FOR UPDATE` or `FOR KEY SHARE` clauses. In `allocate_concurrency_reservation`, explicit locks are acquired in strictly ascending table order: Position 4 (`projects FOR KEY SHARE`) -> Position 5 (`project_concurrency_quotas FOR UPDATE`) -> Position 6 (`suite_executions FOR KEY SHARE`) -> Position 7 (`executions FOR KEY SHARE`) -> Position 9 (`concurrency_reservations INSERT`).
3. **Implicit Foreign-Key Lock Acquisition Order**: When inserting into child tables (`concurrency_reservations`, `suite_test_case_executions`), PostgreSQL's internal referential integrity triggers (`RI_FKey_check_ins`) implicitly acquire `FOR KEY SHARE` locks on parent records. In PostgreSQL, constraint trigger execution order is determined by trigger name collation in `pg_trigger`, NOT SQL DDL declaration order. However, by explicitly pre-locking parent rows in canonical order (`projects` -> `project_concurrency_quotas` -> `suite_executions` -> `executions`) before the child insert, the transaction already holds the necessary share locks when the engine constraint triggers fire, preventing lock conversion deadlocks on every parent entity.
4. **Engine Deadlock Boundaries & Limitations**: While strict table-level lock ordering eliminates planned circular waits across application queries, **it cannot mathematically guarantee the absence of all PostgreSQL deadlocks under all runtime conditions**. The following implicit engine behaviors can introduce unforeseen lock contentions:
   - **Cascading Deletes and Updates (`ON DELETE CASCADE`)**: Deleting a project or suite execution acquires row locks dynamically down the foreign key dependency tree, reversing nominal top-down application locking if uncoordinated.
   - **Lock Conversion Conflicts**: When inserting into child tables, if a concurrent transaction is attempting an exclusive `FOR UPDATE` lock on a parent record while another transaction holds a `FOR KEY SHARE` lock on that parent, lock conversion queues can form.
   - **Trigger-Induced Serialization**: Triggers such as `serialize_dev_admin_mutations()` acquire locks on `platform_bootstrap_state` dynamically before row modifications, creating dependencies that precede table mutations.
   - **Physical Heap Order vs. Primary Key Order & Index Leaf Contention**: Bulk statements without explicit sorting or concurrent B-tree index page splits lock tuples in physical heap/index order rather than logical primary key order.

#### Recoverable Deadlock Mandate:
Because absolute deadlock elimination cannot be proven for all edge cases in high-concurrency relational systems, **applications must never assume deadlocks are impossible**. All transaction managers (Spring `@Retryable`, JDBC retry templates) must catch SQLSTATE `40P01` (`deadlock_detected`) and execute bounded retries (e.g., maximum 3 attempts with randomized jitter: 50ms, 150ms, 350ms).

### 6.3 DEV_ADMIN Governance Multi-Table Lock Ordering

Platform ownership transfers (both user-initiated transfers and emergency CLI recovery via `openautomate_system.emergency_transfer_dev_admin`) adhere strictly to the global lock hierarchy:

1. **Lock Singleton Bootstrap State Anchor** (Canonical Position 1):  
   `SELECT ... FROM public.platform_bootstrap_state WHERE id = 'GLOBAL_PLATFORM_STATE' FOR UPDATE`  
   *(Globally serializes all ownership transfers, preventing concurrent conflicting transfers).*
2. **Lock Participating User Records** (Canonical Position 2):  
   `SELECT ... FROM public.users WHERE id IN (:formerUserId, :targetUserId) ORDER BY id ASC FOR UPDATE`  
   *(Sorted ascending to prevent reciprocal transfer deadlocks).*
3. **Lock Participating Role Records** (Canonical Position 3):  
   `SELECT ... FROM public.user_platform_roles WHERE user_id IN (:formerUserId, :targetUserId) ORDER BY user_id ASC, role ASC FOR UPDATE`  
   *(Sorted deterministically by `user_id ASC, role ASC`).*

---

## 7. Reconciled Domain State Machines, Capacity Consistency & Relational Invariants

### 7.1 Cross-Entity Relational Invariants & Column-Specific Delete Actions

1. **Suite Child Execution Project Consistency**:  
   `suite_test_case_executions` enforces:
   - `CONSTRAINT fk_suite_cases_suite_project FOREIGN KEY (suite_execution_id, project_id) REFERENCES suite_executions (id, project_id) ON DELETE CASCADE`
   - `CONSTRAINT fk_suite_cases_execution_project FOREIGN KEY (execution_id, project_id) REFERENCES executions (id, project_id) ON DELETE SET NULL (execution_id)`
   *(Sets ONLY `execution_id` to NULL when execution is deleted, preserving `project_id` and the suite child record).*
2. **Execution Suite Link**:  
   `executions` enforces:
   - `CONSTRAINT fk_executions_suite_project FOREIGN KEY (suite_execution_id, project_id) REFERENCES suite_executions (id, project_id) ON DELETE SET NULL (suite_execution_id)`
   *(Sets ONLY `suite_execution_id` to NULL when parent suite execution is deleted, preserving `project_id` and execution identity).*
3. **Reservation Enclosure & Assignment Consistency**:  
   `concurrency_reservations` enforces:
   - `CONSTRAINT fk_reservations_execution_project FOREIGN KEY (execution_id, project_id) REFERENCES executions (id, project_id) ON DELETE CASCADE`
   - `CONSTRAINT fk_reservations_suite_project FOREIGN KEY (suite_execution_id, project_id) REFERENCES suite_executions (id, project_id) ON DELETE SET NULL (suite_execution_id)`
   - `CONSTRAINT fk_reservations_assignment_tuple FOREIGN KEY (worker_assignment_id, execution_id, worker_incarnation_id, claim_generation) REFERENCES execution_worker_assignments (assignment_id, execution_id, worker_incarnation_id, claim_generation) ON DELETE SET NULL (worker_assignment_id, worker_incarnation_id)`
   *(Sets ONLY assignment link fields to NULL on delete, preserving `execution_id`, `project_id`, and `claim_generation`).*
4. **Execution Claim Fencing**:  
   `executions` enforces:
   - `CONSTRAINT fk_executions_current_assignment FOREIGN KEY (current_assignment_id, id, claimed_by_worker, worker_incarnation_id, claim_generation) REFERENCES execution_worker_assignments (assignment_id, execution_id, worker_id, worker_incarnation_id, claim_generation) ON DELETE SET NULL (current_assignment_id, claimed_by_worker, worker_incarnation_id)`
   *(Sets ONLY current assignment and claimed worker fields to NULL on delete, preserving `id`, `project_id`, and `claim_generation`).*

### 7.2 Capacity Consistency & Dual-Counter Architecture

OpenAutomate maintains two distinct concurrency counters governed by separate transactional lifecycles:

1. **Project Execution Quota (`project_concurrency_quotas.allocated_executions`)**:
   - **Scope**: Platform-level tenant concurrency quota.
   - **Governed by**: `concurrency_reservations` (`status = 'ACTIVE'`).
   - **Lifecycle**: Allocated when execution is queued/dispatched; released when execution reaches terminal status (`PASSED`, `FAILED`, `ERROR`, `CANCELLED`).
2. **Worker Daemon Capacity (`execution_workers.active_concurrency`)**:
   - **Scope**: Physical node capacity (e.g. browser instances) on an individual worker daemon incarnation.
   - **Governed by**: `execution_worker_assignments` (`status = 'RUNNING'`).
   - **Lifecycle**: Incremented when a worker claims a dispatch; decremented when the assignment completes, fails, or is fenced.

#### Prevention of Duplicate Release & Stale Callback Defense:
- **Conditional Assignment CAS**: Capacity release transactions execute conditional updates:
  ```sql
  UPDATE execution_worker_assignments
  SET status = :terminalStatus, completed_at = clock_timestamp()
  WHERE assignment_id = :assignmentId 
    AND worker_id = :workerId 
    AND worker_incarnation_id = :incarnationId 
    AND claim_generation = :claimGeneration 
    AND status IN ('ASSIGNED', 'RUNNING');
  ```
  `active_concurrency` on `execution_workers` is decremented **if and only if** the assignment row was successfully updated (`rowsUpdated == 1`). Duplicate completions, stale callbacks from previous incarnations, or late responses after fencing affect 0 rows and never decrement capacity twice.

### 7.3 `NOT_RUN` vs. `SKIPPED` Domain Resolution

- **`NOT_RUN` (Suite Test Case Level)**: Defined in `suite_test_case_executions.status` and `TestCaseExecutionSummaryStatus.java`. Represents a test case within a suite that was **never dispatched or started** because a preceding test case failed under `STOP_ON_FAILURE` policy, or the parent suite execution was cancelled before this test case was scheduled.
- **`SKIPPED` (Test Step Level)**: Defined in `step_execution_results.status` and `StepExecutionStatus.java`. Represents an individual step within an active test case execution that was bypassed because an earlier step in the test case failed.

### 7.4 `OUTCOME_UNKNOWN` Step Semantics & Failure Classification

- When a worker daemon crashes, loses heartbeat, or disconnects during an in-flight non-idempotent action (`STARTED`), the step is recorded as `OUTCOME_UNKNOWN`.
- The enclosing execution is transitioned to **`ERROR`** (`failure_category = 'WORKER_CRASH_OUTCOME_UNKNOWN'`). This cleanly distinguishes infrastructure faults from application assertion failures (`FAILED`), preventing misleading pass/fail analytics.

### 7.5 Execution Lifecycle State Machine

```
      +------------+
      |   QUEUED   |
      +------------+
            |
            v
      +------------+      (Cancellation)      +----------------+
      |  RUNNING   | -----------------------> | CANCEL_PENDING |
      +------------+                          +----------------+
        |   |    |                                     |
        |   |    +-----------------------------+       |
        |   v                                  |       v
        | +------------+                       | +-------------+
        | |   PASSED   |                       | |  CANCELLED  |
        | +------------+                       | +-------------+
        v                                      v
  +------------+                         +------------+
  |   FAILED   |                         |   ERROR    |
  +------------+                         +------------+
  (Assertion)                            (Infra/Crash)
```

### 7.6 Worker Assignment Lifecycle State Machine

```
      +------------+
      |  ASSIGNED  |
      +------------+
            |
            v
      +------------+      (Worker Expired/Fenced)     +------------+
      |  RUNNING   | -------------------------------> |   FENCED   |
      +------------+                                  +------------+
        |   |    |
        |   |    +-----------------------------+
        |   v                                  |
        | +------------+                       |
        | | COMPLETED  |                       |
        | +------------+                       |
        v                                      v
  +------------+                         +------------+
  |   FAILED   |                         | CANCELLED  |
  +------------+                         +------------+
```

### 7.7 Dead-Letter Queue (DLQ) Lifecycle State Machine

The operational lifecycle of archived dead-letter messages in `dlq_archive_records` is modeled as a 4-state deterministic finite state machine, strictly distinguishing operational triage from permanent security audits:

```mermaid
stateDiagram-v2
    [*] --> ARCHIVED: Outbox Terminal Failure<br/>(5 Retries / 10 Expired Claims)
    ARCHIVED --> REPLAY_QUEUED: Operator Replay Initiated<br/>(Staged in Outbox, 409 on Duplicate)
    REPLAY_QUEUED --> REPLAYED: Broker ACK Confirmed<br/>(Outbox Status = 'PUBLISHED')
    REPLAY_QUEUED --> ARCHIVED: Replay Outbox Terminal Failure<br/>(5 Retries Exhausted)
    ARCHIVED --> DISCARDED: Operator Discard<br/>(Permanent Terminal Resolution)
```

1. **`ARCHIVED`**: Initial state upon dead-lettering. The encrypted payload is safely written to disk (`.enc`), and the record awaits DEV_ADMIN operator inspection.
2. **`REPLAY_QUEUED`**: The operator requests replay with a mandatory non-empty justification. A new outbox record is inserted in PostgreSQL (`status = 'PENDING'`), and the DLQ record transitions to `REPLAY_QUEUED` with `replayed_as_message_id = :newOutboxId`. Competing replay or discard requests while in `REPLAY_QUEUED` are rejected with `409 Conflict`.
3. **`REPLAYED`**: When `OutboxRelayService` receives broker ACK (`channel.confirmSelect()`) and marks the new outbox event `PUBLISHED`, the relay executes a gated update transitioning `dlq_archive_records` from `REPLAY_QUEUED` to `REPLAYED`. In OpenAutomate, `REPLAYED` strictly denotes that the event was **republished and durably accepted by RabbitMQ**. It does **not** denote that downstream test execution or Playwright browser actions have completed. End-to-end execution outcome is tracked independently in `executions.status` (`RUNNING`, `PASSED`, `FAILED`, `ERROR`).
4. **`DISCARDED`**: The operator marks the record discarded with a mandatory justification. Terminal state.
5. **Replay Failure Recovery**: If the newly staged outbox event terminally exhausts its 5 publication retries, the relay failure handler reverts the parent `dlq_archive_records` status from `REPLAY_QUEUED` back to `ARCHIVED` (with diagnostics appended strictly to `replay_reason`, keeping original `failure_reason` immutable), enabling operator re-triage.

---

## 8. Phase 03 Completion & Readiness for Phases 04 & 05

With the clean-start schema, complete 33-table DDL, hardened SECURITY DEFINER recovery procedure, Transactional Outbox/Inbox engines, sole authoritative quota allocation function, atomic quota release function, zero-active-safe reconciler, and canonical global lock order established and verified, Phase 03 satisfies all architectural, security, and persistence prerequisites.

**PHASE 03 — DESIGN REVIEW READY FOR CLOSURE (REVISION 03I).**
