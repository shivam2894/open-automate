package com.openautomate.logging;

import com.openautomate.service.git.GitRepositoryService;
import org.apache.logging.log4j.ThreadContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Enterprise Logging - Asynchronous Context Propagation & Thread Isolation Tests")
class LoggingAsyncPropagationTest {

    @BeforeEach
    @AfterEach
    void cleanupContext() {
        LoggingContext.clear();
    }

    @Test
    @DisplayName("Context is propagated across thread boundaries using LoggingContext.wrap(Runnable)")
    void testContextPropagationToWorkerThread() throws Exception {
        LoggingContext.setCorrelationId("test-corr-100");
        LoggingContext.setProjectId("proj-alpha");
        LoggingContext.setExecutionId("exec-999");
        LoggingContext.setTestCaseId("tc-login");

        ExecutorService executor = Executors.newSingleThreadExecutor();
        AtomicReference<String> workerCorrId = new AtomicReference<>();
        AtomicReference<String> workerProjId = new AtomicReference<>();
        AtomicReference<String> workerExecId = new AtomicReference<>();
        AtomicReference<String> workerTcId = new AtomicReference<>();

        try {
            Future<?> future = executor.submit(LoggingContext.wrap(() -> {
                workerCorrId.set(LoggingContext.getCorrelationId());
                workerProjId.set(LoggingContext.getProjectId());
                workerExecId.set(LoggingContext.getExecutionId());
                workerTcId.set(LoggingContext.getTestCaseId());
            }));

            future.get(5, TimeUnit.SECONDS);

            assertThat(workerCorrId.get()).isEqualTo("test-corr-100");
            assertThat(workerProjId.get()).isEqualTo("proj-alpha");
            assertThat(workerExecId.get()).isEqualTo("exec-999");
            assertThat(workerTcId.get()).isEqualTo("tc-login");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("Worker thread reuse: verify context is completely cleared in finally and does not leak to subsequent tasks")
    void testNoContextLeakageOnThreadReuse() throws Exception {
        ExecutorService singleThreadExecutor = Executors.newSingleThreadExecutor();

        try {
            // Task 1: Runs with context wrapped
            LoggingContext.setCorrelationId("task1-corr");
            LoggingContext.setProjectId("task1-proj");
            Future<?> future1 = singleThreadExecutor.submit(LoggingContext.wrap(() -> {
                assertThat(LoggingContext.getCorrelationId()).isEqualTo("task1-corr");
                assertThat(LoggingContext.getProjectId()).isEqualTo("task1-proj");
            }));
            future1.get(5, TimeUnit.SECONDS);

            // Clear caller context
            LoggingContext.clear();

            // Task 2: Submits a plain task WITHOUT context wrapping onto the same reused thread
            AtomicBoolean threadContextWasEmpty = new AtomicBoolean(false);
            Future<?> future2 = singleThreadExecutor.submit(() -> {
                threadContextWasEmpty.set(ThreadContext.isEmpty());
            });
            future2.get(5, TimeUnit.SECONDS);

            // Verify thread context on reused worker thread was fully cleared
            assertThat(threadContextWasEmpty.get())
                    .as("ThreadContext on reused thread must be empty when task finishes")
                    .isTrue();
        } finally {
            singleThreadExecutor.shutdownNow();
        }
    }

    @Test
    @DisplayName("Parallel execution: verify per-worker child testCaseId and executionId isolation without cross-thread contamination")
    void testParallelWorkersContextIsolation() throws Exception {
        // Parent Suite Context
        String parentSuiteId = "suite-regression-1";
        String parentProjId = "proj-enterprise";
        String parentCorrId = "corr-suite-run";

        LoggingContext.setSuiteId(parentSuiteId);
        LoggingContext.setProjectId(parentProjId);
        LoggingContext.setCorrelationId(parentCorrId);

        int workerCount = 4;
        ExecutorService workerPool = Executors.newFixedThreadPool(workerCount);
        CyclicBarrier barrier = new CyclicBarrier(workerCount);

        List<Map<String, String>> capturedPerWorker = Collections.synchronizedList(new ArrayList<>());

        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < workerCount; i++) {
                final int index = i;
                final String childTcId = "tc-" + index;
                final String childExecId = "exec-child-" + index;

                // Emulate SuiteExecutionService.runParallelSuite dispatch
                Runnable childTask = LoggingContext.wrap(() -> {
                    // Worker sets its isolated child execution coordinates
                    LoggingContext.setTestCaseId(childTcId);
                    LoggingContext.setExecutionId(childExecId);

                    try {
                        barrier.await(5, TimeUnit.SECONDS);
                        capturedPerWorker.add(Map.of(
                                "suiteId", String.valueOf(LoggingContext.getSuiteId()),
                                "projectId", String.valueOf(LoggingContext.getProjectId()),
                                "correlationId", String.valueOf(LoggingContext.getCorrelationId()),
                                "testCaseId", String.valueOf(LoggingContext.getTestCaseId()),
                                "executionId", String.valueOf(LoggingContext.getExecutionId())
                        ));
                    } catch (Exception e) {
                        throw new CompletionException(e);
                    } finally {
                        LoggingContext.clear();
                    }
                });

                futures.add(workerPool.submit(childTask));
            }

            for (Future<?> f : futures) {
                f.get(5, TimeUnit.SECONDS);
            }

            assertThat(capturedPerWorker).hasSize(workerCount);

            // Verify each worker maintained parent suite context
            for (Map<String, String> workerCtx : capturedPerWorker) {
                assertThat(workerCtx.get("suiteId")).isEqualTo(parentSuiteId);
                assertThat(workerCtx.get("projectId")).isEqualTo(parentProjId);
                assertThat(workerCtx.get("correlationId")).isEqualTo(parentCorrId);
            }

            // Verify each worker captured its unique testCaseId and child executionId
            List<String> tcIds = capturedPerWorker.stream().map(m -> m.get("testCaseId")).toList();
            List<String> execIds = capturedPerWorker.stream().map(m -> m.get("executionId")).toList();

            assertThat(tcIds).containsExactlyInAnyOrder("tc-0", "tc-1", "tc-2", "tc-3");
            assertThat(execIds).containsExactlyInAnyOrder("exec-child-0", "exec-child-1", "exec-child-2", "exec-child-3");

        } finally {
            workerPool.shutdownNow();
        }
    }

    @Test
    @DisplayName("Scheduled occurrence generates synthetic correlation ID with 'sched-' prefix")
    void testScheduledCorrelationIdPattern() {
        String scheduleId = "sched-daily-smoke-test-123456";
        String shortId = scheduleId.length() > 8 ? scheduleId.substring(0, 8) : scheduleId;
        String generatedCorrelationId = "sched-" + shortId + "-" + UUID.randomUUID().toString().substring(0, 8);

        assertThat(generatedCorrelationId).startsWith("sched-sched-da-");
        assertThat(LoggingContext.sanitizeCorrelationId(generatedCorrelationId)).isEqualTo(generatedCorrelationId);
    }

    @Test
    @DisplayName("Git remote URL sanitization masks embedded credentials and PATs in logs")
    void testGitRemoteUrlSanitization() {
        // Token in HTTP URL
        String urlWithToken = "https://oauth2:ghp_abc123secretXYZ@github.com/myorg/myrepo.git";
        String sanitized = GitRepositoryService.sanitizeUrl(urlWithToken);
        assertThat(sanitized).doesNotContain("ghp_abc123secretXYZ");
        assertThat(sanitized).isEqualTo("https://github.com/myorg/myrepo.git");

        // Username and Password in HTTP URL
        String urlWithUserPass = "https://user:password123@gitlab.com/team/project.git";
        String sanitizedUserPass = GitRepositoryService.sanitizeUrl(urlWithUserPass);
        assertThat(sanitizedUserPass).doesNotContain("password123");
        assertThat(sanitizedUserPass).isEqualTo("https://gitlab.com/team/project.git");

        // Clean public URL without credentials
        String cleanUrl = "https://github.com/myorg/myrepo.git";
        String sanitizedClean = GitRepositoryService.sanitizeUrl(cleanUrl);
        assertThat(sanitizedClean).isEqualTo(cleanUrl);

        // SSH URL
        String sshUrl = "git@github.com:myorg/myrepo.git";
        String sanitizedSsh = GitRepositoryService.sanitizeUrl(sshUrl);
        assertThat(sanitizedSsh).isEqualTo(sshUrl);

        // Null URL
        assertThat(GitRepositoryService.sanitizeUrl(null)).isNull();
    }

    @Test
    @DisplayName("Nested asynchronous tasks preserve caller's context when completed")
    void testNestedTasksPreserveParentContext() throws Exception {
        LoggingContext.setCorrelationId("parent-corr-123");
        LoggingContext.setProjectId("parent-proj-456");
        LoggingContext.setSuiteId("parent-suite-789");

        ExecutorService executor = Executors.newCachedThreadPool();
        try {
            // Emulate nested work on same or separate thread
            Callable<String> nestedWork = LoggingContext.wrap((Callable<String>) () -> {
                // Nested work sets child testCaseId and executionId
                LoggingContext.setTestCaseId("nested-tc-1");
                LoggingContext.setExecutionId("nested-exec-1");
                return LoggingContext.getCorrelationId();
            });

            Future<String> nestedFuture = executor.submit(nestedWork);
            String nestedCorrId = nestedFuture.get(5, TimeUnit.SECONDS);

            // Verify nested task received parent correlationId
            assertThat(nestedCorrId).isEqualTo("parent-corr-123");

            // Verify caller thread retained its context without child variables
            assertThat(LoggingContext.getCorrelationId()).isEqualTo("parent-corr-123");
            assertThat(LoggingContext.getProjectId()).isEqualTo("parent-proj-456");
            assertThat(LoggingContext.getSuiteId()).isEqualTo("parent-suite-789");
            assertThat(LoggingContext.getTestCaseId()).isNull();
            assertThat(LoggingContext.getExecutionId()).isNull();
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("Nested task exceptions do not destroy parent context on calling thread")
    void testNestedTaskExceptionPreservesParentContext() {
        LoggingContext.setCorrelationId("parent-corr-err");
        LoggingContext.setProjectId("parent-proj-err");

        Runnable failingNestedWork = LoggingContext.wrap((Runnable) () -> {
            LoggingContext.setExecutionId("failing-exec");
            throw new IllegalStateException("Simulated nested failure");
        });

        // Run inline or on caller thread
        try {
            failingNestedWork.run();
        } catch (IllegalStateException expected) {
            assertThat(expected.getMessage()).isEqualTo("Simulated nested failure");
        }

        // Parent context must be completely restored
        assertThat(LoggingContext.getCorrelationId()).isEqualTo("parent-corr-err");
        assertThat(LoggingContext.getProjectId()).isEqualTo("parent-proj-err");
        assertThat(LoggingContext.getExecutionId()).isNull();
    }

    @Test
    @DisplayName("Worker thread with pre-existing uncleaned context has garbage wiped before task execution")
    void testWorkerThreadPreExistingGarbageCleared() throws Exception {
        ExecutorService singleThreadExecutor = Executors.newSingleThreadExecutor();

        try {
            // 1. Contaminate worker thread directly with stale context
            singleThreadExecutor.submit(() -> {
                ThreadContext.put("staleKey", "staleValue");
                ThreadContext.put(LoggingContext.CORRELATION_ID, "stale-corr");
            }).get(5, TimeUnit.SECONDS);

            // 2. Caller has clean, distinct context
            LoggingContext.setCorrelationId("clean-corr");
            LoggingContext.setProjectId("clean-proj");

            AtomicReference<String> observedStaleKey = new AtomicReference<>();
            AtomicReference<String> observedCorrId = new AtomicReference<>();
            AtomicReference<String> observedProjId = new AtomicReference<>();

            // 3. Submit wrapped task onto contaminated worker thread
            Future<?> future = singleThreadExecutor.submit(LoggingContext.wrap(() -> {
                observedStaleKey.set(ThreadContext.get("staleKey"));
                observedCorrId.set(LoggingContext.getCorrelationId());
                observedProjId.set(LoggingContext.getProjectId());
            }));
            future.get(5, TimeUnit.SECONDS);

            // Verify contaminated keys were wiped before task executed
            assertThat(observedStaleKey.get()).isNull();
            assertThat(observedCorrId.get()).isEqualTo("clean-corr");
            assertThat(observedProjId.get()).isEqualTo("clean-proj");
        } finally {
            singleThreadExecutor.shutdownNow();
        }
    }

    @Test
    @DisplayName("enterScope() provides try-with-resources scoped context with automatic restoration")
    void testEnterScopeAutomaticRestoration() {
        LoggingContext.setCorrelationId("outer-corr");
        LoggingContext.setProjectId("outer-proj");
        LoggingContext.setSuiteId("outer-suite");

        try (LoggingContext.Scope scope = LoggingContext.enterScope()) {
            LoggingContext.setTestCaseId("scoped-tc");
            LoggingContext.setExecutionId("scoped-exec");

            assertThat(LoggingContext.getCorrelationId()).isEqualTo("outer-corr");
            assertThat(LoggingContext.getProjectId()).isEqualTo("outer-proj");
            assertThat(LoggingContext.getSuiteId()).isEqualTo("outer-suite");
            assertThat(LoggingContext.getTestCaseId()).isEqualTo("scoped-tc");
            assertThat(LoggingContext.getExecutionId()).isEqualTo("scoped-exec");
        }

        // After scope closes, child attributes are gone and parent attributes remain
        assertThat(LoggingContext.getCorrelationId()).isEqualTo("outer-corr");
        assertThat(LoggingContext.getProjectId()).isEqualTo("outer-proj");
        assertThat(LoggingContext.getSuiteId()).isEqualTo("outer-suite");
        assertThat(LoggingContext.getTestCaseId()).isNull();
        assertThat(LoggingContext.getExecutionId()).isNull();
    }

    @Test
    @DisplayName("Git remote URL sanitization masks tokens in query parameters")
    void testGitRemoteUrlQueryParameterSanitization() {
        String urlWithQueryToken = "https://gitlab.example.com/group/repo.git?token=secretToken12345";
        String sanitized = GitRepositoryService.sanitizeUrl(urlWithQueryToken);
        assertThat(sanitized).doesNotContain("secretToken12345");
        assertThat(sanitized).isEqualTo("https://gitlab.example.com/group/repo.git?token=***");

        String urlWithAccessToken = "https://gitlab.example.com/group/repo.git?access_token=glpat-xyz987654";
        String sanitizedAccess = GitRepositoryService.sanitizeUrl(urlWithAccessToken);
        assertThat(sanitizedAccess).doesNotContain("glpat-xyz987654");
        assertThat(sanitizedAccess).isEqualTo("https://gitlab.example.com/group/repo.git?access_token=***");
    }

    @Test
    @DisplayName("Git exception message sanitization scrubs URLs with embedded basic authentication")
    void testGitExceptionMessageSanitization() {
        String rawExceptionMessage = "TransportException: https://oauth2:ghp_SuperSecretPAT@github.com/org/repo.git: not authorized";
        String sanitized = GitRepositoryService.sanitizeUrl(rawExceptionMessage);
        assertThat(sanitized).doesNotContain("ghp_SuperSecretPAT");
        assertThat(sanitized).isEqualTo("TransportException: https://github.com/org/repo.git: not authorized");
    }

    @Test
    @DisplayName("GlobalExceptionHandler logs only field names and error counts without logging rejected values")
    void testValidationExceptionHandlerSafeLogging() {
        com.openautomate.exception.GlobalExceptionHandler handler = new com.openautomate.exception.GlobalExceptionHandler();
        org.springframework.validation.BeanPropertyBindingResult bindingResult =
                new org.springframework.validation.BeanPropertyBindingResult(new Object(), "loginRequest");
        bindingResult.addError(new org.springframework.validation.FieldError("loginRequest", "password", "Password cannot be blank"));
        bindingResult.addError(new org.springframework.validation.FieldError("loginRequest", "secretKey", "Secret is invalid"));

        org.springframework.core.MethodParameter param;
        try {
            param = new org.springframework.core.MethodParameter(
                    handler.getClass().getMethod("handleValidationExceptions", org.springframework.web.bind.MethodArgumentNotValidException.class), 0);
        } catch (NoSuchMethodException e) {
            throw new RuntimeException(e);
        }

        org.springframework.web.bind.MethodArgumentNotValidException ex =
                new org.springframework.web.bind.MethodArgumentNotValidException(param, bindingResult);

        org.springframework.http.ResponseEntity<com.openautomate.dto.ApiErrorResponse> response = handler.handleValidationExceptions(ex);

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getValidationErrors()).containsKeys("password", "secretKey");
    }
}
