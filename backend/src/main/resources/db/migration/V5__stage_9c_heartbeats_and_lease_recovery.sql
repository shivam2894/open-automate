-- ============================================================================
-- OpenAutomate Stage 9C: Worker Heartbeats and Lease Recovery
-- File: V5__stage_9c_heartbeats_and_lease_recovery.sql
-- ============================================================================

-- 1. Executions Lease & Fencing Columns
ALTER TABLE executions 
    ADD COLUMN IF NOT EXISTS claimed_by_worker VARCHAR(128) NULL,
    ADD COLUMN IF NOT EXISTS claim_expires_at TIMESTAMP WITH TIME ZONE NULL,
    ADD COLUMN IF NOT EXISTS claim_generation BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS last_heartbeat_at TIMESTAMP WITH TIME ZONE NULL;

CREATE INDEX IF NOT EXISTS idx_executions_lease 
    ON executions (status, claim_expires_at) 
    WHERE status IN ('RUNNING', 'CANCEL_PENDING');

CREATE INDEX IF NOT EXISTS idx_executions_claim_gen 
    ON executions (id, claim_generation);

-- 2. Step Execution Results Fencing Provenance Column
ALTER TABLE step_execution_results 
    ADD COLUMN IF NOT EXISTS claim_generation BIGINT NOT NULL DEFAULT 1;

CREATE INDEX IF NOT EXISTS idx_step_results_fencing 
    ON step_execution_results (execution_id, claim_generation);

-- 3. Execution Artifacts Fencing Provenance Column
ALTER TABLE execution_artifacts 
    ADD COLUMN IF NOT EXISTS claim_generation BIGINT NOT NULL DEFAULT 1;

CREATE INDEX IF NOT EXISTS idx_artifacts_execution_fencing 
    ON execution_artifacts (execution_id, claim_generation);
