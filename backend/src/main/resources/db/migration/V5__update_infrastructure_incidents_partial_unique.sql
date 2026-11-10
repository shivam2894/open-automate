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

