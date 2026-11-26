package com.openautomate.service.execution.flow;

import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;

import java.util.Set;

/**
 * Classifies fatal execution failures that must bypass bounded retries and CATCH recovery.
 */
public final class FatalFailureClassifier {

    private static final Set<String> FATAL_CODES = Set.of(
            "USER_CANCELLED",
            "EXECUTION_CANCELLED",
            "WORKER_FENCED",
            "LEASE_FENCED",
            "DEADLINE_EXCEEDED",
            "TEST_CASE_DEADLINE_EXCEEDED",
            "BROWSER_CRASHED",
            "TARGET_CRASHED"
    );

    private FatalFailureClassifier() {
    }

    public static boolean isFatal(StepExecutionResult result, FlowExecutionContext context) {
        if (context != null) {
            if (context.getGuard().isCancelled()
                    || context.getGuard().isFenced()
                    || context.isDeadlineExceeded()) {
                return true;
            }
        }
        if (result == null) {
            return false;
        }
        if (result.getStatus() == StepExecutionStatus.CANCELLED) {
            return true;
        }
        if (isFatalCode(result.getErrorCode()) || isFatalCode(result.getSkipReason())) {
            return true;
        }
        if (result.getFailureDetails() != null) {
            if (isFatalCode(result.getFailureDetails().getDiagnosticCode())
                    || isFatalCode(result.getFailureDetails().getErrorCategory())) {
                return true;
            }
        }
        return false;
    }

    public static boolean isFatalCode(String code) {
        return code != null && FATAL_CODES.contains(code.trim().toUpperCase());
    }
}
