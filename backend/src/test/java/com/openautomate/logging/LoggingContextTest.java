package com.openautomate.logging;

import org.apache.logging.log4j.ThreadContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

class LoggingContextTest {

    @BeforeEach
    @AfterEach
    void cleanContext() {
        LoggingContext.clear();
    }

    @Test
    @DisplayName("Sanitize valid correlation ID retains exact value")
    void sanitizeValidCorrelationId() {
        String validId = "req-123_456-abc";
        String sanitized = LoggingContext.sanitizeCorrelationId(validId);
        assertThat(sanitized).isEqualTo(validId);
    }

    @Test
    @DisplayName("Sanitize null or blank correlation ID generates valid UUID")
    void sanitizeNullOrBlankCorrelationId() {
        String fromNull = LoggingContext.sanitizeCorrelationId(null);
        assertThat(fromNull).isNotBlank();
        assertThat(UUID.fromString(fromNull)).isNotNull();

        String fromBlank = LoggingContext.sanitizeCorrelationId("   ");
        assertThat(fromBlank).isNotBlank();
        assertThat(UUID.fromString(fromBlank)).isNotNull();
    }

    @Test
    @DisplayName("Sanitize CRLF injection candidate replaces it with secure UUID")
    void sanitizeCrlfInjectionCandidate() {
        String malicious = "req-123\r\nInjected: Header\nFake-Log";
        String sanitized = LoggingContext.sanitizeCorrelationId(malicious);
        assertThat(sanitized).doesNotContain("\r");
        assertThat(sanitized).doesNotContain("\n");
        assertThat(sanitized).doesNotContain("Injected");
        assertThat(UUID.fromString(sanitized)).isNotNull();
    }

    @Test
    @DisplayName("Sanitize excessively long correlation ID replaces it with UUID")
    void sanitizeExcessivelyLongCorrelationId() {
        String tooLong = "a".repeat(65);
        String sanitized = LoggingContext.sanitizeCorrelationId(tooLong);
        assertThat(sanitized).isNotEqualTo(tooLong);
        assertThat(UUID.fromString(sanitized)).isNotNull();
    }

    @Test
    @DisplayName("Set and get attributes updates Log4j ThreadContext")
    void setAndGetAttributes() {
        LoggingContext.setCorrelationId("corr-999");
        LoggingContext.setProjectId("proj-1");
        LoggingContext.setTestCaseId("tc-1");
        LoggingContext.setSuiteId("suite-1");
        LoggingContext.setExecutionId("exec-1");
        LoggingContext.setNodeId("node-2");
        LoggingContext.setUserId("user-1");

        assertThat(LoggingContext.getCorrelationId()).isEqualTo("corr-999");
        assertThat(LoggingContext.getProjectId()).isEqualTo("proj-1");
        assertThat(LoggingContext.getTestCaseId()).isEqualTo("tc-1");
        assertThat(LoggingContext.getSuiteId()).isEqualTo("suite-1");
        assertThat(LoggingContext.getExecutionId()).isEqualTo("exec-1");
        assertThat(LoggingContext.getNodeId()).isEqualTo("node-2");
        assertThat(LoggingContext.getUserId()).isEqualTo("user-1");

        // Verify direct ThreadContext view
        assertThat(ThreadContext.get(LoggingContext.CORRELATION_ID)).isEqualTo("corr-999");
        assertThat(ThreadContext.get(LoggingContext.PROJECT_ID)).isEqualTo("proj-1");

        // Clear
        LoggingContext.clear();
        assertThat(LoggingContext.getCorrelationId()).isNull();
        assertThat(LoggingContext.getProjectId()).isNull();
        assertThat(ThreadContext.isEmpty()).isTrue();
    }

    @Test
    @DisplayName("wrap(Runnable) safely propagates context across thread boundary without leaking")
    void wrapRunnablePropagatesContext() throws Exception {
        LoggingContext.setCorrelationId("async-corr-1");
        LoggingContext.setProjectId("async-proj-1");

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            CountDownLatch latch = new CountDownLatch(1);
            String[] captured = new String[2];

            Runnable wrapped = LoggingContext.wrap(() -> {
                captured[0] = LoggingContext.getCorrelationId();
                captured[1] = LoggingContext.getProjectId();
                latch.countDown();
            });

            executor.submit(wrapped);
            boolean completed = latch.await(2, TimeUnit.SECONDS);
            assertThat(completed).isTrue();

            assertThat(captured[0]).isEqualTo("async-corr-1");
            assertThat(captured[1]).isEqualTo("async-proj-1");

            // Verify worker thread has cleared context after task execution
            Future<Boolean> emptyCheck = executor.submit(() -> ThreadContext.isEmpty());
            assertThat(emptyCheck.get(1, TimeUnit.SECONDS)).isTrue();
        } finally {
            executor.shutdownNow();
        }
    }
}
