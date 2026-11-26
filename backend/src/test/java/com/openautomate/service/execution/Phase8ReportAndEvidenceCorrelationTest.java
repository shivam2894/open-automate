package com.openautomate.service.execution;

import com.openautomate.dto.browser.ConsoleMessageDto;
import com.openautomate.model.ActionType;
import com.openautomate.model.flow.NodeType;
import com.openautomate.model.execution.*;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class Phase8ReportAndEvidenceCorrelationTest {

    private final ExecutionReportExporter exporter = new ExecutionReportExporter();

    @Test
    void htmlReportRendersHierarchicalTreeFiltersAndInvocationCorrelatedEvidence() {
        ExecutionResult result = new ExecutionResult();
        result.setExecutionId("exec-p8-1");
        result.setProjectId("proj-p8");
        result.setTestCaseId("tc-p8");
        result.setTestCaseName("Phase 8 Hierarchical Report");
        result.setStatus(ExecutionStatus.FAILED);
        result.setStartTime(Instant.parse("2026-11-26T05:00:00Z"));
        result.setEndTime(Instant.parse("2026-11-26T05:00:05Z"));
        result.setDurationMs(5000);
        result.setTraceMode(TraceRecordingMode.ON_FAILURE);

        TraceArtifact trace = new TraceArtifact();
        trace.setStatus(TraceCaptureStatus.RECORDED);
        trace.setFilename("trace.zip");
        trace.setFileSizeBytes(4096);
        result.setTraceArtifact(trace);

        VideoArtifact video = new VideoArtifact();
        video.setFilename("session-1.webm");
        result.setVideoArtifacts(List.of(video));

        StepExecutionResult loopNode = new StepExecutionResult();
        loopNode.setInvocationId("inv-loop");
        loopNode.setNodeType(NodeType.LOOP);
        loopNode.setExecutionSeq(1);
        loopNode.setStepIndex(1);
        loopNode.setStepName("Retryable Loop");
        loopNode.setStatus(StepExecutionStatus.FAILED);
        loopNode.setExecutionPath("nodes[0]");

        StepExecutionResult iter1 = new StepExecutionResult();
        iter1.setInvocationId("inv-iter-1");
        iter1.setParentInvocationId("inv-loop");
        iter1.setNodeType(NodeType.ACTION);
        iter1.setAction(ActionType.CLICK);
        iter1.setExecutionSeq(2);
        iter1.setStepIndex(2);
        iter1.setLoopIteration(1);
        iter1.setStepName("Click Submit Iter 1");
        iter1.setStatus(StepExecutionStatus.PASSED);
        iter1.setExecutionPath("nodes[0].bodyNodes[0]#iter1");

        StepExecutionResult iter2Fail = new StepExecutionResult();
        iter2Fail.setInvocationId("inv-iter-2");
        iter2Fail.setParentInvocationId("inv-loop");
        iter2Fail.setNodeType(NodeType.ACTION);
        iter2Fail.setAction(ActionType.CLICK);
        iter2Fail.setExecutionSeq(3);
        iter2Fail.setStepIndex(2); // intentionally same authored stepIndex as iter1
        iter2Fail.setLoopIteration(2);
        iter2Fail.setAttemptNumber(2);
        iter2Fail.setStepName("Click Submit Iter 2");
        iter2Fail.setStatus(StepExecutionStatus.FAILED);
        iter2Fail.setErrorMessage("Button disabled with token='secret123'");
        iter2Fail.setExecutionPath("nodes[0].bodyNodes[0]#iter2");

        StepExecutionResult skippedBranch = new StepExecutionResult();
        skippedBranch.setInvocationId("inv-bnt");
        skippedBranch.setNodeType(NodeType.ACTION);
        skippedBranch.setAction(ActionType.CLICK);
        skippedBranch.setExecutionSeq(4);
        skippedBranch.setStepIndex(3);
        skippedBranch.setBranchKey("else");
        skippedBranch.setSkipReason("BRANCH_NOT_TAKEN");
        skippedBranch.setStepName("Else Branch Step");
        skippedBranch.setStatus(StepExecutionStatus.SKIPPED);

        result.setStepResults(List.of(loopNode, iter1, iter2Fail, skippedBranch));

        ScreenshotArtifact iter2Shot = new ScreenshotArtifact();
        iter2Shot.setId("shot-2");
        iter2Shot.setInvocationId("inv-iter-2");
        iter2Shot.setStepIndex(2);
        iter2Shot.setPhase(ScreenshotPhase.FAILURE);
        iter2Shot.setFilename("iter2-failure.png");
        result.setScreenshots(List.of(iter2Shot));

        ConsoleMessageDto errLog = new ConsoleMessageDto();
        errLog.setInvocationId("inv-iter-2");
        errLog.setStepIndex(2);
        errLog.setLevel("ERROR");
        errLog.setText("Uncaught TypeError on iter 2");

        String html = exporter.exportExecutionToHtml(result, List.of(errLog));
        assertThat(html).contains("filter-hide-bnt");
        assertThat(html).contains("filter-failure-only");
        assertThat(html).contains("data-invocation-id=\"inv-iter-2\"");
        assertThat(html).contains("iter#2");
        assertThat(html).contains("attempt#2");
        assertThat(html).contains("BRANCH_NOT_TAKEN");
        assertThat(html).contains("iter2-failure.png");
        assertThat(html).contains("1 console error(s)");
        assertThat(html).contains("trace.zip");
        assertThat(html).contains("session-1.webm");
        assertThat(html).doesNotContain("secret123");

        String json = exporter.exportExecutionToJson(result);
        assertThat(json).contains("\"invocationId\" : \"inv-iter-2\"");
        assertThat(json).doesNotContain("secret123");
    }
}
