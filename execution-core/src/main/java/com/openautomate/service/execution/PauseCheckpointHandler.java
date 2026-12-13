package com.openautomate.service.execution;

/**
 * Callback interface invoked by {@link StepExecutor} when executing {@code PAUSE_FOR_USER}.
 * Allows Grid workers (or interactive runners) to transition the execution to {@code WAITING_FOR_USER},
 * wait for user resume/file upload or cancellation/timeout, and return the staged file reference.
 */
@FunctionalInterface
public interface PauseCheckpointHandler {

    PauseResumeResult awaitUserResume(int stepIndex, String instruction, String outputVariable, int timeoutSeconds);

    record PauseResumeResult(boolean resumed, boolean cancelled, String stagedRelativePath, String errorMessage) {
        public static PauseResumeResult resumedWithFile(String stagedRelativePath) {
            return new PauseResumeResult(true, false, stagedRelativePath, null);
        }

        public static PauseResumeResult cancelledResult(String reason) {
            return new PauseResumeResult(false, true, null, reason);
        }

        public static PauseResumeResult failed(String reason) {
            return new PauseResumeResult(false, false, null, reason);
        }
    }
}
