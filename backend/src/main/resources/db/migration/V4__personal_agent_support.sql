-- V4: Phase 1 Personal Agent Database Foundation (Transactional)
-- Additive schema only: preserves all historical NULL execution_target rows and existing Grid data.

CREATE TABLE IF NOT EXISTS local_agent_pairing_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    suggested_display_name VARCHAR(80),
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    consumed_by_worker_id VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

CREATE INDEX IF NOT EXISTS idx_local_agent_pairing_tokens_user_expires
    ON local_agent_pairing_tokens (user_id, expires_at DESC);

CREATE TABLE IF NOT EXISTS local_agent_credentials (
    worker_id VARCHAR(64) PRIMARY KEY,
    owner_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    credential_hash VARCHAR(128) NOT NULL,
    display_name VARCHAR(80),
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

CREATE INDEX IF NOT EXISTS idx_local_agent_credentials_owner_active
    ON local_agent_credentials (owner_user_id)
    WHERE revoked_at IS NULL;

ALTER TABLE executions
    ADD COLUMN IF NOT EXISTS execution_target VARCHAR(32),
    ADD COLUMN IF NOT EXISTS target_worker_id VARCHAR(64),
    ADD COLUMN IF NOT EXISTS agent_display_name VARCHAR(80),
    ADD COLUMN IF NOT EXISTS agent_os VARCHAR(64),
    ADD COLUMN IF NOT EXISTS agent_version VARCHAR(64),
    ADD COLUMN IF NOT EXISTS browser_version VARCHAR(64);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'ck_executions_target'
    ) THEN
        ALTER TABLE executions
            ADD CONSTRAINT ck_executions_target CHECK (
                execution_target IS NULL OR execution_target IN ('LOCAL_ENGINE', 'DISTRIBUTED_GRID', 'PERSONAL_AGENT')
            );
    END IF;
END $$;

ALTER TABLE execution_workers
    ADD COLUMN IF NOT EXISTS owner_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS worker_scope VARCHAR(32) NOT NULL DEFAULT 'SHARED_GRID';

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'ck_execution_workers_scope'
    ) THEN
        ALTER TABLE execution_workers
            ADD CONSTRAINT ck_execution_workers_scope CHECK (
                worker_scope IN ('SHARED_GRID', 'PERSONAL_AGENT')
            );
    END IF;
END $$;

ALTER TABLE execution_worker_assignments
    ADD COLUMN IF NOT EXISTS cancel_ack_token_hash VARCHAR(128),
    ADD COLUMN IF NOT EXISTS cancel_ack_expires_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS cancel_ack_consumed_at TIMESTAMPTZ;

ALTER TABLE execution_dispatch_queue
    ADD COLUMN IF NOT EXISTS target_scope VARCHAR(32) NOT NULL DEFAULT 'SHARED_GRID',
    ADD COLUMN IF NOT EXISTS target_owner_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS target_worker_id VARCHAR(64);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'ck_dispatch_queue_target_scope'
    ) THEN
        ALTER TABLE execution_dispatch_queue
            ADD CONSTRAINT ck_dispatch_queue_target_scope CHECK (
                target_scope IN ('SHARED_GRID', 'PERSONAL_AGENT')
            );
    END IF;
END $$;
