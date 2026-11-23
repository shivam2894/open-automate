-- ==============================================================================
-- OpenAutomate Flyway Migration V15
-- Milestone: Phase 8 — Data Provider Full Integration Testing
-- Scope: Reconcile dataset_execution_snapshots ownership, constraints, indexes,
--        parent_execution_id for multi-iteration standalone executions, and
--        cascade cleanup on project deletion for executions and suite_executions
-- ==============================================================================

-- 1. Drop obsolete legacy constraints
ALTER TABLE public.dataset_execution_snapshots
    DROP CONSTRAINT IF EXISTS uq_dataset_snapshots_iteration;

ALTER TABLE public.dataset_execution_snapshots
    DROP CONSTRAINT IF EXISTS uq_snapshot_suite_sha;

-- 2. Enforce exclusive ownership invariant (suite_execution_id XOR execution_id)
ALTER TABLE public.dataset_execution_snapshots
    DROP CONSTRAINT IF EXISTS ck_dataset_snapshot_owner;

ALTER TABLE public.dataset_execution_snapshots
    ADD CONSTRAINT ck_dataset_snapshot_owner CHECK (
        (suite_execution_id IS NOT NULL AND execution_id IS NULL) OR
        (suite_execution_id IS NULL AND execution_id IS NOT NULL)
    );

-- 3. Create partial unique indexes for deterministic deduplication
CREATE UNIQUE INDEX IF NOT EXISTS uq_snapshot_suite_dataset
    ON public.dataset_execution_snapshots (suite_execution_id, dataset_id)
    WHERE suite_execution_id IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uq_snapshot_execution_dataset
    ON public.dataset_execution_snapshots (execution_id, dataset_id)
    WHERE execution_id IS NOT NULL;

-- 4. Create lookup and foreign-key performance indexes
CREATE INDEX IF NOT EXISTS idx_dataset_snapshots_exec
    ON public.dataset_execution_snapshots (execution_id)
    WHERE execution_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_executions_parent_iteration
    ON public.executions (suite_execution_id, data_iteration_index);

-- 5. Add parent_execution_id column and index to executions table
ALTER TABLE public.executions
    ADD COLUMN IF NOT EXISTS parent_execution_id VARCHAR(64) REFERENCES public.executions(id) ON DELETE CASCADE;

CREATE INDEX IF NOT EXISTS idx_executions_parent_id
    ON public.executions (parent_execution_id);

-- 6. Update ck_executions_status check constraint to include SKIPPED
ALTER TABLE public.executions
    DROP CONSTRAINT IF EXISTS ck_executions_status;

ALTER TABLE public.executions
    ADD CONSTRAINT ck_executions_status CHECK (
        status IN ('QUEUED', 'DISPATCHED', 'RUNNING', 'PASSED', 'FAILED', 'ERROR', 'CANCEL_PENDING', 'CANCELLED', 'SKIPPED')
    );

-- 7. Ensure project deletion cascades to suite_executions and executions
ALTER TABLE public.suite_executions
    DROP CONSTRAINT IF EXISTS suite_executions_project_id_fkey;

ALTER TABLE public.suite_executions
    ADD CONSTRAINT suite_executions_project_id_fkey
        FOREIGN KEY (project_id) REFERENCES public.projects(id) ON DELETE CASCADE;

ALTER TABLE public.executions
    DROP CONSTRAINT IF EXISTS executions_project_id_fkey;

ALTER TABLE public.executions
    ADD CONSTRAINT executions_project_id_fkey
        FOREIGN KEY (project_id) REFERENCES public.projects(id) ON DELETE CASCADE;

