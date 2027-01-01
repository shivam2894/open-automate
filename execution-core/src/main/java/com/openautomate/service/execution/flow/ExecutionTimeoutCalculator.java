package com.openautomate.service.execution.flow;

import com.openautomate.model.ActionType;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.ConditionalBranch;
import com.openautomate.model.flow.ConditionalNode;
import com.openautomate.model.flow.LoopNode;
import com.openautomate.model.flow.TestNode;
import com.openautomate.model.flow.WaitNode;

import java.util.List;
import java.util.Map;

/**
 * Computes the overall test-case execution deadline across LOCAL_ENGINE,
 * DISTRIBUTED_GRID, and PERSONAL_AGENT runners.
 *
 * If a WaitNode or WAIT_FOR_ELEMENT_* ActionNode specifies a timeoutMs larger
 * than the configured global execution timeout, that wait timeout overrides the
 * global limit so long-running waits are not cut short prematurely.
 */
public final class ExecutionTimeoutCalculator {

    public static final long DEFAULT_MIN_GLOBAL_TIMEOUT_MS = 300_000L;
    public static final long MAX_GLOBAL_TIMEOUT_MS = 7_200_000L;

    private ExecutionTimeoutCalculator() {
    }

    public static long computeOverallTestCaseTimeoutMs(
            Integer configuredGlobalTimeoutMs,
            int stepTimeoutMs,
            List<TestNode> nodes) {
        int nodeCount = nodes != null ? nodes.size() : 0;
        long baseTimeoutMs;
        if (configuredGlobalTimeoutMs != null && configuredGlobalTimeoutMs > 0) {
            baseTimeoutMs = Math.min(Math.max(configuredGlobalTimeoutMs.longValue(), 1_000L), MAX_GLOBAL_TIMEOUT_MS);
        } else {
            baseTimeoutMs = Math.min(
                    Math.max((long) Math.max(stepTimeoutMs, 1000) * Math.max(nodeCount, 10), DEFAULT_MIN_GLOBAL_TIMEOUT_MS),
                    3_600_000L);
        }

        long maxWaitTimeoutMs = findMaxWaitTimeoutMs(nodes);
        return maxWaitTimeoutMs > baseTimeoutMs ? maxWaitTimeoutMs : baseTimeoutMs;
    }

    public static long findMaxWaitTimeoutMs(List<TestNode> nodes) {
        if (nodes == null || nodes.isEmpty()) {
            return 0L;
        }
        long max = 0L;
        for (TestNode node : nodes) {
            if (node == null || node.isDisabled()) {
                continue;
            }
            if (node instanceof WaitNode waitNode) {
                if (waitNode.getTimeoutMs() != null && waitNode.getTimeoutMs() > max) {
                    max = waitNode.getTimeoutMs();
                }
            } else if (node instanceof ActionNode actionNode) {
                if (isWaitAction(actionNode.getAction())) {
                    long actionTimeout = extractTimeoutMs(actionNode.getParameters());
                    if (actionTimeout > max) {
                        max = actionTimeout;
                    }
                }
            } else if (node instanceof ConditionalNode cond) {
                if (cond.getBranches() != null) {
                    for (ConditionalBranch b : cond.getBranches()) {
                        if (b != null) {
                            max = Math.max(max, findMaxWaitTimeoutMs(b.getNodes()));
                        }
                    }
                }
                max = Math.max(max, findMaxWaitTimeoutMs(cond.getElseNodes()));
            } else if (node instanceof LoopNode loop) {
                max = Math.max(max, findMaxWaitTimeoutMs(loop.getBodyNodes()));
            }
        }
        return max;
    }

    private static boolean isWaitAction(ActionType action) {
        if (action == null) {
            return false;
        }
        return switch (action) {
            case WAIT_FOR_ELEMENT_VISIBLE,
                 WAIT_FOR_ELEMENT_HIDDEN,
                 WAIT_FOR_ELEMENT_PRESENT,
                 WAIT_FOR_ELEMENT_ABSENT,
                 WAIT_FOR_ELEMENT_ENABLED,
                 WAIT_FOR_ELEMENT_DISABLED,
                 WAIT_FOR_ELEMENT_STABLE,
                 WAIT_FOR_TEXT,
                 WAIT_FOR_ATTRIBUTE,
                 WAIT_FOR_URL,
                 WAIT_FOR_PAGE_READINESS,
                 WAIT_FOR_FUNCTION,
                 WAIT_FOR_NETWORK_RESPONSE -> true;
            default -> false;
        };
    }

    private static long extractTimeoutMs(Map<String, Object> params) {
        if (params == null) {
            return 0L;
        }
        Object raw = params.get("timeoutMs");
        if (raw == null) {
            return 0L;
        }
        try {
            long val = Long.parseLong(String.valueOf(raw).trim());
            return val > 0 ? val : 0L;
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }
}
