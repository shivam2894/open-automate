package com.openautomate.service.execution.wait;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Coordinates execution of WaitConditions against the browser session,
 * enforcing structured diagnostics, monotonic deadlines, and cooperative cancellation.
 */
@Component
public class WaitConditionEvaluator {

    private static final Logger log = LoggerFactory.getLogger(WaitConditionEvaluator.class);

    public WaitResult evaluate(WaitCondition condition, WaitExecutionContext context) {
        if (condition == null) {
            throw new IllegalArgumentException("WaitCondition cannot be null");
        }
        if (context == null) {
            throw new IllegalArgumentException("WaitExecutionContext cannot be null");
        }

        context.checkCancelled();
        log.debug("Evaluating condition: {} (deadlineMs={})", condition.getDescription(), context.getRemainingTimeoutMs());

        WaitResult result = condition.evaluate(context);
        log.debug("Condition satisfied in {}ms: {}", result.getElapsedDurationMs(), result.getDiagnostic());
        return result;
    }
}
