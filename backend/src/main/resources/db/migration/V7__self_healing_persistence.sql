CREATE TABLE IF NOT EXISTS element_fingerprints (
    id UUID PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    object_id VARCHAR(128) NOT NULL,
    test_case_id VARCHAR(128),
    step_id VARCHAR(128),
    fingerprint_version VARCHAR(16) NOT NULL,
    fingerprint_json JSONB NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
    captured_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_element_fingerprints_active
    ON element_fingerprints (project_id, object_id)
    WHERE status = 'ACTIVE';

CREATE INDEX IF NOT EXISTS idx_element_fingerprints_project_object
    ON element_fingerprints (project_id, object_id, created_at DESC);

CREATE TABLE IF NOT EXISTS locator_healing_proposals (
    id UUID PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    object_id VARCHAR(128) NOT NULL,
    test_case_id VARCHAR(128),
    step_id VARCHAR(128),
    execution_id VARCHAR(128),
    original_strategy VARCHAR(32) NOT NULL,
    original_value VARCHAR(1024) NOT NULL,
    proposed_strategy VARCHAR(32) NOT NULL,
    proposed_value VARCHAR(1024) NOT NULL,
    reference_fingerprint_id UUID REFERENCES element_fingerprints(id) ON DELETE SET NULL,
    candidate_fingerprint_json JSONB,
    confidence_score NUMERIC(5, 4),
    confidence_evidence_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    action_risk VARCHAR(32),
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING_APPROVAL',
    idempotency_key VARCHAR(128),
    object_revision VARCHAR(128),
    resolved_revision VARCHAR(128),
    rejection_reason VARCHAR(512),
    supersession_reason VARCHAR(512),
    created_by UUID,
    resolved_by UUID,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    resolved_at TIMESTAMPTZ,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_healing_proposals_active
    ON locator_healing_proposals (project_id, object_id, original_strategy, original_value, proposed_strategy, proposed_value)
    WHERE status IN ('PENDING_APPROVAL', 'GIT_APPLIED');

CREATE UNIQUE INDEX IF NOT EXISTS uq_healing_proposals_idempotency
    ON locator_healing_proposals (project_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_healing_proposals_project_status
    ON locator_healing_proposals (project_id, status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_healing_proposals_object
    ON locator_healing_proposals (project_id, object_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_healing_proposals_expiry
    ON locator_healing_proposals (status, expires_at);
