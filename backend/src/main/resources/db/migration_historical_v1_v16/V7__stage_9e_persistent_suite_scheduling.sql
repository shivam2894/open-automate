-- ============================================================================
-- OpenAutomate Stage 9E: Persistent Suite Scheduling & Time-Triggered Execution
-- File: V7__stage_9e_persistent_suite_scheduling.sql
-- ============================================================================

-- 1. SUITE SCHEDULES TABLE (Persistent Cron & Unattended Execution)
CREATE TABLE suite_schedules (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    suite_id VARCHAR(64) NOT NULL,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    cron_expression VARCHAR(64) NOT NULL,
    time_zone VARCHAR(64) NOT NULL DEFAULT 'UTC',
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    parallel_workers INT NOT NULL DEFAULT 1,
    headless BOOLEAN NOT NULL DEFAULT TRUE,
    browser_mode VARCHAR(32) NOT NULL DEFAULT 'ISOLATED',
    failure_policy VARCHAR(32) NOT NULL DEFAULT 'CONTINUE_ON_FAILURE',
    git_revision VARCHAR(64),
    misfire_policy VARCHAR(32) NOT NULL DEFAULT 'FIRE_ONCE_ON_RESTART',
    trigger_lock_until TIMESTAMP WITH TIME ZONE NULL,
    created_by_user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    service_account_id UUID NULL REFERENCES service_accounts(id) ON DELETE SET NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    last_run_at TIMESTAMP WITH TIME ZONE NULL,
    last_run_status VARCHAR(32) NULL,
    next_run_at TIMESTAMP WITH TIME ZONE NULL,
    CONSTRAINT chk_schedule_workers CHECK (parallel_workers >= 1 AND parallel_workers <= 8),
    CONSTRAINT chk_schedule_misfire CHECK (misfire_policy IN ('IGNORE', 'FIRE_ONCE_ON_RESTART', 'FIRE_ALL_MISSED'))
);

CREATE INDEX idx_schedules_project ON suite_schedules (project_id);
CREATE INDEX idx_schedules_suite ON suite_schedules (project_id, suite_id);
CREATE INDEX idx_schedules_enabled_next ON suite_schedules (enabled, next_run_at) WHERE enabled = TRUE;

-- 2. SUITE EXECUTIONS ENHANCEMENTS (Schedule Linkage & Trigger Idempotency)
ALTER TABLE suite_executions
    ADD COLUMN IF NOT EXISTS schedule_id VARCHAR(64) NULL REFERENCES suite_schedules(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS trigger_idempotency_key VARCHAR(128) NULL UNIQUE;

CREATE INDEX IF NOT EXISTS idx_suite_executions_schedule_id ON suite_executions (schedule_id);
