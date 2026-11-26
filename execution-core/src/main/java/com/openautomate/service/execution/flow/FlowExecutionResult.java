package com.openautomate.service.execution.flow;

import com.openautomate.model.execution.StepExecutionResult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Aggregate outcome returned by {@link FlowExecutionEngine#execute(List, FlowExecutionContext)}.
 */
public class FlowExecutionResult {

    private FlowExecutionStatus status = FlowExecutionStatus.PASSED;
    private String errorMessage;
    private String failedInvocationId;
    private Integer failedExecutionSeq;
    private List<StepExecutionResult> invocationResults = new ArrayList<>();

    public FlowExecutionStatus getStatus() {
        return status;
    }

    public void setStatus(FlowExecutionStatus status) {
        this.status = status;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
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

    public List<StepExecutionResult> getInvocationResults() {
        return invocationResults != null ? invocationResults : Collections.emptyList();
    }

    public void setInvocationResults(List<StepExecutionResult> invocationResults) {
        this.invocationResults = invocationResults != null ? new ArrayList<>(invocationResults) : new ArrayList<>();
    }
}
