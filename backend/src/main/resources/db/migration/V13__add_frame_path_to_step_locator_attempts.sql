-- Phase 5: Frames and Iframes
-- Add frame tracking metadata (frame_level and frame_path) to step_locator_attempts table

ALTER TABLE step_locator_attempts
    ADD COLUMN frame_level INT NOT NULL DEFAULT 0,
    ADD COLUMN frame_path TEXT;

CREATE INDEX idx_locator_attempts_frame_path
    ON step_locator_attempts (step_result_id, frame_level);
