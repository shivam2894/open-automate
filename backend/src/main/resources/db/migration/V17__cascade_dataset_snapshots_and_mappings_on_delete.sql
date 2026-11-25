-- ==============================================================================
-- OpenAutomate Flyway Migration V17
-- Scope: Reconcile dataset_execution_snapshots and dataset_variable_mappings
--        foreign keys to support seamless cascade deletion of projects and datasets.
-- ==============================================================================

-- 1. dataset_execution_snapshots: change dataset_id FK from ON DELETE RESTRICT to ON DELETE SET NULL.
--    This preserves immutable historical execution reports when a dataset is deleted,
--    and prevents RESTRICT constraint violations when deleting parent projects.
ALTER TABLE public.dataset_execution_snapshots
    DROP CONSTRAINT IF EXISTS dataset_execution_snapshots_dataset_id_fkey;

ALTER TABLE public.dataset_execution_snapshots
    ADD CONSTRAINT dataset_execution_snapshots_dataset_id_fkey
        FOREIGN KEY (dataset_id) REFERENCES public.datasets (id) ON DELETE SET NULL;

-- 2. dataset_variable_mappings: change (dataset_id, project_id) FK from ON DELETE RESTRICT to ON DELETE CASCADE.
--    When a dataset is deleted, its variable mappings should be cleanly removed.
ALTER TABLE public.dataset_variable_mappings
    DROP CONSTRAINT IF EXISTS fk_mappings_dataset_project;

ALTER TABLE public.dataset_variable_mappings
    ADD CONSTRAINT fk_mappings_dataset_project
        FOREIGN KEY (dataset_id, project_id) REFERENCES public.datasets (id, project_id) ON DELETE CASCADE;
