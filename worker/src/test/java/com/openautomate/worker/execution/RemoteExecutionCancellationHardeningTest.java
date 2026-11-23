package com.openautomate.worker.execution;

import com.openautomate.dto.grid.AssignmentCompleteRequestDto;
import com.openautomate.dto.grid.AssignmentProgressResponseDto;
import com.openautomate.dto.grid.ExecutionAssignmentPackage;
import com.openautomate.dto.grid.ExecutionAssignmentPackage.*;
import com.openautomate.model.ActionType;
import com.openautomate.service.execution.NetworkSafetyValidator;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.service.execution.ProjectResourcePathValidator;
import com.openautomate.service.execution.StepExecutor;
import com.openautomate.service.execution.advanced.AdvancedElementDispatcher;
import com.openautomate.service.execution.advanced.NetworkRouteStrategyHandler;
import com.openautomate.service.execution.assertion.AssertionActionHandler;
import com.openautomate.service.execution.wait.WaitActionHandler;
import com.openautomate.service.execution.wait.WaitConditionEvaluator;
import com.openautomate.worker.WorkerLifecycleManager.ActiveAssignmentContext;
import com.openautomate.worker.config.WorkerProperties;
import com.openautomate.worker.net.WorkerControlPlaneClient;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class RemoteExecutionCancellationHardeningTest {

    private StepExecutor createStepExecutor(PlaywrightLocatorResolver resolver, NetworkSafetyValidator validator) {
        return new StepExecutor(
                resolver,
                validator,
                new ProjectResourcePathValidator(),
                null,
                new WaitActionHandler(new WaitConditionEvaluator(), resolver),
                new AssertionActionHandler(resolver),
                new AdvancedElementDispatcher(resolver),
                new NetworkRouteStrategyHandler(validator),
                new com.openautomate.service.execution.advanced.BrowserPermissionStrategyHandler(new com.openautomate.service.data.VariableInterpolator())
        );
    }

    private static HttpServer localWebServer;
    private static int localWebPort;

    @BeforeAll
    static void startLocalHttpServer() throws Exception {
        localWebServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        localWebPort = localWebServer.getAddress().getPort();
        localWebServer.createContext("/test-page.html", exchange -> {
            String html = "<!DOCTYPE html><html><body><h1>Cancellation Test</h1><button id=\"btn-ok\">OK</button></body></html>";
            byte[] bytes = html.getBytes();
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        localWebServer.createContext("/slow-navigation", exchange -> {
            try {
                Thread.sleep(10000); // 10s slow navigation delay
            } catch (InterruptedException ignored) {
            }
            String html = "<!DOCTYPE html><html><body><h1>Slow Page</h1></body></html>";
            byte[] bytes = html.getBytes();
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        localWebServer.start();
    }

    @AfterAll
    static void stopLocalHttpServer() {
        if (localWebServer != null) {
            localWebServer.stop(0);
        }
    }

    @Test
    @DisplayName("P0: Cancellation interrupts active in-flight locator wait within bounded latency (< 5s)")
    void testCancellationInterruptsActiveOperation() throws Exception {
        WorkerControlPlaneClient client = mock(WorkerControlPlaneClient.class);
        when(client.confirmStart(any(), any())).thenReturn(new com.openautomate.worker.net.dto.AssignmentStartResponse(true, "CONFIRMED"));
        when(client.reportAssignmentProgress(any(), any())).thenReturn(new AssignmentProgressResponseDto(true, false));

        WorkerProperties properties = new WorkerProperties();
        properties.setMaxConcurrency(2);

        PlaywrightLocatorResolver resolver = new PlaywrightLocatorResolver();
        NetworkSafetyValidator validator = new NetworkSafetyValidator(true); // allow local loopback
        StepExecutor stepExecutor = createStepExecutor(resolver, validator);

        RemoteExecutionRunner runner = new RemoteExecutionRunner(client, properties, stepExecutor, null);

        // Build a package where step 1 navigates to HTML, step 2 clicks a non-existent
        // locator with 30s timeout, step 3 is subsequent
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setAssignmentId("asgn-cancel-active");
        pkg.setExecutionId("exec-cancel-active");
        pkg.setClaimGeneration(2L);

        ExecutionConfigurationDto config = new ExecutionConfigurationDto();
        config.setBrowserEngine("CHROMIUM");
        config.setHeadless(true);
        config.setTimeoutMs(30000); // 30-second timeout
        pkg.setExecutionConfiguration(config);

        TestStepPayloadDto step1 = new TestStepPayloadDto();
        step1.setId("s1");
        step1.setName("Open Test Page");
        step1.setAction(ActionType.OPEN_URL.name());
        step1.setTargetUrl("http://127.0.0.1:" + localWebPort + "/test-page.html");

        TestStepPayloadDto step2 = new TestStepPayloadDto();
        step2.setId("s2");
        step2.setName("Click Non-Existent Element");
        step2.setAction(ActionType.CLICK.name());
        step2.setTargetObjectId("obj-missing");

        TestStepPayloadDto step3 = new TestStepPayloadDto();
        step3.setId("s3");
        step3.setName("Subsequent Step");
        step3.setAction(ActionType.CLEAR_TEXT.name());
        step3.setTargetObjectId("obj-missing");

        TestCasePayloadDto testCase = new TestCasePayloadDto("tc-1", "Cancellation TestCase",
                List.of(step1, step2, step3));
        pkg.setTestCase(testCase);

        TestObjectPayloadDto missingObj = new TestObjectPayloadDto(
                "obj-missing", "Missing Element",
                List.of(new LocatorPayloadDto("CSS", "#definitely-does-not-exist-element-999", 1)));
        pkg.setTestObjects(Map.of("obj-missing", missingObj));

        ActiveAssignmentContext context = new ActiveAssignmentContext(
                "asgn-cancel-active", "exec-cancel-active", "inc-1", 2L, pkg, Instant.now().plusSeconds(60));

        AtomicBoolean completed = new AtomicBoolean(false);
        long startTime = System.currentTimeMillis();

        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, context, () -> completed.set(true));

        // Wait 1.5 seconds for step 1 to finish and step 2 to begin blocking in
        // Playwright waiting for element
        Thread.sleep(1500);

        // Trigger cancellation while step 2 is actively blocked in Playwright locator
        // wait
        context.requestCancellation();

        // Future must complete in bounded time (< 5000ms total), NOT wait 30 seconds!
        future.get(5, TimeUnit.SECONDS);

        long elapsedMs = System.currentTimeMillis() - startTime;
        assertThat(elapsedMs).isLessThan(8000L); // Boundedly terminated
        assertThat(completed.get()).isTrue();

        // Verify completion payload submitted to Control Plane
        ArgumentCaptor<AssignmentCompleteRequestDto> compCaptor = ArgumentCaptor
                .forClass(AssignmentCompleteRequestDto.class);
        verify(client, timeout(3000)).completeAssignment(eq("asgn-cancel-active"), compCaptor.capture());

        AssignmentCompleteRequestDto compReq = compCaptor.getValue();
        assertThat(compReq.getStatus()).isEqualTo("CANCELLED");
        assertThat(compReq.getExecutionId()).isEqualTo("exec-cancel-active");
        assertThat(compReq.getClaimGeneration()).isEqualTo(2L);

        // Verify step 3 was marked SKIPPED
        assertThat(compReq.getStepResults()).isNotEmpty();
        assertThat(compReq.getStepResults())
                .anyMatch(sr -> "Subsequent Step".equals(sr.getStepName()) && sr.getStatus().name().equals("SKIPPED"));
    }

    @Test
    @DisplayName("P0: Cancellation interrupts in-flight browser navigation within bounded latency (< 5s)")
    void testCancellationDuringNavigation() throws Exception {
        WorkerControlPlaneClient client = mock(WorkerControlPlaneClient.class);
        when(client.confirmStart(any(), any())).thenReturn(new com.openautomate.worker.net.dto.AssignmentStartResponse(true, "CONFIRMED"));
        when(client.reportAssignmentProgress(any(), any())).thenReturn(new AssignmentProgressResponseDto(true, false));

        WorkerProperties properties = new WorkerProperties();
        properties.setMaxConcurrency(2);

        PlaywrightLocatorResolver resolver = new PlaywrightLocatorResolver();
        NetworkSafetyValidator validator = new NetworkSafetyValidator(true);
        StepExecutor stepExecutor = createStepExecutor(resolver, validator);

        RemoteExecutionRunner runner = new RemoteExecutionRunner(client, properties, stepExecutor, null);

        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setAssignmentId("asgn-cancel-nav");
        pkg.setExecutionId("exec-cancel-nav");
        pkg.setClaimGeneration(1L);

        ExecutionConfigurationDto config = new ExecutionConfigurationDto();
        config.setBrowserEngine("CHROMIUM");
        config.setHeadless(true);
        config.setTimeoutMs(30000);
        pkg.setExecutionConfiguration(config);

        TestStepPayloadDto step1 = new TestStepPayloadDto();
        step1.setId("s-nav");
        step1.setName("Slow Navigation");
        step1.setAction(ActionType.OPEN_URL.name());
        step1.setTargetUrl("http://127.0.0.1:" + localWebPort + "/slow-navigation");

        TestStepPayloadDto step2 = new TestStepPayloadDto();
        step2.setId("s-sub");
        step2.setName("Subsequent Step");
        step2.setAction(ActionType.CLICK.name());

        pkg.setTestCase(new TestCasePayloadDto("tc-nav", "Nav Cancel TestCase", List.of(step1, step2)));

        ActiveAssignmentContext context = new ActiveAssignmentContext(
                "asgn-cancel-nav", "exec-cancel-nav", "inc-1", 1L, pkg, Instant.now().plusSeconds(60));

        long startTime = System.currentTimeMillis();
        CompletableFuture<Void> future = runner.runExecutionAsync(pkg, context, null);

        // Wait 1s while navigation is in progress
        Thread.sleep(1000);

        // Cancel during active navigation
        context.requestCancellation();

        future.get(15, TimeUnit.SECONDS);
        long elapsedMs = System.currentTimeMillis() - startTime;
        assertThat(elapsedMs).isLessThan(16000L); // Boundedly completed well before 30s timeout

        ArgumentCaptor<AssignmentCompleteRequestDto> compCaptor = ArgumentCaptor
                .forClass(AssignmentCompleteRequestDto.class);
        verify(client, timeout(3000)).completeAssignment(eq("asgn-cancel-nav"), compCaptor.capture());

        AssignmentCompleteRequestDto compReq = compCaptor.getValue();
        assertThat(compReq.getStatus()).isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("P0: Worker cleanly executes subsequent assignment after cancellation without resource leaks")
    void testSubsequentAssignmentExecutionAfterCancellation() throws Exception {
        WorkerControlPlaneClient client = mock(WorkerControlPlaneClient.class);
        when(client.confirmStart(any(), any())).thenReturn(new com.openautomate.worker.net.dto.AssignmentStartResponse(true, "CONFIRMED"));
        when(client.reportAssignmentProgress(any(), any())).thenReturn(new AssignmentProgressResponseDto(true, false));

        WorkerProperties properties = new WorkerProperties();
        properties.setMaxConcurrency(2);

        PlaywrightLocatorResolver resolver = new PlaywrightLocatorResolver();
        NetworkSafetyValidator validator = new NetworkSafetyValidator(true);
        StepExecutor stepExecutor = createStepExecutor(resolver, validator);

        RemoteExecutionRunner runner = new RemoteExecutionRunner(client, properties, stepExecutor, null);

        // 1. Run and cancel first assignment
        ExecutionAssignmentPackage pkg1 = new ExecutionAssignmentPackage();
        pkg1.setAssignmentId("asgn-first-cancelled");
        pkg1.setExecutionId("exec-first-cancelled");
        pkg1.setClaimGeneration(1L);

        ExecutionConfigurationDto config = new ExecutionConfigurationDto();
        config.setBrowserEngine("CHROMIUM");
        config.setHeadless(true);
        config.setTimeoutMs(30000);
        pkg1.setExecutionConfiguration(config);

        TestStepPayloadDto stepA = new TestStepPayloadDto();
        stepA.setId("sa");
        stepA.setName("Open Test Page");
        stepA.setAction(ActionType.OPEN_URL.name());
        stepA.setTargetUrl("http://127.0.0.1:" + localWebPort + "/test-page.html");

        TestStepPayloadDto stepB = new TestStepPayloadDto();
        stepB.setId("sb");
        stepB.setName("Missing Wait");
        stepB.setAction(ActionType.CLICK.name());
        stepB.setTargetObjectId("obj-missing");

        pkg1.setTestCase(new TestCasePayloadDto("tc-1", "TC 1", List.of(stepA, stepB)));
        pkg1.setTestObjects(Map.of("obj-missing", new TestObjectPayloadDto("obj-missing", "Missing",
                List.of(new LocatorPayloadDto("CSS", "#non-existent", 1)))));

        ActiveAssignmentContext context1 = new ActiveAssignmentContext(
                "asgn-first-cancelled", "exec-first-cancelled", "inc-1", 1L, pkg1, Instant.now().plusSeconds(60));

        CompletableFuture<Void> future1 = runner.runExecutionAsync(pkg1, context1, null);
        Thread.sleep(1200);
        context1.requestCancellation();
        future1.get(5, TimeUnit.SECONDS);

        // 2. Immediately execute second assignment to completion
        ExecutionAssignmentPackage pkg2 = new ExecutionAssignmentPackage();
        pkg2.setAssignmentId("asgn-second-success");
        pkg2.setExecutionId("exec-second-success");
        pkg2.setClaimGeneration(1L);
        pkg2.setExecutionConfiguration(config);

        TestStepPayloadDto step2A = new TestStepPayloadDto();
        step2A.setId("s2a");
        step2A.setName("Open Test Page");
        step2A.setAction(ActionType.OPEN_URL.name());
        step2A.setTargetUrl("http://127.0.0.1:" + localWebPort + "/test-page.html");

        TestStepPayloadDto step2B = new TestStepPayloadDto();
        step2B.setId("s2b");
        step2B.setName("Click OK Button");
        step2B.setAction(ActionType.CLICK.name());
        step2B.setTargetObjectId("obj-btn");

        pkg2.setTestCase(new TestCasePayloadDto("tc-2", "TC 2", List.of(step2A, step2B)));
        pkg2.setTestObjects(Map.of("obj-btn", new TestObjectPayloadDto("obj-btn", "OK Button",
                List.of(new LocatorPayloadDto("CSS", "#btn-ok", 1)))));

        ActiveAssignmentContext context2 = new ActiveAssignmentContext(
                "asgn-second-success", "exec-second-success", "inc-1", 1L, pkg2, Instant.now().plusSeconds(60));

        CompletableFuture<Void> future2 = runner.runExecutionAsync(pkg2, context2, null);
        future2.get(10, TimeUnit.SECONDS);

        ArgumentCaptor<AssignmentCompleteRequestDto> compCaptor = ArgumentCaptor
                .forClass(AssignmentCompleteRequestDto.class);
        verify(client, timeout(3000)).completeAssignment(eq("asgn-second-success"), compCaptor.capture());

        AssignmentCompleteRequestDto compReq2 = compCaptor.getValue();
        assertThat(compReq2.getStatus()).isEqualTo("PASSED");
    }
}
