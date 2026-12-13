package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;

@JsonIgnoreProperties(ignoreUnknown = true)
public class AssignmentPauseRequestDto {

    @NotBlank
    private String executionId;

    @NotBlank
    private String workerIncarnationId;

    private long claimGeneration;
    private int stepIndex;
    private String instruction;
    private String outputVariable;
    private int timeoutSeconds = 900;

    public String getExecutionId() { return executionId; }
    public void setExecutionId(String executionId) { this.executionId = executionId; }
    public String getWorkerIncarnationId() { return workerIncarnationId; }
    public void setWorkerIncarnationId(String workerIncarnationId) { this.workerIncarnationId = workerIncarnationId; }
    public long getClaimGeneration() { return claimGeneration; }
    public void setClaimGeneration(long claimGeneration) { this.claimGeneration = claimGeneration; }
    public int getStepIndex() { return stepIndex; }
    public void setStepIndex(int stepIndex) { this.stepIndex = stepIndex; }
    public String getInstruction() { return instruction; }
    public void setInstruction(String instruction) { this.instruction = instruction; }
    public String getOutputVariable() { return outputVariable; }
    public void setOutputVariable(String outputVariable) { this.outputVariable = outputVariable; }
    public int getTimeoutSeconds() { return timeoutSeconds; }
    public void setTimeoutSeconds(int timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }
}
