package com.openautomate.service.execution.flow;

import com.openautomate.model.ActionType;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.ConditionalBranch;
import com.openautomate.model.flow.ConditionalNode;
import com.openautomate.model.flow.TestNode;
import com.openautomate.model.flow.WaitNode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ExecutionTimeoutCalculatorTest {

    @Test
    void usesDefaultFloorWhenNoGlobalTimeoutConfigured() {
        ActionNode click = new ActionNode("a1", "Click", ActionType.CLICK, "obj-1", Map.of());
        long result = ExecutionTimeoutCalculator.computeOverallTestCaseTimeoutMs(null, 15000, List.of(click));
        assertEquals(300_000L, result);
    }

    @Test
    void usesConfiguredGlobalTimeoutWhenLargerThanWaitNodes() {
        WaitNode waitNode = new WaitNode();
        waitNode.setId("w1");
        waitNode.setTimeoutMs(120_000);
        waitNode.setPollIntervalMs(250);
        long result = ExecutionTimeoutCalculator.computeOverallTestCaseTimeoutMs(900_000, 15000, List.of(waitNode));
        assertEquals(900_000L, result);
    }

    @Test
    void waitNodeTimeoutOverridesSmallerGlobalTimeout() {
        WaitNode waitNode = new WaitNode();
        waitNode.setId("w1");
        waitNode.setTimeoutMs(1_200_000);
        waitNode.setPollIntervalMs(250);
        long result = ExecutionTimeoutCalculator.computeOverallTestCaseTimeoutMs(300_000, 15000, List.of(waitNode));
        assertEquals(1_200_000L, result);
    }

    @Test
    void waitActionTimeoutOverridesGlobalTimeoutEvenInsideBranch() {
        ActionNode waitVisible = new ActionNode(
                "w2", "Wait Visible", ActionType.WAIT_FOR_ELEMENT_VISIBLE, "btn-1", Map.of("timeoutMs", 1_500_000));
        ConditionalBranch branch = new ConditionalBranch();
        branch.setNodes(List.of(waitVisible));
        ConditionalNode cond = new ConditionalNode();
        cond.setId("c1");
        cond.setBranches(List.of(branch));

        long result = ExecutionTimeoutCalculator.computeOverallTestCaseTimeoutMs(600_000, 15000, List.<TestNode>of(cond));
        assertEquals(1_500_000L, result);
    }
}
