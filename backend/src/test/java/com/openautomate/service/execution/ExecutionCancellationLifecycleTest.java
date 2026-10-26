package com.openautomate.service.execution;

import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.exception.ExecutionNotFoundException;
import com.openautomate.model.ActionType;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.TestCase;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.execution.ExecutionResult;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.service.ObjectRepositoryFilesystemService;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.TestCaseService;
import com.openautomate.service.TestCaseValidationService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.auth.ProjectSecurityService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExecutionCancellationLifecycleTest {

    @Mock
    private ProjectRegistryService projectRegistryService;

    @Mock
    private TestCaseService testCaseService;

    @Mock
    private TestCaseValidationService validationService;

    @Mock
    private ObjectRepositoryFilesystemService objectFilesystemService;

    @Mock
    private StepExecutor stepExecutor;

    @Mock
    private ProjectSecurityService securityService;

    @Mock
    private SecurityAuditService auditService;

    @TempDir
    Path tempDir;

    private ExecutionService executionService;
    private final String projectId = "proj-cancel-1";
    private final String executionId = "exec-cancel-101";
    private Project project;

    @BeforeEach
    void setUp() {
        executionService = new ExecutionService(
                projectRegistryService,
                testCaseService,
                validationService,
                objectFilesystemService,
                stepExecutor,
                securityService,
                auditService);

        project = new Project(projectId, "Cancellation Test Project", "Desc", ProjectType.WEB,
                tempDir.toString(), Instant.now(), Instant.now());
        lenient().when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));
    }

    @AfterEach
    void tearDown() {
        if (executionService != null) {
            executionService.shutdown();
        }
    }

    @Test
    @DisplayName("Active execution cancellation transitions to CANCEL_PENDING")
    void activeExecutionCancellationTransitionsToCancelPending() {
        ExecutionResult activeResult = new ExecutionResult();
        activeResult.setExecutionId(executionId);
        activeResult.setProjectId(projectId);
        activeResult.setTestCaseId("tc-1");
        activeResult.setTestCaseName("Sample TC");
        activeResult.setStatus(ExecutionStatus.RUNNING);

        executionService.getExecutionsById().put(executionId, activeResult);

        // When
        ExecutionResponse response = executionService.cancelExecution(projectId, executionId,
                "User requested cancellation");

        // Then
        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(ExecutionStatus.CANCEL_PENDING);
        assertThat(response.getCancellationReason()).isEqualTo("User requested cancellation");
        assertThat(response.getCancellationRequestedAt()).isNotNull();

        // Verify audit call
        verify(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);
        verify(auditService).recordProjectAuditEventTransactional(
                eq("EXECUTION_CANCEL_REQUESTED"),
                any(),
                any(),
                eq(projectId),
                any());
    }

    @Test
    @DisplayName("Cancelling an already completed PASSED execution returns 200 OK semantics and preserves PASSED")
    void cancellingAlreadyPassedExecutionPreservesOutcome() {
        ExecutionResult completed = new ExecutionResult();
        completed.setExecutionId(executionId);
        completed.setProjectId(projectId);
        completed.setTestCaseId("tc-1");
        completed.setStatus(ExecutionStatus.PASSED);

        executionService.getExecutionsById().put(executionId, completed);

        ExecutionResponse response = executionService.cancelExecution(projectId, executionId, "Late cancel attempt");

        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(ExecutionStatus.PASSED);
    }

    @Test
    @DisplayName("Cancelling an already completed FAILED execution preserves FAILED outcome")
    void cancellingAlreadyFailedExecutionPreservesOutcome() {
        ExecutionResult completed = new ExecutionResult();
        completed.setExecutionId(executionId);
        completed.setProjectId(projectId);
        completed.setTestCaseId("tc-1");
        completed.setStatus(ExecutionStatus.FAILED);
        completed.setErrorMessage("Assertion failed");

        executionService.getExecutionsById().put(executionId, completed);

        ExecutionResponse response = executionService.cancelExecution(projectId, executionId, "Late cancel attempt");

        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(ExecutionStatus.FAILED);
        assertThat(response.getErrorMessage()).isEqualTo("Assertion failed");
    }

    @Test
    @DisplayName("Repeated cancellation when already in CANCEL_PENDING returns CANCEL_PENDING idempotently")
    void repeatedCancellationReturnsCancelPendingIdempotently() {
        ExecutionResult pending = new ExecutionResult();
        pending.setExecutionId(executionId);
        pending.setProjectId(projectId);
        pending.setStatus(ExecutionStatus.CANCEL_PENDING);
        pending.setCancellationReason("Initial cancellation");
        pending.setCancellationRequestedAt(Instant.now());

        executionService.getExecutionsById().put(executionId, pending);

        ExecutionResponse response = executionService.cancelExecution(projectId, executionId,
                "Second cancellation attempt");

        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(ExecutionStatus.CANCEL_PENDING);
        assertThat(response.getCancellationReason()).isEqualTo("Initial cancellation");
    }

    @Test
    @DisplayName("Execution belonging to another project cannot be cancelled (IDOR prevention)")
    void crossProjectIdorRejection() {
        ExecutionResult otherProjectExec = new ExecutionResult();
        otherProjectExec.setExecutionId(executionId);
        otherProjectExec.setProjectId("proj-cancel-2"); // Different project
        otherProjectExec.setStatus(ExecutionStatus.RUNNING);

        executionService.getExecutionsById().put(executionId, otherProjectExec);

        assertThatThrownBy(() -> executionService.cancelExecution(projectId, executionId, "Cancel attempt"))
                .isInstanceOf(ExecutionNotFoundException.class)
                .hasMessageContaining("not found in project");
    }

    @Test
    @DisplayName("Cancelling non-existent execution throws ExecutionNotFoundException")
    void nonExistentExecutionThrowsNotFound() {
        assertThatThrownBy(() -> executionService.cancelExecution(projectId, "unknown-exec", "Cancel attempt"))
                .isInstanceOf(ExecutionNotFoundException.class);
    }

    @Test
    @DisplayName("ActiveExecutionContext tracks cancellation request thread-safely")
    void activeExecutionContextTracksCancellationThreadSafely() {
        ExecutionService.ActiveExecutionContext ctx = new ExecutionService.ActiveExecutionContext(
                executionId, projectId, Thread.currentThread());

        assertThat(ctx.isCancellationRequested()).isFalse();

        UUID userId = UUID.randomUUID();
        boolean signaled = ctx.requestCancellation("Step aborted", userId);

        assertThat(signaled).isTrue();
        assertThat(ctx.isCancellationRequested()).isTrue();
        assertThat(ctx.getCancellationReason()).isEqualTo("Step aborted");
        assertThat(ctx.getCancelledByUserId()).isEqualTo(userId);
        assertThat(ctx.getCancellationRequestedAt()).isNotNull();

        // Second request returns false (idempotent atomic CAS)
        boolean secondSignaled = ctx.requestCancellation("Another reason", userId);
        assertThat(secondSignaled).isFalse();
        assertThat(ctx.getCancellationReason()).isEqualTo("Step aborted");
    }

    @Test
    @DisplayName("Concurrent cancellation requests race safely and idempotently")
    void concurrentCancellationRequestsRaceSafely() throws Exception {
        ExecutionResult activeResult = new ExecutionResult();
        activeResult.setExecutionId(executionId);
        activeResult.setProjectId(projectId);
        activeResult.setStatus(ExecutionStatus.RUNNING);

        executionService.getExecutionsById().put(executionId, activeResult);

        int threads = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CyclicBarrier barrier = new CyclicBarrier(threads);
        List<Future<ExecutionResponse>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            final int index = i;
            futures.add(executor.submit(() -> {
                barrier.await();
                return executionService.cancelExecution(
                        projectId,
                        executionId,
                        "Thread " + index + " cancel");
            }));
        }

        executor.shutdown();
        assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();

        for (Future<ExecutionResponse> future : futures) {
            ExecutionResponse response = future.get();
            assertThat(response).isNotNull();
            assertThat(response.getStatus()).isEqualTo(ExecutionStatus.CANCEL_PENDING);
        }

        // Final state must remain CANCEL_PENDING
        assertThat(activeResult.getStatus()).isEqualTo(ExecutionStatus.CANCEL_PENDING);
    }

    @Test
    @DisplayName("Cancellation preserves ERROR outcome over CANCELLED (ERROR > CANCELLED)")
    void cancellationPreservesErrorOverCancelled() {
        ExecutionResult errorResult = new ExecutionResult();
        errorResult.setExecutionId(executionId);
        errorResult.setProjectId(projectId);
        errorResult.setTestCaseId("tc-1");
        errorResult.setStatus(ExecutionStatus.ERROR);
        errorResult.setErrorMessage("Playwright browser crash");

        executionService.getExecutionsById().put(executionId, errorResult);

        ExecutionResponse response = executionService.cancelExecution(projectId, executionId, "Late cancel");

        assertThat(response.getStatus()).isEqualTo(ExecutionStatus.ERROR);
        assertThat(response.getErrorMessage()).isEqualTo("Playwright browser crash");
    }

    @Test
    @DisplayName("Cleanup timeout watchdog detects hung worker and forces ERROR with UNCONFIRMED_TIMEOUT")
    void cleanupTimeoutWatchdogEnforcesErrorAndUnconfirmedTimeout() {
        ExecutionResult activeResult = new ExecutionResult();
        activeResult.setExecutionId(executionId);
        activeResult.setProjectId(projectId);
        activeResult.setStatus(ExecutionStatus.RUNNING);
        executionService.getExecutionsById().put(executionId, activeResult);

        Thread dummyWorker = new Thread(() -> {
            try {
                Thread.sleep(10000);
            } catch (InterruptedException ignored) {
            }
        });
        dummyWorker.start();

        ExecutionService.ActiveExecutionContext ctx = new ExecutionService.ActiveExecutionContext(
                executionId, projectId, dummyWorker);
        // Register active context without completing its latch (simulates hung worker)
        executionService.getActiveExecutionContext(executionId); // null initially
        // Put in active contexts
        try {
            java.lang.reflect.Field f = ExecutionService.class.getDeclaredField("activeExecutionContexts");
            f.setAccessible(true);
            @SuppressWarnings("unchecked")
            ConcurrentHashMap<String, ExecutionService.ActiveExecutionContext> map = (ConcurrentHashMap<String, ExecutionService.ActiveExecutionContext>) f
                    .get(executionService);
            map.put(executionId, ctx);
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }

        // Configure short timeout: 100ms
        executionService.setCleanupTimeoutMs(100);

        // Cancel execution
        ExecutionResponse response = executionService.cancelExecution(projectId, executionId, "Timeout watchdog test");
        assertThat(response.getStatus()).isEqualTo(ExecutionStatus.CANCEL_PENDING);

        // Wait for watchdog to trigger (100ms + margin)
        org.awaitility.Awaitility.await().atMost(2, TimeUnit.SECONDS).untilAsserted(() -> {
            assertThat(activeResult.getStatus()).isEqualTo(ExecutionStatus.ERROR);
            assertThat(activeResult.getCleanupStatus()).isEqualTo("UNCONFIRMED_TIMEOUT");
            assertThat(activeResult.getErrorMessage()).contains("Cancellation cleanup timed out");
        });

        dummyWorker.interrupt();
        try {
            dummyWorker.join(1000);
        } catch (InterruptedException ignored) {
        }
    }
}
