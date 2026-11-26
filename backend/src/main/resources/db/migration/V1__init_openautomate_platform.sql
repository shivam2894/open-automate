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
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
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
    trace_mode VARCHAR(32) NOT NULL DEFAULT 'ON_FAILURE',
    record_video BOOLEAN NOT NULL DEFAULT FALSE,
    capture_console_logs BOOLEAN NOT NULL DEFAULT FALSE,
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
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    test_case_id VARCHAR(128) NOT NULL,
    test_case_name VARCHAR(255) NOT NULL,
    suite_execution_id VARCHAR(64),
    parent_execution_id VARCHAR(64) REFERENCES executions(id) ON DELETE CASCADE,
    git_commit_sha VARCHAR(64),
    status VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
    start_time TIMESTAMPTZ,
    end_time TIMESTAMPTZ,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    total_steps INT NOT NULL DEFAULT 0,
    failed_step_index INT,
    failed_invocation_id VARCHAR(64),
    error_message TEXT,
    failure_category VARCHAR(64),
    failure_target_object_id VARCHAR(64),
    failure_target_object_name VARCHAR(255),
    screenshot_on_failure BOOLEAN NOT NULL DEFAULT TRUE,
    screenshot_before_step BOOLEAN NOT NULL DEFAULT FALSE,
    screenshot_after_step BOOLEAN NOT NULL DEFAULT FALSE,
    full_page_screenshot BOOLEAN NOT NULL DEFAULT FALSE,
    trace_mode VARCHAR(32) NOT NULL DEFAULT 'ON_FAILURE',
    record_video BOOLEAN NOT NULL DEFAULT FALSE,
    capture_console_logs BOOLEAN NOT NULL DEFAULT FALSE,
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
        status IN ('QUEUED', 'DISPATCHED', 'RUNNING', 'PASSED', 'FAILED', 'ERROR', 'CANCEL_PENDING', 'CANCELLED', 'SKIPPED')
    )
);

CREATE INDEX idx_executions_project_time ON executions (project_id, created_at DESC);
CREATE INDEX idx_executions_suite ON executions (suite_execution_id) WHERE suite_execution_id IS NOT NULL;
CREATE INDEX idx_executions_status ON executions (status) WHERE status IN ('QUEUED', 'DISPATCHED', 'RUNNING', 'CANCEL_PENDING');
CREATE INDEX idx_executions_parent_iteration ON executions (suite_execution_id, data_iteration_index);
CREATE INDEX idx_executions_parent_id ON executions (parent_execution_id) WHERE parent_execution_id IS NOT NULL;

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
    invocation_id VARCHAR(64) PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    authored_node_id VARCHAR(64),
    parent_invocation_id VARCHAR(64) REFERENCES step_execution_results(invocation_id) ON DELETE SET NULL,
    component_id VARCHAR(64),
    execution_path VARCHAR(512),
    depth INT NOT NULL DEFAULT 0,
    node_type VARCHAR(32) NOT NULL DEFAULT 'ACTION',
    branch_key VARCHAR(64),
    loop_iteration INT,
    attempt_number INT,
    execution_seq INT NOT NULL,
    step_id VARCHAR(64),
    step_index INT NOT NULL,
    step_name VARCHAR(255) NOT NULL,
    action VARCHAR(64),
    status VARCHAR(32) NOT NULL,
    skip_reason VARCHAR(64),
    condition_outcome BOOLEAN,
    condition_summary TEXT,
    claim_generation BIGINT NOT NULL DEFAULT 1,
    data_iteration_index INT NOT NULL DEFAULT 1,
    invocation_revision BIGINT NOT NULL DEFAULT 1,
    last_event_id VARCHAR(64),
    resolved_object_id VARCHAR(64),
    resolved_object_name VARCHAR(255),
    matched_locator_strategy VARCHAR(32),
    matched_locator_value TEXT,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    error_code VARCHAR(64),
    error_message TEXT,
    diagnostic TEXT,
    error_category VARCHAR(64),
    diagnostic_code VARCHAR(64),
    expected_value VARCHAR(4000),
    actual_value VARCHAR(4000),
    comparison_mode VARCHAR(32),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_parent_not_self CHECK (parent_invocation_id IS NULL OR parent_invocation_id <> invocation_id),
    CONSTRAINT ck_invocation_revision_positive CHECK (invocation_revision >= 1),
    CONSTRAINT uq_invocation_exec_seq UNIQUE (execution_id, claim_generation, data_iteration_index, execution_seq),
    CONSTRAINT ck_step_execution_results_status CHECK (
        status IN ('QUEUED', 'PENDING', 'STARTED', 'RUNNING', 'COMPLETED', 'PASSED', 'FAILED', 'SKIPPED', 'CANCELLED', 'ERROR', 'OUTCOME_UNKNOWN')
    ),
    CONSTRAINT ck_step_execution_results_node_type CHECK (
        node_type IN ('ACTION', 'CONDITIONAL', 'VARIABLE', 'WAIT', 'RETRY', 'TRY_CATCH', 'LOOP', 'LOOP_CONTROL', 'CALL_COMPONENT')
    )
);

CREATE INDEX idx_step_results_execution ON step_execution_results (execution_id, execution_seq ASC);
CREATE INDEX idx_step_results_parent_invocation ON step_execution_results (parent_invocation_id) WHERE parent_invocation_id IS NOT NULL;
CREATE INDEX idx_step_results_diagnostic_code ON step_execution_results (diagnostic_code) WHERE diagnostic_code IS NOT NULL;

CREATE TABLE step_locator_attempts (
    id VARCHAR(64) PRIMARY KEY,
    invocation_id VARCHAR(64) NOT NULL REFERENCES step_execution_results(invocation_id) ON DELETE CASCADE,
    priority INT NOT NULL DEFAULT 1,
    strategy VARCHAR(32) NOT NULL,
    locator_value TEXT NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'FAILED',
    message TEXT,
    matched BOOLEAN NOT NULL DEFAULT FALSE,
    evaluation_duration_ms BIGINT NOT NULL DEFAULT 0,
    error_message TEXT,
    frame_level INT NOT NULL DEFAULT 0,
    frame_path TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

CREATE INDEX idx_locator_attempts_invocation ON step_locator_attempts (invocation_id);
CREATE INDEX idx_locator_attempts_frame_path ON step_locator_attempts (invocation_id, frame_level);

CREATE TABLE execution_artifacts (
    id VARCHAR(64) PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    invocation_id VARCHAR(64) REFERENCES step_execution_results(invocation_id) ON DELETE SET NULL,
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
        artifact_type IN (
            'SCREENSHOT', 'STEP_FAILURE', 'STEP_SCREENSHOT', 'STEP_BEFORE', 'STEP_AFTER',
            'FULL_PAGE', 'TRACE', 'VIDEO', 'LOG', 'CONSOLE_LOG', 'REPORT_JSON', 'REPORT_HTML',
            'OTHER', 'DOWNLOAD'
        )
    )
);

CREATE INDEX idx_execution_artifacts_exec ON execution_artifacts (execution_id, artifact_type);
CREATE INDEX idx_execution_artifacts_invocation ON execution_artifacts (invocation_id) WHERE invocation_id IS NOT NULL;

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


-- ==============================================================================
-- Consolidated Platform Structures (formerly V2-V18)
-- ==============================================================================

-- OpenAutomate Migration Phase 05: Forward-Only Flyway Migration
-- Redis 7.2+ Integration: Two-Layer Authentication Rate Limiting & Durable Lockout Support

-- 1. Add last_failed_login_at to users table for 15-minute inactivity window and lockout reset tracking
ALTER TABLE users ADD COLUMN IF NOT EXISTS last_failed_login_at TIMESTAMPTZ;

-- 2. Create authoritative ip_lockout_records table for IP-level consecutive failure tracking
CREATE TABLE IF NOT EXISTS ip_lockout_records (
    ip_address INET PRIMARY KEY,
    failed_attempts INT NOT NULL DEFAULT 0,
    locked_until TIMESTAMPTZ,
    first_failed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    last_failed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

-- 3. Partial index on locked_until for fast pre-auth lockout verification
CREATE INDEX IF NOT EXISTS idx_ip_lockout_locked_until 
ON ip_lockout_records(locked_until) 
WHERE locked_until IS NOT NULL;



-- ==============================================================================
-- OpenAutomate Migration Phase 06: Forward-Only Flyway Migration
-- Distributed Worker Grid, Execution Pipeline Unification & Incarnation Fencing
-- Authoritative Specification: Revision 06M
-- ==============================================================================

-- 1. Extend Execution Statuses to Include DISPATCHED
-- ck_executions_status already consolidated into V1 executions DDL

-- Extend Outbox Statuses to Include SEALED_SUPERSEDED
ALTER TABLE public.transactional_outbox DROP CONSTRAINT IF EXISTS ck_outbox_status;
ALTER TABLE public.transactional_outbox ADD CONSTRAINT ck_outbox_status CHECK (
    status IN ('PENDING', 'IN_FLIGHT', 'PUBLISHED', 'FAILED', 'DEAD_LETTER', 'SEALED_SUPERSEDED')
);

-- Ensure Execution Worker and Execution Columns
ALTER TABLE public.execution_workers ADD COLUMN IF NOT EXISTS is_fenced BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE public.execution_workers ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ DEFAULT clock_timestamp();
ALTER TABLE public.executions ADD COLUMN IF NOT EXISTS current_assignment_id VARCHAR(64);
ALTER TABLE public.executions ADD COLUMN IF NOT EXISTS worker_incarnation_id VARCHAR(36);

-- 2. Artifact Storage Authority Leadership Table (Tier S0)
CREATE TABLE IF NOT EXISTS public.artifact_storage_authority_leadership (
    singleton_id INT PRIMARY KEY DEFAULT 1,
    current_leader_instance_id VARCHAR(64) NOT NULL,
    current_leadership_epoch BIGINT NOT NULL DEFAULT 1,
    lease_expires_at TIMESTAMPTZ NOT NULL,
    last_heartbeat_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    fencing_token_sequence BIGINT NOT NULL DEFAULT 1000,
    CONSTRAINT ck_singleton_row CHECK (singleton_id = 1),
    CONSTRAINT ck_epoch_positive CHECK (current_leadership_epoch > 0)
);

-- 3. Artifact Storage Coordination Table (Tier S1)
CREATE TABLE IF NOT EXISTS public.artifact_storage_coordination (
    storage_key VARCHAR(1024) PRIMARY KEY,
    fencing_generation BIGINT NOT NULL DEFAULT 1,
    active_owner_type VARCHAR(32), -- 'UPLOAD' or 'RECONCILER'
    active_owner_id UUID,
    leadership_epoch BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_fencing_generation_positive CHECK (fencing_generation > 0)
);

-- 4. Artifact Upload Leases Table (Tier S3)
CREATE TABLE IF NOT EXISTS public.artifact_upload_leases (
    lease_id UUID PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    artifact_id VARCHAR(64) NOT NULL,
    storage_key VARCHAR(1024) NOT NULL,
    sha256_hash VARCHAR(64) NOT NULL,
    worker_id VARCHAR(64) NOT NULL,
    worker_incarnation_id VARCHAR(36) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    last_renewed_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    CONSTRAINT ck_upload_lease_status CHECK (status IN ('ACTIVE', 'COMPLETED', 'ABORTED', 'EXPIRED'))
);

CREATE INDEX IF NOT EXISTS idx_upload_leases_reconcile 
ON public.artifact_upload_leases (storage_key, status, expires_at);

-- 5. Artifact Reconciliation Claims Table (Tier S2)
CREATE TABLE IF NOT EXISTS public.artifact_reconciliation_claims (
    storage_key VARCHAR(1024) PRIMARY KEY,
    claim_id UUID NOT NULL,
    reconciler_node_id VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'CLAIMED',
    claimed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    expires_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    CONSTRAINT ck_reconciliation_claim_status CHECK (status IN ('CLAIMED', 'COMPLETED', 'ABORTED'))
);

CREATE INDEX IF NOT EXISTS idx_reconciliation_claims_active 
ON public.artifact_reconciliation_claims (storage_key, status, expires_at);

-- ------------------------------------------------------------------------------
-- 6. Authoritative Stored Functions (openautomate_system)
-- ------------------------------------------------------------------------------

-- Decrement Project Concurrency Quota (Tier 2 in Canonical Lock Order)
CREATE OR REPLACE FUNCTION openautomate_system.decrement_project_quota(
    p_project_id VARCHAR(64),
    p_decrement_count INT
) RETURNS INT AS $$
DECLARE
    v_allocated INT;
BEGIN
    -- 1. Lock Project Concurrency Quota Row FOR UPDATE (Tier 2 in Canonical Lock Order)
    SELECT allocated_executions
    INTO v_allocated
    FROM public.project_concurrency_quotas
    WHERE project_id = p_project_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'INVARIANT_VIOLATION_QUOTA_NOT_FOUND: Project % does not exist in project_concurrency_quotas',
            p_project_id
            USING ERRCODE = 'data_exception';
    END IF;

    -- 2. Explicit Verification of Quota Invariant (Fail-Closed)
    IF v_allocated < p_decrement_count THEN
        RAISE EXCEPTION 'INVARIANT_VIOLATION_NEGATIVE_QUOTA: Project % has allocated_executions % which is less than release count %',
            p_project_id, v_allocated, p_decrement_count
            USING ERRCODE = 'check_violation';
    END IF;

    -- 3. Exact Decrement
    UPDATE public.project_concurrency_quotas
    SET allocated_executions = v_allocated - p_decrement_count,
        updated_at = clock_timestamp()
    WHERE project_id = p_project_id;

    RETURN v_allocated - p_decrement_count;
END;
$$ LANGUAGE plpgsql;

-- Decrement Worker Capacity (Tier 7 in Canonical Lock Order)
CREATE OR REPLACE FUNCTION openautomate_system.decrement_worker_capacity(
    p_worker_id VARCHAR(64),
    p_worker_incarnation_id VARCHAR(36),
    p_decrement_count INT
) RETURNS INT AS $$
DECLARE
    v_active_concurrency INT;
    v_max_concurrency INT;
    v_status VARCHAR(32);
BEGIN
    -- 1. Lock Worker Row FOR UPDATE (Tier 7 in Canonical Lock Order)
    SELECT active_concurrency, max_concurrency, status
    INTO v_active_concurrency, v_max_concurrency, v_status
    FROM public.execution_workers
    WHERE worker_id = p_worker_id AND worker_incarnation_id = p_worker_incarnation_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'INVARIANT_VIOLATION_WORKER_NOT_FOUND: Worker % with incarnation % does not exist',
            p_worker_id, p_worker_incarnation_id
            USING ERRCODE = 'data_exception';
    END IF;

    -- 2. Explicit Verification of Capacity Invariant (Fail-Closed)
    IF v_active_concurrency < p_decrement_count THEN
        RAISE EXCEPTION 'INVARIANT_VIOLATION_NEGATIVE_WORKER_CONCURRENCY: Worker % with incarnation % has active_concurrency % which is less than decrement count %',
            p_worker_id, p_worker_incarnation_id, v_active_concurrency, p_decrement_count
            USING ERRCODE = 'check_violation';
    END IF;

    -- 3. Exact Decrement & Status Update
    UPDATE public.execution_workers
    SET active_concurrency = v_active_concurrency - p_decrement_count,
        status = CASE 
            WHEN (v_active_concurrency - p_decrement_count) < v_max_concurrency AND status = 'BUSY' THEN 'ONLINE'
            ELSE status
        END,
        updated_at = clock_timestamp()
    WHERE worker_id = p_worker_id AND worker_incarnation_id = p_worker_incarnation_id;

    RETURN v_active_concurrency - p_decrement_count;
END;
$$ LANGUAGE plpgsql;

-- Reclaim Stale Unstarted Dispatch (DEP-02-P06-01 Phase 1)
CREATE OR REPLACE FUNCTION openautomate_system.reclaim_stale_unstarted_dispatch(
    p_execution_id VARCHAR(64)
) RETURNS BOOLEAN AS $$
DECLARE
    v_project_id VARCHAR(64);
    v_suite_execution_id VARCHAR(64);
    v_current_assignment_id VARCHAR(64);
    v_claimed_by_worker VARCHAR(128);
    v_worker_incarnation_id VARCHAR(36);
    v_claim_generation BIGINT;
    v_claim_expires_at TIMESTAMPTZ;
    v_last_heartbeat_at TIMESTAMPTZ;
    v_res_status VARCHAR(32);
    v_asgn_status VARCHAR(32);
    v_started_at TIMESTAMPTZ;
BEGIN
    -- Preliminary MVCC read to identify hierarchy keys
    SELECT project_id, suite_execution_id, current_assignment_id, claimed_by_worker, 
           worker_incarnation_id, claim_generation, claim_expires_at, last_heartbeat_at
    INTO v_project_id, v_suite_execution_id, v_current_assignment_id, v_claimed_by_worker,
         v_worker_incarnation_id, v_claim_generation, v_claim_expires_at, v_last_heartbeat_at
    FROM public.executions
    WHERE id = p_execution_id AND status = 'DISPATCHED';

    IF NOT FOUND THEN
        RETURN FALSE;
    END IF;

    -- =========================================================================
    -- CANONICAL ASCENDING 7-TIER LOCK ACQUISITION
    -- =========================================================================

    -- Tier 1: Lock Project Parent Row (FOR KEY SHARE)
    PERFORM 1 FROM public.projects 
    WHERE id = v_project_id 
    FOR KEY SHARE;

    -- Tier 2: Lock Project Concurrency Quota Row (FOR UPDATE)
    PERFORM 1 FROM public.project_concurrency_quotas 
    WHERE project_id = v_project_id 
    FOR UPDATE;

    -- Tier 3: Lock Suite Parent Row (FOR UPDATE, if suite child execution)
    IF v_suite_execution_id IS NOT NULL THEN
        PERFORM 1 FROM public.suite_executions 
        WHERE id = v_suite_execution_id 
        FOR UPDATE;
    END IF;

    -- Tier 4: Lock Execution Row (FOR UPDATE) & Revalidate All 9 Predicates
    PERFORM 1 FROM public.executions e
    WHERE e.id = p_execution_id                                                  -- Predicate 1: Execution ID
      AND e.claim_generation = v_claim_generation                               -- Predicate 2: Expected claim generation
      AND e.status = 'DISPATCHED'                                                 -- Predicate 3: DISPATCHED state
      AND e.claimed_by_worker = v_claimed_by_worker                             -- Predicate 4: Assigned worker ID
      AND e.worker_incarnation_id = v_worker_incarnation_id                     -- Predicate 5: Worker incarnation ID
      AND e.claim_expires_at = v_claim_expires_at                               -- Predicate 6: Expected claim expiry timestamp
      AND e.claim_expires_at <= clock_timestamp()                                 -- Predicate 7: Expiry evaluated via PG time
      AND e.last_heartbeat_at IS NOT DISTINCT FROM v_last_heartbeat_at           -- Predicate 8: Expected heartbeat
      AND e.current_assignment_id = v_current_assignment_id                     -- Revalidation: Current assignment ID
    FOR UPDATE;

    IF NOT FOUND THEN
        -- Assignment advanced or was reclaimed concurrently; exit cleanly
        RETURN FALSE;
    END IF;

    -- Tier 5: Lock Concurrency Reservation Row (FOR UPDATE)
    SELECT status INTO v_res_status
    FROM public.concurrency_reservations
    WHERE execution_id = p_execution_id
    FOR UPDATE;

    -- Tier 6: Lock Execution Worker Assignment Row (FOR UPDATE) & Revalidate Predicate 9
    SELECT status, started_at INTO v_asgn_status, v_started_at
    FROM public.execution_worker_assignments
    WHERE assignment_id = v_current_assignment_id
      AND execution_id = p_execution_id
      AND worker_id = v_claimed_by_worker
      AND worker_incarnation_id = v_worker_incarnation_id
      AND claim_generation = v_claim_generation
    FOR UPDATE;

    IF NOT FOUND OR v_asgn_status != 'ASSIGNED' OR v_started_at IS NOT NULL THEN -- Predicate 9: started_at IS NULL
        RETURN FALSE;
    END IF;

    -- Tier 7: Lock Worker Row & Decrement Capacity via Authoritative PL/pgSQL Function
    PERFORM openautomate_system.decrement_worker_capacity(v_claimed_by_worker, v_worker_incarnation_id, 1);

    -- =========================================================================
    -- ATOMIC STATE MUTATIONS UNDER ACQUIRED CANONICAL LOCKS
    -- =========================================================================

    -- Reconcile Quota if Reservation was ACTIVE
    IF v_res_status = 'ACTIVE' THEN
        PERFORM openautomate_system.decrement_project_quota(v_project_id, 1);
        UPDATE public.concurrency_reservations
        SET status = 'RELEASED', released_at = clock_timestamp(), release_reason = 'LEASE_TIMEOUT'
        WHERE execution_id = p_execution_id;
    END IF;

    -- Reclaim Execution to QUEUED (Increment generation to fence superseded callbacks)
    UPDATE public.executions
    SET status = 'QUEUED',
        claimed_by_worker = NULL,
        worker_incarnation_id = NULL,
        claim_generation = claim_generation + 1,
        claim_expires_at = NULL,
        current_assignment_id = NULL,
        error_message = 'Worker dispatch timed out before execution start; returned to queue'
    WHERE id = p_execution_id;

    -- Fence Assignment
    UPDATE public.execution_worker_assignments
    SET status = 'FENCED',
        completed_at = clock_timestamp(),
        error_summary = 'Fenced by StaleExecutionAssignmentSweeperTask: claim lease expired before execution start'
    WHERE assignment_id = v_current_assignment_id;

    -- Seal Transactional Outbox
    UPDATE public.transactional_outbox
    SET status = 'SEALED_SUPERSEDED',
        last_error = 'Assignment reclaimed by StaleExecutionAssignmentSweeperTask before worker claim'
    WHERE aggregate_type = 'EXECUTION' AND aggregate_id = p_execution_id AND status = 'PENDING';

    RETURN TRUE;
END;
$$ LANGUAGE plpgsql;

-- Recover Interrupted Execution (DEP-02-P06-01 Phase 2: OUTCOME_UNKNOWN)
CREATE OR REPLACE FUNCTION openautomate_system.recover_interrupted_execution(
    p_execution_id VARCHAR(64)
) RETURNS BOOLEAN AS $$
DECLARE
    v_project_id VARCHAR(64);
    v_suite_execution_id VARCHAR(64);
    v_current_assignment_id VARCHAR(64);
    v_claimed_by_worker VARCHAR(128);
    v_worker_incarnation_id VARCHAR(36);
    v_claim_generation BIGINT;
    v_last_heartbeat_at TIMESTAMPTZ;
    v_res_status VARCHAR(32);
    v_asgn_status VARCHAR(32);
    v_started_at TIMESTAMPTZ;
BEGIN
    -- Preliminary MVCC read to identify hierarchy keys
    SELECT project_id, suite_execution_id, current_assignment_id, claimed_by_worker, 
           worker_incarnation_id, claim_generation, last_heartbeat_at
    INTO v_project_id, v_suite_execution_id, v_current_assignment_id, v_claimed_by_worker,
         v_worker_incarnation_id, v_claim_generation, v_last_heartbeat_at
    FROM public.executions
    WHERE id = p_execution_id AND status = 'RUNNING';

    IF NOT FOUND THEN
        RETURN FALSE;
    END IF;

    -- =========================================================================
    -- CANONICAL ASCENDING 7-TIER LOCK ACQUISITION
    -- =========================================================================

    -- Tier 1: Lock Project Parent Row (FOR KEY SHARE)
    PERFORM 1 FROM public.projects 
    WHERE id = v_project_id 
    FOR KEY SHARE;

    -- Tier 2: Lock Project Concurrency Quota Row (FOR UPDATE)
    PERFORM 1 FROM public.project_concurrency_quotas 
    WHERE project_id = v_project_id 
    FOR UPDATE;

    -- Tier 3: Lock Suite Parent Row (FOR UPDATE, if suite child execution)
    IF v_suite_execution_id IS NOT NULL THEN
        PERFORM 1 FROM public.suite_executions 
        WHERE id = v_suite_execution_id 
        FOR UPDATE;
    END IF;

    -- Tier 4: Lock Execution Row (FOR UPDATE) & Revalidate State
    PERFORM 1 FROM public.executions e
    WHERE e.id = p_execution_id
      AND e.status = 'RUNNING'
      AND e.claim_generation = v_claim_generation
      AND e.claimed_by_worker = v_claimed_by_worker
      AND e.worker_incarnation_id = v_worker_incarnation_id
      AND e.current_assignment_id = v_current_assignment_id
      AND e.last_heartbeat_at < clock_timestamp() - INTERVAL '30 seconds'
    FOR UPDATE;

    IF NOT FOUND THEN
        RETURN FALSE;
    END IF;

    -- Tier 5: Lock Concurrency Reservation Row (FOR UPDATE)
    SELECT status INTO v_res_status
    FROM public.concurrency_reservations
    WHERE execution_id = p_execution_id
    FOR UPDATE;

    -- Tier 6: Lock Execution Worker Assignment Row (FOR UPDATE) & Verify started_at IS NOT NULL
    SELECT status, started_at INTO v_asgn_status, v_started_at
    FROM public.execution_worker_assignments
    WHERE assignment_id = v_current_assignment_id
      AND execution_id = p_execution_id
      AND worker_id = v_claimed_by_worker
      AND worker_incarnation_id = v_worker_incarnation_id
      AND claim_generation = v_claim_generation
    FOR UPDATE;

    IF NOT FOUND OR v_asgn_status != 'RUNNING' OR v_started_at IS NULL THEN
        RETURN FALSE;
    END IF;

    -- Tier 7: Lock Worker Row & Decrement Capacity via Authoritative PL/pgSQL Function
    PERFORM openautomate_system.decrement_worker_capacity(v_claimed_by_worker, v_worker_incarnation_id, 1);

    -- =========================================================================
    -- ATOMIC STATE MUTATIONS UNDER ACQUIRED CANONICAL LOCKS
    -- =========================================================================

    -- Reconcile Quota if Reservation was ACTIVE
    IF v_res_status = 'ACTIVE' THEN
        PERFORM openautomate_system.decrement_project_quota(v_project_id, 1);
        UPDATE public.concurrency_reservations
        SET status = 'RELEASED', released_at = clock_timestamp(), release_reason = 'WORKER_CRASHED'
        WHERE execution_id = p_execution_id;
    END IF;

    -- Finalize Execution to ERROR / OUTCOME_UNKNOWN (Zero Blind Redispatch)
    UPDATE public.executions
    SET status = 'ERROR',
        failure_category = 'WORKER_CRASH_OR_TIMEOUT',
        error_message = 'Execution interrupted after browser actions commenced; worker heartbeat lost. Marked OUTCOME_UNKNOWN to prevent non-idempotent re-execution.',
        end_time = clock_timestamp()
    WHERE id = p_execution_id;

    -- Terminate Assignment to FAILED
    UPDATE public.execution_worker_assignments
    SET status = 'FAILED',
        completed_at = clock_timestamp(),
        error_summary = 'Worker heartbeat lost while RUNNING. In-flight execution marked OUTCOME_UNKNOWN.'
    WHERE assignment_id = v_current_assignment_id;

    -- Insert Security Audit Event (Satisfying append-only audit invariant)
    INSERT INTO public.security_audit_events (
        event_type, actor_username, target_resource, target_id, description, metadata, created_at
    ) VALUES (
        'EXECUTION_INTERRUPTED_OUTCOME_UNKNOWN',
        'system:sweeper',
        'EXECUTION',
        p_execution_id,
        'Sweeper recovered in-progress execution to OUTCOME_UNKNOWN',
        jsonb_build_object(
            'execution_id', p_execution_id,
            'project_id', v_project_id,
            'worker_id', v_claimed_by_worker,
            'worker_incarnation_id', v_worker_incarnation_id,
            'claim_generation', v_claim_generation
        ),
        clock_timestamp()
    );

    RETURN TRUE;
END;
$$ LANGUAGE plpgsql;

-- ------------------------------------------------------------------------------
-- 7. General Application Role Grants (Idempotent)
-- ------------------------------------------------------------------------------
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'openautomate_app') THEN
        GRANT SELECT, INSERT, UPDATE, DELETE ON public.artifact_storage_authority_leadership TO openautomate_app;
        GRANT SELECT, INSERT, UPDATE, DELETE ON public.artifact_storage_coordination TO openautomate_app;
        GRANT SELECT, INSERT, UPDATE, DELETE ON public.artifact_upload_leases TO openautomate_app;
        GRANT SELECT, INSERT, UPDATE, DELETE ON public.artifact_reconciliation_claims TO openautomate_app;
        GRANT EXECUTE ON ALL FUNCTIONS IN SCHEMA openautomate_system TO openautomate_app;
    END IF;
END $$;



-- ==============================================================================
-- OpenAutomate Phase 07: System Deployment Configuration & Capacity Authority
-- V4__phase_07_system_deployment_configuration.sql
-- ==============================================================================

CREATE TABLE IF NOT EXISTS public.system_deployment_configuration (
    id INT PRIMARY KEY DEFAULT 1,
    lifecycle_state VARCHAR(32) NOT NULL DEFAULT 'UNPROVISIONED',
    desired_workers INT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_by VARCHAR(128) NOT NULL DEFAULT 'SYSTEM',
    CONSTRAINT ck_system_deployment_configuration_single_row CHECK (id = 1),
    CONSTRAINT ck_system_deployment_configuration_lifecycle_state CHECK (
        lifecycle_state IN ('UNPROVISIONED', 'ACTIVE', 'DRAINING', 'DECOMMISSIONED')
    ),
    CONSTRAINT ck_system_deployment_configuration_desired_workers CHECK (
        desired_workers >= 0
    )
);

-- Seed authoritative single row id=1
INSERT INTO public.system_deployment_configuration (id, lifecycle_state, desired_workers, updated_at, updated_by)
VALUES (1, 'UNPROVISIONED', 0, clock_timestamp(), 'SYSTEM')
ON CONFLICT (id) DO NOTHING;



-- ==============================================================================
-- OpenAutomate Phase 08: Admin Operations Center
-- V5__update_infrastructure_incidents_partial_unique.sql
-- ==============================================================================

-- Step 1: Add columns to infrastructure_incidents as NULLable first
ALTER TABLE infrastructure_incidents
    ADD COLUMN IF NOT EXISTS labels JSONB,
    ADD COLUMN IF NOT EXISTS first_seen_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS last_seen_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS alertmanager_resolved_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS closed_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS closed_by UUID REFERENCES users(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS post_mortem_notes TEXT;

-- Step 2: Backfill historical timestamps from Phase 03 columns safely
UPDATE infrastructure_incidents
    SET first_seen_at = created_at,
        last_seen_at = updated_at
    WHERE first_seen_at IS NULL;

UPDATE infrastructure_incidents
    SET closed_at = updated_at
    WHERE status = 'CLOSED' AND closed_at IS NULL;

-- Step 3: Apply NOT NULL constraints and defaults for future inserts
ALTER TABLE infrastructure_incidents
    ALTER COLUMN first_seen_at SET NOT NULL,
    ALTER COLUMN first_seen_at SET DEFAULT clock_timestamp(),
    ALTER COLUMN last_seen_at SET NOT NULL,
    ALTER COLUMN last_seen_at SET DEFAULT clock_timestamp();

-- Step 4: Drop table-wide unique constraint to allow multi-generation incidents
ALTER TABLE infrastructure_incidents
    DROP CONSTRAINT IF EXISTS uk_infrastructure_incidents_fingerprint;

-- Partial Unique Index: Guarantees at most ONE active incident per alert fingerprint
CREATE UNIQUE INDEX IF NOT EXISTS idx_infrastructure_incidents_active_fingerprint
    ON infrastructure_incidents (fingerprint)
    WHERE status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING');

-- Step 5: Chronological index for advisory-locked historical generation lookups
CREATE INDEX IF NOT EXISTS idx_infrastructure_incidents_chronology
    ON infrastructure_incidents (fingerprint, first_seen_at DESC, created_at DESC);

-- Step 6: Worker Grid Durable Drain Deadline Column (P1-02 Reconciliation)
ALTER TABLE execution_workers
    ADD COLUMN IF NOT EXISTS drain_started_at TIMESTAMPTZ;



-- ==============================================================================
-- OpenAutomate Phase 08: Admin Operations Center Remediation
-- V6__phase_08_incident_supersession_and_drain_reconciliation.sql
-- ==============================================================================

-- Step 1: Add explicit supersession tracking columns to infrastructure_incidents
-- Enables multi-generation incident lifecycle transitions while strictly preserving
-- partial unique index idx_infrastructure_incidents_active_fingerprint.
ALTER TABLE infrastructure_incidents
    ADD COLUMN IF NOT EXISTS superseded_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS superseded_by_incident_id UUID REFERENCES infrastructure_incidents(id) ON DELETE SET NULL;

-- Step 2: Create index on superseded_by_incident_id for relationship tracing
CREATE INDEX IF NOT EXISTS idx_infrastructure_incidents_superseded
    ON infrastructure_incidents (superseded_by_incident_id);



-- ==============================================================================
-- OpenAutomate Phase 08: Admin Operations Center Final Reconciliation
-- V7__phase_08_superseded_status_and_db_clock_drain.sql
-- ==============================================================================

-- Step 1: Update status check constraint to support SUPERSEDED lifecycle state
ALTER TABLE infrastructure_incidents
    DROP CONSTRAINT IF EXISTS ck_infrastructure_incidents_status;

ALTER TABLE infrastructure_incidents
    ADD CONSTRAINT ck_infrastructure_incidents_status
    CHECK (status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING', 'RESOLVED', 'CLOSED', 'SUPERSEDED'));

-- Step 2: Index for DRAINING worker deadline sweeper query performance
CREATE INDEX IF NOT EXISTS idx_execution_workers_draining_deadline
    ON execution_workers (status, drain_started_at)
    WHERE status = 'DRAINING';



-- ==============================================================================
-- OpenAutomate Phase 08 Additive Migration V8
-- Expand Security Audit Actor Classification Check Constraint
-- ==============================================================================
-- Permits internal actors with 'system:%', 'service:%', or 'worker:%' prefixes
-- to have NULL client_ip, eliminating fabricated loopback (127.0.0.1) attribution
-- for non-HTTP, background, worker, and scheduled platform operations.
-- ==============================================================================

ALTER TABLE security_audit_events DROP CONSTRAINT IF EXISTS ck_security_audit_client_ip;

ALTER TABLE security_audit_events ADD CONSTRAINT ck_security_audit_client_ip CHECK (
    actor_username LIKE 'system:%' OR
    actor_username LIKE 'service:%' OR
    actor_username LIKE 'worker:%' OR
    client_ip IS NOT NULL
);



-- ==============================================================================
-- OpenAutomate Migration V9: Controlled Initial ROLE_DEV_ADMIN Bootstrap Procedures
-- ==============================================================================
-- Preserves V1's REVOKE UPDATE, DELETE ON public.platform_bootstrap_state FROM openautomate_app
-- while providing tightly-scoped, single-use SECURITY DEFINER stored procedures owned
-- by openautomate_admin and adhering strictly to check_dev_admin_invariants().
-- ==============================================================================

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'openautomate_admin') THEN
        GRANT SELECT, INSERT, UPDATE, DELETE ON public.platform_bootstrap_state TO openautomate_admin;
        GRANT SELECT, INSERT, UPDATE, DELETE ON public.users TO openautomate_admin;
        GRANT SELECT, INSERT, UPDATE, DELETE ON public.user_platform_roles TO openautomate_admin;
        GRANT SELECT, INSERT ON public.dev_admin_transfer_history TO openautomate_admin;
        GRANT SELECT, INSERT ON public.security_audit_events TO openautomate_admin;
        GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO openautomate_admin;
    END IF;
END $$;

CREATE OR REPLACE PROCEDURE openautomate_system.issue_bootstrap_token(
    p_token_hash VARCHAR(255),
    p_client_ip VARCHAR(45),
    p_user_agent VARCHAR(512)
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
AS $$
DECLARE
    v_is_bootstrapped BOOLEAN;
    v_token_status VARCHAR(32);
BEGIN
    IF p_token_hash IS NULL OR length(trim(p_token_hash)) = 0 THEN
        RAISE EXCEPTION 'Bootstrap token hash cannot be empty'
            USING ERRCODE = 'invalid_parameter_value';
    END IF;

    INSERT INTO public.platform_bootstrap_state (id, is_bootstrapped, token_status, created_at)
    VALUES ('GLOBAL_PLATFORM_STATE', FALSE, 'UNPROVISIONED', clock_timestamp())
    ON CONFLICT (id) DO NOTHING;

    SELECT is_bootstrapped, token_status
    INTO v_is_bootstrapped, v_token_status
    FROM public.platform_bootstrap_state
    WHERE id = 'GLOBAL_PLATFORM_STATE'
    FOR UPDATE;

    IF v_is_bootstrapped THEN
        RAISE EXCEPTION 'Platform is already bootstrapped. Token generation prohibited.'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;

    IF v_token_status = 'ISSUED' THEN
        RAISE EXCEPTION 'A bootstrap token is already active. Revoke it before issuing a new one.'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;

    UPDATE public.platform_bootstrap_state
    SET bootstrap_token_hash = p_token_hash,
        token_status = 'ISSUED',
        token_issued_at = clock_timestamp(),
        client_ip = p_client_ip,
        user_agent = p_user_agent
    WHERE id = 'GLOBAL_PLATFORM_STATE';
END;
$$;

CREATE OR REPLACE PROCEDURE openautomate_system.revoke_bootstrap_token(
    p_reason TEXT,
    p_client_ip VARCHAR(45)
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
AS $$
DECLARE
    v_is_bootstrapped BOOLEAN;
BEGIN
    SELECT is_bootstrapped INTO v_is_bootstrapped
    FROM public.platform_bootstrap_state
    WHERE id = 'GLOBAL_PLATFORM_STATE'
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Bootstrap state anchor missing'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;

    IF v_is_bootstrapped THEN
        RAISE EXCEPTION 'Cannot revoke bootstrap token: platform is already bootstrapped'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;

    UPDATE public.platform_bootstrap_state
    SET token_status = 'REVOKED',
        bootstrap_token_hash = NULL
    WHERE id = 'GLOBAL_PLATFORM_STATE';

    INSERT INTO public.security_audit_events (
        event_type, actor_user_id, actor_username, target_resource, target_id,
        client_ip, description, created_at
    ) VALUES (
        'BOOTSTRAP_TOKEN_REVOKED',
        NULL,
        'system:bootstrap',
        'platform_bootstrap_state',
        'GLOBAL_PLATFORM_STATE',
        NULLIF(trim(COALESCE(p_client_ip, '')), ''),
        'Revoked bootstrap token: ' || COALESCE(p_reason, 'Administrative revocation'),
        clock_timestamp()
    );
END;
$$;

CREATE OR REPLACE PROCEDURE openautomate_system.complete_initial_dev_admin_bootstrap(
    p_target_user_id UUID,
    p_expected_token_hash VARCHAR(255),
    p_require_issued_token BOOLEAN,
    p_actor_username VARCHAR(255),
    p_client_ip VARCHAR(45),
    p_user_agent VARCHAR(512)
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
AS $$
DECLARE
    v_is_bootstrapped BOOLEAN;
    v_token_status VARCHAR(32);
    v_stored_hash VARCHAR(255);
    v_existing_dev_admin INT;
    v_user_status VARCHAR(32);
    v_user_email VARCHAR(255);
    v_effective_ip VARCHAR(45);
    v_effective_actor VARCHAR(255);
BEGIN
    IF p_target_user_id IS NULL THEN
        RAISE EXCEPTION 'Target user_id must be provided for DEV_ADMIN bootstrap'
            USING ERRCODE = 'invalid_parameter_value';
    END IF;

    INSERT INTO public.platform_bootstrap_state (id, is_bootstrapped, token_status, created_at)
    VALUES ('GLOBAL_PLATFORM_STATE', FALSE, 'UNPROVISIONED', clock_timestamp())
    ON CONFLICT (id) DO NOTHING;

    -- Lock Order Step 1: platform_bootstrap_state
    SELECT is_bootstrapped, token_status, bootstrap_token_hash
    INTO v_is_bootstrapped, v_token_status, v_stored_hash
    FROM public.platform_bootstrap_state
    WHERE id = 'GLOBAL_PLATFORM_STATE'
    FOR UPDATE;

    IF v_is_bootstrapped THEN
        RAISE EXCEPTION 'Platform is already bootstrapped'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;

    SELECT COUNT(*) INTO v_existing_dev_admin
    FROM public.user_platform_roles
    WHERE role = 'ROLE_DEV_ADMIN';

    IF v_existing_dev_admin > 0 THEN
        RAISE EXCEPTION 'Platform already has an active ROLE_DEV_ADMIN holder'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;

    IF p_require_issued_token THEN
        IF v_token_status != 'ISSUED' THEN
            RAISE EXCEPTION 'No active bootstrap token available (status=%)', v_token_status
                USING ERRCODE = 'object_not_in_prerequisite_state';
        END IF;
        IF p_expected_token_hash IS NULL OR lower(trim(p_expected_token_hash)) != lower(trim(COALESCE(v_stored_hash, ''))) THEN
            RAISE EXCEPTION 'Invalid bootstrap token'
                USING ERRCODE = 'invalid_parameter_value';
        END IF;
    ELSE
        IF v_token_status = 'ISSUED' THEN
            RAISE EXCEPTION 'An interactive bootstrap token is active; consume or revoke it first'
                USING ERRCODE = 'object_not_in_prerequisite_state';
        END IF;
    END IF;

    -- Lock Order Step 2: users
    SELECT status, email INTO v_user_status, v_user_email
    FROM public.users
    WHERE id = p_target_user_id
    FOR UPDATE;

    IF NOT FOUND OR v_user_status != 'ACTIVE' THEN
        RAISE EXCEPTION 'Target user (%) is missing or not ACTIVE (status: %)', p_target_user_id, v_user_status
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;

    -- Lock Order Step 3: user_platform_roles
    PERFORM 1 FROM public.user_platform_roles
    WHERE user_id = p_target_user_id
    ORDER BY user_id ASC, role ASC
    FOR UPDATE;

    INSERT INTO public.user_platform_roles (user_id, role, assigned_at)
    VALUES (p_target_user_id, 'ROLE_DEV_ADMIN', clock_timestamp())
    ON CONFLICT (user_id, role) DO NOTHING;

    INSERT INTO public.user_platform_roles (user_id, role, assigned_at)
    VALUES (p_target_user_id, 'ROLE_ADMIN', clock_timestamp())
    ON CONFLICT (user_id, role) DO NOTHING;

    INSERT INTO public.user_platform_roles (user_id, role, assigned_at)
    VALUES (p_target_user_id, 'ROLE_USER', clock_timestamp())
    ON CONFLICT (user_id, role) DO NOTHING;

    UPDATE public.platform_bootstrap_state
    SET is_bootstrapped = TRUE,
        dev_admin_user_id = p_target_user_id,
        token_status = 'CONSUMED',
        bootstrap_token_hash = NULL,
        bootstrapped_at = clock_timestamp(),
        client_ip = p_client_ip,
        user_agent = p_user_agent
    WHERE id = 'GLOBAL_PLATFORM_STATE';

    v_effective_actor := COALESCE(NULLIF(trim(COALESCE(p_actor_username, '')), ''), v_user_email);
    v_effective_ip := COALESCE(NULLIF(trim(COALESCE(p_client_ip, '')), ''), '127.0.0.1');

    INSERT INTO public.security_audit_events (
        event_type, actor_user_id, actor_username, target_resource, target_id,
        client_ip, description, created_at
    ) VALUES (
        'PLATFORM_BOOTSTRAP_SUCCESS',
        p_target_user_id,
        v_effective_actor,
        'users',
        p_target_user_id::text,
        v_effective_ip,
        'Initial platform deployment bootstrap complete. DEV_ADMIN assigned to ' || v_user_email,
        clock_timestamp()
    );
END;
$$;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'openautomate_admin') THEN
        ALTER PROCEDURE openautomate_system.issue_bootstrap_token(VARCHAR, VARCHAR, VARCHAR) OWNER TO openautomate_admin;
        ALTER PROCEDURE openautomate_system.revoke_bootstrap_token(TEXT, VARCHAR) OWNER TO openautomate_admin;
        ALTER PROCEDURE openautomate_system.complete_initial_dev_admin_bootstrap(UUID, VARCHAR, BOOLEAN, VARCHAR, VARCHAR, VARCHAR) OWNER TO openautomate_admin;
    END IF;

    REVOKE ALL ON PROCEDURE openautomate_system.issue_bootstrap_token(VARCHAR, VARCHAR, VARCHAR) FROM PUBLIC;
    REVOKE ALL ON PROCEDURE openautomate_system.revoke_bootstrap_token(TEXT, VARCHAR) FROM PUBLIC;
    REVOKE ALL ON PROCEDURE openautomate_system.complete_initial_dev_admin_bootstrap(UUID, VARCHAR, BOOLEAN, VARCHAR, VARCHAR, VARCHAR) FROM PUBLIC;

    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'openautomate_app') THEN
        GRANT EXECUTE ON PROCEDURE openautomate_system.issue_bootstrap_token(VARCHAR, VARCHAR, VARCHAR) TO openautomate_app;
        GRANT EXECUTE ON PROCEDURE openautomate_system.revoke_bootstrap_token(TEXT, VARCHAR) TO openautomate_app;
        GRANT EXECUTE ON PROCEDURE openautomate_system.complete_initial_dev_admin_bootstrap(UUID, VARCHAR, BOOLEAN, VARCHAR, VARCHAR, VARCHAR) TO openautomate_app;
    END IF;
END $$;



-- ==============================================================================
-- OpenAutomate — Flyway Migration V10: Append-Only Audit FK Fix & Recovery Indexes
-- Reconciles two schema bugs surfaced during Java 21 / PostgreSQL 18 qualification:
--   1. Drop cascading FK security_audit_events_actor_user_id_fkey so user deletion
--      neither fires trg_prevent_audit_tampering (FOR EACH STATEMENT) nor mutates
--      immutable historical audit rows (actor_user_id UUID & actor_username remain
--      preserved as append-only forensic attribution).
--   2. Restore the 4 V16 recovery & resilience indexes omitted during V1
--      baseline consolidation.
-- ==============================================================================

ALTER TABLE public.security_audit_events
    DROP CONSTRAINT IF EXISTS security_audit_events_actor_user_id_fkey;

CREATE INDEX IF NOT EXISTS idx_dispatch_queue_status_worker
    ON public.execution_dispatch_queue (status, assigned_worker_id);

CREATE INDEX IF NOT EXISTS idx_dispatch_queue_pending_retry
    ON public.execution_dispatch_queue (priority ASC, next_visible_at ASC)
    WHERE status IN ('QUEUED', 'RETRY_PENDING');

CREATE INDEX IF NOT EXISTS idx_worker_assignments_exec_status
    ON public.execution_worker_assignments (execution_id, status);

CREATE INDEX IF NOT EXISTS idx_worker_assignments_status_heartbeat
    ON public.execution_worker_assignments (status, last_heartbeat_at);

-- 3. Align ck_step_execution_results_status with com.openautomate.model.execution.StepExecutionStatus
-- (PASSED, FAILED, SKIPPED, CANCELLED, ERROR) plus legacy lifecycle states.
-- ck_step_execution_results_status consolidated above

-- 4. Align trace_mode defaults on executions & suite_executions with TraceRecordingMode enum
ALTER TABLE public.suite_executions
    ALTER COLUMN trace_mode SET DEFAULT 'ON_FAILURE';

ALTER TABLE public.executions
    ALTER COLUMN trace_mode SET DEFAULT 'ON_FAILURE';

UPDATE public.suite_executions SET trace_mode = 'ON_FAILURE' WHERE trace_mode = 'ON_FIRST_RETRY';
UPDATE public.executions SET trace_mode = 'ON_FAILURE' WHERE trace_mode = 'ON_FIRST_RETRY';

-- 5. Align dataset_execution_snapshots schema with V8 / DatasetExecutionSnapshotJpaRepository
ALTER TABLE public.dataset_execution_snapshots
    ADD COLUMN IF NOT EXISTS suite_execution_id VARCHAR(64) REFERENCES public.suite_executions(id) ON DELETE CASCADE,
    ADD COLUMN IF NOT EXISTS dataset_name VARCHAR(255),
    ADD COLUMN IF NOT EXISTS dataset_version INT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS dataset_sha256 VARCHAR(64),
    ADD COLUMN IF NOT EXISTS format VARCHAR(32),
    ADD COLUMN IF NOT EXISTS row_count INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS columns JSONB NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN IF NOT EXISTS normalized_rows JSONB NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN IF NOT EXISTS captured_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp();

ALTER TABLE public.dataset_execution_snapshots
    ALTER COLUMN execution_id DROP NOT NULL,
    ALTER COLUMN dataset_id DROP NOT NULL,
    ALTER COLUMN iteration_index SET DEFAULT 0,
    ALTER COLUMN row_data_json SET DEFAULT '{}'::jsonb;

ALTER TABLE public.dataset_execution_snapshots
    DROP CONSTRAINT IF EXISTS uq_snapshot_suite_sha;

ALTER TABLE public.dataset_execution_snapshots
    ADD CONSTRAINT uq_snapshot_suite_sha UNIQUE (suite_execution_id, dataset_sha256);

CREATE INDEX IF NOT EXISTS idx_dataset_snapshots_suite_exec
    ON public.dataset_execution_snapshots (suite_execution_id);

CREATE INDEX IF NOT EXISTS idx_dataset_snapshots_sha
    ON public.dataset_execution_snapshots (dataset_sha256);

-- 6. Widen ck_execution_artifacts_type to permit all worker/controller artifact types
-- ck_execution_artifacts_type (including DOWNLOAD) consolidated above

-- 7. Allow SUSPENDED status in service_accounts alongside ACTIVE and REVOKED
ALTER TABLE public.service_accounts
    DROP CONSTRAINT IF EXISTS ck_service_accounts_status;

ALTER TABLE public.service_accounts
    ADD CONSTRAINT ck_service_accounts_status CHECK (
        status IN ('ACTIVE', 'SUSPENDED', 'REVOKED')
    );

-- 8. Restore project ownership integrity constraints and deferred triggers omitted from V1 consolidation
CREATE UNIQUE INDEX IF NOT EXISTS uq_project_single_owner
    ON public.project_memberships (project_id)
    WHERE role = 'OWNER';

INSERT INTO public.project_memberships (id, project_id, user_id, role, created_at, updated_at)
SELECT gen_random_uuid(), p.id, p.owner_id, 'OWNER', clock_timestamp(), clock_timestamp()
FROM public.projects p
WHERE NOT EXISTS (
    SELECT 1 FROM public.project_memberships pm
    WHERE pm.project_id = p.id AND pm.user_id = p.owner_id
)
ON CONFLICT (project_id, user_id) DO UPDATE SET role = 'OWNER';

ALTER TABLE public.projects
    DROP CONSTRAINT IF EXISTS fk_projects_owner_membership;

ALTER TABLE public.projects
    ADD CONSTRAINT fk_projects_owner_membership
    FOREIGN KEY (id, owner_id)
    REFERENCES public.project_memberships (project_id, user_id)
    DEFERRABLE INITIALLY DEFERRED;

CREATE OR REPLACE FUNCTION public.fn_verify_project_owner_integrity()
RETURNS TRIGGER AS $$
DECLARE
    v_owner_id UUID;
    v_membership_role VARCHAR(32);
    v_user_status VARCHAR(32);
BEGIN
    SELECT owner_id INTO v_owner_id
    FROM public.projects
    WHERE id = NEW.id;

    -- Allow insert+delete within the same transaction before commit
    IF NOT FOUND THEN
        RETURN NULL;
    END IF;

    SELECT role INTO v_membership_role
    FROM public.project_memberships
    WHERE project_id = NEW.id AND user_id = v_owner_id;

    -- If no membership row exists, defer to fk_projects_owner_membership (SQLSTATE 23503)
    IF NOT FOUND THEN
        RETURN NULL;
    END IF;

    IF v_membership_role <> 'OWNER' THEN
        RAISE EXCEPTION 'Ownership invariant violation: project % owner % holds role % instead of OWNER',
            NEW.id, v_owner_id, v_membership_role
            USING ERRCODE = 'P0001';
    END IF;

    SELECT status INTO v_user_status
    FROM public.users
    WHERE id = v_owner_id;

    IF NOT FOUND OR v_user_status <> 'ACTIVE' THEN
        RAISE EXCEPTION 'Ownership invariant violation: project % owner % must be ACTIVE (status=%)',
            NEW.id, v_owner_id, COALESCE(v_user_status, 'MISSING')
            USING ERRCODE = 'P0001';
    END IF;

    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_verify_project_owner_integrity ON public.projects;
CREATE CONSTRAINT TRIGGER trg_verify_project_owner_integrity
    AFTER INSERT OR UPDATE OF id, owner_id ON public.projects
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    EXECUTE FUNCTION public.fn_verify_project_owner_integrity();

CREATE OR REPLACE FUNCTION public.fn_verify_membership_owner_integrity()
RETURNS TRIGGER AS $$
DECLARE
    v_project_id VARCHAR(64);
    v_owner_id UUID;
    v_role VARCHAR(32);
BEGIN
    v_project_id := COALESCE(NEW.project_id, OLD.project_id);

    SELECT owner_id INTO v_owner_id
    FROM public.projects
    WHERE id = v_project_id;

    -- Project deleted in the same transaction
    IF NOT FOUND THEN
        RETURN NULL;
    END IF;

    SELECT role INTO v_role
    FROM public.project_memberships
    WHERE project_id = v_project_id AND user_id = v_owner_id;

    IF NOT FOUND OR v_role <> 'OWNER' THEN
        RAISE EXCEPTION 'Ownership invariant violation: project % owner % must retain OWNER membership',
            v_project_id, v_owner_id
            USING ERRCODE = 'P0001';
    END IF;

    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_verify_membership_owner_integrity ON public.project_memberships;
CREATE CONSTRAINT TRIGGER trg_verify_membership_owner_integrity
    AFTER INSERT OR UPDATE OF role, user_id, project_id OR DELETE ON public.project_memberships
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    EXECUTE FUNCTION public.fn_verify_membership_owner_integrity();

CREATE OR REPLACE FUNCTION public.fn_verify_user_owner_status_integrity()
RETURNS TRIGGER AS $$
DECLARE
    v_status VARCHAR(32);
    v_owned_project_id VARCHAR(64);
BEGIN
    SELECT status INTO v_status
    FROM public.users
    WHERE id = NEW.id;

    IF NOT FOUND OR v_status = 'ACTIVE' THEN
        RETURN NULL;
    END IF;

    SELECT id INTO v_owned_project_id
    FROM public.projects
    WHERE owner_id = NEW.id
    LIMIT 1;

    IF FOUND THEN
        RAISE EXCEPTION 'User lifecycle invariant violation: user % with status % still owns project %',
            NEW.id, v_status, v_owned_project_id
            USING ERRCODE = 'P0001';
    END IF;

    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_verify_user_owner_status_integrity ON public.users;
CREATE CONSTRAINT TRIGGER trg_verify_user_owner_status_integrity
    AFTER UPDATE OF status ON public.users
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    EXECUTE FUNCTION public.fn_verify_user_owner_status_integrity();



-- ==============================================================================
-- OpenAutomate Migration V11: Security-Definer Elevation for DEV_ADMIN Trigger
-- ==============================================================================
-- V1 created openautomate_system.serialize_dev_admin_mutations() as SECURITY INVOKER
-- while revoking UPDATE on public.platform_bootstrap_state from openautomate_app.
-- Under least-privilege production credentials (openautomate_app), any INSERT/UPDATE
-- /DELETE on public.user_platform_roles or status UPDATE on public.users executes
-- SELECT ... FROM public.platform_bootstrap_state FOR UPDATE and fails with
-- SQLSTATE 42501 unless executed with function owner (openautomate_migrator)
-- privileges and a pinned search_path.
-- ==============================================================================

ALTER FUNCTION openautomate_system.serialize_dev_admin_mutations()
    SECURITY DEFINER
    SET search_path = pg_catalog, pg_temp;



-- ==============================================================================
-- OpenAutomate Flyway Migration V15
-- Milestone: Phase 8 — Data Provider Full Integration Testing
-- Scope: Reconcile dataset_execution_snapshots ownership, constraints, indexes,
--        parent_execution_id for multi-iteration standalone executions, and
--        cascade cleanup on project deletion for executions and suite_executions
-- ==============================================================================

-- 1. Drop obsolete legacy constraints
ALTER TABLE public.dataset_execution_snapshots
    DROP CONSTRAINT IF EXISTS uq_dataset_snapshots_iteration;

ALTER TABLE public.dataset_execution_snapshots
    DROP CONSTRAINT IF EXISTS uq_snapshot_suite_sha;

-- 2. Enforce exclusive ownership invariant (suite_execution_id XOR execution_id)
ALTER TABLE public.dataset_execution_snapshots
    DROP CONSTRAINT IF EXISTS ck_dataset_snapshot_owner;

ALTER TABLE public.dataset_execution_snapshots
    ADD CONSTRAINT ck_dataset_snapshot_owner CHECK (
        (suite_execution_id IS NOT NULL AND execution_id IS NULL) OR
        (suite_execution_id IS NULL AND execution_id IS NOT NULL)
    );

-- 3. Create partial unique indexes for deterministic deduplication
CREATE UNIQUE INDEX IF NOT EXISTS uq_snapshot_suite_dataset
    ON public.dataset_execution_snapshots (suite_execution_id, dataset_id)
    WHERE suite_execution_id IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uq_snapshot_execution_dataset
    ON public.dataset_execution_snapshots (execution_id, dataset_id)
    WHERE execution_id IS NOT NULL;

-- 4. Create lookup and foreign-key performance indexes
CREATE INDEX IF NOT EXISTS idx_dataset_snapshots_exec
    ON public.dataset_execution_snapshots (execution_id)
    WHERE execution_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_executions_parent_iteration
    ON public.executions (suite_execution_id, data_iteration_index);

-- 5. Add parent_execution_id column and index to executions table
ALTER TABLE public.executions
    ADD COLUMN IF NOT EXISTS parent_execution_id VARCHAR(64) REFERENCES public.executions(id) ON DELETE CASCADE;

CREATE INDEX IF NOT EXISTS idx_executions_parent_id
    ON public.executions (parent_execution_id);

-- 6. Update ck_executions_status check constraint to include SKIPPED
ALTER TABLE public.executions
    DROP CONSTRAINT IF EXISTS ck_executions_status;

ALTER TABLE public.executions
    ADD CONSTRAINT ck_executions_status CHECK (
        status IN ('QUEUED', 'DISPATCHED', 'RUNNING', 'PASSED', 'FAILED', 'ERROR', 'CANCEL_PENDING', 'CANCELLED', 'SKIPPED')
    );

-- 7. Ensure project deletion cascades to suite_executions and executions
ALTER TABLE public.suite_executions
    DROP CONSTRAINT IF EXISTS suite_executions_project_id_fkey;

ALTER TABLE public.suite_executions
    ADD CONSTRAINT suite_executions_project_id_fkey
        FOREIGN KEY (project_id) REFERENCES public.projects(id) ON DELETE CASCADE;

ALTER TABLE public.executions
    DROP CONSTRAINT IF EXISTS executions_project_id_fkey;

ALTER TABLE public.executions
    ADD CONSTRAINT executions_project_id_fkey
        FOREIGN KEY (project_id) REFERENCES public.projects(id) ON DELETE CASCADE;



-- ==============================================================================
-- OpenAutomate Flyway Migration V17
-- Scope: Reconcile dataset_execution_snapshots and dataset_variable_mappings
--        foreign keys to support seamless cascade deletion of projects and datasets.
-- ==============================================================================

-- 1. dataset_execution_snapshots: change dataset_id FK from ON DELETE RESTRICT to ON DELETE SET NULL.
--    This preserves immutable historical execution reports when a dataset is deleted,
--    and prevents RESTRICT constraint violations when deleting parent projects.
ALTER TABLE public.dataset_execution_snapshots
    DROP CONSTRAINT IF EXISTS dataset_execution_snapshots_dataset_id_fkey;

ALTER TABLE public.dataset_execution_snapshots
    ADD CONSTRAINT dataset_execution_snapshots_dataset_id_fkey
        FOREIGN KEY (dataset_id) REFERENCES public.datasets (id) ON DELETE SET NULL;

-- 2. dataset_variable_mappings: change (dataset_id, project_id) FK from ON DELETE RESTRICT to ON DELETE CASCADE.
--    When a dataset is deleted, its variable mappings should be cleanly removed.
ALTER TABLE public.dataset_variable_mappings
    DROP CONSTRAINT IF EXISTS fk_mappings_dataset_project;

ALTER TABLE public.dataset_variable_mappings
    ADD CONSTRAINT fk_mappings_dataset_project
        FOREIGN KEY (dataset_id, project_id) REFERENCES public.datasets (id, project_id) ON DELETE CASCADE;


-- ==============================================================================
-- OpenAutomate Phase 11: Set System Deployment Capacity to Active Provisioned State
-- V18__set_system_deployment_configuration_active.sql
-- ==============================================================================

UPDATE public.system_deployment_configuration
SET lifecycle_state = 'ACTIVE',
    desired_workers = 3,
    updated_at = clock_timestamp(),
    updated_by = 'FLYWAY_MIGRATION'
WHERE id = 1;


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

