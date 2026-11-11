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

