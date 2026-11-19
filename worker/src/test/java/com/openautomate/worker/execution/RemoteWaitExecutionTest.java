package com.openautomate.worker.execution;

import com.openautomate.dto.grid.*;
import com.openautomate.model.ActionType;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.execution.StepFailureDetails;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.StepExecutor;
import com.openautomate.worker.WorkerLifecycleManager.ActiveAssignmentContext;
import com.openautomate.worker.config.WorkerProperties;
import com.openautomate.worker.net.WorkerControlPlaneClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RemoteWaitExecutionTest {

    @Mock
    private WorkerControlPlaneClient client;

    @Mock
    private StepExecutor stepExecutor;

    private WorkerProperties properties;
    private VariableInterpolator interpolator;
    private RemoteExecutionRunner runner;

    @BeforeEach
    void setUp() {
        properties = new WorkerProperties();
        properties.setMaxConcurrency(2);
        properties.getArtifacts().setConsoleLogsEnabled(false);
        properties.getArtifacts().setTraceEnabled(false);
        properties.getArtifacts().setScreenshotsEnabled(false);

        interpolator = new VariableInterpolator();
        runner = new RemoteExecutionRunner(client, properties, stepExecutor, interpolator);
        runner.setStartBackoffMs(0L);

        when(client.confirmStart(anyString(), any())).thenReturn(
                new com.openautomate.worker.net.dto.AssignmentStartResponse(
                        true, "corr-start-test", "exec-wait-1", "assign-wait-1", Instant.now(), "Confirmed"
                )
        );
    }

    @AfterEach
    void tearDown() {
        runner.shutdown();
    }

    private ExecutionAssignmentPackage createAssignmentPackage(List<ExecutionAssignmentPackage.TestStepPayloadDto> steps) {
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setAssignmentId("assign-wait-1");
        pkg.setExecutionId("exec-wait-1");
        pkg.setClaimGeneration(1L);

        ExecutionAssignmentPackage.ExecutionConfigurationDto config = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        config.setBrowserEngine("CHROMIUM");
        config.setHeadless(true);
        config.setTimeoutMs(15000);
        pkg.setExecutionConfiguration(config);

        ExecutionAssignmentPackage.TestCasePayloadDto tc = new ExecutionAssignmentPackage.TestCasePayloadDto();
        tc.setId("tc-wait-1");
        tc.setName("Wait Synchronization Test Case");
        tc.setSteps(steps);
        pkg.setTestCase(tc);

        // Referenced test object
        ExecutionAssignmentPackage.TestObjectPayloadDto obj = new ExecutionAssignmentPackage.TestObjectPayloadDto();
        obj.setId("obj-submit-btn");
        obj.setName("Submit Button");
        obj.setSchemaVersion("2.0");
        obj.setTargetScope("ROOT_DOCUMENT");
        ExecutionAssignmentPackage.LocatorPayloadDto loc = new ExecutionAssignmentPackage.LocatorPayloadDto();
        loc.setStrategy("CSS");
        loc.setValue("#submit-btn");
        loc.setPriority(1);
        loc.setEnabled(true);
        obj.setLocators(List.of(loc));
        pkg.setTestObjects(Map.of("obj-submit-btn", obj));

        return pkg;
    }

    @Test
    @DisplayName("DIST-01: Remote worker dispatches WAIT_FOR_ELEMENT_VISIBLE and streams progress telemetry")
    void testDistributedWaitStep_remoteWorkerExecution() throws Exception {
        ExecutionAssignmentPackage.TestStepPayloadDto waitStepDto = new ExecutionAssignmentPackage.TestStepPayloadDto();
        waitStepDto.setId("step-wait-1");
        waitStepDto.setName("Wait For Button");
        waitStepDto.setAction("WAIT_FOR_ELEMENT_VISIBLE");
        waitStepDto.setTargetObjectId("obj-submit-btn");
        waitStepDto.setParameters(Map.of("timeoutMs", 5000));

        ExecutionAssignmentPackage pkg = createAssignmentPackage(List.of(waitStepDto));
        ActiveAssignmentContext context = new ActiveAssignmentContext(
                "assign-wait-1", "exec-wait-1", "inc-1", 1L, pkg, Instant.now().plusSeconds(60)
        );

        when(stepExecutor.executeStep(any(), any(), any(), eq(1), anyInt(), any(), any()))
                .thenAnswer(inv -> {
                    StepExecutionResult result = new StepExecutionResult("step-wait-1", 1, "Wait For Button", ActionType.WAIT_FOR_ELEMENT_VISIBLE);
                    result.setStatus(StepExecutionStatus.PASSED);
                    result.setDurationMs(450);
                    result.setDiagnostic("Element #submit-btn became visible after 450ms");
                    return result;
                });

        CountDownLatch latch = new CountDownLatch(1);
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, context, latch::countDown);
        future.get(10, TimeUnit.SECONDS);

        assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();

        // Verify progress telemetry was reported for the wait step
        ArgumentCaptor<AssignmentProgressRequestDto> progressCaptor = ArgumentCaptor.forClass(AssignmentProgressRequestDto.class);
        verify(client, atLeastOnce()).reportAssignmentProgress(eq("assign-wait-1"), progressCaptor.capture());

        AssignmentProgressRequestDto sentProgress = progressCaptor.getValue();
        assertThat(sentProgress.getStepIndex()).isEqualTo(1);
        assertThat(sentProgress.getAction()).isEqualTo(ActionType.WAIT_FOR_ELEMENT_VISIBLE.name());
        assertThat(sentProgress.getStatus()).isEqualTo(StepExecutionStatus.PASSED.name());
        assertThat(sentProgress.getDurationMs()).isEqualTo(450);

        // Verify completion payload
        ArgumentCaptor<AssignmentCompleteRequestDto> completeCaptor = ArgumentCaptor.forClass(AssignmentCompleteRequestDto.class);
        verify(client).completeAssignment(eq("assign-wait-1"), completeCaptor.capture());

        AssignmentCompleteRequestDto completeReq = completeCaptor.getValue();
        assertThat(completeReq.getStatus()).isEqualTo("PASSED");
        assertThat(completeReq.getFailedStepIndex()).isNull();
    }

    @Test
    @DisplayName("DIST-02: Remote worker handles cooperative cancellation during in-flight wait step")
    void testDistributedWait_cancellationDuringWait() throws Exception {
        ExecutionAssignmentPackage.TestStepPayloadDto waitStepDto = new ExecutionAssignmentPackage.TestStepPayloadDto();
        waitStepDto.setId("step-wait-cancel");
        waitStepDto.setName("Wait For Long Condition");
        waitStepDto.setAction("WAIT_FOR_ELEMENT_VISIBLE");
        waitStepDto.setTargetObjectId("obj-submit-btn");
        waitStepDto.setParameters(Map.of("timeoutMs", 15000));

        ExecutionAssignmentPackage pkg = createAssignmentPackage(List.of(waitStepDto));
        ActiveAssignmentContext context = new ActiveAssignmentContext(
                "assign-wait-1", "exec-wait-1", "inc-1", 1L, pkg, Instant.now().plusSeconds(60)
        );

        when(stepExecutor.executeStep(any(), any(), any(), eq(1), anyInt(), any(), any()))
                .thenAnswer(inv -> {
                    // Simulate cancellation request arriving while wait is in flight
                    context.requestCancellation();
                    StepExecutionResult result = new StepExecutionResult("step-wait-cancel", 1, "Wait For Long Condition", ActionType.WAIT_FOR_ELEMENT_VISIBLE);
                    result.setStatus(StepExecutionStatus.FAILED);
                    result.setDurationMs(120);

                    StepFailureDetails failure = new StepFailureDetails();
                    failure.setErrorCategory("WAIT_EXECUTION_CANCELLED");
                    failure.setMessage("Wait step cancelled by cooperative token");
                    result.setFailureDetails(failure);
                    return result;
                });

        CountDownLatch latch = new CountDownLatch(1);
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, context, latch::countDown);
        future.get(10, TimeUnit.SECONDS);

        assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();

        ArgumentCaptor<AssignmentCompleteRequestDto> completeCaptor = ArgumentCaptor.forClass(AssignmentCompleteRequestDto.class);
        verify(client).completeAssignment(eq("assign-wait-1"), completeCaptor.capture());

        AssignmentCompleteRequestDto completeReq = completeCaptor.getValue();
        assertThat(completeReq.getStatus()).isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("DIST-03: Remote worker records wait timeout failure details deterministically")
    void testDistributedWait_timeoutExceededReportsFailure() throws Exception {
        ExecutionAssignmentPackage.TestStepPayloadDto waitStepDto = new ExecutionAssignmentPackage.TestStepPayloadDto();
        waitStepDto.setId("step-wait-timeout");
        waitStepDto.setName("Wait For Missing Element");
        waitStepDto.setAction("WAIT_FOR_ELEMENT_VISIBLE");
        waitStepDto.setTargetObjectId("obj-submit-btn");
        waitStepDto.setParameters(Map.of("timeoutMs", 5000));

        ExecutionAssignmentPackage pkg = createAssignmentPackage(List.of(waitStepDto));
        ActiveAssignmentContext context = new ActiveAssignmentContext(
                "assign-wait-1", "exec-wait-1", "inc-1", 1L, pkg, Instant.now().plusSeconds(60)
        );

        when(stepExecutor.executeStep(any(), any(), any(), eq(1), anyInt(), any(), any()))
                .thenAnswer(inv -> {
                    StepExecutionResult result = new StepExecutionResult("step-wait-timeout", 1, "Wait For Missing Element", ActionType.WAIT_FOR_ELEMENT_VISIBLE);
                    result.setStatus(StepExecutionStatus.FAILED);
                    result.setDurationMs(5020);

                    StepFailureDetails failure = new StepFailureDetails();
                    failure.setErrorCategory("WAIT_TIMEOUT");
                    failure.setMessage("Timed out after 5000ms waiting for element visibility");
                    result.setFailureDetails(failure);
                    return result;
                });

        CountDownLatch latch = new CountDownLatch(1);
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, context, latch::countDown);
        future.get(10, TimeUnit.SECONDS);

        assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();

        ArgumentCaptor<AssignmentCompleteRequestDto> completeCaptor = ArgumentCaptor.forClass(AssignmentCompleteRequestDto.class);
        verify(client).completeAssignment(eq("assign-wait-1"), completeCaptor.capture());

        AssignmentCompleteRequestDto completeReq = completeCaptor.getValue();
        assertThat(completeReq.getStatus()).isEqualTo("FAILED");
        assertThat(completeReq.getFailedStepIndex()).isEqualTo(1);
    }
}
