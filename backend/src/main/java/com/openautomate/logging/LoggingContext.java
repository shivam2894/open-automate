package com.openautomate.logging;

import org.apache.logging.log4j.ThreadContext;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Enterprise Logging Context Utility (Phase 1).
 *
 * Provides thread-safe management, sanitization, and propagation of structured
 * diagnostic context attributes (Correlation ID, Project ID, Execution ID, etc.)
 * backed by Log4j 2's ThreadContext.
 */
public final class LoggingContext {

    public static final String CORRELATION_ID = "correlationId";
    public static final String PROJECT_ID = "projectId";
    public static final String TEST_CASE_ID = "testCaseId";
    public static final String SUITE_ID = "suiteId";
    public static final String EXECUTION_ID = "executionId";
    public static final String NODE_ID = "nodeId";
    public static final String USER_ID = "userId";

    private static final int MAX_CORRELATION_ID_LENGTH = 64;
    private static final Pattern SAFE_CORRELATION_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_\\-]+$");

    private LoggingContext() {
        // Utility class
    }

    /**
     * Sanitizes an incoming correlation ID candidate.
     * Prevents CRLF / log injection and bounds size.
     * If invalid or blank, generates a fresh random UUID string.
     */
    public static String sanitizeCorrelationId(String candidate) {
        if (candidate == null) {
            return UUID.randomUUID().toString();
        }
        String trimmed = candidate.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_CORRELATION_ID_LENGTH) {
            return UUID.randomUUID().toString();
        }
        if (!SAFE_CORRELATION_ID_PATTERN.matcher(trimmed).matches()) {
            return UUID.randomUUID().toString();
        }
        return trimmed;
    }

    public static void setCorrelationId(String correlationId) {
        if (correlationId != null) {
            ThreadContext.put(CORRELATION_ID, sanitizeCorrelationId(correlationId));
        } else {
            ThreadContext.remove(CORRELATION_ID);
        }
    }

    public static String getCorrelationId() {
        return ThreadContext.get(CORRELATION_ID);
    }

    public static void setProjectId(String projectId) {
        if (projectId != null) {
            ThreadContext.put(PROJECT_ID, projectId.trim());
        } else {
            ThreadContext.remove(PROJECT_ID);
        }
    }

    public static String getProjectId() {
        return ThreadContext.get(PROJECT_ID);
    }

    public static void setTestCaseId(String testCaseId) {
        if (testCaseId != null) {
            ThreadContext.put(TEST_CASE_ID, testCaseId.trim());
        } else {
            ThreadContext.remove(TEST_CASE_ID);
        }
    }

    public static String getTestCaseId() {
        return ThreadContext.get(TEST_CASE_ID);
    }

    public static void setSuiteId(String suiteId) {
        if (suiteId != null) {
            ThreadContext.put(SUITE_ID, suiteId.trim());
        } else {
            ThreadContext.remove(SUITE_ID);
        }
    }

    public static String getSuiteId() {
        return ThreadContext.get(SUITE_ID);
    }

    public static void setExecutionId(String executionId) {
        if (executionId != null) {
            ThreadContext.put(EXECUTION_ID, executionId.trim());
        } else {
            ThreadContext.remove(EXECUTION_ID);
        }
    }

    public static String getExecutionId() {
        return ThreadContext.get(EXECUTION_ID);
    }

    public static void setNodeId(String nodeId) {
        if (nodeId != null) {
            ThreadContext.put(NODE_ID, nodeId.trim());
        } else {
            ThreadContext.remove(NODE_ID);
        }
    }

    public static String getNodeId() {
        return ThreadContext.get(NODE_ID);
    }

    public static void setUserId(String userId) {
        if (userId != null) {
            ThreadContext.put(USER_ID, userId.trim());
        } else {
            ThreadContext.remove(USER_ID);
        }
    }

    public static String getUserId() {
        return ThreadContext.get(USER_ID);
    }

    /**
     * Clears all attributes in the current thread's logging context.
     * Guaranteed to prevent thread-local memory leaks.
     */
    public static void clear() {
        ThreadContext.clearAll();
    }

    /**
     * Functional interface representing an active logging context scope.
     * When closed, the previous logging context is restored.
     */
    @FunctionalInterface
    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }

    /**
     * Enters a scoped logging context. Captures the active ThreadContext,
     * allowing modifications within the scope, and automatically restores
     * the captured context upon close.
     */
    public static Scope enterScope() {
        Map<String, String> previous = ThreadContext.getImmutableContext();
        return () -> {
            ThreadContext.clearAll();
            if (previous != null && !previous.isEmpty()) {
                ThreadContext.putAll(previous);
            }
        };
    }

    /**
     * Propagates the calling thread's logging context to an asynchronous Runnable.
     */
    public static Runnable wrap(Runnable task) {
        Map<String, String> context = ThreadContext.getImmutableContext();
        return () -> {
            Map<String, String> previous = ThreadContext.getImmutableContext();
            try {
                ThreadContext.clearAll();
                if (context != null && !context.isEmpty()) {
                    ThreadContext.putAll(context);
                }
                task.run();
            } finally {
                ThreadContext.clearAll();
                if (previous != null && !previous.isEmpty()) {
                    ThreadContext.putAll(previous);
                }
            }
        };
    }

    /**
     * Propagates the calling thread's logging context to an asynchronous Callable.
     */
    public static <T> Callable<T> wrap(Callable<T> task) {
        Map<String, String> context = ThreadContext.getImmutableContext();
        return () -> {
            Map<String, String> previous = ThreadContext.getImmutableContext();
            try {
                ThreadContext.clearAll();
                if (context != null && !context.isEmpty()) {
                    ThreadContext.putAll(context);
                }
                return task.call();
            } finally {
                ThreadContext.clearAll();
                if (previous != null && !previous.isEmpty()) {
                    ThreadContext.putAll(previous);
                }
            }
        };
    }

    /**
     * Propagates the calling thread's logging context to an asynchronous Supplier.
     */
    public static <T> Supplier<T> wrapSupplier(Supplier<T> task) {
        Map<String, String> context = ThreadContext.getImmutableContext();
        return () -> {
            Map<String, String> previous = ThreadContext.getImmutableContext();
            try {
                ThreadContext.clearAll();
                if (context != null && !context.isEmpty()) {
                    ThreadContext.putAll(context);
                }
                return task.get();
            } finally {
                ThreadContext.clearAll();
                if (previous != null && !previous.isEmpty()) {
                    ThreadContext.putAll(previous);
                }
            }
        };
    }
}

