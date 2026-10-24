-- ============================================================================
-- OpenAutomate Stage 9B: Multi-Worker Parallel Execution
-- File: V4__stage_9b_parallel_execution.sql
-- ============================================================================

ALTER TABLE suite_executions
    ADD COLUMN IF NOT EXISTS parallel_workers INT NOT NULL DEFAULT 1;

ALTER TABLE suite_executions
    ADD CONSTRAINT chk_suite_executions_parallel_workers
    CHECK (parallel_workers >= 1 AND parallel_workers <= 8);
