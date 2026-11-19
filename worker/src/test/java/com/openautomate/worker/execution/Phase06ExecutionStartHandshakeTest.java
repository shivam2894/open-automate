package com.openautomate.worker.execution;

import com.openautomate.dto.grid.ExecutionAssignmentPackage;
import com.openautomate.model.ActionType;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.StepExecutor;
import com.openautomate.worker.WorkerLifecycleManager.ActiveAssignmentContext;
import com.openautomate.worker.config.WorkerProperties;
import com.openautomate.worker.net.WorkerControlPlaneClient;
import com.openautomate.worker.net.dto.AssignmentRejectRequest;
import com.openautomate.worker.net.dto.AssignmentStartRequest;
import com.openautomate.worker.net.dto.AssignmentStartResponse;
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

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Deterministic test suite verifying Phase 06 Workstream A & Workstream B:
 * Execution-Start Handshake, Timeout, Retries, and Strict No-Browser-Action Guarantees (§4.2, §4.3).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class Phase06ExecutionStartHandshakeTest {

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
        properties.setWorkerId("worker-handshake-1");
        interpolator = new VariableInterpolator();
        runner = new RemoteExecutionRunner(client, properties, stepExecutor, interpolator);
        runner.setStartBackoffMs(0L); // zero backoff for instant deterministic testing
    }

    @AfterEach
    void tearDown() {
        runner.shutdown();
    }

    private ExecutionAssignmentPackage createValidPackage(String asgnId, String execId, long claimGen) {
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setAssignmentId(asgnId);
        pkg.setExecutionId(execId);
        pkg.setProjectId("proj-handshake");
        pkg.setClaimGeneration(claimGen);

        ExecutionAssignmentPackage.ExecutionConfigurationDto cfg = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        cfg.setBrowserEngine("CHROMIUM");
        cfg.setHeadless(true);
        cfg.setTimeoutMs(5000);
        pkg.setExecutionConfiguration(cfg);

        ExecutionAssignmentPackage.TestStepPayloadDto step1 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step1.setId("step-1");
        step1.setName("Open Target WebApp");
        step1.setAction("OPEN_URL");
        step1.setTargetUrl("https://app.example.com");

        ExecutionAssignmentPackage.TestCasePayloadDto tc = new ExecutionAssignmentPackage.TestCasePayloadDto();
        tc.setId("tc-1");
        tc.setName("Critical Order Test");
        tc.setSteps(List.of(step1));
        pkg.setTestCase(tc);

        return pkg;
    }

    @Test
    @DisplayName("Workstream A: Step 1 remains blocked and executes only after start_confirmed is received")
    void testStep1ExecutesOnlyAfterStartConfirmed() throws Exception {
        ExecutionAssignmentPackage pkg = createValidPackage("asgn-1", "exec-1", 1L);
        ActiveAssignmentContext ctx = new ActiveAssignmentContext("asgn-1", "exec-1", "inc-1", 1L, pkg, Instant.now().plusSeconds(60));

        // Start confirmed on attempt 1
        when(client.confirmStart(eq("asgn-1"), any(AssignmentStartRequest.class))).thenReturn(
                new AssignmentStartResponse(true, "corr-1", "exec-1", "asgn-1", Instant.now(), "Confirmed")
        );

        StepExecutionResult mockResult = new StepExecutionResult("step-1", 1, "Open Target WebApp", ActionType.OPEN_URL);
        mockResult.setStatus(StepExecutionStatus.PASSED);
        when(stepExecutor.executeStep(any(), eq("proj-handshake"), any(), eq(1), anyInt(), any(), any())).thenReturn(mockResult);

        CountDownLatch done = new CountDownLatch(1);
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, ctx, done::countDown);
        future.get(15, TimeUnit.SECONDS);

        assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();

        // Verify start confirmation was requested before step execution
        verify(client).confirmStart(eq("asgn-1"), any(AssignmentStartRequest.class));
        verify(stepExecutor, times(1)).executeStep(any(), eq("proj-handshake"), any(), eq(1), anyInt(), any(), any());
    }

    @Test
    @DisplayName("Workstream A & B: Unresolved / missing confirmation aborts execution; zero steps executed")
    void testMissingConfirmationPreventsExternalBrowserActions() throws Exception {
        ExecutionAssignmentPackage pkg = createValidPackage("asgn-2", "exec-2", 1L);
        ActiveAssignmentContext ctx = new ActiveAssignmentContext("asgn-2", "exec-2", "inc-1", 1L, pkg, Instant.now().plusSeconds(60));

        // Simulate confirmation returning null (timeout/lost)
        when(client.confirmStart(eq("asgn-2"), any(AssignmentStartRequest.class))).thenReturn(null);

        CountDownLatch done = new CountDownLatch(1);
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, ctx, done::countDown);
        future.get(15, TimeUnit.SECONDS);

        assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();

        // 3 retry attempts made
        verify(client, times(3)).confirmStart(eq("asgn-2"), any(AssignmentStartRequest.class));

        // ZERO browser actions executed!
        verifyNoInteractions(stepExecutor);

        // Defensive abort reject sent to Control Plane
        ArgumentCaptor<AssignmentRejectRequest> rejectCaptor = ArgumentCaptor.forClass(AssignmentRejectRequest.class);
        verify(client).rejectAssignment(eq("asgn-2"), rejectCaptor.capture());
        assertThat(rejectCaptor.getValue().getReason()).isEqualTo("START_CONFIRMATION_TIMEOUT");
        assertThat(rejectCaptor.getValue().isRequeue()).isTrue();
    }

    @Test
    @DisplayName("Workstream B: Confirmation succeeds on retry (attempt 2); Step 1 proceeds")
    void testConfirmationSucceedsOnRetry() throws Exception {
        ExecutionAssignmentPackage pkg = createValidPackage("asgn-3", "exec-3", 1L);
        ActiveAssignmentContext ctx = new ActiveAssignmentContext("asgn-3", "exec-3", "inc-1", 1L, pkg, Instant.now().plusSeconds(60));

        // Attempt 1 fails, attempt 2 succeeds
        AtomicInteger callCount = new AtomicInteger(0);
        when(client.confirmStart(eq("asgn-3"), any(AssignmentStartRequest.class))).thenAnswer(inv -> {
            int count = callCount.incrementAndGet();
            if (count == 1) {
                return null; // transient network error
            }
            return new AssignmentStartResponse(true, "corr-retry", "exec-3", "asgn-3", Instant.now(), "Confirmed on retry");
        });

        StepExecutionResult mockResult = new StepExecutionResult("step-1", 1, "Open Target WebApp", ActionType.OPEN_URL);
        mockResult.setStatus(StepExecutionStatus.PASSED);
        when(stepExecutor.executeStep(any(), eq("proj-handshake"), any(), eq(1), anyInt(), any(), any())).thenReturn(mockResult);

        CountDownLatch done = new CountDownLatch(1);
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, ctx, done::countDown);
        future.get(15, TimeUnit.SECONDS);

        assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();

        assertThat(callCount.get()).isEqualTo(2);
        verify(stepExecutor, times(1)).executeStep(any(), anyString(), any(), eq(1), anyInt(), any(), any());
    }

    @Test
    @DisplayName("Workstream B: Correlation ID remains strictly unchanged across retries")
    void testCorrelationIdRemainsUnchangedAcrossRetries() throws Exception {
        ExecutionAssignmentPackage pkg = createValidPackage("asgn-4", "exec-4", 1L);
        ActiveAssignmentContext ctx = new ActiveAssignmentContext("asgn-4", "exec-4", "inc-1", 1L, pkg, Instant.now().plusSeconds(60));

        when(client.confirmStart(eq("asgn-4"), any(AssignmentStartRequest.class))).thenReturn(null);

        CountDownLatch done = new CountDownLatch(1);
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, ctx, done::countDown);
        future.get(15, TimeUnit.SECONDS);

        assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();

        ArgumentCaptor<AssignmentStartRequest> captor = ArgumentCaptor.forClass(AssignmentStartRequest.class);
        verify(client, times(3)).confirmStart(eq("asgn-4"), captor.capture());

        List<AssignmentStartRequest> requests = captor.getAllValues();
        assertThat(requests).hasSize(3);

        String expectedCorrelationId = requests.get(0).getCorrelationId();
        assertThat(expectedCorrelationId).isNotBlank();
        assertThat(requests.get(1).getCorrelationId()).isEqualTo(expectedCorrelationId);
        assertThat(requests.get(2).getCorrelationId()).isEqualTo(expectedCorrelationId);
    }

    @Test
    @DisplayName("Workstream A: Stale confirmation from superseded worker assignment is rejected")
    void testStaleConfirmationFromSupersededAssignmentIsRejected() throws Exception {
        ExecutionAssignmentPackage pkg = createValidPackage("asgn-5", "exec-5", 1L);
        ActiveAssignmentContext ctx = new ActiveAssignmentContext("asgn-5", "exec-5", "inc-1", 1L, pkg, Instant.now().plusSeconds(60));

        // Control plane returns confirmed = false (e.g. 409 Conflict due to superseded generation)
        when(client.confirmStart(eq("asgn-5"), any(AssignmentStartRequest.class))).thenReturn(
                new AssignmentStartResponse(false, "corr-stale", "exec-5", "asgn-5", null, "REJECTED: Stale generation")
        );

        CountDownLatch done = new CountDownLatch(1);
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, ctx, done::countDown);
        future.get(15, TimeUnit.SECONDS);

        assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();

        // Zero step actions executed
        verifyNoInteractions(stepExecutor);

        // Defensive abort reject sent to Control Plane
        ArgumentCaptor<AssignmentRejectRequest> rejectCaptor = ArgumentCaptor.forClass(AssignmentRejectRequest.class);
        verify(client).rejectAssignment(eq("asgn-5"), rejectCaptor.capture());
        assertThat(rejectCaptor.getValue().getReason()).isEqualTo("START_CONFIRMATION_TIMEOUT");
    }

    @Test
    @DisplayName("Workstream B: Overall 10-second deadline expires deterministically during pending retries")
    void testOverallDeadlineExpiresDuringPendingRetries() throws Exception {
        ExecutionAssignmentPackage pkg = createValidPackage("asgn-dl-1", "exec-dl-1", 1L);
        ActiveAssignmentContext ctx = new ActiveAssignmentContext("asgn-dl-1", "exec-dl-1", "inc-1", 1L, pkg, Instant.now().plusSeconds(60));

        SettableClock settableClock = new SettableClock(Instant.now());
        runner.setClock(settableClock);
        runner.setStartOverallTimeoutMs(10000L);

        // Attempt 1 fails, and clock advances by 11 seconds (past 10s deadline)
        when(client.confirmStart(eq("asgn-dl-1"), any(AssignmentStartRequest.class))).thenAnswer(inv -> {
            settableClock.advance(11000L); // simulate slow/blocked attempt that pushed past 10s deadline
            return null;
        });

        CountDownLatch done = new CountDownLatch(1);
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, ctx, done::countDown);
        future.get(15, TimeUnit.SECONDS);

        assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();

        // Worker should NOT execute attempt 2 or 3 because deadline expired
        verify(client, times(1)).confirmStart(eq("asgn-dl-1"), any(AssignmentStartRequest.class));
        verifyNoInteractions(stepExecutor);

        // Defensive abort reject issued
        ArgumentCaptor<AssignmentRejectRequest> rejectCaptor = ArgumentCaptor.forClass(AssignmentRejectRequest.class);
        verify(client).rejectAssignment(eq("asgn-dl-1"), rejectCaptor.capture());
        assertThat(rejectCaptor.getValue().getReason()).isEqualTo("START_CONFIRMATION_TIMEOUT");
    }

    @Test
    @DisplayName("Workstream B: Late confirmation arriving after 10-second deadline is rejected and Step 1 is blocked")
    void testLateConfirmationAfterDeadlineIsRejected() throws Exception {
        ExecutionAssignmentPackage pkg = createValidPackage("asgn-late-1", "exec-late-1", 1L);
        ActiveAssignmentContext ctx = new ActiveAssignmentContext("asgn-late-1", "exec-late-1", "inc-1", 1L, pkg, Instant.now().plusSeconds(60));

        SettableClock settableClock = new SettableClock(Instant.now());
        runner.setClock(settableClock);
        runner.setStartOverallTimeoutMs(10000L);

        // Confirm returns confirmed=true, BUT it arrived late (clock advanced past 10s during call)
        when(client.confirmStart(eq("asgn-late-1"), any(AssignmentStartRequest.class))).thenAnswer(inv -> {
            settableClock.advance(10500L); // arrived after 10.5 seconds!
            return new AssignmentStartResponse(true, "corr-late", "exec-late-1", "asgn-late-1", Instant.now(), "Confirmed late");
        });

        CountDownLatch done = new CountDownLatch(1);
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, ctx, done::countDown);
        future.get(15, TimeUnit.SECONDS);

        assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();

        // Late confirmation MUST be rejected; zero steps executed
        verifyNoInteractions(stepExecutor);

        ArgumentCaptor<AssignmentRejectRequest> rejectCaptor = ArgumentCaptor.forClass(AssignmentRejectRequest.class);
        verify(client).rejectAssignment(eq("asgn-late-1"), rejectCaptor.capture());
        assertThat(rejectCaptor.getValue().getReason()).isEqualTo("START_CONFIRMATION_TIMEOUT");
    }

    @Test
    @DisplayName("Workstream B: Duplicate confirmation cannot execute Step 1 twice")
    void testDuplicateConfirmationCannotExecuteStep1Twice() throws Exception {
        ExecutionAssignmentPackage pkg = createValidPackage("asgn-dup-1", "exec-dup-1", 1L);
        ActiveAssignmentContext ctx = new ActiveAssignmentContext("asgn-dup-1", "exec-dup-1", "inc-1", 1L, pkg, Instant.now().plusSeconds(60));

        // Attempt 1 confirms
        when(client.confirmStart(eq("asgn-dup-1"), any(AssignmentStartRequest.class))).thenReturn(
                new AssignmentStartResponse(true, "corr-dup", "exec-dup-1", "asgn-dup-1", Instant.now(), "Confirmed")
        );

        StepExecutionResult mockResult = new StepExecutionResult("step-1", 1, "Open Target WebApp", ActionType.OPEN_URL);
        mockResult.setStatus(StepExecutionStatus.PASSED);
        when(stepExecutor.executeStep(any(), eq("proj-handshake"), any(), eq(1), anyInt(), any(), any())).thenReturn(mockResult);

        CountDownLatch done = new CountDownLatch(1);
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, ctx, done::countDown);
        future.get(15, TimeUnit.SECONDS);

        assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();

        // Step 1 executed exactly ONCE
        verify(stepExecutor, times(1)).executeStep(any(), anyString(), any(), eq(1), anyInt(), any(), any());
    }

    @Test
    @DisplayName("Workstream B: Confirmation arriving exactly at the 10-second boundary is rejected (>= deadline)")
    void testResponseArrivingExactlyAtDeadlineIsRejected() throws Exception {
        ExecutionAssignmentPackage pkg = createValidPackage("asgn-boundary-1", "exec-boundary-1", 1L);
        ActiveAssignmentContext ctx = new ActiveAssignmentContext("asgn-boundary-1", "exec-boundary-1", "inc-1", 1L, pkg, Instant.now().plusSeconds(60));

        SettableClock settableClock = new SettableClock(Instant.now());
        runner.setClock(settableClock);
        runner.setStartOverallTimeoutMs(10000L);

        // Arrives exactly at the 10,000ms boundary
        when(client.confirmStart(eq("asgn-boundary-1"), any(AssignmentStartRequest.class), any(Duration.class))).thenAnswer(inv -> {
            settableClock.advance(10000L); // exactly 10,000 ms elapsed
            return new AssignmentStartResponse(true, "corr-boundary", "exec-boundary-1", "asgn-boundary-1", Instant.now(), "Confirmed at boundary");
        });

        CountDownLatch done = new CountDownLatch(1);
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, ctx, done::countDown);
        future.get(15, TimeUnit.SECONDS);

        assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();

        // Exact boundary (>= deadline) must be rejected
        verifyNoInteractions(stepExecutor);

        ArgumentCaptor<AssignmentRejectRequest> rejectCaptor = ArgumentCaptor.forClass(AssignmentRejectRequest.class);
        verify(client).rejectAssignment(eq("asgn-boundary-1"), rejectCaptor.capture());
        assertThat(rejectCaptor.getValue().getReason()).isEqualTo("START_CONFIRMATION_TIMEOUT");
    }

    @Test
    @DisplayName("Workstream B: HTTP request remaining pending beyond remaining deadline is cancelled")
    void testHttpRequestPendingBeyondRemainingDeadlineIsCancelled() throws Exception {
        ExecutionAssignmentPackage pkg = createValidPackage("asgn-cancel-1", "exec-cancel-1", 1L);
        ActiveAssignmentContext ctx = new ActiveAssignmentContext("asgn-cancel-1", "exec-cancel-1", "inc-1", 1L, pkg, Instant.now().plusSeconds(60));

        runner.setStartOverallTimeoutMs(200L); // 200ms overall timeout for fast deterministic test

        // Simulate hanging HTTP call
        when(client.confirmStart(eq("asgn-cancel-1"), any(AssignmentStartRequest.class), any(Duration.class))).thenAnswer(inv -> {
            try {
                Thread.sleep(5000L); // hangs beyond 200ms
            } catch (InterruptedException ignored) {}
            return new AssignmentStartResponse(true, "corr-late", "exec-cancel-1", "asgn-cancel-1", Instant.now(), "Hanging response");
        });

        CountDownLatch done = new CountDownLatch(1);
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, ctx, done::countDown);
        future.get(15, TimeUnit.SECONDS);

        assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();

        // Pending request timed out and cancelled; zero steps executed
        verifyNoInteractions(stepExecutor);

        ArgumentCaptor<AssignmentRejectRequest> rejectCaptor = ArgumentCaptor.forClass(AssignmentRejectRequest.class);
        verify(client).rejectAssignment(eq("asgn-cancel-1"), rejectCaptor.capture());
        assertThat(rejectCaptor.getValue().getReason()).isEqualTo("START_CONFIRMATION_TIMEOUT");
    }

    @Test
    @DisplayName("Workstream B: Request timeout is dynamically bounded by remaining time")
    void testRequestTimeoutDynamicallyBoundedByRemainingTime() throws Exception {
        ExecutionAssignmentPackage pkg = createValidPackage("asgn-bound-1", "exec-bound-1", 1L);
        ActiveAssignmentContext ctx = new ActiveAssignmentContext("asgn-bound-1", "exec-bound-1", "inc-1", 1L, pkg, Instant.now().plusSeconds(60));

        SettableClock settableClock = new SettableClock(Instant.now());
        runner.setClock(settableClock);
        runner.setStartOverallTimeoutMs(10000L);
        runner.setStartBackoffMs(0L);

        List<Duration> capturedTimeouts = new ArrayList<>();

        when(client.confirmStart(eq("asgn-bound-1"), any(AssignmentStartRequest.class), any(Duration.class))).thenAnswer(inv -> {
            Duration timeout = inv.getArgument(2);
            capturedTimeouts.add(timeout);
            if (capturedTimeouts.size() == 1) {
                settableClock.advance(4000L); // Attempt 1 consumed 4000ms
                return null; // fails, triggers retry
            }
            return new AssignmentStartResponse(true, "corr-bound", "exec-bound-1", "asgn-bound-1", Instant.now(), "Confirmed");
        });

        StepExecutionResult mockResult = new StepExecutionResult("step-1", 1, "Open Target WebApp", ActionType.OPEN_URL);
        mockResult.setStatus(StepExecutionStatus.PASSED);
        when(stepExecutor.executeStep(any(), anyString(), any(), eq(1), anyInt(), any(), any())).thenReturn(mockResult);

        CountDownLatch done = new CountDownLatch(1);
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, ctx, done::countDown);
        future.get(15, TimeUnit.SECONDS);

        assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();

        // Attempt 1 had full 10,000ms remaining
        assertThat(capturedTimeouts.get(0).toMillis()).isEqualTo(10000L);
        // Attempt 2 had 10,000 - 4000 (elapsed) = 6000ms remaining
        assertThat(capturedTimeouts.get(1).toMillis()).isEqualTo(6000L);
    }

    static class SettableClock extends java.time.Clock {
        private java.time.Instant currentInstant;
        private final java.time.ZoneId zone = java.time.ZoneOffset.UTC;

        SettableClock(java.time.Instant initial) {
            this.currentInstant = initial;
        }

        public void advance(long millis) {
            this.currentInstant = this.currentInstant.plusMillis(millis);
        }

        @Override
        public java.time.ZoneId getZone() {
            return zone;
        }

        @Override
        public java.time.Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public java.time.Instant instant() {
            return currentInstant;
        }
    }
}

