package com.openautomate.service;

import com.openautomate.model.ActionType;
import com.openautomate.model.TestCase;
import com.openautomate.model.TestCaseValidationResult;
import com.openautomate.model.flow.*;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class Phase5ValidationTest {

    private final TestCaseValidationService validationService = new TestCaseValidationService();

    @Test
    void validatesWaitRetryAndTryCatchNodesAndRejectsInvalidBounds() {
        ConditionClause c = new ConditionClause();
        c.setConditionType(ConditionType.ELEMENT_VISIBLE);
        c.setObjectId("obj-btn");
        ConditionGroup g = new ConditionGroup();
        g.setClauses(List.of(c));

        WaitNode validWait = new WaitNode();
        validWait.setId("wait-ok");
        validWait.setCondition(g);
        validWait.setTimeoutMs(5000);
        validWait.setPollIntervalMs(200);

        RetryNode validRetry = new RetryNode();
        validRetry.setId("retry-ok");
        RetryPolicy rp = new RetryPolicy();
        rp.setMaxAttempts(3);
        rp.setBackoffMs(250L);
        validRetry.setPolicy(rp);
        validRetry.setNodes(List.of(new ActionNode("a1", "Click", ActionType.CLICK, "obj-btn", Map.of())));

        TryCatchNode validTcNode = new TryCatchNode();
        validTcNode.setId("tc-ok");
        validTcNode.setErrorVariableName("_err");
        validTcNode.setTryNodes(List.of(new ActionNode("a2", "Try Click", ActionType.CLICK, "obj-btn", Map.of())));
        validTcNode.setCatchNodes(List.of(new ActionNode("a3", "Catch Click", ActionType.CLICK, "obj-btn", Map.of())));
        validTcNode.setFinallyNodes(List.of(new ActionNode("a4", "Finally Click", ActionType.CLICK, "obj-btn", Map.of())));

        TestCase validTc = new TestCase();
        validTc.setSchemaVersion("2.0");
        validTc.setName("Valid Phase 5 Flow");
        validTc.setNodes(List.of(validWait, validRetry, validTcNode));

        TestCaseValidationResult okRes = validationService.validate(validTc, Set.of("obj-btn"));
        assertThat(okRes.isValid()).isTrue();

        // Invalid bounds
        WaitNode badWait = new WaitNode();
        badWait.setId("wait-bad");
        badWait.setTimeoutMs(-10);
        badWait.setPollIntervalMs(10);

        RetryNode badRetry = new RetryNode();
        badRetry.setId("retry-bad");
        RetryPolicy badPolicy = new RetryPolicy();
        badPolicy.setMaxAttempts(25);
        badPolicy.setBackoffMs(-5L);
        badRetry.setPolicy(badPolicy);

        TryCatchNode badTryCatch = new TryCatchNode();
        badTryCatch.setId("tc-bad");
        badTryCatch.setErrorVariableName("invalid-name!");

        TestCase badTc = new TestCase();
        badTc.setSchemaVersion("2.0");
        badTc.setName("Invalid Phase 5 Flow");
        badTc.setNodes(List.of(badWait, badRetry, badTryCatch));

        TestCaseValidationResult badRes = validationService.validate(badTc, Set.of("obj-btn"));
        assertThat(badRes.isValid()).isFalse();
        assertThat(badRes.getIssues()).anyMatch(i -> "wait-bad".equals(i.getAuthoredNodeId()) && "timeoutMs".equals(i.getField()));
        assertThat(badRes.getIssues()).anyMatch(i -> "wait-bad".equals(i.getAuthoredNodeId()) && "pollIntervalMs".equals(i.getField()));
        assertThat(badRes.getIssues()).anyMatch(i -> "wait-bad".equals(i.getAuthoredNodeId()) && "condition".equals(i.getField()));
        assertThat(badRes.getIssues()).anyMatch(i -> "retry-bad".equals(i.getAuthoredNodeId()) && "policy.maxAttempts".equals(i.getField()));
        assertThat(badRes.getIssues()).anyMatch(i -> "retry-bad".equals(i.getAuthoredNodeId()) && "policy.backoffMs".equals(i.getField()));
        assertThat(badRes.getIssues()).anyMatch(i -> "tc-bad".equals(i.getAuthoredNodeId()) && "tryNodes".equals(i.getField()));
        assertThat(badRes.getIssues()).anyMatch(i -> "tc-bad".equals(i.getAuthoredNodeId()) && "errorVariableName".equals(i.getField()));
    }
}
