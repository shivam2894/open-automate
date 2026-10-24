-- ============================================================================
-- OpenAutomate Stage 9D: Data-Driven Test Execution
-- File: V6__stage_9d_data_driven_execution.sql
-- ============================================================================

-- 1. Executions Table Enhancements (Iterations, Dataset Checksums, Summaries)
ALTER TABLE executions 
    ADD COLUMN IF NOT EXISTS data_iteration_index INT NULL,
    ADD COLUMN IF NOT EXISTS total_iterations INT NULL,
    ADD COLUMN IF NOT EXISTS iteration_data_summary TEXT NULL,
    ADD COLUMN IF NOT EXISTS dataset_path VARCHAR(1024) NULL,
    ADD COLUMN IF NOT EXISTS dataset_sha256 VARCHAR(64) NULL;

CREATE INDEX IF NOT EXISTS idx_executions_data_iteration 
    ON executions (project_id, test_case_id, data_iteration_index);

-- 2. Step Execution Results Table Enhancements (Iteration Isolation)
ALTER TABLE step_execution_results 
    ADD COLUMN IF NOT EXISTS data_iteration_index INT NOT NULL DEFAULT 1;

CREATE INDEX IF NOT EXISTS idx_step_results_iteration 
    ON step_execution_results (execution_id, data_iteration_index, step_index ASC);

-- 3. Suite Executions Table Enhancements (Dataset Tracking)
ALTER TABLE suite_executions 
    ADD COLUMN IF NOT EXISTS dataset_path VARCHAR(1024) NULL,
    ADD COLUMN IF NOT EXISTS dataset_sha256 VARCHAR(64) NULL;

-- 4. Suite Test Case Executions Table Enhancements (Iteration Summaries)
ALTER TABLE suite_test_case_executions 
    ADD COLUMN IF NOT EXISTS iteration_index INT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS total_iterations INT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS iteration_data_summary TEXT NULL;

CREATE INDEX IF NOT EXISTS idx_suite_tc_exec_iteration 
    ON suite_test_case_executions (suite_execution_id, run_order, iteration_index);
