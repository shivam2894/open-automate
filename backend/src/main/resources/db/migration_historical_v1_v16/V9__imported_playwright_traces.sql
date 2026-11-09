-- ============================================================================
-- OpenAutomate: External Playwright Trace Import & Viewer
-- File: V9__imported_playwright_traces.sql
-- ============================================================================

CREATE TABLE IF NOT EXISTS imported_traces (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    original_filename VARCHAR(255) NOT NULL,
    storage_path VARCHAR(1024) NOT NULL,
    size_bytes BIGINT NOT NULL DEFAULT 0,
    sha256_hash VARCHAR(64) NOT NULL,
    validation_status VARCHAR(32) NOT NULL DEFAULT 'READY',
    error_message TEXT,
    browser_name VARCHAR(64),
    browser_version VARCHAR(64),
    trace_duration_ms BIGINT,
    metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    updated_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT uq_imported_traces_project_storage UNIQUE (project_id, storage_path)
);

CREATE INDEX IF NOT EXISTS idx_imported_traces_project_created ON imported_traces (project_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_imported_traces_sha256 ON imported_traces (project_id, sha256_hash);
