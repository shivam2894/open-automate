-- ==============================================================================
-- OpenAutomate Migration Phase 06: Forward-Only Flyway Migration
-- Distributed Worker Grid, Execution Pipeline Unification & Incarnation Fencing
-- Authoritative Specification: Revision 06M
-- ==============================================================================

-- 1. Extend Execution Statuses to Include DISPATCHED
ALTER TABLE public.executions DROP CONSTRAINT IF EXISTS ck_executions_status;
ALTER TABLE public.executions ADD CONSTRAINT ck_executions_status CHECK (
    status IN ('QUEUED', 'DISPATCHED', 'RUNNING', 'PASSED', 'FAILED', 'ERROR', 'CANCEL_PENDING', 'CANCELLED')
);

-- Extend Outbox Statuses to Include SEALED_SUPERSEDED
ALTER TABLE public.transactional_outbox DROP CONSTRAINT IF EXISTS ck_outbox_status;
ALTER TABLE public.transactional_outbox ADD CONSTRAINT ck_outbox_status CHECK (
    status IN ('PENDING', 'IN_FLIGHT', 'PUBLISHED', 'FAILED', 'DEAD_LETTER', 'SEALED_SUPERSEDED')
);

-- Ensure Execution Worker and Execution Columns
ALTER TABLE public.execution_workers ADD COLUMN IF NOT EXISTS is_fenced BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE public.execution_workers ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ DEFAULT clock_timestamp();
ALTER TABLE public.executions ADD COLUMN IF NOT EXISTS current_assignment_id VARCHAR(64);
ALTER TABLE public.executions ADD COLUMN IF NOT EXISTS worker_incarnation_id VARCHAR(36);

-- 2. Artifact Storage Authority Leadership Table (Tier S0)
CREATE TABLE IF NOT EXISTS public.artifact_storage_authority_leadership (
    singleton_id INT PRIMARY KEY DEFAULT 1,
    current_leader_instance_id VARCHAR(64) NOT NULL,
    current_leadership_epoch BIGINT NOT NULL DEFAULT 1,
    lease_expires_at TIMESTAMPTZ NOT NULL,
    last_heartbeat_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    fencing_token_sequence BIGINT NOT NULL DEFAULT 1000,
    CONSTRAINT ck_singleton_row CHECK (singleton_id = 1),
    CONSTRAINT ck_epoch_positive CHECK (current_leadership_epoch > 0)
);

-- 3. Artifact Storage Coordination Table (Tier S1)
CREATE TABLE IF NOT EXISTS public.artifact_storage_coordination (
    storage_key VARCHAR(1024) PRIMARY KEY,
    fencing_generation BIGINT NOT NULL DEFAULT 1,
    active_owner_type VARCHAR(32), -- 'UPLOAD' or 'RECONCILER'
    active_owner_id UUID,
    leadership_epoch BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_fencing_generation_positive CHECK (fencing_generation > 0)
);

-- 4. Artifact Upload Leases Table (Tier S3)
CREATE TABLE IF NOT EXISTS public.artifact_upload_leases (
    lease_id UUID PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL REFERENCES executions(id) ON DELETE CASCADE,
    artifact_id VARCHAR(64) NOT NULL,
    storage_key VARCHAR(1024) NOT NULL,
    sha256_hash VARCHAR(64) NOT NULL,
    worker_id VARCHAR(64) NOT NULL,
    worker_incarnation_id VARCHAR(36) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    last_renewed_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    CONSTRAINT ck_upload_lease_status CHECK (status IN ('ACTIVE', 'COMPLETED', 'ABORTED', 'EXPIRED'))
);

CREATE INDEX IF NOT EXISTS idx_upload_leases_reconcile 
ON public.artifact_upload_leases (storage_key, status, expires_at);

-- 5. Artifact Reconciliation Claims Table (Tier S2)
CREATE TABLE IF NOT EXISTS public.artifact_reconciliation_claims (
    storage_key VARCHAR(1024) PRIMARY KEY,
    claim_id UUID NOT NULL,
    reconciler_node_id VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'CLAIMED',
    claimed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    expires_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    CONSTRAINT ck_reconciliation_claim_status CHECK (status IN ('CLAIMED', 'COMPLETED', 'ABORTED'))
);

CREATE INDEX IF NOT EXISTS idx_reconciliation_claims_active 
ON public.artifact_reconciliation_claims (storage_key, status, expires_at);

-- ------------------------------------------------------------------------------
-- 6. Authoritative Stored Functions (openautomate_system)
-- ------------------------------------------------------------------------------

-- Decrement Project Concurrency Quota (Tier 2 in Canonical Lock Order)
CREATE OR REPLACE FUNCTION openautomate_system.decrement_project_quota(
    p_project_id VARCHAR(64),
    p_decrement_count INT
) RETURNS INT AS $$
DECLARE
    v_allocated INT;
BEGIN
    -- 1. Lock Project Concurrency Quota Row FOR UPDATE (Tier 2 in Canonical Lock Order)
    SELECT allocated_executions
    INTO v_allocated
    FROM public.project_concurrency_quotas
    WHERE project_id = p_project_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'INVARIANT_VIOLATION_QUOTA_NOT_FOUND: Project % does not exist in project_concurrency_quotas',
            p_project_id
            USING ERRCODE = 'data_exception';
    END IF;

    -- 2. Explicit Verification of Quota Invariant (Fail-Closed)
    IF v_allocated < p_decrement_count THEN
        RAISE EXCEPTION 'INVARIANT_VIOLATION_NEGATIVE_QUOTA: Project % has allocated_executions % which is less than release count %',
            p_project_id, v_allocated, p_decrement_count
            USING ERRCODE = 'check_violation';
    END IF;

    -- 3. Exact Decrement
    UPDATE public.project_concurrency_quotas
    SET allocated_executions = v_allocated - p_decrement_count,
        updated_at = clock_timestamp()
    WHERE project_id = p_project_id;

    RETURN v_allocated - p_decrement_count;
END;
$$ LANGUAGE plpgsql;

-- Decrement Worker Capacity (Tier 7 in Canonical Lock Order)
CREATE OR REPLACE FUNCTION openautomate_system.decrement_worker_capacity(
    p_worker_id VARCHAR(64),
    p_worker_incarnation_id VARCHAR(36),
    p_decrement_count INT
) RETURNS INT AS $$
DECLARE
    v_active_concurrency INT;
    v_max_concurrency INT;
    v_status VARCHAR(32);
BEGIN
    -- 1. Lock Worker Row FOR UPDATE (Tier 7 in Canonical Lock Order)
    SELECT active_concurrency, max_concurrency, status
    INTO v_active_concurrency, v_max_concurrency, v_status
    FROM public.execution_workers
    WHERE worker_id = p_worker_id AND worker_incarnation_id = p_worker_incarnation_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'INVARIANT_VIOLATION_WORKER_NOT_FOUND: Worker % with incarnation % does not exist',
            p_worker_id, p_worker_incarnation_id
            USING ERRCODE = 'data_exception';
    END IF;

    -- 2. Explicit Verification of Capacity Invariant (Fail-Closed)
    IF v_active_concurrency < p_decrement_count THEN
        RAISE EXCEPTION 'INVARIANT_VIOLATION_NEGATIVE_WORKER_CONCURRENCY: Worker % with incarnation % has active_concurrency % which is less than decrement count %',
            p_worker_id, p_worker_incarnation_id, v_active_concurrency, p_decrement_count
            USING ERRCODE = 'check_violation';
    END IF;

    -- 3. Exact Decrement & Status Update
    UPDATE public.execution_workers
    SET active_concurrency = v_active_concurrency - p_decrement_count,
        status = CASE 
            WHEN (v_active_concurrency - p_decrement_count) < v_max_concurrency AND status = 'BUSY' THEN 'ONLINE'
            ELSE status
        END,
        updated_at = clock_timestamp()
    WHERE worker_id = p_worker_id AND worker_incarnation_id = p_worker_incarnation_id;

    RETURN v_active_concurrency - p_decrement_count;
END;
$$ LANGUAGE plpgsql;

-- Reclaim Stale Unstarted Dispatch (DEP-02-P06-01 Phase 1)
CREATE OR REPLACE FUNCTION openautomate_system.reclaim_stale_unstarted_dispatch(
    p_execution_id VARCHAR(64)
) RETURNS BOOLEAN AS $$
DECLARE
    v_project_id VARCHAR(64);
    v_suite_execution_id VARCHAR(64);
    v_current_assignment_id VARCHAR(64);
    v_claimed_by_worker VARCHAR(128);
    v_worker_incarnation_id VARCHAR(36);
    v_claim_generation BIGINT;
    v_claim_expires_at TIMESTAMPTZ;
    v_last_heartbeat_at TIMESTAMPTZ;
    v_res_status VARCHAR(32);
    v_asgn_status VARCHAR(32);
    v_started_at TIMESTAMPTZ;
BEGIN
    -- Preliminary MVCC read to identify hierarchy keys
    SELECT project_id, suite_execution_id, current_assignment_id, claimed_by_worker, 
           worker_incarnation_id, claim_generation, claim_expires_at, last_heartbeat_at
    INTO v_project_id, v_suite_execution_id, v_current_assignment_id, v_claimed_by_worker,
         v_worker_incarnation_id, v_claim_generation, v_claim_expires_at, v_last_heartbeat_at
    FROM public.executions
    WHERE id = p_execution_id AND status = 'DISPATCHED';

    IF NOT FOUND THEN
        RETURN FALSE;
    END IF;

    -- =========================================================================
    -- CANONICAL ASCENDING 7-TIER LOCK ACQUISITION
    -- =========================================================================

    -- Tier 1: Lock Project Parent Row (FOR KEY SHARE)
    PERFORM 1 FROM public.projects 
    WHERE id = v_project_id 
    FOR KEY SHARE;

    -- Tier 2: Lock Project Concurrency Quota Row (FOR UPDATE)
    PERFORM 1 FROM public.project_concurrency_quotas 
    WHERE project_id = v_project_id 
    FOR UPDATE;

    -- Tier 3: Lock Suite Parent Row (FOR UPDATE, if suite child execution)
    IF v_suite_execution_id IS NOT NULL THEN
        PERFORM 1 FROM public.suite_executions 
        WHERE id = v_suite_execution_id 
        FOR UPDATE;
    END IF;

    -- Tier 4: Lock Execution Row (FOR UPDATE) & Revalidate All 9 Predicates
    PERFORM 1 FROM public.executions e
    WHERE e.id = p_execution_id                                                  -- Predicate 1: Execution ID
      AND e.claim_generation = v_claim_generation                               -- Predicate 2: Expected claim generation
      AND e.status = 'DISPATCHED'                                                 -- Predicate 3: DISPATCHED state
      AND e.claimed_by_worker = v_claimed_by_worker                             -- Predicate 4: Assigned worker ID
      AND e.worker_incarnation_id = v_worker_incarnation_id                     -- Predicate 5: Worker incarnation ID
      AND e.claim_expires_at = v_claim_expires_at                               -- Predicate 6: Expected claim expiry timestamp
      AND e.claim_expires_at <= clock_timestamp()                                 -- Predicate 7: Expiry evaluated via PG time
      AND e.last_heartbeat_at IS NOT DISTINCT FROM v_last_heartbeat_at           -- Predicate 8: Expected heartbeat
      AND e.current_assignment_id = v_current_assignment_id                     -- Revalidation: Current assignment ID
    FOR UPDATE;

    IF NOT FOUND THEN
        -- Assignment advanced or was reclaimed concurrently; exit cleanly
        RETURN FALSE;
    END IF;

    -- Tier 5: Lock Concurrency Reservation Row (FOR UPDATE)
    SELECT status INTO v_res_status
    FROM public.concurrency_reservations
    WHERE execution_id = p_execution_id
    FOR UPDATE;

    -- Tier 6: Lock Execution Worker Assignment Row (FOR UPDATE) & Revalidate Predicate 9
    SELECT status, started_at INTO v_asgn_status, v_started_at
    FROM public.execution_worker_assignments
    WHERE assignment_id = v_current_assignment_id
      AND execution_id = p_execution_id
      AND worker_id = v_claimed_by_worker
      AND worker_incarnation_id = v_worker_incarnation_id
      AND claim_generation = v_claim_generation
    FOR UPDATE;

    IF NOT FOUND OR v_asgn_status != 'ASSIGNED' OR v_started_at IS NOT NULL THEN -- Predicate 9: started_at IS NULL
        RETURN FALSE;
    END IF;

    -- Tier 7: Lock Worker Row & Decrement Capacity via Authoritative PL/pgSQL Function
    PERFORM openautomate_system.decrement_worker_capacity(v_claimed_by_worker, v_worker_incarnation_id, 1);

    -- =========================================================================
    -- ATOMIC STATE MUTATIONS UNDER ACQUIRED CANONICAL LOCKS
    -- =========================================================================

    -- Reconcile Quota if Reservation was ACTIVE
    IF v_res_status = 'ACTIVE' THEN
        PERFORM openautomate_system.decrement_project_quota(v_project_id, 1);
        UPDATE public.concurrency_reservations
        SET status = 'RELEASED', released_at = clock_timestamp(), release_reason = 'LEASE_TIMEOUT'
        WHERE execution_id = p_execution_id;
    END IF;

    -- Reclaim Execution to QUEUED (Increment generation to fence superseded callbacks)
    UPDATE public.executions
    SET status = 'QUEUED',
        claimed_by_worker = NULL,
        worker_incarnation_id = NULL,
        claim_generation = claim_generation + 1,
        claim_expires_at = NULL,
        current_assignment_id = NULL,
        error_message = 'Worker dispatch timed out before execution start; returned to queue'
    WHERE id = p_execution_id;

    -- Fence Assignment
    UPDATE public.execution_worker_assignments
    SET status = 'FENCED',
        completed_at = clock_timestamp(),
        error_summary = 'Fenced by StaleExecutionAssignmentSweeperTask: claim lease expired before execution start'
    WHERE assignment_id = v_current_assignment_id;

    -- Seal Transactional Outbox
    UPDATE public.transactional_outbox
    SET status = 'SEALED_SUPERSEDED',
        last_error = 'Assignment reclaimed by StaleExecutionAssignmentSweeperTask before worker claim'
    WHERE aggregate_type = 'EXECUTION' AND aggregate_id = p_execution_id AND status = 'PENDING';

    RETURN TRUE;
END;
$$ LANGUAGE plpgsql;

-- Recover Interrupted Execution (DEP-02-P06-01 Phase 2: OUTCOME_UNKNOWN)
CREATE OR REPLACE FUNCTION openautomate_system.recover_interrupted_execution(
    p_execution_id VARCHAR(64)
) RETURNS BOOLEAN AS $$
DECLARE
    v_project_id VARCHAR(64);
    v_suite_execution_id VARCHAR(64);
    v_current_assignment_id VARCHAR(64);
    v_claimed_by_worker VARCHAR(128);
    v_worker_incarnation_id VARCHAR(36);
    v_claim_generation BIGINT;
    v_last_heartbeat_at TIMESTAMPTZ;
    v_res_status VARCHAR(32);
    v_asgn_status VARCHAR(32);
    v_started_at TIMESTAMPTZ;
BEGIN
    -- Preliminary MVCC read to identify hierarchy keys
    SELECT project_id, suite_execution_id, current_assignment_id, claimed_by_worker, 
           worker_incarnation_id, claim_generation, last_heartbeat_at
    INTO v_project_id, v_suite_execution_id, v_current_assignment_id, v_claimed_by_worker,
         v_worker_incarnation_id, v_claim_generation, v_last_heartbeat_at
    FROM public.executions
    WHERE id = p_execution_id AND status = 'RUNNING';

    IF NOT FOUND THEN
        RETURN FALSE;
    END IF;

    -- =========================================================================
    -- CANONICAL ASCENDING 7-TIER LOCK ACQUISITION
    -- =========================================================================

    -- Tier 1: Lock Project Parent Row (FOR KEY SHARE)
    PERFORM 1 FROM public.projects 
    WHERE id = v_project_id 
    FOR KEY SHARE;

    -- Tier 2: Lock Project Concurrency Quota Row (FOR UPDATE)
    PERFORM 1 FROM public.project_concurrency_quotas 
    WHERE project_id = v_project_id 
    FOR UPDATE;

    -- Tier 3: Lock Suite Parent Row (FOR UPDATE, if suite child execution)
    IF v_suite_execution_id IS NOT NULL THEN
        PERFORM 1 FROM public.suite_executions 
        WHERE id = v_suite_execution_id 
        FOR UPDATE;
    END IF;

    -- Tier 4: Lock Execution Row (FOR UPDATE) & Revalidate State
    PERFORM 1 FROM public.executions e
    WHERE e.id = p_execution_id
      AND e.status = 'RUNNING'
      AND e.claim_generation = v_claim_generation
      AND e.claimed_by_worker = v_claimed_by_worker
      AND e.worker_incarnation_id = v_worker_incarnation_id
      AND e.current_assignment_id = v_current_assignment_id
      AND e.last_heartbeat_at < clock_timestamp() - INTERVAL '30 seconds'
    FOR UPDATE;

    IF NOT FOUND THEN
        RETURN FALSE;
    END IF;

    -- Tier 5: Lock Concurrency Reservation Row (FOR UPDATE)
    SELECT status INTO v_res_status
    FROM public.concurrency_reservations
    WHERE execution_id = p_execution_id
    FOR UPDATE;

    -- Tier 6: Lock Execution Worker Assignment Row (FOR UPDATE) & Verify started_at IS NOT NULL
    SELECT status, started_at INTO v_asgn_status, v_started_at
    FROM public.execution_worker_assignments
    WHERE assignment_id = v_current_assignment_id
      AND execution_id = p_execution_id
      AND worker_id = v_claimed_by_worker
      AND worker_incarnation_id = v_worker_incarnation_id
      AND claim_generation = v_claim_generation
    FOR UPDATE;

    IF NOT FOUND OR v_asgn_status != 'RUNNING' OR v_started_at IS NULL THEN
        RETURN FALSE;
    END IF;

    -- Tier 7: Lock Worker Row & Decrement Capacity via Authoritative PL/pgSQL Function
    PERFORM openautomate_system.decrement_worker_capacity(v_claimed_by_worker, v_worker_incarnation_id, 1);

    -- =========================================================================
    -- ATOMIC STATE MUTATIONS UNDER ACQUIRED CANONICAL LOCKS
    -- =========================================================================

    -- Reconcile Quota if Reservation was ACTIVE
    IF v_res_status = 'ACTIVE' THEN
        PERFORM openautomate_system.decrement_project_quota(v_project_id, 1);
        UPDATE public.concurrency_reservations
        SET status = 'RELEASED', released_at = clock_timestamp(), release_reason = 'WORKER_CRASHED'
        WHERE execution_id = p_execution_id;
    END IF;

    -- Finalize Execution to ERROR / OUTCOME_UNKNOWN (Zero Blind Redispatch)
    UPDATE public.executions
    SET status = 'ERROR',
        failure_category = 'WORKER_CRASH_OR_TIMEOUT',
        error_message = 'Execution interrupted after browser actions commenced; worker heartbeat lost. Marked OUTCOME_UNKNOWN to prevent non-idempotent re-execution.',
        end_time = clock_timestamp()
    WHERE id = p_execution_id;

    -- Terminate Assignment to FAILED
    UPDATE public.execution_worker_assignments
    SET status = 'FAILED',
        completed_at = clock_timestamp(),
        error_summary = 'Worker heartbeat lost while RUNNING. In-flight execution marked OUTCOME_UNKNOWN.'
    WHERE assignment_id = v_current_assignment_id;

    -- Insert Security Audit Event (Satisfying append-only audit invariant)
    INSERT INTO public.security_audit_events (
        event_type, actor_username, target_resource, target_id, description, metadata, created_at
    ) VALUES (
        'EXECUTION_INTERRUPTED_OUTCOME_UNKNOWN',
        'system:sweeper',
        'EXECUTION',
        p_execution_id,
        'Sweeper recovered in-progress execution to OUTCOME_UNKNOWN',
        jsonb_build_object(
            'execution_id', p_execution_id,
            'project_id', v_project_id,
            'worker_id', v_claimed_by_worker,
            'worker_incarnation_id', v_worker_incarnation_id,
            'claim_generation', v_claim_generation
        ),
        clock_timestamp()
    );

    RETURN TRUE;
END;
$$ LANGUAGE plpgsql;

-- ------------------------------------------------------------------------------
-- 7. General Application Role Grants (Idempotent)
-- ------------------------------------------------------------------------------
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'openautomate_app') THEN
        GRANT SELECT, INSERT, UPDATE, DELETE ON public.artifact_storage_authority_leadership TO openautomate_app;
        GRANT SELECT, INSERT, UPDATE, DELETE ON public.artifact_storage_coordination TO openautomate_app;
        GRANT SELECT, INSERT, UPDATE, DELETE ON public.artifact_upload_leases TO openautomate_app;
        GRANT SELECT, INSERT, UPDATE, DELETE ON public.artifact_reconciliation_claims TO openautomate_app;
        GRANT EXECUTE ON ALL FUNCTIONS IN SCHEMA openautomate_system TO openautomate_app;
    END IF;
END $$;

