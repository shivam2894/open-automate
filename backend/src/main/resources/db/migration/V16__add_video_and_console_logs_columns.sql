-- ==============================================================================
-- OpenAutomate Flyway Migration V16
-- Scope: Add record_video and capture_console_logs columns to executions and
--        suite_executions tables for execution diagnostic configuration persistence
-- ==============================================================================

-- 1. Add record_video and capture_console_logs columns to executions table
ALTER TABLE public.executions
    ADD COLUMN IF NOT EXISTS record_video BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE public.executions
    ADD COLUMN IF NOT EXISTS capture_console_logs BOOLEAN NOT NULL DEFAULT FALSE;

-- 2. Add record_video and capture_console_logs columns to suite_executions table
ALTER TABLE public.suite_executions
    ADD COLUMN IF NOT EXISTS record_video BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE public.suite_executions
    ADD COLUMN IF NOT EXISTS capture_console_logs BOOLEAN NOT NULL DEFAULT FALSE;
