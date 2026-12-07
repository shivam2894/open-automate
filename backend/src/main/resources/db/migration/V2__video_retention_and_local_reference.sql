-- Add local reference path and retention/deletion tracking for execution video artifacts
ALTER TABLE execution_artifacts
    ADD COLUMN IF NOT EXISTS local_reference_path VARCHAR(1024),
    ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS deletion_reason VARCHAR(64);

CREATE INDEX IF NOT EXISTS idx_execution_artifacts_video_retention
    ON execution_artifacts (artifact_type, captured_at)
    WHERE deleted_at IS NULL;
