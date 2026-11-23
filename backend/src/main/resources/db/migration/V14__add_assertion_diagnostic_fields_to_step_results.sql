-- Phase 7: Assertions and Verification Framework
-- Add structured assertion diagnostic fields to step_execution_results table

ALTER TABLE step_execution_results
    ADD COLUMN error_category VARCHAR(64),
    ADD COLUMN diagnostic_code VARCHAR(64),
    ADD COLUMN expected_value VARCHAR(4000),
    ADD COLUMN actual_value VARCHAR(4000),
    ADD COLUMN comparison_mode VARCHAR(32);

CREATE INDEX idx_step_results_diagnostic_code
    ON step_execution_results (diagnostic_code)
    WHERE diagnostic_code IS NOT NULL;
