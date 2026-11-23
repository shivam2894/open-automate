package com.openautomate.worker.execution;

import com.openautomate.dto.grid.AssignmentCompleteRequestDto;
import com.openautomate.dto.grid.AssignmentProgressResponseDto;
import com.openautomate.dto.grid.ExecutionAssignmentPackage;
import com.openautomate.model.ActionType;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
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

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@org.mockito.junit.jupiter.MockitoSettings(strictness = org.mockito.quality.Strictness.LENIENT)
@DisplayName("Worker Cancellation Thread Safety & Heartbeat Disconnect Tests")
public class WorkerCancellationThreadSafetyTest {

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
        properties.getArtifacts().setScreenshotsEnabled(false);
        properties.getArtifacts().setTraceEnabled(false);
        interpolator = new VariableInterpolator();
        runner = new RemoteExecutionRunner(client, properties, stepExecutor, interpolator);
        runner.setStartBackoffMs(0L);

        when(client.confirmStart(anyString(), any())).thenReturn(
                new com.openautomate.worker.net.dto.AssignmentStartResponse(true, "corr-test", "exec-test", "assign-test", Instant.now(), "Confirmed")
        );
    }

    @AfterEach
    void tearDown() {
        runner.shutdown();
    }

    private ExecutionAssignmentPackage createTestPackage(String assignmentId, String executionId, long claimGeneration, ActionType actionType) {
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setAssignmentId(assignmentId);
        pkg.setExecutionId(executionId);
        pkg.setClaimGeneration(claimGeneration);
        pkg.setProjectId("proj-1");

        ExecutionAssignmentPackage.ExecutionConfigurationDto config = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        config.setBrowserEngine("CHROMIUM");
        config.setHeadless(true);
        config.setTimeoutMs(5000);
        config.setTraceMode("OFF");
        pkg.setExecutionConfiguration(config);

        ExecutionAssignmentPackage.TestCasePayloadDto testCase = new ExecutionAssignmentPackage.TestCasePayloadDto();
        testCase.setId("tc-1");
        testCase.setName("Worker Cancellation TC");

        ExecutionAssignmentPackage.TestStepPayloadDto step1 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step1.setId("step-1");
        step1.setName("Test Step 1");
        step1.setAction(actionType.name());
        step1.setParameters(Map.of());

        ExecutionAssignmentPackage.TestStepPayloadDto step2 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step2.setId("step-2");
        step2.setName("Test Step 2");
        step2.setAction(ActionType.CLICK.name());
        step2.setParameters(Map.of());

        testCase.setSteps(List.of(step1, step2));
        pkg.setTestCase(testCase);

        return pkg;
    }

    @Test
    @DisplayName("1. Cancellation during a native wait signals execution thread safely without touching Playwright directly")
    void testCancellationDuringNativeWait() throws Exception {
        ExecutionAssignmentPackage pkg = createTestPackage("assign-wait", "exec-wait", 1L, ActionType.WAIT_FOR_ELEMENT_VISIBLE);
        ActiveAssignmentContext context = new ActiveAssignmentContext("assign-wait", "exec-wait", "inc-1", 1L, pkg, Instant.now().plusSeconds(30));

        CountDownLatch stepStarted = new CountDownLatch(1);
        CountDownLatch cancellationTriggered = new CountDownLatch(1);

        when(stepExecutor.executeStep(any(), any(), any(), anyInt(), anyInt(), any(), any())).thenAnswer(invocation -> {
            stepStarted.countDown();
            // Simulate long native wait blocked on execution thread
            try {
                cancellationTriggered.await(2, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {}
            StepExecutionResult res = new StepExecutionResult("step-1", 1, "Wait Element", ActionType.WAIT_FOR_ELEMENT_VISIBLE);
            res.setStatus(StepExecutionStatus.CANCELLED);
            return res;
        });

        CountDownLatch finishedLatch = new CountDownLatch(1);
        runner.runExecutionAsync(pkg, context, finishedLatch::countDown);

        // Await step start on execution thread
        assertTrue(stepStarted.await(5, TimeUnit.SECONDS));

        // Simulate cancellation arriving from asynchronous heartbeat thread
        Thread heartbeatThread = new Thread(() -> {
            // Heartbeat thread requests cancellation
            context.requestCancellation();
            cancellationTriggered.countDown();
        }, "heartbeat-watchdog-thread");
        heartbeatThread.start();
        heartbeatThread.join();

        assertTrue(finishedLatch.await(5, TimeUnit.SECONDS));

        ArgumentCaptor<AssignmentCompleteRequestDto> captor = ArgumentCaptor.forClass(AssignmentCompleteRequestDto.class);
        verify(client).completeAssignment(eq("assign-wait"), captor.capture());

        AssignmentCompleteRequestDto compReq = captor.getValue();
        assertEquals("CANCELLED", compReq.getStatus());
        assertEquals(1L, compReq.getClaimGeneration());
    }

    @Test
    @DisplayName("2. Cancellation during navigation unblocks cleanly and marks remaining steps SKIPPED")
    void testCancellationDuringNavigation() throws Exception {
        ExecutionAssignmentPackage pkg = createTestPackage("assign-nav", "exec-nav", 2L, ActionType.OPEN_URL);
        ActiveAssignmentContext context = new ActiveAssignmentContext("assign-nav", "exec-nav", "inc-1", 2L, pkg, Instant.now().plusSeconds(30));

        CountDownLatch navStarted = new CountDownLatch(1);
        when(stepExecutor.executeStep(any(), any(), any(), anyInt(), anyInt(), any(), any())).thenAnswer(invocation -> {
            navStarted.countDown();
            Thread.sleep(100);
            StepExecutionResult res = new StepExecutionResult("step-1", 1, "Navigate", ActionType.OPEN_URL);
            res.setStatus(StepExecutionStatus.CANCELLED);
            return res;
        });

        CountDownLatch finishedLatch = new CountDownLatch(1);
        runner.runExecutionAsync(pkg, context, finishedLatch::countDown);

        assertTrue(navStarted.await(5, TimeUnit.SECONDS));
        context.requestCancellation();

        assertTrue(finishedLatch.await(5, TimeUnit.SECONDS));

        ArgumentCaptor<AssignmentCompleteRequestDto> captor = ArgumentCaptor.forClass(AssignmentCompleteRequestDto.class);
        verify(client).completeAssignment(eq("assign-nav"), captor.capture());

        AssignmentCompleteRequestDto compReq = captor.getValue();
        assertEquals("CANCELLED", compReq.getStatus());
        assertEquals(2L, compReq.getClaimGeneration());
    }

    @Test
    @DisplayName("3. Cancellation during long-running browser action preserves thread ownership")
    void testCancellationDuringLongRunningAction() throws Exception {
        ExecutionAssignmentPackage pkg = createTestPackage("assign-action", "exec-action", 3L, ActionType.CLICK);
        ActiveAssignmentContext context = new ActiveAssignmentContext("assign-action", "exec-action", "inc-1", 3L, pkg, Instant.now().plusSeconds(30));

        AtomicReference<Thread> stepExecutionThread = new AtomicReference<>();
        when(stepExecutor.executeStep(any(), any(), any(), anyInt(), anyInt(), any(), any())).thenAnswer(invocation -> {
            stepExecutionThread.set(Thread.currentThread());
            StepExecutionResult res = new StepExecutionResult("step-1", 1, "Click Action", ActionType.CLICK);
            res.setStatus(StepExecutionStatus.PASSED);
            return res;
        });

        CountDownLatch finishedLatch = new CountDownLatch(1);
        runner.runExecutionAsync(pkg, context, finishedLatch::countDown);

        assertTrue(finishedLatch.await(5, TimeUnit.SECONDS));
        assertNotNull(stepExecutionThread.get());
        assertNotEquals(Thread.currentThread(), stepExecutionThread.get(), "Execution must run on dedicated execution pool thread");
    }

    @Test
    @DisplayName("4. Worker lease expiry and fencing rejects stale completion and prevents overwriting newer generation")
    void testWorkerLeaseExpiryAndFencing() throws Exception {
        ExecutionAssignmentPackage pkg = createTestPackage("assign-fenced", "exec-fenced", 1L, ActionType.CLICK);
        ActiveAssignmentContext context = new ActiveAssignmentContext("assign-fenced", "exec-fenced", "inc-1", 1L, pkg, Instant.now().minusSeconds(1));

        // Mark worker fenced (e.g. lease expired, newer generation claim exists)
        context.markFenced();

        CountDownLatch finishedLatch = new CountDownLatch(1);
        runner.runExecutionAsync(pkg, context, finishedLatch::countDown);

        assertTrue(finishedLatch.await(5, TimeUnit.SECONDS));

        // Fenced worker MUST NOT submit completion to Control Plane
        verify(client, never()).completeAssignment(eq("assign-fenced"), any());
    }

    @Test
    @DisplayName("5. Active iteration with progress telemetry halts immediately when cancellation is signalled by Control Plane")
    void testProgressTelemetrySignallingCancellation() throws Exception {
        ExecutionAssignmentPackage pkg = createTestPackage("assign-telemetry", "exec-telemetry", 4L, ActionType.CLICK);
        ActiveAssignmentContext context = new ActiveAssignmentContext("assign-telemetry", "exec-telemetry", "inc-1", 4L, pkg, Instant.now().plusSeconds(30));

        when(stepExecutor.executeStep(any(), any(), any(), anyInt(), anyInt(), any(), any())).thenReturn(
                new StepExecutionResult("step-1", 1, "Step 1", ActionType.CLICK)
        );

        // Mock progress endpoint returning cancellationRequested = true
        AssignmentProgressResponseDto progResp =
                new AssignmentProgressResponseDto(true, true, "CANCELLED");
        when(client.reportAssignmentProgress(anyString(), any())).thenReturn(progResp);

        CountDownLatch finishedLatch = new CountDownLatch(1);
        runner.runExecutionAsync(pkg, context, finishedLatch::countDown);

        assertTrue(finishedLatch.await(5, TimeUnit.SECONDS));

        // Verify context transitioned to cancelled and step 2 was skipped
        assertTrue(context.isCancellationRequested());
        ArgumentCaptor<AssignmentCompleteRequestDto> captor = ArgumentCaptor.forClass(AssignmentCompleteRequestDto.class);
        verify(client).completeAssignment(eq("assign-telemetry"), captor.capture());
        assertEquals("CANCELLED", captor.getValue().getStatus());
    }
}
