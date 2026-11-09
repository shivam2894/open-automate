-- ==============================================================================
-- OpenAutomate Clean-Start Platform Baseline (V1__init_openautomate_platform.sql)
-- Database Engine: PostgreSQL 18
-- Authoritative Specification: Phase 03 Revision 03I
-- ==============================================================================

CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ------------------------------------------------------------------------------
-- 0. Ensure Database Roles Exist
-- ------------------------------------------------------------------------------
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'openautomate_admin') THEN
        CREATE ROLE openautomate_admin;
    END IF;
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'openautomate_app') THEN
        CREATE ROLE openautomate_app;
    END IF;
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'openautomate_recovery') THEN
        CREATE ROLE openautomate_recovery;
    END IF;
END $$;

CREATE SCHEMA IF NOT EXISTS openautomate_system;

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

INSERT INTO platform_bootstrap_state (id, is_bootstrapped, token_status)
VALUES ('GLOBAL_PLATFORM_STATE', FALSE, 'UNPROVISIONED')
ON CONFLICT (id) DO NOTHING;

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
    IF NOT COALESCE(v_is_bootstrapped, FALSE) THEN
        RETURN NULL;
    END IF;

    -- Invariant 1: Bootstrapped platform must have a non-null dev_admin_user_id
    IF v_anchor_user_id IS NULL THEN
        RAISE EXCEPTION 'DEV_ADMIN invariant violation: platform is bootstrapped but dev_admin_user_id is NULL'
            USING ERRCODE = 'restrict_violation';
    END IF;

    -- Invariant 2: Exactly 1 user must hold ROLE_DEV_ADMIN
    SELECT COUNT(*), (SELECT user_id FROM public.user_platform_roles WHERE role = 'ROLE_DEV_ADMIN' LIMIT 1)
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

-- ------------------------------------------------------------------------------
-- 2. Project Governance & Git Collaboration
-- ------------------------------------------------------------------------------

CREATE TABLE projects (
    id VARCHAR(64) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    default_branch VARCHAR(64) NOT NULL DEFAULT 'main',
    project_type VARCHAR(32) NOT NULL DEFAULT 'WEB',
    filesystem_path VARCHAR(1024),
    created_by VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uk_projects_name UNIQUE (name)
);

CREATE TABLE project_memberships (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(32) NOT NULL DEFAULT 'VIEWER',
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uq_project_user_membership UNIQUE (project_id, user_id),
    CONSTRAINT ck_project_memberships_role CHECK (role IN ('OWNER', 'MAINTAINER', 'VIEWER'))
);

CREATE TABLE project_git_credentials (
    project_id VARCHAR(64) PRIMARY KEY REFERENCES projects(id) ON DELETE CASCADE,
    id UUID DEFAULT gen_random_uuid(),
    remote_name VARCHAR(64) NOT NULL DEFAULT 'origin',
    remote_url VARCHAR(1024),
    auth_type VARCHAR(32) NOT NULL DEFAULT 'TOKEN',
    encrypted_username VARCHAR(1024),
    encrypted_token TEXT NOT NULL DEFAULT '',
    encrypted_token_or_key BYTEA,
    iv BYTEA,
    username_preview VARCHAR(64),
    token_preview VARCHAR(32),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_project_git_auth_type CHECK (auth_type IN ('TOKEN', 'BASIC', 'SSH_KEY'))
);

CREATE TABLE service_accounts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name VARCHAR(128) NOT NULL,
    description TEXT,
    client_id VARCHAR(64) NOT NULL DEFAULT '',
    role VARCHAR(32) NOT NULL DEFAULT 'MAINTAINER',
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_service_accounts_status CHECK (status IN ('ACTIVE', 'REVOKED'))
);

CREATE TABLE api_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID REFERENCES users(id) ON DELETE CASCADE,
    service_account_id UUID REFERENCES service_accounts(id) ON DELETE CASCADE,
    name VARCHAR(128) NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    prefix VARCHAR(16) NOT NULL,
    token_type VARCHAR(32) NOT NULL DEFAULT 'PERSONAL_ACCESS',
    scopes VARCHAR(512),
    expires_at TIMESTAMPTZ,
    last_used_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    revoked_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    rotation_successor_id UUID REFERENCES api_tokens(id) ON DELETE SET NULL,
    created_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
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

-- Application role restriction: prohibit direct mutation on bootstrap anchor and audit events
REVOKE UPDATE, DELETE ON public.platform_bootstrap_state FROM openautomate_app;
GRANT SELECT ON public.platform_bootstrap_state TO openautomate_app;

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
    browser_mode VARCHAR(32) NOT NULL DEFAULT 'ISOLATED',
    failure_policy VARCHAR(32) NOT NULL DEFAULT 'CONTINUE_ON_FAILURE',
    parallel_workers INT NOT NULL DEFAULT 1 CHECK (parallel_workers >= 1),
    git_commit_sha VARCHAR(64),
    status VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
    total_test_cases INT NOT NULL DEFAULT 0,
    passed_test_cases INT NOT NULL DEFAULT 0,
    passed_count INT NOT NULL DEFAULT 0,
    failed_test_cases INT NOT NULL DEFAULT 0,
    failed_count INT NOT NULL DEFAULT 0,
    error_test_cases INT NOT NULL DEFAULT 0,
    skipped_test_cases INT NOT NULL DEFAULT 0,
    not_run_count INT NOT NULL DEFAULT 0,
    current_test_case_index INT NOT NULL DEFAULT 0,
    current_test_case_name VARCHAR(255),
    current_test_case_id VARCHAR(64),
    stop_reason TEXT,
    failure_summary TEXT,
    screenshot_on_failure BOOLEAN NOT NULL DEFAULT TRUE,
    screenshot_before_step BOOLEAN NOT NULL DEFAULT FALSE,
    screenshot_after_step BOOLEAN NOT NULL DEFAULT FALSE,
    full_page_screenshot BOOLEAN NOT NULL DEFAULT FALSE,
    trace_mode VARCHAR(32) NOT NULL DEFAULT 'ON_FIRST_RETRY',
    start_time TIMESTAMPTZ,
    end_time TIMESTAMPTZ,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    triggered_by VARCHAR(128) NOT NULL,
    triggered_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    cancellation_requested_at TIMESTAMPTZ,
    cancelled_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    cancellation_reason VARCHAR(255),
    cleanup_status VARCHAR(32) NOT NULL DEFAULT 'CLEAN',
    dataset_path VARCHAR(1024),
    dataset_sha256 VARCHAR(64),
    schedule_id VARCHAR(64),
    trigger_idempotency_key VARCHAR(128) UNIQUE,
    claimed_by_worker VARCHAR(128),
    claim_expires_at TIMESTAMPTZ,
    claim_generation BIGINT NOT NULL DEFAULT 1,
    last_heartbeat_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uq_suite_executions_id_project UNIQUE (id, project_id),
    CONSTRAINT ck_suite_executions_status CHECK (
        status IN ('QUEUED', 'RUNNING', 'PASSED', 'FAILED', 'ERROR', 'CANCEL_PENDING', 'CANCELLED')
    ),
    CONSTRAINT ck_suite_executions_policy CHECK (failure_policy IN ('CONTINUE_ON_FAILURE', 'STOP_ON_FAILURE'))
);

CREATE INDEX idx_suite_executions_project_time ON suite_executions (project_id, created_at DESC);

CREATE TABLE suite_schedules (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    suite_id VARCHAR(128) NOT NULL,
    name VARCHAR(255) NOT NULL DEFAULT 'Default Schedule',
    description TEXT,
    cron_expression VARCHAR(64) NOT NULL,
    time_zone VARCHAR(64) NOT NULL DEFAULT 'UTC',
    timezone VARCHAR(64) NOT NULL DEFAULT 'UTC',
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    parallel_workers INT NOT NULL DEFAULT 1,
    headless BOOLEAN NOT NULL DEFAULT TRUE,
    browser_mode VARCHAR(32) NOT NULL DEFAULT 'ISOLATED',
    failure_policy VARCHAR(32) NOT NULL DEFAULT 'CONTINUE_ON_FAILURE',
    git_revision VARCHAR(64),
    misfire_policy VARCHAR(32) NOT NULL DEFAULT 'FIRE_ONCE',
    trigger_lock_until TIMESTAMPTZ,
    target_browser VARCHAR(32) NOT NULL DEFAULT 'CHROMIUM',
    created_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    service_account_id UUID REFERENCES service_accounts(id) ON DELETE SET NULL,
    last_run_at TIMESTAMPTZ,
    last_run_status VARCHAR(32),
    next_run_at TIMESTAMPTZ,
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
    triggered_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    cancellation_requested_at TIMESTAMPTZ,
    cancelled_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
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
    cleanup_status VARCHAR(32) NOT NULL DEFAULT 'CLEAN',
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
    iteration_index INT NOT NULL DEFAULT 0,
    total_iterations INT NOT NULL DEFAULT 1,
    iteration_data_summary TEXT,
    dataset_id VARCHAR(64),
    dataset_snapshot_id VARCHAR(64),
    mapping_id VARCHAR(64),
    resolved_mapping JSONB,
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
    upload_token_hash VARCHAR(64),
    upload_token_expires_at TIMESTAMPTZ,
    upload_token_revoked BOOLEAN NOT NULL DEFAULT FALSE,
    error_summary TEXT,
    CONSTRAINT fk_worker_assignments_worker FOREIGN KEY (worker_id, worker_incarnation_id)
        REFERENCES execution_workers (worker_id, worker_incarnation_id) ON DELETE RESTRICT,
    CONSTRAINT ck_execution_worker_assignments_status CHECK (
        status IN ('ASSIGNED', 'RUNNING', 'COMPLETED', 'FAILED', 'FENCED', 'CANCELLED')
    ),
    CONSTRAINT uq_worker_assignments_fencing UNIQUE (assignment_id, execution_id, worker_id, worker_incarnation_id, claim_generation),
    CONSTRAINT uq_worker_assignments_triple UNIQUE (assignment_id, execution_id, worker_incarnation_id, claim_generation)
);

CREATE TABLE execution_dispatch_queue (
    queue_id VARCHAR(64) PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    suite_execution_id VARCHAR(64),
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    priority INTEGER NOT NULL DEFAULT 100,
    required_browser_engine VARCHAR(32) NOT NULL DEFAULT 'CHROMIUM',
    required_browser_channel VARCHAR(32),
    required_browser_version VARCHAR(64),
    required_labels JSONB DEFAULT '[]'::jsonb,
    payload JSONB NOT NULL DEFAULT '{}'::jsonb,
    status VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
    attempts INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL DEFAULT 3,
    enqueued_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    next_visible_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    assigned_at TIMESTAMPTZ,
    assigned_worker_id VARCHAR(64),
    assigned_worker_incarnation_id VARCHAR(36),
    CONSTRAINT uq_dispatch_queue_execution UNIQUE (execution_id)
);

CREATE INDEX idx_dispatch_queue_pending 
    ON execution_dispatch_queue (priority ASC, next_visible_at ASC) 
    WHERE status = 'QUEUED';

CREATE INDEX idx_worker_assignments_worker ON execution_worker_assignments (worker_id, status);
CREATE INDEX idx_worker_assignments_exec ON execution_worker_assignments (execution_id, claim_generation);

-- Cross-reference constraint linking execution claim to authoritative assignment ledger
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
    priority INT NOT NULL DEFAULT 1,
    strategy VARCHAR(32) NOT NULL,
    locator_value TEXT NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'FAILED',
    message TEXT,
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
    claim_generation BIGINT NOT NULL DEFAULT 1,
    assignment_id VARCHAR(64) REFERENCES execution_worker_assignments(assignment_id) ON DELETE SET NULL,
    worker_id VARCHAR(64),
    worker_incarnation_id VARCHAR(36),
    data_iteration_index INT,
    idempotency_key VARCHAR(128),
    upload_status VARCHAR(32) NOT NULL DEFAULT 'COMPLETED',
    uploaded_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_execution_artifacts_type CHECK (
        artifact_type IN ('SCREENSHOT', 'TRACE', 'VIDEO', 'LOG', 'REPORT_JSON', 'REPORT_HTML')
    )
);

CREATE INDEX idx_execution_artifacts_exec ON execution_artifacts (execution_id, artifact_type);

CREATE TABLE imported_traces (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    original_filename VARCHAR(255) NOT NULL DEFAULT '',
    filename VARCHAR(255) NOT NULL DEFAULT '',
    storage_path VARCHAR(1024) NOT NULL,
    storage_key VARCHAR(1024) NOT NULL DEFAULT '',
    size_bytes BIGINT NOT NULL DEFAULT 0,
    file_size_bytes BIGINT NOT NULL DEFAULT 0,
    sha256_hash VARCHAR(64) NOT NULL,
    validation_status VARCHAR(32) NOT NULL DEFAULT 'READY',
    error_message TEXT,
    browser_name VARCHAR(64),
    browser_version VARCHAR(64),
    trace_duration_ms BIGINT,
    metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
    uploaded_by VARCHAR(128) NOT NULL DEFAULT 'system',
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    created_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    updated_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL
);

-- ------------------------------------------------------------------------------
-- 7. Datasets & Data-Driven Parameterization
-- ------------------------------------------------------------------------------

CREATE TABLE datasets (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    original_filename VARCHAR(255) NOT NULL DEFAULT '',
    file_type VARCHAR(16) NOT NULL DEFAULT 'CSV',
    format VARCHAR(32) NOT NULL DEFAULT 'CSV',
    storage_path VARCHAR(1024) NOT NULL,
    file_size_bytes BIGINT NOT NULL DEFAULT 0,
    size_bytes BIGINT NOT NULL DEFAULT 0,
    sha256_hash VARCHAR(64) NOT NULL,
    row_count INT NOT NULL DEFAULT 0,
    column_count INT NOT NULL DEFAULT 0,
    columns JSONB NOT NULL DEFAULT '[]'::jsonb,
    validation_status VARCHAR(32) NOT NULL DEFAULT 'VALID',
    error_message TEXT,
    version INT NOT NULL DEFAULT 1,
    format_metadata JSONB DEFAULT '{}'::jsonb,
    created_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    updated_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uq_datasets_id_project UNIQUE (id, project_id),
    CONSTRAINT uk_datasets_project_name UNIQUE (project_id, name)
);

CREATE TABLE dataset_variable_mappings (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    dataset_id VARCHAR(64) NOT NULL,
    test_case_id VARCHAR(128),
    variable_name VARCHAR(128),
    column_name VARCHAR(128),
    name VARCHAR(255),
    description TEXT,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    mapping_rules JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT fk_mappings_dataset_project FOREIGN KEY (dataset_id, project_id)
        REFERENCES datasets (id, project_id) ON DELETE RESTRICT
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
    incarnation_id VARCHAR(36) NOT NULL DEFAULT '00000000-0000-0000-0000-000000000000',
    hostname VARCHAR(255) NOT NULL,
    ip_address VARCHAR(45) NOT NULL,
    http_port INT NOT NULL DEFAULT 8080,
    port INT NOT NULL DEFAULT 8080,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    started_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    startup_time TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    last_heartbeat_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    drained_at TIMESTAMPTZ,
    metadata JSONB,
    CONSTRAINT ck_cluster_nodes_status CHECK (status IN ('ACTIVE', 'DRAINING', 'SHUTDOWN', 'TERMINATED', 'DEAD'))
);

CREATE TABLE scheduler_leases (
    name VARCHAR(64) PRIMARY KEY,
    owner_node_id VARCHAR(64) NOT NULL REFERENCES cluster_nodes(node_id) ON DELETE RESTRICT,
    acquired_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    renewed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    expires_at TIMESTAMPTZ NOT NULL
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
    replayed_from_dlq_record_id UUID REFERENCES dlq_archive_records(id) ON DELETE SET NULL,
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

CREATE INDEX idx_outbox_replayed_from ON transactional_outbox (replayed_from_dlq_record_id)
WHERE replayed_from_dlq_record_id IS NOT NULL;

ALTER TABLE dlq_archive_records
ADD CONSTRAINT fk_dlq_replayed_as_message
FOREIGN KEY (replayed_as_message_id)
REFERENCES transactional_outbox (id) ON DELETE SET NULL;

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

-- ------------------------------------------------------------------------------
-- 9. Authoritative Concurrency Quota PL/pgSQL Engine
-- ------------------------------------------------------------------------------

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

-- ------------------------------------------------------------------------------
-- 10. General Application Role Grants
-- ------------------------------------------------------------------------------
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO openautomate_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO openautomate_app;
GRANT EXECUTE ON ALL FUNCTIONS IN SCHEMA openautomate_system TO openautomate_app;

-- Re-assert explicit security restrictions on openautomate_app
REVOKE UPDATE, DELETE ON public.platform_bootstrap_state FROM openautomate_app;
REVOKE UPDATE, DELETE, TRUNCATE ON public.security_audit_events FROM openautomate_app;
REVOKE DELETE, TRUNCATE ON public.dlq_archive_records FROM openautomate_app;
REVOKE EXECUTE ON PROCEDURE openautomate_system.emergency_transfer_dev_admin(UUID, TEXT, VARCHAR, VARCHAR) FROM openautomate_app;

