package com.openautomate.service.execution.flow;

import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.TestObjectResolver;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Execution state container shared across all nodes inside one flow execution or dataset iteration.
 */
public class FlowExecutionContext {

    private final String executionId;
    private final String projectId;
    private final int dataIterationIndex;
    private final long claimGeneration;
    private final BrowserSessionContext sessionContext;
    private final TestObjectResolver objectResolver;
    private final Path resourceBaseDir;
    private final int defaultStepTimeoutMs;
    private final ExecutionVariableStack variableStack;
    private final Map<String, String> columnMapping;
    private final ExecutionGuard guard;
    private final FlowTelemetrySink telemetrySink;
    private final ActionStepPreparer stepPreparer;
    private final ActionStepPostProcessor stepPostProcessor;
    private final Map<String, Object> runtimeConfig;

    private final AtomicInteger sequenceGenerator = new AtomicInteger(0);
    private final List<StepExecutionResult> recordedResults = new ArrayList<>();
    private final Deque<String> activeComponentStack = new ArrayDeque<>();
    private ComponentResolver componentResolver;

    private boolean abortedByFailure;
    private boolean abortedByCancellation;
    private boolean abortedByError;
    private String failureMessage;
    private String failedInvocationId;
    private Integer failedExecutionSeq;

    public FlowExecutionContext(
            String executionId,
            String projectId,
            int dataIterationIndex,
            long claimGeneration,
            BrowserSessionContext sessionContext,
            TestObjectResolver objectResolver,
            Path resourceBaseDir,
            int defaultStepTimeoutMs,
            ExecutionVariableStack variableStack,
            Map<String, String> columnMapping,
            ExecutionGuard guard,
            FlowTelemetrySink telemetrySink,
            ActionStepPreparer stepPreparer,
            ActionStepPostProcessor stepPostProcessor,
            Map<String, Object> runtimeConfig
    ) {
        this.executionId = executionId;
        this.projectId = projectId;
        this.dataIterationIndex = dataIterationIndex > 0 ? dataIterationIndex : 1;
        this.claimGeneration = claimGeneration > 0 ? claimGeneration : 1L;
        this.sessionContext = sessionContext;
        this.objectResolver = objectResolver;
        this.resourceBaseDir = resourceBaseDir;
        this.defaultStepTimeoutMs = defaultStepTimeoutMs > 0 ? defaultStepTimeoutMs : 30000;
        this.variableStack = variableStack != null ? variableStack : new ExecutionVariableStack();
        this.columnMapping = columnMapping != null ? new LinkedHashMap<>(columnMapping) : Collections.emptyMap();
        this.guard = guard != null ? guard : ExecutionGuard.NOOP;
        this.telemetrySink = telemetrySink != null ? telemetrySink : FlowTelemetrySink.NOOP;
        this.stepPreparer = stepPreparer;
        this.stepPostProcessor = stepPostProcessor;
        this.runtimeConfig = runtimeConfig != null ? new LinkedHashMap<>(runtimeConfig) : Collections.emptyMap();
    }

    public int nextExecutionSeq() {
        return sequenceGenerator.incrementAndGet();
    }

    public String newInvocationId() {
        return UUID.randomUUID().toString();
    }

    public ComponentResolver getComponentResolver() {
        return componentResolver;
    }

    public void setComponentResolver(ComponentResolver componentResolver) {
        this.componentResolver = componentResolver;
    }

    public Deque<String> getActiveComponentStack() {
        return activeComponentStack;
    }

    public String getExecutionId() {
        return executionId;
    }

    public String getProjectId() {
        return projectId;
    }

    public int getDataIterationIndex() {
        return dataIterationIndex;
    }

    public long getClaimGeneration() {
        return claimGeneration;
    }

    public BrowserSessionContext getSessionContext() {
        return sessionContext;
    }

    public TestObjectResolver getObjectResolver() {
        return objectResolver;
    }

    public Path getResourceBaseDir() {
        return resourceBaseDir;
    }

    public int getDefaultStepTimeoutMs() {
        return defaultStepTimeoutMs;
    }

    public ExecutionVariableStack getVariableStack() {
        return variableStack;
    }

    public Map<String, String> getColumnMapping() {
        return columnMapping;
    }

    public ExecutionGuard getGuard() {
        return guard;
    }

    public FlowTelemetrySink getTelemetrySink() {
        return telemetrySink;
    }

    public ActionStepPreparer getStepPreparer() {
        return stepPreparer;
    }

    public ActionStepPostProcessor getStepPostProcessor() {
        return stepPostProcessor;
    }

    public Map<String, Object> getRuntimeConfig() {
        return runtimeConfig;
    }

    public List<StepExecutionResult> getRecordedResults() {
        return recordedResults;
    }

    public boolean isAbortedByFailure() {
        return abortedByFailure;
    }

    public void setAbortedByFailure(boolean abortedByFailure) {
        this.abortedByFailure = abortedByFailure;
    }

    public boolean isAbortedByCancellation() {
        return abortedByCancellation;
    }

    public void setAbortedByCancellation(boolean abortedByCancellation) {
        this.abortedByCancellation = abortedByCancellation;
    }

    public boolean isAbortedByError() {
        return abortedByError;
    }

    public void setAbortedByError(boolean abortedByError) {
        this.abortedByError = abortedByError;
    }

    public String getFailureMessage() {
        return failureMessage;
    }

    public void setFailureMessage(String failureMessage) {
        this.failureMessage = failureMessage;
    }

    public String getFailedInvocationId() {
        return failedInvocationId;
    }

    public void setFailedInvocationId(String failedInvocationId) {
        this.failedInvocationId = failedInvocationId;
    }

    public Integer getFailedExecutionSeq() {
        return failedExecutionSeq;
    }

    public void setFailedExecutionSeq(Integer failedExecutionSeq) {
        this.failedExecutionSeq = failedExecutionSeq;
    }

    public long getRemainingDeadlineMs() {
        if (sessionContext == null || sessionContext.getTestCaseDeadlineNano() <= 0L) {
            return Long.MAX_VALUE;
        }
        return (sessionContext.getTestCaseDeadlineNano() - System.nanoTime()) / 1_000_000L;
    }

    public boolean isDeadlineExceeded() {
        if (guard.isDeadlineExceeded()) {
            return true;
        }
        return sessionContext != null
                && sessionContext.getTestCaseDeadlineNano() > 0L
                && System.nanoTime() >= sessionContext.getTestCaseDeadlineNano();
    }

    public void restoreAbortState(
            boolean abortedByFailure,
            boolean abortedByError,
            String failureMessage,
            String failedInvocationId,
            Integer failedExecutionSeq
    ) {
        this.abortedByFailure = abortedByFailure;
        this.abortedByError = abortedByError;
        this.failureMessage = failureMessage;
        this.failedInvocationId = failedInvocationId;
        this.failedExecutionSeq = failedExecutionSeq;
    }
}
