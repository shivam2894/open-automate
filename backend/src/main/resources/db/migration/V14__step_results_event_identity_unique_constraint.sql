-- ============================================================================
-- OpenAutomate Database Migration V14: Step Results Event Identity Unique Constraint
-- Milestone 11, Phase 11D-S: Enforce database-level telemetry idempotency.
-- Ensures that within a specific execution attempt (claim_generation) and data iteration,
-- each step index can have at most one recorded telemetry result in step_execution_results.
-- ============================================================================

CREATE UNIQUE INDEX IF NOT EXISTS uq_step_results_event_identity
    ON step_execution_results (execution_id, claim_generation, data_iteration_index, step_index);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'uq_step_results_event_identity'
          AND conrelid = 'step_execution_results'::regclass
    ) THEN
        ALTER TABLE step_execution_results
            ADD CONSTRAINT uq_step_results_event_identity
            UNIQUE USING INDEX uq_step_results_event_identity;
    END IF;
END $$;
