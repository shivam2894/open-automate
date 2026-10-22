-- ============================================================================
-- OpenAutomate Stage 8E: Consolidated Enterprise Baseline Schema
-- File: V1__baseline_openautomate_schema.sql
-- ============================================================================

-- 1. Users Table
CREATE TABLE users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(128) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    failed_login_attempts INT NOT NULL DEFAULT 0,
    locked_until TIMESTAMP WITH TIME ZONE NULL,
    must_change_password BOOLEAN NOT NULL DEFAULT FALSE,
    last_login_at TIMESTAMP WITH TIME ZONE NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX idx_users_email_lower ON users (LOWER(email));
CREATE INDEX idx_users_status ON users (status);

-- 2. Platform Roles Table
CREATE TABLE user_platform_roles (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(32) NOT NULL,
    assigned_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, role)
);

CREATE INDEX idx_user_platform_roles_user ON user_platform_roles (user_id);

-- 3. Projects Table (with Mandatory Owner Reference)
CREATE TABLE projects (
    id VARCHAR(64) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    project_type VARCHAR(32) NOT NULL,
    filesystem_path VARCHAR(1024) NOT NULL,
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(64)
);

CREATE UNIQUE INDEX idx_projects_name ON projects (name);
CREATE UNIQUE INDEX idx_projects_path ON projects (filesystem_path);
CREATE INDEX idx_projects_owner ON projects (owner_id);

-- 4. Project Memberships Table
CREATE TABLE project_memberships (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(32) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_project_user_membership UNIQUE (project_id, user_id)
);

CREATE INDEX idx_project_memberships_project ON project_memberships (project_id);
CREATE INDEX idx_project_memberships_user ON project_memberships (user_id);

-- 5. Project Git Credentials Table
CREATE TABLE project_git_credentials (
    project_id VARCHAR(64) PRIMARY KEY REFERENCES projects(id) ON DELETE CASCADE,
    auth_type VARCHAR(32) NOT NULL DEFAULT 'TOKEN',
    encrypted_username VARCHAR(1024),
    encrypted_token TEXT NOT NULL,
    username_preview VARCHAR(64),
    token_preview VARCHAR(32),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

-- 6. Executions Table
CREATE TABLE executions (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    test_case_id VARCHAR(64) NOT NULL,
    test_case_name VARCHAR(255) NOT NULL,
    git_commit_sha VARCHAR(64),
    status VARCHAR(32) NOT NULL,
    start_time TIMESTAMP WITH TIME ZONE NOT NULL,
    end_time TIMESTAMP WITH TIME ZONE,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    total_steps INT NOT NULL DEFAULT 0,
    failed_step_index INT,
    error_message TEXT,
    failure_category VARCHAR(64),
    failure_target_object_id VARCHAR(64),
    failure_target_object_name VARCHAR(255),
    screenshot_on_failure BOOLEAN,
    screenshot_before_step BOOLEAN,
    screenshot_after_step BOOLEAN,
    full_page_screenshot BOOLEAN,
    trace_mode VARCHAR(32),
    json_report_path VARCHAR(255),
    html_report_path VARCHAR(255),
    triggered_by VARCHAR(64),
    triggered_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL
);

CREATE INDEX idx_executions_project_time ON executions (project_id, start_time DESC);
CREATE INDEX idx_executions_test_case ON executions (project_id, test_case_id, start_time DESC);

-- 7. Step Execution Results Table
CREATE TABLE step_execution_results (
    id VARCHAR(64) PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    step_id VARCHAR(64),
    step_index INT NOT NULL,
    step_name VARCHAR(255) NOT NULL,
    action VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    resolved_object_id VARCHAR(64),
    resolved_object_name VARCHAR(255),
    matched_locator_strategy VARCHAR(32),
    matched_locator_value TEXT,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    error_message TEXT,
    diagnostic TEXT
);

CREATE INDEX idx_step_results_execution ON step_execution_results (execution_id, step_index ASC);

-- 8. Step Locator Attempts Table
CREATE TABLE step_locator_attempts (
    id VARCHAR(64) PRIMARY KEY,
    step_result_id VARCHAR(64) NOT NULL REFERENCES step_execution_results(id) ON DELETE CASCADE,
    priority INT NOT NULL,
    strategy VARCHAR(32) NOT NULL,
    locator_value TEXT NOT NULL,
    status VARCHAR(32) NOT NULL,
    message TEXT
);

CREATE INDEX idx_step_locator_attempts_step ON step_locator_attempts (step_result_id, priority ASC);

-- 9. Suite Executions Table
CREATE TABLE suite_executions (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    suite_id VARCHAR(64) NOT NULL,
    suite_name VARCHAR(255) NOT NULL,
    status VARCHAR(32) NOT NULL,
    failure_policy VARCHAR(32) NOT NULL,
    browser_mode VARCHAR(32) NOT NULL,
    git_commit_sha VARCHAR(64),
    start_time TIMESTAMP WITH TIME ZONE NOT NULL,
    end_time TIMESTAMP WITH TIME ZONE,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    total_test_cases INT NOT NULL DEFAULT 0,
    passed_count INT NOT NULL DEFAULT 0,
    failed_count INT NOT NULL DEFAULT 0,
    not_run_count INT NOT NULL DEFAULT 0,
    current_test_case_index INT NOT NULL DEFAULT 0,
    current_test_case_name VARCHAR(255),
    current_test_case_id VARCHAR(64),
    stop_reason TEXT,
    failure_summary TEXT,
    screenshot_on_failure BOOLEAN,
    screenshot_before_step BOOLEAN,
    screenshot_after_step BOOLEAN,
    full_page_screenshot BOOLEAN,
    trace_mode VARCHAR(32),
    triggered_by VARCHAR(64),
    triggered_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL
);

CREATE INDEX idx_suite_executions_project_time ON suite_executions (project_id, start_time DESC);
CREATE INDEX idx_suite_executions_suite ON suite_executions (project_id, suite_id, start_time DESC);

-- 10. Suite Test Case Executions Table
CREATE TABLE suite_test_case_executions (
    id VARCHAR(64) PRIMARY KEY,
    suite_execution_id VARCHAR(64) NOT NULL REFERENCES suite_executions(id) ON DELETE CASCADE,
    run_order INT NOT NULL,
    test_case_id VARCHAR(64) NOT NULL,
    test_case_name VARCHAR(255) NOT NULL,
    execution_id VARCHAR(64),
    status VARCHAR(32) NOT NULL,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    error_message TEXT
);

CREATE INDEX idx_suite_tc_exec_suite ON suite_test_case_executions (suite_execution_id, run_order ASC);

-- 11. Execution Artifacts Metadata Table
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
    captured_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_artifacts_execution_type ON execution_artifacts (execution_id, artifact_type);

-- 12. Security Audit Events Table
CREATE TABLE security_audit_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_type VARCHAR(64) NOT NULL,
    user_id UUID NULL REFERENCES users(id) ON DELETE SET NULL,
    user_email VARCHAR(255) NULL,
    ip_address VARCHAR(45) NULL,
    user_agent VARCHAR(255) NULL,
    project_id VARCHAR(64) NULL,
    details JSONB NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_security_audit_created ON security_audit_events (created_at DESC);
CREATE INDEX idx_security_audit_event_type ON security_audit_events (event_type);
CREATE INDEX idx_security_audit_project ON security_audit_events (project_id);
