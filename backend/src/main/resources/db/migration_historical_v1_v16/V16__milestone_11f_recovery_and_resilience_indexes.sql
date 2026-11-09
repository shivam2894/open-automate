-- ==============================================================================
-- OpenAutomate - Flyway Migration V16: Recovery & Resilience Indexes
-- Milestone 11, Phase 11F: Execution Recovery Sweeper & Failure Recovery
-- Adds performance and query indexes for grid recovery sweeps, worker status
-- tracking, retry visibility, and assignment state transitions.
-- ==============================================================================

-- 1. Index on dispatch queue for status and worker assignment lookups
CREATE INDEX IF NOT EXISTS idx_dispatch_queue_status_worker
    ON execution_dispatch_queue (status, assigned_worker_id);

-- 2. Partial index covering both initial QUEUED tasks and RETRY_PENDING tasks with backoff
CREATE INDEX IF NOT EXISTS idx_dispatch_queue_pending_retry
    ON execution_dispatch_queue (priority ASC, next_visible_at ASC)
    WHERE status IN ('QUEUED', 'RETRY_PENDING');

-- 3. Composite index on worker assignments for execution and status resolution
CREATE INDEX IF NOT EXISTS idx_worker_assignments_exec_status
    ON execution_worker_assignments (execution_id, status);

-- 4. Index on worker assignments for lease and heartbeat monitoring
CREATE INDEX IF NOT EXISTS idx_worker_assignments_status_heartbeat
    ON execution_worker_assignments (status, last_heartbeat_at);

