-- ==============================================================================
-- OpenAutomate — Flyway Migration V10: Append-Only Audit FK Fix & Recovery Indexes
-- Reconciles two schema bugs surfaced during Java 21 / PostgreSQL 18 qualification:
--   1. Drop cascading FK security_audit_events_actor_user_id_fkey so user deletion
--      neither fires trg_prevent_audit_tampering (FOR EACH STATEMENT) nor mutates
--      immutable historical audit rows (actor_user_id UUID & actor_username remain
--      preserved as append-only forensic attribution).
--   2. Restore the 4 V16 recovery & resilience indexes omitted during V1
--      baseline consolidation.
-- ==============================================================================

ALTER TABLE public.security_audit_events
    DROP CONSTRAINT IF EXISTS security_audit_events_actor_user_id_fkey;

CREATE INDEX IF NOT EXISTS idx_dispatch_queue_status_worker
    ON public.execution_dispatch_queue (status, assigned_worker_id);

CREATE INDEX IF NOT EXISTS idx_dispatch_queue_pending_retry
    ON public.execution_dispatch_queue (priority ASC, next_visible_at ASC)
    WHERE status IN ('QUEUED', 'RETRY_PENDING');

CREATE INDEX IF NOT EXISTS idx_worker_assignments_exec_status
    ON public.execution_worker_assignments (execution_id, status);

CREATE INDEX IF NOT EXISTS idx_worker_assignments_status_heartbeat
    ON public.execution_worker_assignments (status, last_heartbeat_at);

-- 3. Align ck_step_execution_results_status with com.openautomate.model.execution.StepExecutionStatus
-- (PASSED, FAILED, SKIPPED, CANCELLED, ERROR) plus legacy lifecycle states.
ALTER TABLE public.step_execution_results
    DROP CONSTRAINT IF EXISTS ck_step_execution_results_status;

ALTER TABLE public.step_execution_results
    ADD CONSTRAINT ck_step_execution_results_status CHECK (
        status IN ('PENDING', 'STARTED', 'COMPLETED', 'PASSED', 'FAILED', 'SKIPPED', 'CANCELLED', 'ERROR', 'OUTCOME_UNKNOWN')
    );

-- 4. Align trace_mode defaults on executions & suite_executions with TraceRecordingMode enum
ALTER TABLE public.suite_executions
    ALTER COLUMN trace_mode SET DEFAULT 'ON_FAILURE';

ALTER TABLE public.executions
    ALTER COLUMN trace_mode SET DEFAULT 'ON_FAILURE';

UPDATE public.suite_executions SET trace_mode = 'ON_FAILURE' WHERE trace_mode = 'ON_FIRST_RETRY';
UPDATE public.executions SET trace_mode = 'ON_FAILURE' WHERE trace_mode = 'ON_FIRST_RETRY';

-- 5. Align dataset_execution_snapshots schema with V8 / DatasetExecutionSnapshotJpaRepository
ALTER TABLE public.dataset_execution_snapshots
    ADD COLUMN IF NOT EXISTS suite_execution_id VARCHAR(64) REFERENCES public.suite_executions(id) ON DELETE CASCADE,
    ADD COLUMN IF NOT EXISTS dataset_name VARCHAR(255),
    ADD COLUMN IF NOT EXISTS dataset_version INT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS dataset_sha256 VARCHAR(64),
    ADD COLUMN IF NOT EXISTS format VARCHAR(32),
    ADD COLUMN IF NOT EXISTS row_count INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS columns JSONB NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN IF NOT EXISTS normalized_rows JSONB NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN IF NOT EXISTS captured_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp();

ALTER TABLE public.dataset_execution_snapshots
    ALTER COLUMN execution_id DROP NOT NULL,
    ALTER COLUMN dataset_id DROP NOT NULL,
    ALTER COLUMN iteration_index SET DEFAULT 0,
    ALTER COLUMN row_data_json SET DEFAULT '{}'::jsonb;

ALTER TABLE public.dataset_execution_snapshots
    DROP CONSTRAINT IF EXISTS uq_snapshot_suite_sha;

ALTER TABLE public.dataset_execution_snapshots
    ADD CONSTRAINT uq_snapshot_suite_sha UNIQUE (suite_execution_id, dataset_sha256);

CREATE INDEX IF NOT EXISTS idx_dataset_snapshots_suite_exec
    ON public.dataset_execution_snapshots (suite_execution_id);

CREATE INDEX IF NOT EXISTS idx_dataset_snapshots_sha
    ON public.dataset_execution_snapshots (dataset_sha256);

-- 6. Widen ck_execution_artifacts_type to permit all worker/controller artifact types
ALTER TABLE public.execution_artifacts
    DROP CONSTRAINT IF EXISTS ck_execution_artifacts_type;

ALTER TABLE public.execution_artifacts
    ADD CONSTRAINT ck_execution_artifacts_type CHECK (
        artifact_type IN (
            'SCREENSHOT', 'STEP_FAILURE', 'STEP_SCREENSHOT', 'STEP_BEFORE', 'STEP_AFTER',
            'FULL_PAGE', 'TRACE', 'VIDEO', 'LOG', 'CONSOLE_LOG', 'REPORT_JSON', 'REPORT_HTML', 'OTHER'
        )
    );

-- 7. Allow SUSPENDED status in service_accounts alongside ACTIVE and REVOKED
ALTER TABLE public.service_accounts
    DROP CONSTRAINT IF EXISTS ck_service_accounts_status;

ALTER TABLE public.service_accounts
    ADD CONSTRAINT ck_service_accounts_status CHECK (
        status IN ('ACTIVE', 'SUSPENDED', 'REVOKED')
    );

-- 8. Restore project ownership integrity constraints and deferred triggers omitted from V1 consolidation
CREATE UNIQUE INDEX IF NOT EXISTS uq_project_single_owner
    ON public.project_memberships (project_id)
    WHERE role = 'OWNER';

INSERT INTO public.project_memberships (id, project_id, user_id, role, created_at, updated_at)
SELECT gen_random_uuid(), p.id, p.owner_id, 'OWNER', clock_timestamp(), clock_timestamp()
FROM public.projects p
WHERE NOT EXISTS (
    SELECT 1 FROM public.project_memberships pm
    WHERE pm.project_id = p.id AND pm.user_id = p.owner_id
)
ON CONFLICT (project_id, user_id) DO UPDATE SET role = 'OWNER';

ALTER TABLE public.projects
    DROP CONSTRAINT IF EXISTS fk_projects_owner_membership;

ALTER TABLE public.projects
    ADD CONSTRAINT fk_projects_owner_membership
    FOREIGN KEY (id, owner_id)
    REFERENCES public.project_memberships (project_id, user_id)
    DEFERRABLE INITIALLY DEFERRED;

CREATE OR REPLACE FUNCTION public.fn_verify_project_owner_integrity()
RETURNS TRIGGER AS $$
DECLARE
    v_owner_id UUID;
    v_membership_role VARCHAR(32);
    v_user_status VARCHAR(32);
BEGIN
    SELECT owner_id INTO v_owner_id
    FROM public.projects
    WHERE id = NEW.id;

    -- Allow insert+delete within the same transaction before commit
    IF NOT FOUND THEN
        RETURN NULL;
    END IF;

    SELECT role INTO v_membership_role
    FROM public.project_memberships
    WHERE project_id = NEW.id AND user_id = v_owner_id;

    -- If no membership row exists, defer to fk_projects_owner_membership (SQLSTATE 23503)
    IF NOT FOUND THEN
        RETURN NULL;
    END IF;

    IF v_membership_role <> 'OWNER' THEN
        RAISE EXCEPTION 'Ownership invariant violation: project % owner % holds role % instead of OWNER',
            NEW.id, v_owner_id, v_membership_role
            USING ERRCODE = 'P0001';
    END IF;

    SELECT status INTO v_user_status
    FROM public.users
    WHERE id = v_owner_id;

    IF NOT FOUND OR v_user_status <> 'ACTIVE' THEN
        RAISE EXCEPTION 'Ownership invariant violation: project % owner % must be ACTIVE (status=%)',
            NEW.id, v_owner_id, COALESCE(v_user_status, 'MISSING')
            USING ERRCODE = 'P0001';
    END IF;

    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_verify_project_owner_integrity ON public.projects;
CREATE CONSTRAINT TRIGGER trg_verify_project_owner_integrity
    AFTER INSERT OR UPDATE OF id, owner_id ON public.projects
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    EXECUTE FUNCTION public.fn_verify_project_owner_integrity();

CREATE OR REPLACE FUNCTION public.fn_verify_membership_owner_integrity()
RETURNS TRIGGER AS $$
DECLARE
    v_project_id VARCHAR(64);
    v_owner_id UUID;
    v_role VARCHAR(32);
BEGIN
    v_project_id := COALESCE(NEW.project_id, OLD.project_id);

    SELECT owner_id INTO v_owner_id
    FROM public.projects
    WHERE id = v_project_id;

    -- Project deleted in the same transaction
    IF NOT FOUND THEN
        RETURN NULL;
    END IF;

    SELECT role INTO v_role
    FROM public.project_memberships
    WHERE project_id = v_project_id AND user_id = v_owner_id;

    IF NOT FOUND OR v_role <> 'OWNER' THEN
        RAISE EXCEPTION 'Ownership invariant violation: project % owner % must retain OWNER membership',
            v_project_id, v_owner_id
            USING ERRCODE = 'P0001';
    END IF;

    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_verify_membership_owner_integrity ON public.project_memberships;
CREATE CONSTRAINT TRIGGER trg_verify_membership_owner_integrity
    AFTER INSERT OR UPDATE OF role, user_id, project_id OR DELETE ON public.project_memberships
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    EXECUTE FUNCTION public.fn_verify_membership_owner_integrity();

CREATE OR REPLACE FUNCTION public.fn_verify_user_owner_status_integrity()
RETURNS TRIGGER AS $$
DECLARE
    v_status VARCHAR(32);
    v_owned_project_id VARCHAR(64);
BEGIN
    SELECT status INTO v_status
    FROM public.users
    WHERE id = NEW.id;

    IF NOT FOUND OR v_status = 'ACTIVE' THEN
        RETURN NULL;
    END IF;

    SELECT id INTO v_owned_project_id
    FROM public.projects
    WHERE owner_id = NEW.id
    LIMIT 1;

    IF FOUND THEN
        RAISE EXCEPTION 'User lifecycle invariant violation: user % with status % still owns project %',
            NEW.id, v_status, v_owned_project_id
            USING ERRCODE = 'P0001';
    END IF;

    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_verify_user_owner_status_integrity ON public.users;
CREATE CONSTRAINT TRIGGER trg_verify_user_owner_status_integrity
    AFTER UPDATE OF status ON public.users
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    EXECUTE FUNCTION public.fn_verify_user_owner_status_integrity();

