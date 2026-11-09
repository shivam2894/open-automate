-- ============================================================================
-- V12__milestone_10_clustered_coordination.sql
-- OpenAutomate Milestone 10: Clustered Coordination Schema Evolution
-- Policy: Fail-Fast DDL (Explicit object creation without IF NOT EXISTS)
-- ============================================================================

-- 1. Cluster node registry table
CREATE TABLE cluster_nodes (
    node_id VARCHAR(64) NOT NULL,
    incarnation_id VARCHAR(36) NOT NULL,
    hostname VARCHAR(255) NOT NULL,
    ip_address VARCHAR(45) NULL,
    port INTEGER NOT NULL DEFAULT 8080,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    startup_time TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    last_heartbeat_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    drained_at TIMESTAMP WITH TIME ZONE NULL,
    metadata JSONB NULL,
    PRIMARY KEY (node_id, incarnation_id)
);

-- Index for node liveness and dead-node detection sweeps
CREATE INDEX idx_cluster_nodes_liveness 
    ON cluster_nodes (status, last_heartbeat_at);

-- 2. Suite execution lease and fencing columns (Parity with executions from V5)
ALTER TABLE suite_executions
    ADD COLUMN claimed_by_worker VARCHAR(128) NULL,
    ADD COLUMN claim_expires_at TIMESTAMP WITH TIME ZONE NULL,
    ADD COLUMN claim_generation BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN last_heartbeat_at TIMESTAMP WITH TIME ZONE NULL;

-- 3. Targeted partial index for active suite lease recovery sweeps
CREATE INDEX idx_suite_executions_active_lease 
    ON suite_executions (status, claim_expires_at) 
    WHERE status IN ('RUNNING', 'CANCEL_PENDING');

