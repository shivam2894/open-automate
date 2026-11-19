package com.openautomate.worker.execution;

import com.openautomate.dto.grid.*;
import com.openautomate.model.ActionType;
import com.openautomate.model.execution.DownloadArtifact;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@org.mockito.junit.jupiter.MockitoSettings(strictness = org.mockito.quality.Strictness.LENIENT)
class RemoteExecutionRunnerTest {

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

    @Test
    @DisplayName("executeAssignment: Pre-cancelled assignment completes immediately as CANCELLED")
    void testExecute_PreCancelled() throws Exception {
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setAssignmentId("assign-1");
        pkg.setExecutionId("exec-1");
        pkg.setClaimGeneration(2L);

        ActiveAssignmentContext context = new ActiveAssignmentContext(
                "assign-1", "exec-1", "inc-1", 2L, pkg, Instant.now().plusSeconds(30)
        );
        context.requestCancellation();

        CountDownLatch finishedLatch = new CountDownLatch(1);
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, context, finishedLatch::countDown);
        future.get(5, TimeUnit.SECONDS);

        assertThat(finishedLatch.await(5, TimeUnit.SECONDS)).isTrue();

        ArgumentCaptor<AssignmentCompleteRequestDto> captor = ArgumentCaptor.forClass(AssignmentCompleteRequestDto.class);
        verify(client).completeAssignment(eq("assign-1"), captor.capture());

        AssignmentCompleteRequestDto compReq = captor.getValue();
        assertThat(compReq.getStatus()).isEqualTo("CANCELLED");
        assertThat(compReq.getExecutionId()).isEqualTo("exec-1");
        assertThat(compReq.getErrorMessage()).contains("cancelled before startup");
        verifyNoInteractions(stepExecutor);
    }

    @Test
    @DisplayName("executeAssignment: Missing testCase payload completes as ERROR")
    void testExecute_InvalidPayload_MissingTestCase() throws Exception {
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setAssignmentId("assign-1");
        pkg.setExecutionId("exec-1");
        pkg.setClaimGeneration(2L);

        ActiveAssignmentContext context = new ActiveAssignmentContext(
                "assign-1", "exec-1", "inc-1", 2L, pkg, Instant.now().plusSeconds(30)
        );

        CountDownLatch finishedLatch = new CountDownLatch(1);
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, context, finishedLatch::countDown);
        future.get(5, TimeUnit.SECONDS);

        assertThat(finishedLatch.await(5, TimeUnit.SECONDS)).isTrue();

        ArgumentCaptor<AssignmentCompleteRequestDto> captor = ArgumentCaptor.forClass(AssignmentCompleteRequestDto.class);
        verify(client).completeAssignment(eq("assign-1"), captor.capture());

        AssignmentCompleteRequestDto compReq = captor.getValue();
        assertThat(compReq.getStatus()).isEqualTo("ERROR");
        assertThat(compReq.getErrorMessage()).contains("Invalid assignment payload");
    }

    @Test
    @DisplayName("executeAssignment: Unsupported browser engine completes as ERROR")
    void testExecute_UnsupportedBrowserEngine() throws Exception {
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setAssignmentId("assign-1");
        pkg.setExecutionId("exec-1");
        pkg.setClaimGeneration(2L);

        ExecutionAssignmentPackage.TestCasePayloadDto tc = new ExecutionAssignmentPackage.TestCasePayloadDto();
        tc.setId("tc-1");
        tc.setName("TC 1");
        tc.setSteps(List.of());
        pkg.setTestCase(tc);

        ExecutionAssignmentPackage.ExecutionConfigurationDto cfg = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        cfg.setBrowserEngine("OPERA_UNSUPPORTED");
        pkg.setExecutionConfiguration(cfg);

        ActiveAssignmentContext context = new ActiveAssignmentContext(
                "assign-1", "exec-1", "inc-1", 2L, pkg, Instant.now().plusSeconds(30)
        );

        CountDownLatch finishedLatch = new CountDownLatch(1);
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, context, finishedLatch::countDown);
        future.get(5, TimeUnit.SECONDS);

        assertThat(finishedLatch.await(5, TimeUnit.SECONDS)).isTrue();

        ArgumentCaptor<AssignmentCompleteRequestDto> captor = ArgumentCaptor.forClass(AssignmentCompleteRequestDto.class);
        verify(client).completeAssignment(eq("assign-1"), captor.capture());

        AssignmentCompleteRequestDto compReq = captor.getValue();
        assertThat(compReq.getStatus()).isEqualTo("ERROR");
        assertThat(compReq.getErrorMessage()).contains("Unsupported browser engine");
    }

    @Test
    @DisplayName("executeAssignment: Successful execution with Playwright headless chromium, step progress and completion")
    void testExecute_SuccessfulExecutionWithStepProgress() throws Exception {
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setAssignmentId("assign-success-1");
        pkg.setExecutionId("exec-success-1");
        pkg.setProjectId("proj-1");
        pkg.setClaimGeneration(2L);

        ExecutionAssignmentPackage.ExecutionConfigurationDto cfg = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        cfg.setBrowserEngine("CHROMIUM");
        cfg.setHeadless(true);
        cfg.setTimeoutMs(5000);
        pkg.setExecutionConfiguration(cfg);

        ExecutionAssignmentPackage.TestStepPayloadDto step1 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step1.setId("step-1");
        step1.setName("Open Home");
        step1.setAction("OPEN_URL");
        step1.setTargetUrl("about:blank");

        ExecutionAssignmentPackage.TestStepPayloadDto step2 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step2.setId("step-2");
        step2.setName("Click Login");
        step2.setAction("CLICK");
        step2.setTargetObjectId("obj-login");

        ExecutionAssignmentPackage.TestCasePayloadDto tc = new ExecutionAssignmentPackage.TestCasePayloadDto();
        tc.setId("tc-1");
        tc.setName("Simple Test Case");
        tc.setSteps(List.of(step1, step2));
        pkg.setTestCase(tc);

        // Object repository mapping
        ExecutionAssignmentPackage.TestObjectPayloadDto objLogin = new ExecutionAssignmentPackage.TestObjectPayloadDto();
        objLogin.setId("obj-login");
        objLogin.setName("Login Button");
        objLogin.setLocators(List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("ID", "login-btn", 1, true, null)));
        pkg.setTestObjects(Map.of("obj-login", objLogin));

        ActiveAssignmentContext context = new ActiveAssignmentContext(
                "assign-success-1", "exec-success-1", "inc-1", 2L, pkg, Instant.now().plusSeconds(30)
        );

        // Mock StepExecutor results
        StepExecutionResult r1 = new StepExecutionResult("step-1", 1, "Open Home", ActionType.OPEN_URL);
        r1.setStatus(StepExecutionStatus.PASSED);
        r1.setDurationMs(150);

        StepExecutionResult r2 = new StepExecutionResult("step-2", 2, "Click Login", ActionType.CLICK);
        r2.setStatus(StepExecutionStatus.PASSED);
        r2.setDurationMs(120);

        when(stepExecutor.executeStep(any(), eq("proj-1"), argThat(s -> s.getId().equals("step-1")), eq(1), anyInt(), any(), any()))
                .thenReturn(r1);
        when(stepExecutor.executeStep(any(), eq("proj-1"), argThat(s -> s.getId().equals("step-2")), eq(2), anyInt(), any(), any()))
                .thenReturn(r2);

        // Mock progress responses
        when(client.reportAssignmentProgress(eq("assign-success-1"), any()))
                .thenReturn(new AssignmentProgressResponseDto(true, false));

        when(client.completeAssignment(eq("assign-success-1"), any()))
                .thenReturn(new AssignmentCompleteResponseDto(true, "exec-success-1", "COMPLETED"));

        AtomicBoolean finishedRan = new AtomicBoolean(false);
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, context, () -> finishedRan.set(true));
        future.get(15, TimeUnit.SECONDS);

        assertThat(finishedRan.get()).isTrue();

        // Verify progress called twice (once per step)
        ArgumentCaptor<AssignmentProgressRequestDto> progCaptor = ArgumentCaptor.forClass(AssignmentProgressRequestDto.class);
        verify(client, times(2)).reportAssignmentProgress(eq("assign-success-1"), progCaptor.capture());

        List<AssignmentProgressRequestDto> capturedProgress = progCaptor.getAllValues();
        assertThat(capturedProgress.get(0).getStepIndex()).isEqualTo(1);
        assertThat(capturedProgress.get(0).getStatus()).isEqualTo("PASSED");
        assertThat(capturedProgress.get(1).getStepIndex()).isEqualTo(2);
        assertThat(capturedProgress.get(1).getStatus()).isEqualTo("PASSED");

        // Verify complete called once with PASSED
        ArgumentCaptor<AssignmentCompleteRequestDto> compCaptor = ArgumentCaptor.forClass(AssignmentCompleteRequestDto.class);
        verify(client, times(1)).completeAssignment(eq("assign-success-1"), compCaptor.capture());

        AssignmentCompleteRequestDto compReq = compCaptor.getValue();
        assertThat(compReq.getStatus()).isEqualTo("PASSED");
        assertThat(compReq.getExecutionId()).isEqualTo("exec-success-1");
        assertThat(compReq.getStepResults()).hasSize(2);
        assertThat(compReq.getFailedStepIndex()).isNull();
    }

    @Test
    @DisplayName("executeAssignment: Fenced during step progress halts execution without calling complete")
    void testExecute_FencedDuringStepProgress() throws Exception {
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setAssignmentId("assign-fence-1");
        pkg.setExecutionId("exec-fence-1");
        pkg.setProjectId("proj-1");
        pkg.setClaimGeneration(2L);

        ExecutionAssignmentPackage.ExecutionConfigurationDto cfg = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        cfg.setBrowserEngine("CHROMIUM");
        cfg.setHeadless(true);
        pkg.setExecutionConfiguration(cfg);

        ExecutionAssignmentPackage.TestStepPayloadDto step1 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step1.setId("step-1");
        step1.setName("Step 1");
        step1.setAction("OPEN_URL");
        step1.setTargetUrl("about:blank");

        ExecutionAssignmentPackage.TestStepPayloadDto step2 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step2.setId("step-2");
        step2.setName("Step 2");
        step2.setAction("OPEN_URL");
        step2.setTargetUrl("about:blank");

        ExecutionAssignmentPackage.TestCasePayloadDto tc = new ExecutionAssignmentPackage.TestCasePayloadDto();
        tc.setId("tc-1");
        tc.setSteps(List.of(step1, step2));
        pkg.setTestCase(tc);

        ActiveAssignmentContext context = new ActiveAssignmentContext(
                "assign-fence-1", "exec-fence-1", "inc-1", 2L, pkg, Instant.now().plusSeconds(30)
        );

        StepExecutionResult r1 = new StepExecutionResult("step-1", 1, "Step 1", ActionType.OPEN_URL);
        r1.setStatus(StepExecutionStatus.PASSED);
        when(stepExecutor.executeStep(any(), eq("proj-1"), any(), eq(1), anyInt(), any(), any())).thenReturn(r1);

        // Control plane returns FENCED
        when(client.reportAssignmentProgress(eq("assign-fence-1"), any()))
                .thenReturn(new AssignmentProgressResponseDto(false, false, "FENCED"));

        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, context, null);
        future.get(15, TimeUnit.SECONDS);

        assertThat(context.isFenced()).isTrue();

        // Step 2 should not have been executed
        verify(stepExecutor, times(1)).executeStep(any(), any(), any(), anyInt(), anyInt(), any(), any());

        // Worker should NOT call completeAssignment when fenced
        verify(client, never()).completeAssignment(any(), any());
    }

    @Test
    @DisplayName("executeAssignment: Cancellation requested during step progress marks remainder SKIPPED and completes as CANCELLED")
    void testExecute_CancellationDuringStepProgress() throws Exception {
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setAssignmentId("assign-cancel-1");
        pkg.setExecutionId("exec-cancel-1");
        pkg.setProjectId("proj-1");
        pkg.setClaimGeneration(2L);

        ExecutionAssignmentPackage.ExecutionConfigurationDto cfg = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        cfg.setBrowserEngine("CHROMIUM");
        cfg.setHeadless(true);
        pkg.setExecutionConfiguration(cfg);

        ExecutionAssignmentPackage.TestStepPayloadDto step1 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step1.setId("step-1");
        step1.setName("Step 1");
        step1.setAction("OPEN_URL");
        step1.setTargetUrl("about:blank");

        ExecutionAssignmentPackage.TestStepPayloadDto step2 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step2.setId("step-2");
        step2.setName("Step 2");
        step2.setAction("OPEN_URL");
        step2.setTargetUrl("about:blank");

        ExecutionAssignmentPackage.TestCasePayloadDto tc = new ExecutionAssignmentPackage.TestCasePayloadDto();
        tc.setId("tc-1");
        tc.setSteps(List.of(step1, step2));
        pkg.setTestCase(tc);

        ActiveAssignmentContext context = new ActiveAssignmentContext(
                "assign-cancel-1", "exec-cancel-1", "inc-1", 2L, pkg, Instant.now().plusSeconds(30)
        );

        StepExecutionResult r1 = new StepExecutionResult("step-1", 1, "Step 1", ActionType.OPEN_URL);
        r1.setStatus(StepExecutionStatus.PASSED);
        when(stepExecutor.executeStep(any(), eq("proj-1"), any(), eq(1), anyInt(), any(), any())).thenReturn(r1);

        // Control plane returns cancellationRequested = true
        when(client.reportAssignmentProgress(eq("assign-cancel-1"), any()))
                .thenReturn(new AssignmentProgressResponseDto(true, true));

        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, context, null);
        future.get(15, TimeUnit.SECONDS);

        assertThat(context.isCancellationRequested()).isTrue();

        // Step 2 should not have been executed via StepExecutor (was skipped)
        verify(stepExecutor, times(1)).executeStep(any(), any(), any(), anyInt(), anyInt(), any(), any());

        // Completion called with CANCELLED
        ArgumentCaptor<AssignmentCompleteRequestDto> captor = ArgumentCaptor.forClass(AssignmentCompleteRequestDto.class);
        verify(client).completeAssignment(eq("assign-cancel-1"), captor.capture());

        AssignmentCompleteRequestDto compReq = captor.getValue();
        assertThat(compReq.getStatus()).isEqualTo("CANCELLED");
        assertThat(compReq.getStepResults()).hasSize(2);
        assertThat(compReq.getStepResults().get(1).getStatus()).isEqualTo(StepExecutionStatus.SKIPPED);
    }

    @Test
    @DisplayName("executeAssignment: SELECT_CUSTOM_OPTION resolves trigger and option objects from assignment package")
    void testExecute_CustomDropdownWithMappedObjectsResolvedOnWorker() throws Exception {
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setAssignmentId("assign-custom-1");
        pkg.setExecutionId("exec-custom-1");
        pkg.setProjectId("proj-1");
        pkg.setClaimGeneration(2L);

        ExecutionAssignmentPackage.ExecutionConfigurationDto cfg = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        cfg.setBrowserEngine("CHROMIUM");
        cfg.setHeadless(true);
        pkg.setExecutionConfiguration(cfg);

        ExecutionAssignmentPackage.TestStepPayloadDto step1 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step1.setId("step-1");
        step1.setName("Select Custom Option");
        step1.setAction("SELECT_CUSTOM_OPTION");
        step1.setParameters(Map.of(
                "triggerObjectId", "obj-trig-1",
                "optionObjectId", "obj-opt-1"
        ));

        ExecutionAssignmentPackage.TestCasePayloadDto tc = new ExecutionAssignmentPackage.TestCasePayloadDto();
        tc.setId("tc-custom-1");
        tc.setSteps(List.of(step1));
        pkg.setTestCase(tc);

        // Map both trigger and option objects in testObjects payload
        ExecutionAssignmentPackage.TestObjectPayloadDto trigObj = new ExecutionAssignmentPackage.TestObjectPayloadDto();
        trigObj.setId("obj-trig-1");
        trigObj.setName("Trigger Element");
        trigObj.setLocators(List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#trigger", 1, true, null)));

        ExecutionAssignmentPackage.TestObjectPayloadDto optObj = new ExecutionAssignmentPackage.TestObjectPayloadDto();
        optObj.setId("obj-opt-1");
        optObj.setName("Option Element");
        optObj.setLocators(List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#option-1", 1, true, null)));

        pkg.setTestObjects(Map.of("obj-trig-1", trigObj, "obj-opt-1", optObj));

        ActiveAssignmentContext context = new ActiveAssignmentContext(
                "assign-custom-1", "exec-custom-1", "inc-1", 2L, pkg, Instant.now().plusSeconds(30)
        );

        StepExecutionResult r1 = new StepExecutionResult("step-1", 1, "Select Custom Option", ActionType.SELECT_CUSTOM_OPTION);
        r1.setStatus(StepExecutionStatus.PASSED);

        ArgumentCaptor<com.openautomate.service.execution.TestObjectResolver> resolverCaptor =
                ArgumentCaptor.forClass(com.openautomate.service.execution.TestObjectResolver.class);

        when(stepExecutor.executeStep(any(), eq("proj-1"), any(), eq(1), anyInt(), resolverCaptor.capture(), any()))
                .thenReturn(r1);

        when(client.reportAssignmentProgress(eq("assign-custom-1"), any()))
                .thenReturn(new AssignmentProgressResponseDto(true, false));

        when(client.completeAssignment(eq("assign-custom-1"), any()))
                .thenReturn(new AssignmentCompleteResponseDto(true, "exec-custom-1", "COMPLETED"));

        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, context, null);
        future.get(15, TimeUnit.SECONDS);

        com.openautomate.service.execution.TestObjectResolver capturedResolver = resolverCaptor.getValue();
        assertThat(capturedResolver).isNotNull();
        assertThat(capturedResolver.resolveObject("obj-trig-1")).isNotNull();
        assertThat(capturedResolver.resolveObject("obj-trig-1").getName()).isEqualTo("Trigger Element");
        assertThat(capturedResolver.resolveObject("obj-opt-1")).isNotNull();
        assertThat(capturedResolver.resolveObject("obj-opt-1").getName()).isEqualTo("Option Element");
    }

    @Test
    @DisplayName("executeAssignment: Download upload failure marks step FAILED with category DOWNLOAD_UPLOAD_FAILED")
    void testExecute_DownloadUploadFailure_MarksStepFailedWithCategory() throws Exception {
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setAssignmentId("assign-dl-fail");
        pkg.setExecutionId("exec-dl-fail");
        pkg.setProjectId("proj-1");
        pkg.setArtifactUploadToken("dl-token-123");
        ExecutionAssignmentPackage.ExecutionConfigurationDto cfg = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        cfg.setBrowserEngine("CHROMIUM");
        cfg.setHeadless(true);
        pkg.setExecutionConfiguration(cfg);

        ExecutionAssignmentPackage.TestStepPayloadDto step1 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step1.setId("step-dl-1");
        step1.setName("Download Report");
        step1.setAction("DOWNLOAD_FILE");
        step1.setParameters(Map.of());

        ExecutionAssignmentPackage.TestCasePayloadDto tc = new ExecutionAssignmentPackage.TestCasePayloadDto();
        tc.setId("tc-dl-1");
        tc.setSteps(List.of(step1));
        pkg.setTestCase(tc);

        ActiveAssignmentContext context = new ActiveAssignmentContext(
                "assign-dl-fail", "exec-dl-fail", "inc-1", 2L, pkg, Instant.now().plusSeconds(30)
        );

        java.nio.file.Path tmpFile = java.nio.file.Files.createTempFile("test-download-", ".pdf");
        java.nio.file.Files.writeString(tmpFile, "dummy PDF content");

        DownloadArtifact dlArtifact = new DownloadArtifact(
                "art-dl-1", "exec-dl-fail", 1, "report.pdf", "report.pdf",
                tmpFile.getFileName().toString(), 18L, "hash123", "application/pdf", "SUCCESS"
        );

        StepExecutionResult r1 = new StepExecutionResult("step-dl-1", 1, "Download Report", ActionType.DOWNLOAD_FILE);
        r1.setStatus(StepExecutionStatus.PASSED);
        r1.setDownloadArtifact(dlArtifact);

        when(stepExecutor.executeStep(any(), eq("proj-1"), any(), eq(1), anyInt(), any(), any()))
                .thenReturn(r1);

        when(client.uploadArtifact(eq("assign-dl-fail"), eq("dl-token-123"), eq("DOWNLOAD"), any(), any(), any(), any(), any(), eq(1), anyInt(), any()))
                .thenReturn(new ArtifactUploadResponseDto("art-dl-1", "exec-dl-fail", "assign-dl-fail", "DOWNLOAD", "report.pdf", 18L, "hash123", "FAILED", false));

        when(client.reportAssignmentProgress(eq("assign-dl-fail"), any()))
                .thenReturn(new AssignmentProgressResponseDto(true, false));

        ArgumentCaptor<AssignmentCompleteRequestDto> completeCaptor = ArgumentCaptor.forClass(AssignmentCompleteRequestDto.class);
        when(client.completeAssignment(eq("assign-dl-fail"), completeCaptor.capture()))
                .thenReturn(new AssignmentCompleteResponseDto(true, "exec-dl-fail", "FAILED"));

        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, context, null);
        future.get(15, TimeUnit.SECONDS);

        AssignmentCompleteRequestDto completed = completeCaptor.getValue();
        assertThat(completed).isNotNull();
        assertThat(completed.getStatus()).isEqualTo("FAILED");
        assertThat(completed.getStepResults()).hasSize(1);
        StepExecutionResult reportedStep = completed.getStepResults().get(0);
        assertThat(reportedStep.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
        assertThat(reportedStep.getFailureDetails()).isNotNull();
        assertThat(reportedStep.getFailureDetails().getErrorCategory()).isEqualTo("DOWNLOAD_UPLOAD_FAILED");

        java.nio.file.Files.deleteIfExists(tmpFile);
    }
}

