-- ============================================================================
-- OpenAutomate Stage 9A: Execution Cancellation and Lifecycle Correctness
-- File: V3__stage_9a_cancellation_and_lifecycle.sql
-- ============================================================================

-- 1. Executions Cancellation & Cleanup Metadata
ALTER TABLE executions 
    ADD COLUMN IF NOT EXISTS cancellation_requested_at TIMESTAMP WITH TIME ZONE NULL,
    ADD COLUMN IF NOT EXISTS cancelled_by_user_id UUID NULL REFERENCES users(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS cancellation_reason VARCHAR(255) NULL,
    ADD COLUMN IF NOT EXISTS cleanup_status VARCHAR(32) NOT NULL DEFAULT 'NOT_APPLICABLE';

CREATE INDEX IF NOT EXISTS idx_executions_cancellation 
    ON executions (status, cancellation_requested_at) 
    WHERE status IN ('RUNNING', 'CANCEL_PENDING');

-- 2. Suite Executions Cancellation & Cleanup Metadata
ALTER TABLE suite_executions 
    ADD COLUMN IF NOT EXISTS cancellation_requested_at TIMESTAMP WITH TIME ZONE NULL,
    ADD COLUMN IF NOT EXISTS cancelled_by_user_id UUID NULL REFERENCES users(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS cancellation_reason VARCHAR(255) NULL,
    ADD COLUMN IF NOT EXISTS cleanup_status VARCHAR(32) NOT NULL DEFAULT 'NOT_APPLICABLE';

CREATE INDEX IF NOT EXISTS idx_suite_executions_cancellation 
    ON suite_executions (status, cancellation_requested_at) 
    WHERE status IN ('QUEUED', 'RUNNING', 'CANCEL_PENDING');
