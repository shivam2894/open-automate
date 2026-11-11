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

