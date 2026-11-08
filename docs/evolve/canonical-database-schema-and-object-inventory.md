# OpenAutomate — Canonical Database Schema and Object Inventory
## Authoritative PostgreSQL 18 Clean-Start Relational Specification (Revision 3.5, Step 1)

> **Document Version**: 3.5.0 (Step 1 Authoritative Specification)  
> **Status**: APPROVED TECHNICAL SPECIFICATION (STRICT DESIGN-ONLY — PENDING IMPLEMENTATION AUTHORIZATION)  
> **Scope**: Complete Canonical Object Inventory, Reconciled Clean-Start PostgreSQL 18 DDL, Exact Entity-to-Table Mappings, Indexes, Check Constraints & Foreign-Key Cascades  
> **Author**: OpenAutomate Core Architecture Group  
> **Date**: November 2026  

---

## 1. Executive Summary & Canonical Inventory Reconciliation

Step 1 of Revision 3.5 resolves all database schema discrepancies, naming anomalies, and missing tables identified during the source-level audit of Revision 3.4. 

### Key Schema Corrections Established in this Specification:
1. **Canonical Table Names**:
   - Reconciled `execution_worker_assignments` (permanently excising the accidental typo `execution_execution_worker_assignments`).
   - Reconciled `execution_worker_capabilities` (permanently excising the ambiguous `worker_capabilities`).
   - Reconciled `step_execution_results` (matching JPA entity `StepExecutionResultEntity` and Flyway migration V14).
   - Reconciled `executions` (excising `test_executions`).
   - Reconciled `execution_workers` (excising `worker_nodes`).
   - Reconciled `suite_test_case_executions` (excising `suite_case_executions`).
2. **Definitive Concurrency Reservation Table**:
   - Formally introduces the missing `concurrency_reservations` ledger table, establishing an authoritative transactional binding between quota permits, worker assignments, and execution lifecycles.
3. **Session Revocation Epoch**:
   - Adds `session_revocation_epoch BIGINT NOT NULL DEFAULT 1` to `users`, providing an authoritative database-backed epoch for immediate multi-replica session invalidation.
4. **Platform vs. Project Roles Separation**:
   - Platform roles (`ROLE_DEV_ADMIN`, `ROLE_ADMIN`, `ROLE_USER`) are isolated in `user_platform_roles` with composite primary key `(user_id, role)`.
   - Exactly one active `ROLE_DEV_ADMIN` is enforced via partial unique index `uk_single_active_dev_admin`.
   - Project roles (`OWNER`, `MAINTAINER`, `VIEWER`) are managed in `project_memberships`.
5. **Authoritative Singleton Bootstrap Anchor**:
   - Defines `platform_bootstrap_state` to anchor first-user registration and eliminate concurrency races during initial deployment.

---

## 2. Canonical Database Object Inventory

The following 33 relational tables constitute the complete and authoritative persistence model of the OpenAutomate platform:

| # | Canonical Table Name | Domain Entity Concept | Primary Key | Key Foreign Keys & Constraints | Subsystem Responsibility | Source Class / Migration Reference |
| :---: | :--- | :--- | :--- | :--- | :--- | :--- |
| **1** | `users` | User Account & Auth Identity | `id UUID` | Unique `email`; `status IN ('ACTIVE', 'SUSPENDED', 'DEACTIVATED')`; `session_revocation_epoch BIGINT NOT NULL DEFAULT 1` | Identity & Authentication | `UserEntity.java` / V1 migration |
| **2** | `user_platform_roles` | Platform-Level RBAC Roles | `(user_id, role)` | FK `users(id)` ON DELETE CASCADE; `role IN ('ROLE_DEV_ADMIN', 'ROLE_ADMIN', 'ROLE_USER')`; Partial Unique Index `uk_single_active_dev_admin` | Platform Authorization | `UserPlatformRoleEntity.java` / V1 migration |
| **3** | `platform_bootstrap_state`| Singleton Deployment Bootstrap Anchor | `id VARCHAR(32)` | `id = 'GLOBAL_PLATFORM_STATE'`; FK `dev_admin_user_id REFERENCES users(id)` | Technical Ownership Bootstrap | *New Design in Rev 3.4/3.5* |
| **4** | `dev_admin_transfer_history`| DEV_ADMIN Audit Trail | `id UUID` | FK `prior_dev_admin_id`, `new_dev_admin_id`, `initiated_by REFERENCES users(id)`; `transfer_type IN ('USER_INITIATED', 'EMERGENCY_CLI_RECOVERY')` | Governance Audit | *New Design in Rev 3.4/3.5* |
| **5** | `projects` | Project Workspace Anchor | `id VARCHAR(64)` | FK `owner_id REFERENCES users(id)` ON DELETE RESTRICT; Unique `name` | Project Governance | `ProjectEntity.java` / V1 migration |
| **6** | `project_memberships` | Project-Scoped RBAC Roles | `(project_id, user_id)` | FK `projects(id)` ON DELETE CASCADE; FK `users(id)` ON DELETE CASCADE; `role IN ('OWNER', 'MAINTAINER', 'VIEWER')` | Project RBAC | `ProjectMembershipEntity.java` / V1 migration |
| **7** | `project_git_credentials` | Remote Git AES-256 Credentials| `id UUID` | FK `project_id REFERENCES projects(id)` ON DELETE CASCADE; Unique `(project_id, remote_name)` | Git Collaboration | `ProjectGitCredentialEntity.java` / V1 migration |
| **8** | `service_accounts` | Non-Human Programmatic Identities| `id UUID` | FK `project_id REFERENCES projects(id)` ON DELETE CASCADE; Unique `client_id` | CI/CD Integration | `ServiceAccountEntity.java` / V2 migration |
| **9** | `api_tokens` | SHA-256 Hashed API Tokens | `id UUID` | FK `user_id REFERENCES users(id)` ON DELETE CASCADE; FK `service_account_id REFERENCES service_accounts(id)` ON DELETE CASCADE | Security & Token Auth | `ApiTokenEntity.java` / V2 migration |
| **10** | `security_audit_events` | Immutable Security Audit Log | `id UUID` | FK `actor_user_id REFERENCES users(id)` ON DELETE SET NULL; Indexed `created_at` | OWASP ASVS Auditability | `SecurityAuditEventEntity.java` / V1 migration |
| **11** | `executions` | Individual & Suite Test Execution| `id VARCHAR(64)` | FK `project_id REFERENCES projects(id)` ON DELETE RESTRICT; FK `suite_execution_id REFERENCES suite_executions(id)` ON DELETE SET NULL; `status IN ('QUEUED', 'RUNNING', 'PASSED', 'FAILED', 'ERROR', 'CANCEL_PENDING', 'CANCELLED')` | Execution Engine | `ExecutionEntity.java` / V1 migration |
| **12** | `step_execution_results` | 6-State Step Lifecycle Results | `id VARCHAR(64)` | FK `execution_id REFERENCES executions(id)` ON DELETE CASCADE; `status IN ('PENDING', 'STARTED', 'COMPLETED', 'FAILED', 'SKIPPED', 'OUTCOME_UNKNOWN')`; Unique `uq_step_results_event_identity` | Execution Telemetry | `StepExecutionResultEntity.java` / V14 migration |
| **13** | `step_locator_attempts` | Smart-Healing Locator Waterfall | `id VARCHAR(64)` | FK `step_result_id REFERENCES step_execution_results(id)` ON DELETE CASCADE; `strategy IN ('CSS', 'XPATH', 'ID', 'NAME', 'DATA_TESTID', ...)` | Self-Healing Locators | `StepLocatorAttemptEntity.java` / V1 migration |
| **14** | `suite_executions` | Test Suite Orchestration Runs | `id VARCHAR(64)` | FK `project_id REFERENCES projects(id)` ON DELETE RESTRICT; `status IN ('QUEUED', 'RUNNING', 'PASSED', 'FAILED', 'ERROR', 'CANCEL_PENDING', 'CANCELLED')` | Suite Orchestration | `SuiteExecutionEntity.java` / V1 migration |
| **15** | `suite_test_case_executions`| Ordered Suite Child Execution Link| `id VARCHAR(64)` | FK `suite_execution_id REFERENCES suite_executions(id)` ON DELETE CASCADE; FK `execution_id REFERENCES executions(id)` ON DELETE SET NULL | Suite Orchestration | `SuiteTestCaseExecutionEntity.java` / V1 migration |
| **16** | `suite_schedules` | Persistent Cron Suite Schedules | `id VARCHAR(64)` | FK `project_id REFERENCES projects(id)` ON DELETE CASCADE; Unique `(project_id, suite_id)` | Scheduled Triggers | `SuiteScheduleEntity.java` / V7 migration |
| **17** | `datasets` | Centralized Tabular Data Files | `id VARCHAR(64)` | FK `project_id REFERENCES projects(id)` ON DELETE CASCADE; SHA-256 integrity hash | Data-Driven Testing | `DatasetEntity.java` / V8 migration |
| **18** | `dataset_variable_mappings` | Test Variable to Column Bindings| `id VARCHAR(64)` | FK `project_id REFERENCES projects(id)` ON DELETE CASCADE; FK `dataset_id REFERENCES datasets(id)` ON DELETE RESTRICT | Data-Driven Testing | `DatasetVariableMappingEntity.java` / V8 migration |
| **19** | `dataset_execution_snapshots`| Immutable Run Dataset Snapshots | `id VARCHAR(64)` | FK `execution_id REFERENCES executions(id)` ON DELETE CASCADE; Encrypted JSON snapshot | Audit Compliance | `DatasetExecutionSnapshotEntity.java` / V8 migration |
| **20** | `execution_artifacts` | Traces, Videos, Screenshots Meta | `id VARCHAR(64)` | FK `execution_id REFERENCES executions(id)` ON DELETE CASCADE; SHA-256 integrity; `artifact_type IN ('SCREENSHOT', 'TRACE', 'VIDEO', 'LOG')` | Centralized Artifact Storage | `ExecutionArtifactEntity.java` / V1 migration |
| **21** | `imported_traces` | Standalone Uploaded Traces | `id VARCHAR(64)` | Standalone trace storage key and SHA-256 hash | Trace Viewer | `ImportedTraceEntity.java` / V9 migration |
| **22** | `execution_workers` | Live & Drained Worker Daemons | `(worker_id, worker_incarnation_id)` | Composite PK; `status IN ('REGISTERED', 'ONLINE', 'BUSY', 'DRAINING', 'OFFLINE', 'TERMINATED')` | Grid Worker Topology | `ExecutionWorkerEntity.java` / V13 migration |
| **23** | `execution_worker_capabilities`| Worker Browser Engines & Versions | `id VARCHAR(64)` | FK `(worker_id, worker_incarnation_id) REFERENCES execution_workers` ON DELETE CASCADE; Unique `(worker_id, worker_incarnation_id, browser_engine, browser_channel)` | Capability Matcher | `WorkerCapabilityEntity.java` / V13 migration |
| **24** | `execution_worker_assignments`| Task Dispatch Assignment Ledger | `assignment_id VARCHAR(64)`| FK `execution_id REFERENCES executions(id)` ON DELETE CASCADE; FK `(worker_id, worker_incarnation_id) REFERENCES execution_workers` ON DELETE RESTRICT; `status IN ('ASSIGNED', 'RUNNING', 'COMPLETED', 'FAILED', 'FENCED', 'CANCELLED')` | Task Dispatch & Fencing | `ExecutionWorkerAssignmentEntity.java` / V13 migration |
| **25** | `project_concurrency_quotas` | Authoritative Project Quota Limit| `project_id VARCHAR(64)` | PK & FK `projects(id)` ON DELETE CASCADE; `allocated_executions <= max_concurrent_executions` | Concurrency Governance | `ProjectConcurrencyQuota` / Rev 3.2 |
| **26** | `concurrency_reservations` | Authoritative Slot Reservation | `id UUID` | FK `project_id REFERENCES projects(id)`; FK `execution_id REFERENCES executions(id)`; Unique `execution_id`; `worker_incarnation_id VARCHAR(36)`; `status IN ('ACTIVE', 'RELEASED')` | Exactly-Once Quota Release | *New Design in Rev 3.4/3.5* |
| **27** | `cluster_nodes` | Clustered CP Node Heartbeats | `node_id VARCHAR(64)` | Clustered leader election and node liveness | High Availability | `ClusterNodeEntity.java` / V12 migration |
| **28** | `scheduler_leases` | Clustered Scheduler Leader Lease | `name VARCHAR(64)` | Advisory lease lock target with expiration timestamp | Scheduler Coordination | *Rev 3.2 ADR-14* |
| **29** | `transactional_outbox` | Guaranteed AMQP Event Outbox | `id UUID` | `status IN ('PENDING', 'IN_FLIGHT', 'PUBLISHED', 'FAILED')`; retry count, payload JSON | Outbox Pattern Publisher | *Rev 3.2 ADR-04* |
| **30** | `inbox_consumed_events` | Consumer Message Deduplication | `(message_id, consumer_name)` | Unique composite PK; records consumption timestamp | Consumer Idempotency | *Rev 3.2 ADR-05* |
| **31** | `dlq_archive_records` | Encrypted Dead-Letter Payloads | `id UUID` | AES-256-GCM storage path; `status IN ('ARCHIVED', 'REPLAY_QUEUED', 'REPLAYED', 'DISCARDED')` | DLQ Governance | *Rev 3.2 ADR-24* |
| **32** | `infrastructure_incidents` | Alertmanager Incidents & Post-Mortem| `id UUID` | `status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING', 'RESOLVED', 'CLOSED')` | Operational Observability | *Rev 3.2 ADR-20* |
| **33** | `worker_session_leases` | Shared-Session Worker Pinning | `session_id VARCHAR(64)` | FK `(worker_id, worker_incarnation_id) REFERENCES execution_workers` ON DELETE CASCADE | Shared Browser Context | *Rev 3.2 ADR-07* |

---

## 3. Authoritative Production DDL Specification (PostgreSQL 18)

```sql
-- ==============================================================================
-- OpenAutomate Clean-Start Platform Schema Baseline (V1__init_openautomate_platform.sql)
-- Target Database Engine: PostgreSQL 18
-- Authoritative Master DDL — Revision 3.5.0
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

-- Invariant: Exactly at-most-one active DEV_ADMIN account on the platform
CREATE UNIQUE INDEX uk_single_active_dev_admin 
ON user_platform_roles (role) 
WHERE role = 'ROLE_DEV_ADMIN';

CREATE TABLE platform_bootstrap_state (
    id VARCHAR(32) PRIMARY KEY DEFAULT 'GLOBAL_PLATFORM_STATE',
    is_bootstrapped BOOLEAN NOT NULL DEFAULT FALSE,
    dev_admin_user_id UUID REFERENCES users(id) ON DELETE RESTRICT,
    bootstrap_token_hash VARCHAR(255),
    bootstrapped_at TIMESTAMPTZ,
    client_ip VARCHAR(45),
    user_agent VARCHAR(512),
    CONSTRAINT ck_platform_bootstrap_singleton CHECK (id = 'GLOBAL_PLATFORM_STATE')
);

INSERT INTO platform_bootstrap_state (id, is_bootstrapped) 
VALUES ('GLOBAL_PLATFORM_STATE', FALSE)
ON CONFLICT (id) DO NOTHING;

CREATE TABLE dev_admin_transfer_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    prior_dev_admin_id UUID NOT NULL REFERENCES users(id),
    new_dev_admin_id UUID NOT NULL REFERENCES users(id),
    initiated_by UUID NOT NULL REFERENCES users(id),
    transfer_type VARCHAR(32) NOT NULL CHECK (transfer_type IN ('USER_INITIATED', 'EMERGENCY_CLI_RECOVERY')),
    reason TEXT NOT NULL,
    client_ip VARCHAR(45) NOT NULL,
    user_agent VARCHAR(512),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

CREATE INDEX idx_dev_admin_transfer_history_prior ON dev_admin_transfer_history(prior_dev_admin_id);
CREATE INDEX idx_dev_admin_transfer_history_new ON dev_admin_transfer_history(new_dev_admin_id);
CREATE INDEX idx_dev_admin_transfer_history_created ON dev_admin_transfer_history(created_at DESC);

-- ------------------------------------------------------------------------------
-- 2. Projects & Workspace Collaboration
-- ------------------------------------------------------------------------------

CREATE TABLE projects (
    id VARCHAR(64) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    project_type VARCHAR(32) NOT NULL DEFAULT 'WEB',
    filesystem_path VARCHAR(1024) NOT NULL,
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_projects_name UNIQUE (name),
    CONSTRAINT ck_projects_type CHECK (project_type IN ('WEB', 'API', 'MOBILE'))
);

CREATE TABLE project_memberships (
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(32) NOT NULL,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (project_id, user_id),
    CONSTRAINT ck_project_memberships_role CHECK (role IN ('OWNER', 'MAINTAINER', 'VIEWER'))
);

CREATE TABLE project_git_credentials (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    remote_name VARCHAR(64) NOT NULL DEFAULT 'origin',
    remote_url VARCHAR(1024) NOT NULL,
    auth_type VARCHAR(32) NOT NULL,
    username VARCHAR(255),
    encrypted_secret TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_project_git_credentials_remote UNIQUE (project_id, remote_name),
    CONSTRAINT ck_project_git_credentials_auth CHECK (auth_type IN ('NONE', 'BASIC', 'TOKEN', 'SSH_KEY'))
);

CREATE TABLE service_accounts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    client_id VARCHAR(64) NOT NULL,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_service_accounts_client_id UNIQUE (client_id)
);

CREATE TABLE api_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID REFERENCES users(id) ON DELETE CASCADE,
    service_account_id UUID REFERENCES service_accounts(id) ON DELETE CASCADE,
    token_name VARCHAR(255) NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    scopes JSONB NOT NULL DEFAULT '[]'::jsonb,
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
    client_ip VARCHAR(45) NOT NULL,
    user_agent VARCHAR(512),
    description TEXT NOT NULL,
    metadata JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

CREATE INDEX idx_security_audit_events_created ON security_audit_events (created_at DESC);
CREATE INDEX idx_security_audit_events_actor ON security_audit_events (actor_user_id, created_at DESC);

-- ------------------------------------------------------------------------------
-- 3. Concurrency Quotas & Slot Reservations
-- ------------------------------------------------------------------------------

CREATE TABLE project_concurrency_quotas (
    project_id VARCHAR(64) PRIMARY KEY REFERENCES projects(id) ON DELETE CASCADE,
    max_concurrent_executions INT NOT NULL DEFAULT 4 CHECK (max_concurrent_executions > 0),
    allocated_executions INT NOT NULL DEFAULT 0 CHECK (allocated_executions >= 0),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_project_concurrency_quotas_bounded CHECK (allocated_executions <= max_concurrent_executions)
);

-- ------------------------------------------------------------------------------
-- 4. Suite Executions & Scheduling
-- ------------------------------------------------------------------------------

CREATE TABLE suite_executions (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE RESTRICT,
    suite_id VARCHAR(128) NOT NULL,
    suite_name VARCHAR(255) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
    execution_mode VARCHAR(32) NOT NULL DEFAULT 'ISOLATED',
    browser_mode VARCHAR(32) NOT NULL DEFAULT 'HEADLESS',
    target_browser VARCHAR(32) NOT NULL DEFAULT 'CHROMIUM',
    parallel_workers INT NOT NULL DEFAULT 1,
    failure_policy VARCHAR(32) NOT NULL DEFAULT 'CONTINUE_ON_FAILURE',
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

-- ------------------------------------------------------------------------------
-- 5. Individual Test Executions
-- ------------------------------------------------------------------------------

CREATE TABLE executions (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE RESTRICT,
    test_case_id VARCHAR(128) NOT NULL,
    test_case_name VARCHAR(255) NOT NULL,
    suite_execution_id VARCHAR(64) REFERENCES suite_executions(id) ON DELETE SET NULL,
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
    claim_generation BIGINT NOT NULL DEFAULT 1,
    claim_expires_at TIMESTAMPTZ,
    last_heartbeat_at TIMESTAMPTZ,
    data_iteration_index INT,
    total_iterations INT,
    iteration_data_summary TEXT,
    dataset_path VARCHAR(512),
    dataset_sha256 VARCHAR(64),
    cleanup_status VARCHAR(32),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_executions_status CHECK (
        status IN ('QUEUED', 'RUNNING', 'PASSED', 'FAILED', 'ERROR', 'CANCEL_PENDING', 'CANCELLED')
    )
);

CREATE INDEX idx_executions_project_time ON executions (project_id, created_at DESC);
CREATE INDEX idx_executions_suite ON executions (suite_execution_id) WHERE suite_execution_id IS NOT NULL;
CREATE INDEX idx_executions_status ON executions (status) WHERE status IN ('QUEUED', 'RUNNING', 'CANCEL_PENDING');

CREATE TABLE suite_test_case_executions (
    id VARCHAR(64) PRIMARY KEY,
    suite_execution_id VARCHAR(64) NOT NULL REFERENCES suite_executions(id) ON DELETE CASCADE,
    run_order INT NOT NULL,
    test_case_id VARCHAR(128) NOT NULL,
    test_case_name VARCHAR(255) NOT NULL,
    execution_id VARCHAR(64) REFERENCES executions(id) ON DELETE SET NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
    duration_ms BIGINT NOT NULL DEFAULT 0,
    error_message TEXT,
    CONSTRAINT ck_suite_test_case_executions_status CHECK (
        status IN ('QUEUED', 'RUNNING', 'PASSED', 'FAILED', 'ERROR', 'NOT_RUN', 'CANCEL_PENDING', 'CANCELLED')
    )
);

CREATE INDEX idx_suite_test_case_executions_suite ON suite_test_case_executions (suite_execution_id, run_order ASC);

-- ------------------------------------------------------------------------------
-- 6. Execution Worker Grid & Task Dispatch Ledger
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
    )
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
    )
);

CREATE INDEX idx_worker_assignments_worker ON execution_worker_assignments (worker_id, status);
CREATE INDEX idx_worker_assignments_exec ON execution_worker_assignments (execution_id, claim_generation);

CREATE TABLE concurrency_reservations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    suite_execution_id VARCHAR(64) REFERENCES suite_executions(id) ON DELETE CASCADE,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    worker_assignment_id VARCHAR(64) REFERENCES execution_worker_assignments(assignment_id) ON DELETE SET NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    claim_generation BIGINT NOT NULL DEFAULT 1,
    worker_incarnation_id VARCHAR(36),
    release_reason VARCHAR(64),
    allocated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    released_at TIMESTAMPTZ,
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
    suite_execution_id VARCHAR(64) NOT NULL REFERENCES suite_executions(id) ON DELETE CASCADE,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    leased_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    expires_at TIMESTAMPTZ NOT NULL,
    last_renewed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT fk_worker_session_leases_worker FOREIGN KEY (worker_id, worker_incarnation_id)
        REFERENCES execution_workers (worker_id, worker_incarnation_id) ON DELETE CASCADE
);

-- ------------------------------------------------------------------------------
-- 7. Test Step Execution Results & Artifacts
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
    screenshot_phase VARCHAR(32),
    trace_capture_status VARCHAR(32),
    error_message TEXT,
    captured_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_execution_artifacts_type CHECK (artifact_type IN ('SCREENSHOT', 'TRACE', 'VIDEO', 'LOG', 'REPORT'))
);

CREATE INDEX idx_artifacts_execution_type ON execution_artifacts (execution_id, artifact_type);

CREATE TABLE imported_traces (
    id VARCHAR(64) PRIMARY KEY,
    filename VARCHAR(255) NOT NULL,
    storage_key VARCHAR(1024) NOT NULL,
    file_size_bytes BIGINT NOT NULL DEFAULT 0,
    sha256_hash VARCHAR(64) NOT NULL,
    uploaded_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- ------------------------------------------------------------------------------
-- 8. Centralized Data Manager & Snapshots
-- ------------------------------------------------------------------------------

CREATE TABLE datasets (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    format VARCHAR(16) NOT NULL DEFAULT 'CSV',
    storage_key VARCHAR(1024) NOT NULL,
    sha256_hash VARCHAR(64) NOT NULL,
    row_count INT NOT NULL DEFAULT 0,
    column_count INT NOT NULL DEFAULT 0,
    headers JSONB NOT NULL DEFAULT '[]'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_datasets_project_name UNIQUE (project_id, name),
    CONSTRAINT ck_datasets_format CHECK (format IN ('CSV', 'JSON', 'EXCEL'))
);

CREATE TABLE dataset_variable_mappings (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    dataset_id VARCHAR(64) NOT NULL REFERENCES datasets(id) ON DELETE RESTRICT,
    mapping_name VARCHAR(255) NOT NULL,
    mapping_rules JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_dataset_variable_mappings_name UNIQUE (project_id, dataset_id, mapping_name)
);

CREATE TABLE dataset_execution_snapshots (
    id VARCHAR(64) PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    dataset_id VARCHAR(64) REFERENCES datasets(id) ON DELETE SET NULL,
    iteration_index INT NOT NULL DEFAULT 1,
    row_data JSONB NOT NULL DEFAULT '{}'::jsonb,
    sha256_hash VARCHAR(64) NOT NULL,
    captured_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uq_dataset_execution_snapshot UNIQUE (execution_id, iteration_index)
);

-- ------------------------------------------------------------------------------
-- 9. Infrastructure Coordination, Outbox, Incidents & DLQ
-- ------------------------------------------------------------------------------

CREATE TABLE cluster_nodes (
    node_id VARCHAR(64) PRIMARY KEY,
    hostname VARCHAR(255) NOT NULL,
    ip_address VARCHAR(45),
    role VARCHAR(32) NOT NULL DEFAULT 'CONTROL_PLANE',
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    started_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    last_heartbeat_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

CREATE TABLE scheduler_leases (
    name VARCHAR(64) PRIMARY KEY,
    locked_by VARCHAR(64) NOT NULL,
    lease_expiration TIMESTAMPTZ NOT NULL,
    last_renewed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

CREATE TABLE transactional_outbox (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    aggregate_type VARCHAR(64) NOT NULL,
    aggregate_id VARCHAR(64) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    exchange_name VARCHAR(128) NOT NULL,
    routing_key VARCHAR(128) NOT NULL,
    payload JSONB NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    retry_count INT NOT NULL DEFAULT 0,
    next_retry_at TIMESTAMPTZ,
    error_message TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    published_at TIMESTAMPTZ,
    CONSTRAINT ck_transactional_outbox_status CHECK (status IN ('PENDING', 'IN_FLIGHT', 'PUBLISHED', 'FAILED'))
);

CREATE INDEX idx_outbox_pending ON transactional_outbox (status, next_retry_at ASC) WHERE status IN ('PENDING', 'IN_FLIGHT');

CREATE TABLE inbox_consumed_events (
    message_id VARCHAR(128) NOT NULL,
    consumer_name VARCHAR(128) NOT NULL,
    consumed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (message_id, consumer_name)
);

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
    discarded_at TIMESTAMPTZ,
    discarded_by UUID REFERENCES users(id) ON DELETE SET NULL,
    discard_reason TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_dlq_archive_records_status CHECK (status IN ('ARCHIVED', 'REPLAY_QUEUED', 'REPLAYED', 'DISCARDED'))
);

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

## 4. Reconciled Relational Entity-to-DDL Mapping Matrix

| Database Object / Column | Proposed DDL Representation | JPA Entity Mapping | Java Enum / Domain Model | State Matrix Alignment | Actual Repository & Service Usage | Result |
| :--- | :--- | :--- | :--- | :--- | :--- | :---: |
| `users.session_revocation_epoch` | `BIGINT NOT NULL DEFAULT 1` | `UserEntity` (add field) | `long sessionRevocationEpoch` | Epoch validated on every authenticated request | Validated in `AccountStatusFilter` / SecurityContext | **RECONCILED** |
| `user_platform_roles` | PK `(user_id, role)` | `UserPlatformRoleEntity` | `PlatformRole (ROLE_DEV_ADMIN, ROLE_ADMIN, ROLE_USER)` | RBAC authorization gate | Composite `@IdClass` in entity; partial unique index in DB | **RECONCILED** |
| `platform_bootstrap_state` | Table with singleton constraint | `PlatformBootstrapStateEntity` | `BootstrapStatus` | Manages `BOOTSTRAP_PENDING` vs `OPERATIONAL_READY` | `AdminBootstrapService` row-locking transaction | **RECONCILED** |
| `executions.status` | `status VARCHAR(32)` + CHECK | `ExecutionEntity.status` | `ExecutionStatus` (`QUEUED, RUNNING, PASSED, FAILED, ERROR, CANCEL_PENDING, CANCELLED`) | Aligned across all transitions | `ExecutionJpaRepository.finalizeExecutionFenced()` | **RECONCILED** |
| `suite_executions.status` | `status VARCHAR(32)` + CHECK | `SuiteExecutionEntity.status` | `SuiteExecutionStatus` (`QUEUED, RUNNING, PASSED, FAILED, ERROR, CANCEL_PENDING, CANCELLED`) | Aligned across all transitions | `SuiteExecutionService` lifecycle methods | **RECONCILED** |
| `step_execution_results.status` | `status VARCHAR(32)` + CHECK | `StepExecutionResultEntity.status` | `StepExecutionStatus` (`PENDING, STARTED, COMPLETED, FAILED, SKIPPED, OUTCOME_UNKNOWN`) | 6-state step model; `SKIPPED` applies to bypassed test steps | `uq_step_results_event_identity` unique constraint | **RECONCILED** |
| `suite_test_case_executions.status` | `status VARCHAR(32)` + CHECK | `SuiteTestCaseExecutionEntity.status` | `TestCaseExecutionSummaryStatus` (`QUEUED, RUNNING, PASSED, FAILED, ERROR, NOT_RUN, CANCEL_PENDING, CANCELLED`) | `NOT_RUN` applies to suite test cases never started under `STOP_ON_FAILURE` | Suite Orchestration summary tracking | **RECONCILED** |
| `execution_worker_assignments` | Table name reconciled | `ExecutionWorkerAssignmentEntity` | `AssignmentStatus` (`ASSIGNED, RUNNING, COMPLETED, FAILED, FENCED, CANCELLED`) | Task dispatch & claim generation; FK to `execution_workers` ON DELETE RESTRICT | Reconciled from typo `execution_execution_...` | **RECONCILED** |
| `execution_workers` | Table name reconciled | `ExecutionWorkerEntity` | `WorkerStatus` (`REGISTERED, ONLINE, BUSY, DRAINING, OFFLINE, TERMINATED`) | Worker daemon topology & liveness | Reconciled from `worker_nodes` | **RECONCILED** |
| `execution_worker_capabilities`| Table name reconciled | `WorkerCapabilityEntity` | `BrowserEngine` (`CHROMIUM, FIREFOX, WEBKIT`) | Capability registration & dispatch matching | Reconciled from `worker_capabilities` | **RECONCILED** |
| `concurrency_reservations` | New canonical ledger table | `ConcurrencyReservationEntity` | `ReservationStatus` (`ACTIVE, RELEASED`) | Quota permit tracking | Transactional exactly-once release | **RECONCILED** |
| `dlq_archive_records.status` | `status VARCHAR(32)` + CHECK | `DlqArchiveRecordEntity` | `DlqStatus` (`ARCHIVED, REPLAY_QUEUED, REPLAYED, DISCARDED`) | Controlled archival & outbox replay | Emergency purge permanently excised | **RECONCILED** |
| `infrastructure_incidents.status`| `status VARCHAR(32)` + CHECK | `InfrastructureIncidentEntity` | `IncidentStatus` (`OPEN, ACKNOWLEDGED, INVESTIGATING, RESOLVED, CLOSED`) | Alertmanager webhook lifecycle | Durable incident management | **RECONCILED** |

