package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Collections;
import java.util.Map;

/**
 * Step progress telemetry payload sent by a Grid Worker during remote execution.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AssignmentProgressRequestDto {

    private String workerIncarnationId;
    private String executionId;
    private long claimGeneration;
    private int stepIndex;
    private int dataIterationIndex = 1;
    private String eventId;
    private String invocationId;
    private Long invocationRevision;
    private String authoredNodeId;
    private String parentInvocationId;
    private String componentId;
    private String executionPath;
    private Integer depth;
    private String nodeType;
    private String branchKey;
    private Integer loopIteration;
    private Integer attemptNumber;
    private String skipReason;
    private Boolean conditionOutcome;
    private String conditionSummary;
    private Integer executionSeq;
    private String errorCode;
    private String stepId;
    private String stepName;
    private String action;
    private String status; // PASSED, FAILED, ERROR, SKIPPED
    private long durationMs;
    private String resolvedObjectId;
    private String resolvedObjectName;
    private String matchedLocatorStrategy;
    private String matchedLocatorValue;
    private String errorMessage;
    private String diagnostic;
    private Map<String, Object> metadata = Collections.emptyMap();

    public AssignmentProgressRequestDto() {
    }

    public String getWorkerIncarnationId() {
        return workerIncarnationId;
    }

    public void setWorkerIncarnationId(String workerIncarnationId) {
        this.workerIncarnationId = workerIncarnationId;
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public long getClaimGeneration() {
        return claimGeneration;
    }

    public void setClaimGeneration(long claimGeneration) {
        this.claimGeneration = claimGeneration;
    }

    public int getStepIndex() {
        return stepIndex;
    }

    public void setStepIndex(int stepIndex) {
        this.stepIndex = stepIndex;
    }

    public int getDataIterationIndex() {
        return dataIterationIndex;
    }

    public void setDataIterationIndex(int dataIterationIndex) {
        this.dataIterationIndex = dataIterationIndex;
    }

    public String getEventId() {
        return eventId;
    }

    public void setEventId(String eventId) {
        this.eventId = eventId;
    }

    public String getStepId() {
        return stepId;
    }

    public void setStepId(String stepId) {
        this.stepId = stepId;
    }

    public String getStepName() {
        return stepName;
    }

    public void setStepName(String stepName) {
        this.stepName = stepName;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(long durationMs) {
        this.durationMs = durationMs;
    }

    public String getResolvedObjectId() {
        return resolvedObjectId;
    }

    public void setResolvedObjectId(String resolvedObjectId) {
        this.resolvedObjectId = resolvedObjectId;
    }

    public String getResolvedObjectName() {
        return resolvedObjectName;
    }

    public void setResolvedObjectName(String resolvedObjectName) {
        this.resolvedObjectName = resolvedObjectName;
    }

    public String getMatchedLocatorStrategy() {
        return matchedLocatorStrategy;
    }

    public void setMatchedLocatorStrategy(String matchedLocatorStrategy) {
        this.matchedLocatorStrategy = matchedLocatorStrategy;
    }

    public String getMatchedLocatorValue() {
        return matchedLocatorValue;
    }

    public void setMatchedLocatorValue(String matchedLocatorValue) {
        this.matchedLocatorValue = matchedLocatorValue;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public String getDiagnostic() {
        return diagnostic;
    }

    public void setDiagnostic(String diagnostic) {
        this.diagnostic = diagnostic;
    }

    public Map<String, Object> getMetadata() {
        return metadata;
    }

    public void setMetadata(Map<String, Object> metadata) {
        this.metadata = metadata != null ? metadata : Collections.emptyMap();
    }

    public String getInvocationId() { return invocationId; }
    public void setInvocationId(String invocationId) { this.invocationId = invocationId; }

    public Long getInvocationRevision() { return invocationRevision; }
    public void setInvocationRevision(Long invocationRevision) { this.invocationRevision = invocationRevision; }

    public String getAuthoredNodeId() { return authoredNodeId; }
    public void setAuthoredNodeId(String authoredNodeId) { this.authoredNodeId = authoredNodeId; }

    public String getParentInvocationId() { return parentInvocationId; }
    public void setParentInvocationId(String parentInvocationId) { this.parentInvocationId = parentInvocationId; }

    public String getComponentId() { return componentId; }
    public void setComponentId(String componentId) { this.componentId = componentId; }

    public String getExecutionPath() { return executionPath; }
    public void setExecutionPath(String executionPath) { this.executionPath = executionPath; }

    public Integer getDepth() { return depth; }
    public void setDepth(Integer depth) { this.depth = depth; }

    public String getNodeType() { return nodeType; }
    public void setNodeType(String nodeType) { this.nodeType = nodeType; }

    public String getBranchKey() { return branchKey; }
    public void setBranchKey(String branchKey) { this.branchKey = branchKey; }

    public Integer getLoopIteration() { return loopIteration; }
    public void setLoopIteration(Integer loopIteration) { this.loopIteration = loopIteration; }

    public Integer getAttemptNumber() { return attemptNumber; }
    public void setAttemptNumber(Integer attemptNumber) { this.attemptNumber = attemptNumber; }

    public String getSkipReason() { return skipReason; }
    public void setSkipReason(String skipReason) { this.skipReason = skipReason; }

    public Boolean getConditionOutcome() { return conditionOutcome; }
    public void setConditionOutcome(Boolean conditionOutcome) { this.conditionOutcome = conditionOutcome; }

    public String getConditionSummary() { return conditionSummary; }
    public void setConditionSummary(String conditionSummary) { this.conditionSummary = conditionSummary; }

    public Integer getExecutionSeq() { return executionSeq; }
    public void setExecutionSeq(Integer executionSeq) { this.executionSeq = executionSeq; }

    public String getErrorCode() { return errorCode; }
    public void setErrorCode(String errorCode) { this.errorCode = errorCode; }
}

