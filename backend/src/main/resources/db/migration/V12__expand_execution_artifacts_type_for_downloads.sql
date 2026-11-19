-- OpenAutomate Phase 4: Expand execution_artifacts check constraint to permit 'DOWNLOAD'
ALTER TABLE public.execution_artifacts
    DROP CONSTRAINT IF EXISTS ck_execution_artifacts_type;

ALTER TABLE public.execution_artifacts
    ADD CONSTRAINT ck_execution_artifacts_type CHECK (
        artifact_type IN (
            'SCREENSHOT', 'STEP_FAILURE', 'STEP_SCREENSHOT', 'STEP_BEFORE', 'STEP_AFTER',
            'FULL_PAGE', 'TRACE', 'VIDEO', 'LOG', 'CONSOLE_LOG', 'REPORT_JSON', 'REPORT_HTML', 'OTHER',
            'DOWNLOAD'
        )
    );
