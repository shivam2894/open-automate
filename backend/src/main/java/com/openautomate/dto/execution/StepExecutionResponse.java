package com.openautomate.dto.execution;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.flow.NodeType;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class StepExecutionResponse {

    private String invocationId;
    private Long invocationRevision;
    private String eventId;
    private String authoredNodeId;
    private String parentInvocationId;
    private String componentId;
    private String executionPath;
    private Integer depth;
    private NodeType nodeType;
    private String branchKey;
    private Integer loopIteration;
    private Integer attemptNumber;
    private String skipReason;
    private Boolean conditionOutcome;
    private String conditionSummary;
    private Integer executionSeq;
    private String errorCode;

    private String stepId;
    private int stepIndex;
    private String stepName;
    private ActionType action;
    private StepExecutionStatus status;
    private String resolvedObjectId;
    private String resolvedObjectName;
    private LocatorStrategy matchedLocatorStrategy;
    private String matchedLocatorValue;
    private Boolean healed;
    private String healedFromLocator;
    private Double healingConfidence;
    private String healingReason;
    private long durationMs;
    private String errorMessage;
    private String diagnostic;
    private String screenshotFilename;
    private StepFailureDetailsResponse failureDetails;

    public StepExecutionResponse() {
    }

    public static StepExecutionResponse fromDomain(StepExecutionResult result) {
        if (result == null)
            return null;
        StepExecutionResponse resp = new StepExecutionResponse();
        resp.setInvocationId(result.getInvocationId());
        resp.setInvocationRevision(result.getInvocationRevision());
        resp.setEventId(result.getEventId());
        resp.setAuthoredNodeId(result.getAuthoredNodeId());
        resp.setParentInvocationId(result.getParentInvocationId());
        resp.setComponentId(result.getComponentId());
        resp.setExecutionPath(result.getExecutionPath());
        resp.setDepth(result.getDepth());
        resp.setNodeType(result.getNodeType());
        resp.setBranchKey(result.getBranchKey());
        resp.setLoopIteration(result.getLoopIteration());
        resp.setAttemptNumber(result.getAttemptNumber());
        resp.setSkipReason(result.getSkipReason());
        resp.setConditionOutcome(result.getConditionOutcome());
        resp.setConditionSummary(result.getConditionSummary());
        resp.setExecutionSeq(result.getExecutionSeq() > 0 ? result.getExecutionSeq() : result.getStepIndex());
        resp.setErrorCode(result.getErrorCode());

        resp.setStepId(result.getStepId());
        resp.setStepIndex(result.getStepIndex());
        resp.setStepName(result.getStepName());
        resp.setAction(result.getAction());
        resp.setStatus(result.getStatus());
        resp.setResolvedObjectId(result.getResolvedObjectId());
        resp.setResolvedObjectName(result.getResolvedObjectName());
        resp.setMatchedLocatorStrategy(result.getMatchedLocatorStrategy());
        resp.setMatchedLocatorValue(result.getMatchedLocatorValue());
        resp.setHealed(result.getHealed());
        resp.setHealedFromLocator(result.getHealedFromLocator());
        resp.setHealingConfidence(result.getHealingConfidence());
        resp.setHealingReason(result.getHealingReason());
        resp.setDurationMs(result.getDurationMs());
        resp.setErrorMessage(result.getErrorMessage());
        resp.setDiagnostic(result.getDiagnostic());
        resp.setScreenshotFilename(result.getScreenshotFilename());
        if (result.getFailureDetails() != null) {
            resp.setFailureDetails(StepFailureDetailsResponse.fromDomain(result.getFailureDetails()));
        }
        return resp;
    }

    public String getInvocationId() {
        return invocationId;
    }

    public void setInvocationId(String invocationId) {
        this.invocationId = invocationId;
    }

    public Long getInvocationRevision() {
        return invocationRevision;
    }

    public void setInvocationRevision(Long invocationRevision) {
        this.invocationRevision = invocationRevision;
    }

    public String getEventId() {
        return eventId;
    }

    public void setEventId(String eventId) {
        this.eventId = eventId;
    }

    public String getAuthoredNodeId() {
        return authoredNodeId;
    }

    public void setAuthoredNodeId(String authoredNodeId) {
        this.authoredNodeId = authoredNodeId;
    }

    public String getParentInvocationId() {
        return parentInvocationId;
    }

    public void setParentInvocationId(String parentInvocationId) {
        this.parentInvocationId = parentInvocationId;
    }

    public String getComponentId() {
        return componentId;
    }

    public void setComponentId(String componentId) {
        this.componentId = componentId;
    }

    public String getExecutionPath() {
        return executionPath;
    }

    public void setExecutionPath(String executionPath) {
        this.executionPath = executionPath;
    }

    public Integer getDepth() {
        return depth;
    }

    public void setDepth(Integer depth) {
        this.depth = depth;
    }

    public NodeType getNodeType() {
        return nodeType;
    }

    public void setNodeType(NodeType nodeType) {
        this.nodeType = nodeType;
    }

    public String getBranchKey() {
        return branchKey;
    }

    public void setBranchKey(String branchKey) {
        this.branchKey = branchKey;
    }

    public Integer getLoopIteration() {
        return loopIteration;
    }

    public void setLoopIteration(Integer loopIteration) {
        this.loopIteration = loopIteration;
    }

    public Integer getAttemptNumber() {
        return attemptNumber;
    }

    public void setAttemptNumber(Integer attemptNumber) {
        this.attemptNumber = attemptNumber;
    }

    public String getSkipReason() {
        return skipReason;
    }

    public void setSkipReason(String skipReason) {
        this.skipReason = skipReason;
    }

    public Boolean getConditionOutcome() {
        return conditionOutcome;
    }

    public void setConditionOutcome(Boolean conditionOutcome) {
        this.conditionOutcome = conditionOutcome;
    }

    public String getConditionSummary() {
        return conditionSummary;
    }

    public void setConditionSummary(String conditionSummary) {
        this.conditionSummary = conditionSummary;
    }

    public Integer getExecutionSeq() {
        return executionSeq;
    }

    public void setExecutionSeq(Integer executionSeq) {
        this.executionSeq = executionSeq;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }

    public String getScreenshotFilename() {
        return screenshotFilename;
    }

    public void setScreenshotFilename(String screenshotFilename) {
        this.screenshotFilename = screenshotFilename;
    }

    public StepFailureDetailsResponse getFailureDetails() {
        return failureDetails;
    }

    public void setFailureDetails(StepFailureDetailsResponse failureDetails) {
        this.failureDetails = failureDetails;
    }

    public String getStepId() {
        return stepId;
    }

    public void setStepId(String stepId) {
        this.stepId = stepId;
    }

    public int getStepIndex() {
        return stepIndex;
    }

    public void setStepIndex(int stepIndex) {
        this.stepIndex = stepIndex;
    }

    public String getStepName() {
        return stepName;
    }

    public void setStepName(String stepName) {
        this.stepName = stepName;
    }

    public ActionType getAction() {
        return action;
    }

    public void setAction(ActionType action) {
        this.action = action;
    }

    public StepExecutionStatus getStatus() {
        return status;
    }

    public void setStatus(StepExecutionStatus status) {
        this.status = status;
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

    public LocatorStrategy getMatchedLocatorStrategy() {
        return matchedLocatorStrategy;
    }

    public void setMatchedLocatorStrategy(LocatorStrategy matchedLocatorStrategy) {
        this.matchedLocatorStrategy = matchedLocatorStrategy;
    }

    public String getMatchedLocatorValue() {
        return matchedLocatorValue;
    }

    public void setMatchedLocatorValue(String matchedLocatorValue) {
        this.matchedLocatorValue = matchedLocatorValue;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(long durationMs) {
        this.durationMs = durationMs;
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

    public Boolean getHealed() {
        return healed;
    }

    public void setHealed(Boolean healed) {
        this.healed = healed;
    }

    public String getHealedFromLocator() {
        return healedFromLocator;
    }

    public void setHealedFromLocator(String healedFromLocator) {
        this.healedFromLocator = healedFromLocator;
    }

    public Double getHealingConfidence() {
        return healingConfidence;
    }

    public void setHealingConfidence(Double healingConfidence) {
        this.healingConfidence = healingConfidence;
    }

    public String getHealingReason() {
        return healingReason;
    }

    public void setHealingReason(String healingReason) {
        this.healingReason = healingReason;
    }
}
