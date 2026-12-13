-- Option B: Interactive Pause & Resume (WAITING_FOR_USER) for manual file edit & re-upload workflows

ALTER TABLE public.executions
    DROP CONSTRAINT IF EXISTS ck_executions_status;

ALTER TABLE public.executions
    ADD CONSTRAINT ck_executions_status CHECK (
        status IN (
            'QUEUED',
            'DISPATCHED',
            'RUNNING',
            'WAITING_FOR_USER',
            'PASSED',
            'FAILED',
            'ERROR',
            'CANCEL_PENDING',
            'CANCELLED',
            'SKIPPED'
        )
    );

ALTER TABLE public.execution_artifacts
    DROP CONSTRAINT IF EXISTS ck_execution_artifacts_type;

ALTER TABLE public.execution_artifacts
    ADD CONSTRAINT ck_execution_artifacts_type CHECK (
        artifact_type IN (
            'SCREENSHOT',
            'STEP_FAILURE',
            'STEP_SCREENSHOT',
            'STEP_BEFORE',
            'STEP_AFTER',
            'FULL_PAGE',
            'TRACE',
            'VIDEO',
            'LOG',
            'CONSOLE_LOG',
            'REPORT_JSON',
            'REPORT_HTML',
            'OTHER',
            'DOWNLOAD',
            'RESUME_UPLOAD'
        )
    );

ALTER TABLE public.executions
    ADD COLUMN IF NOT EXISTS pause_instruction TEXT,
    ADD COLUMN IF NOT EXISTS pause_variable_name VARCHAR(128),
    ADD COLUMN IF NOT EXISTS pause_expires_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS pause_step_index INTEGER,
    ADD COLUMN IF NOT EXISTS resume_artifact_id VARCHAR(64),
    ADD COLUMN IF NOT EXISTS resumed_at TIMESTAMPTZ;
