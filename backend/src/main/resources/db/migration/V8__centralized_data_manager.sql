-- ============================================================================
-- OpenAutomate: Centralized Data Manager
-- File: V8__centralized_data_manager.sql
-- ============================================================================

-- 1. Create datasets table
CREATE TABLE IF NOT EXISTS datasets (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    original_filename VARCHAR(255) NOT NULL,
    storage_path VARCHAR(1024) NOT NULL,
    format VARCHAR(32) NOT NULL,
    size_bytes BIGINT NOT NULL DEFAULT 0,
    row_count INT NOT NULL DEFAULT 0,
    column_count INT NOT NULL DEFAULT 0,
    columns JSONB NOT NULL DEFAULT '[]'::jsonb,
    validation_status VARCHAR(32) NOT NULL DEFAULT 'VALID',
    error_message TEXT,
    sha256_hash VARCHAR(64) NOT NULL,
    version INT NOT NULL DEFAULT 1,
    format_metadata JSONB DEFAULT '{}'::jsonb,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    updated_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT uq_datasets_project_name UNIQUE (project_id, name),
    CONSTRAINT uq_datasets_project_storage UNIQUE (project_id, storage_path)
);

CREATE INDEX IF NOT EXISTS idx_datasets_project_updated ON datasets (project_id, updated_at DESC);
CREATE INDEX IF NOT EXISTS idx_datasets_sha256 ON datasets (project_id, sha256_hash);

-- 2. Create dataset_variable_mappings table
CREATE TABLE IF NOT EXISTS dataset_variable_mappings (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    dataset_id VARCHAR(64) NOT NULL REFERENCES datasets(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    mapping_rules JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT uq_dataset_mapping_name UNIQUE (dataset_id, name)
);

CREATE INDEX IF NOT EXISTS idx_dataset_mappings_dataset ON dataset_variable_mappings (dataset_id);
CREATE INDEX IF NOT EXISTS idx_dataset_mappings_project ON dataset_variable_mappings (project_id);

CREATE UNIQUE INDEX IF NOT EXISTS uq_dataset_default_mapping 
    ON dataset_variable_mappings (dataset_id) WHERE is_default = TRUE;

-- 3. Create dataset_execution_snapshots table (Identified by unique SHA-256 content within suite execution)
CREATE TABLE IF NOT EXISTS dataset_execution_snapshots (
    id VARCHAR(64) PRIMARY KEY,
    suite_execution_id VARCHAR(64) NOT NULL REFERENCES suite_executions(id) ON DELETE CASCADE,
    dataset_id VARCHAR(64) REFERENCES datasets(id) ON DELETE SET NULL,
    dataset_name VARCHAR(255) NOT NULL,
    dataset_version INT NOT NULL,
    dataset_sha256 VARCHAR(64) NOT NULL,
    format VARCHAR(32) NOT NULL,
    row_count INT NOT NULL,
    columns JSONB NOT NULL,
    normalized_rows JSONB NOT NULL,
    captured_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_snapshot_suite_sha UNIQUE (suite_execution_id, dataset_sha256)
);

CREATE INDEX IF NOT EXISTS idx_dataset_snapshots_suite_exec ON dataset_execution_snapshots (suite_execution_id);
CREATE INDEX IF NOT EXISTS idx_dataset_snapshots_dataset ON dataset_execution_snapshots (dataset_id);
CREATE INDEX IF NOT EXISTS idx_dataset_snapshots_sha ON dataset_execution_snapshots (dataset_sha256);

-- 4. Alter suite_test_case_executions table (Authoritative per-test-case snapshot and mapping reference)
ALTER TABLE suite_test_case_executions
    ADD COLUMN IF NOT EXISTS dataset_id VARCHAR(64) REFERENCES datasets(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS dataset_snapshot_id VARCHAR(64) REFERENCES dataset_execution_snapshots(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS mapping_id VARCHAR(64) REFERENCES dataset_variable_mappings(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS resolved_mapping JSONB NULL;

CREATE INDEX IF NOT EXISTS idx_suite_tc_exec_dataset ON suite_test_case_executions (dataset_id);
CREATE INDEX IF NOT EXISTS idx_suite_tc_exec_snapshot ON suite_test_case_executions (dataset_snapshot_id);

-- Note: 'executions' table is deliberately untouched. Standalone single-test executions
-- are non-data-driven and do not own dataset snapshots.
