-- ============================================================================
-- OpenAutomate Database Migration V15: Remote Artifact Streaming & Upload Tokens
-- Milestone 11, Phase 11E: Remote Artifact Streaming & Multi-Upload Token
-- Adds assignment-bound upload token tracking to execution_worker_assignments
-- and enhances execution_artifacts with assignment provenance, upload status,
-- and engine-enforced idempotency key unique constraints.
-- ============================================================================

-- 1. Extend execution_worker_assignments with upload token security metadata
ALTER TABLE execution_worker_assignments
    ADD COLUMN IF NOT EXISTS upload_token_hash VARCHAR(64),
    ADD COLUMN IF NOT EXISTS upload_token_expires_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS upload_token_revoked BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX IF NOT EXISTS idx_assignments_token_hash
    ON execution_worker_assignments (upload_token_hash);

-- 2. Extend execution_artifacts with distributed execution provenance & idempotency
ALTER TABLE execution_artifacts
    ADD COLUMN IF NOT EXISTS assignment_id VARCHAR(64),
    ADD COLUMN IF NOT EXISTS worker_id VARCHAR(64),
    ADD COLUMN IF NOT EXISTS worker_incarnation_id VARCHAR(36),
    ADD COLUMN IF NOT EXISTS data_iteration_index INTEGER,
    ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(128),
    ADD COLUMN IF NOT EXISTS upload_status VARCHAR(32) NOT NULL DEFAULT 'COMPLETED',
    ADD COLUMN IF NOT EXISTS uploaded_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

-- 3. Add foreign key linking artifact to assignment attempt
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'fk_artifacts_assignment'
          AND conrelid = 'execution_artifacts'::regclass
    ) THEN
        ALTER TABLE execution_artifacts
            ADD CONSTRAINT fk_artifacts_assignment
            FOREIGN KEY (assignment_id)
            REFERENCES execution_worker_assignments (assignment_id)
            ON DELETE SET NULL;
    END IF;
END $$;

-- 4. Unique constraint on (execution_id, claim_generation, idempotency_key) for database-level upload idempotency
CREATE UNIQUE INDEX IF NOT EXISTS uq_artifacts_idempotency
    ON execution_artifacts (execution_id, claim_generation, idempotency_key);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'uq_artifacts_idempotency'
          AND conrelid = 'execution_artifacts'::regclass
    ) THEN
        ALTER TABLE execution_artifacts
            ADD CONSTRAINT uq_artifacts_idempotency
            UNIQUE USING INDEX uq_artifacts_idempotency;
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_artifacts_assignment
    ON execution_artifacts (assignment_id);

