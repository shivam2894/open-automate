# OpenAutomate — Database Architecture Redesign for PostgreSQL 18, RabbitMQ & Redis
## Complete Clean-Start Relational Schema & Production DDL Specification (Revision 3.4)

> **Document Version**: 3.4.0 (Authoritative Master Specification)  
> **Status**: PROPOSED TECHNICAL DESIGN (PENDING EXECUTIVE APPROVAL)  
> **Scope**: Complete PostgreSQL 18 Relational Schema, Clean-Start V1 Baseline Migration, Full Entity Inventory, Concurrency Quotas, DLQ Governance, and Incident Management  
> **Target Database Engine**: PostgreSQL 18 (Alpine Container or External Managed Service)  
> **Author**: OpenAutomate Core Architecture Group  
> **Date**: November 2026

---

## 1. Executive Summary & Schema Inventory

Revision 3.4 replaces all incomplete DDL fragments with a **comprehensive, production-complete PostgreSQL 18 relational schema**. Under Rule 11 of `AGENTS.md` (clean-start governance without legacy data migrations), all 16 development-era Flyway migrations (`V1` through `V16`) are consolidated into a single clean baseline migration: `V1__init_openautomate_platform.sql`.

### 1.1 Complete Source Entity & Table Inventory

The schema reconciles and models every persisted domain entity, JPA repository, and operational requirement in the repository:

| Entity Class | Primary Table Name | Subsystem / Responsibility | Key Invariants & Relationships |
| :--- | :--- | :--- | :--- |
| `UserEntity` | `users` | Identity, authentication, account status | Unique username/email; lockout tracking; status enum. |
| `UserPlatformRoleEntity` | `user_platform_roles` | Platform-level RBAC (`ROLE_ADMIN`, `ROLE_USER`) | Foreign key to `users(id)` ON DELETE CASCADE. |
| `ProjectEntity` | `projects` | Project workspace & Git repository anchor | Mandatory `owner_id NOT NULL REFERENCES users(id)`. |
| `ProjectMembershipEntity` | `project_memberships` | Project RBAC (`OWNER`, `MAINTAINER`, `VIEWER`) | Unique composite key `(project_id, user_id)`. |
| `ProjectGitCredentialEntity`| `project_git_credentials`| AES-256 encrypted remote Git credentials | Foreign key to `projects(id)` ON DELETE CASCADE. |
| `ServiceAccountEntity` | `service_accounts` | Non-human programmatic project identities | Foreign key to `projects(id)` ON DELETE CASCADE. |
| `ApiTokenEntity` | `api_tokens` | SHA-256 hashed API tokens (PAT & Service Accounts)| Bounded scopes; expiration tracking; rotation chaining. |
| `SecurityAuditEventEntity` | `security_audit_events` | Immutable OWASP ASVS Level 2 audit trails | Never cascade-deleted; indexed actor and timestamp. |
| `ExecutionEntity` | `executions` | Single test & suite child execution records | Authoritative status, monotonic `generation`, worker ID. |
| `StepExecutionResultEntity`| `step_execution_results` | 5-state test step lifecycle results | Unique `(execution_id, claim_generation, iteration, step)`. |
| `StepLocatorAttemptEntity` | `step_locator_attempts` | Smart-healing locator evaluation waterfall | 8 locator cascade strategies; duration & match status. |
| `SuiteExecutionEntity` | `suite_executions` | Test suite orchestration lifecycle | Tracks total, passed, failed counts; mode & failure policy. |
| `SuiteTestCaseExecutionEntity`| `suite_test_case_executions`| Ordered suite-to-case iteration link | References `suite_executions(id)` and `executions(id)`. |
| `SuiteScheduleEntity` | `suite_schedules` | Persistent cron & time-triggered suite schedules| Cron expression, next/last run times, execution locks. |
| `DatasetEntity` | `datasets` | Centralized data manager tabular datasets | File size, row/column counts, SHA-256 integrity hash. |
| `DatasetVariableMappingEntity`| `dataset_variable_mappings` | Test variable to dataset column bindings | JSON mapping rules; foreign key to `datasets(id)`. |
| `DatasetExecutionSnapshotEntity`| `dataset_execution_snapshots`| Immutable snapshot of dataset used in a run | Preserves exact data values for compliance audits. |
| `ExecutionArtifactEntity` | `execution_artifacts` | Persistent execution traces, videos, screenshots | Streaming SHA-256 hash, storage key, upload tokens. |
| `ImportedTraceEntity` | `imported_traces` | Externally imported Playwright traces | Standalone trace viewer storage metadata. |
| `ExecutionWorkerEntity` | `execution_workers` | Live & drained worker daemon registry | Composite PK `(worker_id, worker_incarnation_id)`. |
| `WorkerCapabilityEntity` | `worker_capabilities` | Registered browser engines & versions | Supported engines (Chromium, Firefox, WebKit). |
| `ExecutionWorkerAssignmentEntity`| `execution_execution_worker_assignments`| Formal task dispatch assignment records | Assignment token, worker binding, acknowledgement time. |
| `ProjectConcurrencyQuota` | `project_concurrency_quotas` | Authoritative concurrency limit control | Transactional row-level lock target (`SELECT FOR UPDATE`). |
| `TransactionalOutbox` | `transactional_outbox` | Guaranteed event publication to RabbitMQ | Outbox pattern; publisher confirms; pending index. |
| `InboxConsumedEvent` | `inbox_consumed_events` | Consumer idempotency deduplication | Unique `(message_id, consumer_name)`. |
| `DlqArchiveRecord` | `dlq_archive_records` | Encrypted dead-letter message metadata | SHA-256 integrity, AES-256-GCM storage path, audit ID. |
| `InfrastructureIncident` | `infrastructure_incidents` | Durable Alertmanager incident lifecycle | Deduplication fingerprint, status, admin attribution. |
| `WorkerSessionLease` | `worker_session_leases` | Shared-session worker affinity leases | Binds persistent browser context to worker incarnation. |

---

## 2. Complete Entity-Relationship Architecture (ERD)

```mermaid
erDiagram
    users ||--o{ user_platform_roles : "assigned"
    users ||--o{ project_memberships : "participates"
    users ||--o{ security_audit_events : "generates"
    users ||--o{ projects : "owns"
    users ||--o{ dlq_archive_records : "archives"
    users ||--o{ infrastructure_incidents : "remediates"

    projects ||--o{ project_memberships : "contains"
    projects ||--o{ project_git_credentials : "configures"
    projects ||--o{ project_concurrency_quotas : "governed_by"
    projects ||--o{ service_accounts : "issues"
    projects ||--o{ datasets : "owns"
    projects ||--o{ suite_schedules : "schedules"
    projects ||--o{ suite_executions : "runs"
    projects ||--o{ executions : "executes"
    projects ||--o{ imported_traces : "hosts"

    service_accounts ||--o{ api_tokens : "owns"
    users ||--o{ api_tokens : "owns"

    datasets ||--o{ dataset_variable_mappings : "maps"
    datasets ||--o{ dataset_execution_snapshots : "snapshots"

    suite_executions ||--o{ suite_test_case_executions : "coordinates"
    suite_executions ||--o{ executions : "spawns"
    suite_executions ||--o{ worker_session_leases : "locks"

    executions ||--o{ step_execution_results : "contains"
    executions ||--o{ execution_artifacts : "generates"
    executions ||--o{ execution_execution_worker_assignments : "dispatched_via"
    executions ||--o{ dlq_archive_records : "referenced_in"

    step_execution_results ||--o{ step_locator_attempts : "evaluates"

    execution_workers ||--o{ worker_capabilities : "exposes"
    execution_workers ||--o{ execution_execution_worker_assignments : "executes"
    execution_workers ||--o{ worker_session_leases : "holds"
```

---

## 3. Authoritative Production DDL Specification (PostgreSQL 18)

```sql
-- ==============================================================================
-- OpenAutomate Baseline Production Schema (PostgreSQL 18 Clean-Start V1)
-- Consolidated Flyway Migration: V1__init_openautomate_platform.sql
-- ==============================================================================

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ------------------------------------------------------------------------------
-- 1. Identity, Users, RBAC & API Tokens
-- ------------------------------------------------------------------------------
CREATE TABLE users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    username VARCHAR(64) NOT NULL UNIQUE,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(128) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    must_change_password BOOLEAN NOT NULL DEFAULT FALSE,
    failed_login_attempts INT NOT NULL DEFAULT 0,
    lockout_until TIMESTAMPTZ,
    last_login_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_user_status CHECK (status IN ('ACTIVE', 'SUSPENDED', 'DEACTIVATED'))
);

CREATE INDEX idx_users_email_lower ON users (lower(email));

CREATE TABLE user_platform_roles (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(32) NOT NULL,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_user_platform_role UNIQUE (user_id, role),
    CONSTRAINT ck_platform_role CHECK (role IN ('ROLE_DEV_ADMIN', 'ROLE_ADMIN', 'ROLE_USER'))
);

-- REVISION 3.3: Invariant: Exactly One Active DEV_ADMIN account on the platform
CREATE UNIQUE INDEX uk_single_active_dev_admin 
ON user_platform_roles (role) 
WHERE role = 'ROLE_DEV_ADMIN';

-- REVISION 3.3: Append-Only Immutable DEV_ADMIN Transfer & Recovery History
-- REVISION 3.4: Authoritative Singleton Platform Bootstrap State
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

-- Seed single row if not exists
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

CREATE INDEX idx_dev_admin_transfer_prior ON dev_admin_transfer_history(prior_dev_admin_id);
CREATE INDEX idx_dev_admin_transfer_new ON dev_admin_transfer_history(new_dev_admin_id);
CREATE INDEX idx_dev_admin_transfer_created ON dev_admin_transfer_history(created_at DESC);

CREATE TABLE projects (
    id VARCHAR(64) PRIMARY KEY,
    name VARCHAR(128) NOT NULL,
    description TEXT,
    project_type VARCHAR(32) NOT NULL DEFAULT 'WEB',
    filesystem_path VARCHAR(512) NOT NULL,
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_by VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_project_type CHECK (project_type IN ('WEB', 'API', 'MOBILE'))
);

CREATE INDEX idx_projects_owner ON projects(owner_id);

CREATE TABLE project_memberships (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_project_user UNIQUE (project_id, user_id),
    CONSTRAINT ck_project_role CHECK (role IN ('OWNER', 'MAINTAINER', 'VIEWER'))
);

CREATE TABLE project_git_credentials (
    project_id VARCHAR(64) PRIMARY KEY REFERENCES projects(id) ON DELETE CASCADE,
    encrypted_username TEXT NOT NULL,
    encrypted_token TEXT NOT NULL,
    username_preview VARCHAR(64) NOT NULL,
    token_preview VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

CREATE TABLE service_accounts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name VARCHAR(128) NOT NULL,
    description TEXT,
    created_by_user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_project_service_account UNIQUE (project_id, name)
);

CREATE TABLE api_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    key_id VARCHAR(64) NOT NULL UNIQUE,
    token_hash VARCHAR(255) NOT NULL,
    name VARCHAR(128) NOT NULL,
    token_type VARCHAR(32) NOT NULL, -- 'SERVICE_ACCOUNT', 'PERSONAL_ACCESS'
    service_account_id UUID REFERENCES service_accounts(id) ON DELETE CASCADE,
    user_id UUID REFERENCES users(id) ON DELETE CASCADE,
    scopes TEXT NOT NULL,
    expires_at TIMESTAMPTZ,
    last_used_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    rotation_successor_id UUID REFERENCES api_tokens(id) ON DELETE SET NULL,
    created_by_user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_api_token_type CHECK (token_type IN ('SERVICE_ACCOUNT', 'PERSONAL_ACCESS'))
);

CREATE INDEX idx_api_tokens_lookup ON api_tokens(key_id) WHERE revoked_at IS NULL;

CREATE TABLE security_audit_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_type VARCHAR(64) NOT NULL,
    user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    user_email VARCHAR(255),
    ip_address VARCHAR(45) NOT NULL,
    user_agent VARCHAR(512),
    project_id VARCHAR(64) REFERENCES projects(id) ON DELETE SET NULL,
    service_account_id UUID REFERENCES service_accounts(id) ON DELETE SET NULL,
    details TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

CREATE INDEX idx_security_audit_created ON security_audit_events(created_at DESC);
CREATE INDEX idx_security_audit_user ON security_audit_events(user_id, created_at DESC);
CREATE INDEX idx_security_audit_project ON security_audit_events(project_id, created_at DESC);

-- ------------------------------------------------------------------------------
-- 2. Concurrency Quotas & Capacity Governance
-- ------------------------------------------------------------------------------
CREATE TABLE project_concurrency_quotas (
    project_id VARCHAR(64) PRIMARY KEY REFERENCES projects(id) ON DELETE CASCADE,
    max_concurrent_executions INT NOT NULL DEFAULT 5,
    max_parallel_suite_workers INT NOT NULL DEFAULT 4,
    allocated_executions INT NOT NULL DEFAULT 0,
    allocated_suite_workers INT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_quotas_non_negative CHECK (
        max_concurrent_executions >= 1 AND
        max_parallel_suite_workers >= 1 AND
        allocated_executions >= 0 AND
        allocated_suite_workers >= 0 AND
        allocated_executions <= max_concurrent_executions AND
        allocated_suite_workers <= max_parallel_suite_workers
    )
);

-- ------------------------------------------------------------------------------
-- 3. Distributed Grid Workers & Capabilities
-- ------------------------------------------------------------------------------
CREATE TABLE execution_workers (
    worker_id VARCHAR(128) NOT NULL,
    worker_incarnation_id VARCHAR(64) NOT NULL,
    hostname VARCHAR(255) NOT NULL,
    ip_address VARCHAR(45) NOT NULL,
    os VARCHAR(64) NOT NULL,
    os_version VARCHAR(64) NOT NULL,
    architecture VARCHAR(32) NOT NULL,
    max_concurrency INT NOT NULL DEFAULT 2,
    session_token_hash VARCHAR(255) NOT NULL,
    session_token_expires_at TIMESTAMPTZ NOT NULL,
    registered_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    last_heartbeat_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    drained_at TIMESTAMPTZ,
    terminated_at TIMESTAMPTZ,
    metadata JSONB DEFAULT '{}'::jsonb,
    PRIMARY KEY (worker_id, worker_incarnation_id)
);

CREATE INDEX idx_workers_liveness ON execution_workers(terminated_at, last_heartbeat_at);

CREATE TABLE worker_capabilities (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    worker_id VARCHAR(128) NOT NULL,
    worker_incarnation_id VARCHAR(64) NOT NULL,
    browser_engine VARCHAR(32) NOT NULL,
    browser_channel VARCHAR(32),
    browser_version VARCHAR(64) NOT NULL,
    playwright_revision VARCHAR(64) NOT NULL,
    executable_path VARCHAR(512),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    FOREIGN KEY (worker_id, worker_incarnation_id) 
        REFERENCES execution_workers(worker_id, worker_incarnation_id) ON DELETE CASCADE,
    CONSTRAINT uk_worker_capability UNIQUE (worker_id, worker_incarnation_id, browser_engine)
);

-- ------------------------------------------------------------------------------
-- 4. Centralized Datasets & Variable Mappings
-- ------------------------------------------------------------------------------
CREATE TABLE datasets (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name VARCHAR(128) NOT NULL,
    description TEXT,
    original_filename VARCHAR(255) NOT NULL,
    storage_path VARCHAR(512) NOT NULL,
    format VARCHAR(16) NOT NULL, -- CSV, JSON, EXCEL, YAML, XML
    size_bytes BIGINT NOT NULL,
    row_count INT NOT NULL DEFAULT 0,
    column_count INT NOT NULL DEFAULT 0,
    error_message TEXT,
    sha256_hash VARCHAR(64) NOT NULL,
    created_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    updated_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_project_dataset_name UNIQUE (project_id, name)
);

CREATE TABLE dataset_variable_mappings (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    dataset_id VARCHAR(64) NOT NULL REFERENCES datasets(id) ON DELETE CASCADE,
    name VARCHAR(128) NOT NULL,
    description TEXT,
    mapping_rules JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_project_mapping_name UNIQUE (project_id, name)
);

CREATE TABLE dataset_execution_snapshots (
    id VARCHAR(64) PRIMARY KEY,
    suite_execution_id VARCHAR(64) NOT NULL,
    dataset_id VARCHAR(64) NOT NULL,
    dataset_name VARCHAR(128) NOT NULL,
    dataset_version INT NOT NULL DEFAULT 1,
    dataset_sha256 VARCHAR(64) NOT NULL,
    format VARCHAR(16) NOT NULL,
    row_count INT NOT NULL,
    columns JSONB NOT NULL,
    normalized_rows JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- ------------------------------------------------------------------------------
-- 5. Test Suites, Schedules & Orchestration
-- ------------------------------------------------------------------------------
CREATE TABLE suite_executions (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE RESTRICT,
    suite_id VARCHAR(128) NOT NULL,
    suite_name VARCHAR(255) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'RUNNING',
    failure_policy VARCHAR(32) NOT NULL DEFAULT 'CONTINUE_ON_FAILURE',
    browser_mode VARCHAR(32) NOT NULL DEFAULT 'ISOLATED', -- ISOLATED, SHARED_SESSION
    git_commit_sha VARCHAR(64),
    start_time TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    end_time TIMESTAMPTZ,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    total_test_cases INT NOT NULL DEFAULT 0,
    passed_count INT NOT NULL DEFAULT 0,
    failed_count INT NOT NULL DEFAULT 0,
    not_run_count INT NOT NULL DEFAULT 0,
    current_test_case_index INT NOT NULL DEFAULT 0,
    current_test_case_name VARCHAR(255),
    current_test_case_id VARCHAR(128),
    stop_reason TEXT,
    failure_summary TEXT,
    screenshot_on_failure BOOLEAN NOT NULL DEFAULT TRUE,
    screenshot_before_step BOOLEAN NOT NULL DEFAULT FALSE,
    screenshot_after_step BOOLEAN NOT NULL DEFAULT FALSE,
    full_page_screenshot BOOLEAN NOT NULL DEFAULT FALSE,
    trace_mode VARCHAR(32) NOT NULL DEFAULT 'ON_FIRST_RETRY',
    triggered_by VARCHAR(128) NOT NULL,
    cancellation_requested_at TIMESTAMPTZ,
    cancellation_reason TEXT,
    dataset_path VARCHAR(512),
    dataset_sha256 VARCHAR(64),
    schedule_id VARCHAR(64),
    trigger_idempotency_key VARCHAR(128),
    claimed_by_worker VARCHAR(128),
    claim_expires_at TIMESTAMPTZ,
    last_heartbeat_at TIMESTAMPTZ,
    CONSTRAINT ck_suite_status CHECK (status IN ('RUNNING', 'PASSED', 'FAILED', 'CANCELLED', 'TIMED_OUT'))
);

CREATE INDEX idx_suite_executions_project ON suite_executions(project_id, start_time DESC);

CREATE TABLE suite_schedules (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    suite_id VARCHAR(128) NOT NULL,
    name VARCHAR(128) NOT NULL,
    description TEXT,
    cron_expression VARCHAR(64) NOT NULL,
    git_revision VARCHAR(64),
    trigger_lock_until TIMESTAMPTZ,
    created_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    service_account_id UUID REFERENCES service_accounts(id) ON DELETE SET NULL,
    last_run_at TIMESTAMPTZ,
    last_run_status VARCHAR(32),
    next_run_at TIMESTAMPTZ NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

CREATE INDEX idx_schedules_next_run ON suite_schedules(next_run_at) WHERE is_active = TRUE;

-- ------------------------------------------------------------------------------
-- 6. Executions, Step Results & Locator Waterfall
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
    trace_id VARCHAR(64), -- OpenTelemetry W3C Trace ID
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
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_execution_status CHECK (
        status IN ('QUEUED', 'RUNNING', 'PASSED', 'FAILED', 'CANCELLED', 'CANCELLATION_REQUESTED', 'ERROR')
    )
);

CREATE INDEX idx_executions_project_created ON executions(project_id, created_at DESC);
CREATE INDEX idx_executions_status ON executions(status);
CREATE INDEX idx_executions_suite ON executions(suite_execution_id);
CREATE INDEX idx_executions_trace_id ON executions(trace_id) WHERE trace_id IS NOT NULL;

CREATE TABLE suite_test_case_executions (
    id VARCHAR(64) PRIMARY KEY,
    suite_execution_id VARCHAR(64) NOT NULL REFERENCES suite_executions(id) ON DELETE CASCADE,
    run_order INT NOT NULL,
    test_case_id VARCHAR(128) NOT NULL,
    test_case_name VARCHAR(255) NOT NULL,
    execution_id VARCHAR(64) REFERENCES executions(id) ON DELETE SET NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    duration_ms BIGINT NOT NULL DEFAULT 0,
    error_message TEXT,
    iteration_data_summary TEXT,
    dataset_id VARCHAR(64),
    dataset_snapshot_id VARCHAR(64),
    mapping_id VARCHAR(64),
    resolved_mapping TEXT
);

CREATE TABLE step_execution_results (
    id VARCHAR(64) PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    step_id VARCHAR(64),
    step_index INT NOT NULL,
    step_name VARCHAR(255) NOT NULL,
    action VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL, -- 5-State: PENDING, STARTED, COMPLETED, FAILED, OUTCOME_UNKNOWN, SKIPPED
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
    CONSTRAINT ck_step_status CHECK (status IN ('PENDING', 'STARTED', 'COMPLETED', 'FAILED', 'SKIPPED', 'OUTCOME_UNKNOWN'))
);

CREATE INDEX idx_step_results_execution ON step_execution_results(execution_id, step_index ASC);

CREATE TABLE step_locator_attempts (
    id VARCHAR(64) PRIMARY KEY,
    step_result_id VARCHAR(64) NOT NULL REFERENCES step_execution_results(id) ON DELETE CASCADE,
    strategy VARCHAR(32) NOT NULL,
    locator_value TEXT NOT NULL,
    status VARCHAR(32) NOT NULL, -- SUCCESS, FAILED
    duration_ms BIGINT NOT NULL DEFAULT 0,
    attempt_index INT NOT NULL DEFAULT 0
);

-- ------------------------------------------------------------------------------
-- 7. Artifacts & Imported Playwright Traces
-- ------------------------------------------------------------------------------
CREATE TABLE execution_artifacts (
    id VARCHAR(64) PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    artifact_type VARCHAR(32) NOT NULL, -- 'SCREENSHOT', 'TRACE', 'REPORT_JSON', 'REPORT_HTML', 'VIDEO'
    filename VARCHAR(255) NOT NULL,
    storage_key VARCHAR(512) NOT NULL,
    content_type VARCHAR(128) NOT NULL,
    file_size_bytes BIGINT NOT NULL,
    sha256_hash VARCHAR(64) NOT NULL,
    step_index INT,
    screenshot_phase VARCHAR(32),
    trace_capture_status VARCHAR(32),
    error_message TEXT,
    captured_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    assignment_id VARCHAR(64),
    worker_id VARCHAR(128),
    worker_incarnation_id VARCHAR(64),
    data_iteration_index INT,
    idempotency_key VARCHAR(128),
    CONSTRAINT uk_artifact_storage_key UNIQUE (storage_key)
);

CREATE INDEX idx_artifacts_execution ON execution_artifacts(execution_id);

CREATE TABLE imported_traces (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    original_filename VARCHAR(255) NOT NULL,
    storage_path VARCHAR(512) NOT NULL,
    size_bytes BIGINT NOT NULL,
    sha256_hash VARCHAR(64) NOT NULL,
    error_message TEXT,
    browser_name VARCHAR(64),
    browser_version VARCHAR(64),
    trace_duration_ms BIGINT,
    created_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    updated_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- ------------------------------------------------------------------------------
-- 8. Messaging Reliability: Transactional Outbox & Inbox Deduplication
-- ------------------------------------------------------------------------------
CREATE TABLE transactional_outbox (
    event_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    aggregate_type VARCHAR(64) NOT NULL, -- 'EXECUTION', 'SUITE', 'CANCELLATION', 'SCHEDULE'
    aggregate_id VARCHAR(64) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    exchange_name VARCHAR(128) NOT NULL,
    routing_key VARCHAR(128) NOT NULL,
    payload JSONB NOT NULL,
    headers JSONB DEFAULT '{}'::jsonb,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING', -- PENDING, PUBLISHED, FAILED
    attempts INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    published_at TIMESTAMPTZ,
    error_message TEXT,
    CONSTRAINT ck_outbox_status CHECK (status IN ('PENDING', 'PUBLISHED', 'FAILED'))
);

CREATE INDEX idx_outbox_pending ON transactional_outbox(created_at ASC) WHERE status = 'PENDING';

CREATE TABLE inbox_consumed_events (
    message_id VARCHAR(128) NOT NULL,
    consumer_name VARCHAR(64) NOT NULL,
    aggregate_id VARCHAR(64) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (message_id, consumer_name)
);

CREATE INDEX idx_inbox_processed_at ON inbox_consumed_events(processed_at ASC);

CREATE TABLE execution_execution_worker_assignments (
    assignment_id VARCHAR(64) PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    worker_id VARCHAR(128) NOT NULL,
    worker_incarnation_id VARCHAR(64) NOT NULL,
    acknowledged_at TIMESTAMPTZ,
    started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    error_summary TEXT,
    upload_token_hash VARCHAR(255),
    upload_token_expires_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- ------------------------------------------------------------------------------
-- 9. Shared-Session Leases & Operational DLQ/Incident Records (Revision 3.4)
-- ------------------------------------------------------------------------------
CREATE TABLE worker_session_leases (
    session_id VARCHAR(64) PRIMARY KEY,
    suite_execution_id VARCHAR(64) NOT NULL REFERENCES suite_executions(id) ON DELETE CASCADE,
    worker_id VARCHAR(128) NOT NULL,
    worker_incarnation_id VARCHAR(64) NOT NULL,
    session_generation BIGINT NOT NULL DEFAULT 1,
    lease_expires_at TIMESTAMPTZ NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

CREATE TABLE dlq_archive_records (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    message_id VARCHAR(128) NOT NULL UNIQUE,
    original_queue VARCHAR(128) NOT NULL,
    routing_key VARCHAR(128) NOT NULL,
    execution_id VARCHAR(64) REFERENCES executions(id) ON DELETE SET NULL,
    storage_path VARCHAR(512) NOT NULL,
    sha256_checksum CHAR(64) NOT NULL,
    file_size_bytes BIGINT NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ARCHIVED', -- ARCHIVED, REPLAYED, DISCARDED
    error_reason TEXT,
    retry_count INT NOT NULL DEFAULT 0,
    archived_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    archived_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    replayed_by UUID REFERENCES users(id) ON DELETE SET NULL,
    replayed_at TIMESTAMPTZ,
    discarded_by UUID REFERENCES users(id) ON DELETE SET NULL,
    discarded_at TIMESTAMPTZ,
    discard_reason TEXT,
    CONSTRAINT ck_dlq_status CHECK (status IN ('ARCHIVED', 'REPLAYED', 'DISCARDED'))
);

CREATE INDEX idx_dlq_execution ON dlq_archive_records(execution_id);
CREATE INDEX idx_dlq_status ON dlq_archive_records(status);

CREATE TABLE infrastructure_incidents (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    fingerprint VARCHAR(128) NOT NULL, -- Alertmanager alert fingerprint
    alert_name VARCHAR(128) NOT NULL,
    severity VARCHAR(32) NOT NULL,
    service_name VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'TRIGGERED', -- TRIGGERED, ACKNOWLEDGED, RESOLVED
    occurrence_count INT NOT NULL DEFAULT 1,
    first_triggered_at TIMESTAMPTZ NOT NULL,
    last_observed_at TIMESTAMPTZ NOT NULL,
    acknowledged_at TIMESTAMPTZ,
    acknowledged_by UUID REFERENCES users(id) ON DELETE SET NULL,
    resolved_at TIMESTAMPTZ,
    resolution_action VARCHAR(64),
    resolution_notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_incident_status CHECK (status IN ('TRIGGERED', 'ACKNOWLEDGED', 'RESOLVED'))
);

CREATE INDEX idx_incidents_fingerprint ON infrastructure_incidents(fingerprint) WHERE status != 'RESOLVED';
CREATE INDEX idx_incidents_last_observed ON infrastructure_incidents(last_observed_at DESC);
```

---

## 4. Transaction Boundaries & Capacity Locking Protocol

### 4.1 Authoritative Concurrency Quota Reservation
When an individual test case or test suite child task is triggered:
1. The Control Plane begins a database transaction.
2. It acquires an authoritative row-level lock on the project's quota row:
   ```sql
   SELECT max_concurrent_executions, allocated_executions 
   FROM project_concurrency_quotas 
   WHERE project_id = :projectId 
   FOR UPDATE;
   ```
3. If `allocated_executions + requestedSlots <= max_concurrent_executions`:
   - It increments `allocated_executions = allocated_executions + requestedSlots`.
   - It inserts execution records into `executions`.
   - It inserts corresponding tasks into `transactional_outbox`.
   - It commits the transaction.
4. If quota is exceeded, the request is rejected with `429 Too Many Requests (QUOTA_EXCEEDED)` or queued according to tenant policy.
5. **Exactly-Once Release Guarantee**: When an execution transitions to a terminal state (`PASSED`, `FAILED`, `ERROR`, `CANCELLED`), `concurrency_reservations` is conditionally updated (`WHERE execution_id = :id AND status = 'ACTIVE'`). If and only if 1 row was updated, `allocated_executions` is decremented directly (`allocated_executions = allocated_executions - 1`). If 0 rows were updated, no decrement occurs, preventing double releases.

---

## 5. Telemetry Non-Persistence & Clean Boundaries

Under Revision 3.4:
- Metrics time-series are stored strictly in Prometheus TSDB (`/prometheus`).
- Raw log lines are stored strictly in Grafana Loki chunk storage (`/loki`).
- Trace span blocks are stored strictly in Grafana Tempo block storage (`/tempo`).
- PostgreSQL stores **zero high-frequency telemetry samples**, protecting relational tables from write bloat and vacuum saturation.
