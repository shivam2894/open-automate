package com.openautomate.worker.net.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Worker-side request DTO for confirming execution start prior to Step 1.
 * Conforms strictly to Phase 06 Revision 06M (§4.2, §4.3).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class AssignmentStartRequest {

    private String correlationId;
    private String executionId;
    private String workerIncarnationId;
    private Long claimGeneration;

    public AssignmentStartRequest() {
    }

    public AssignmentStartRequest(String correlationId, String executionId, String workerIncarnationId, Long claimGeneration) {
        this.correlationId = correlationId;
        this.executionId = executionId;
        this.workerIncarnationId = workerIncarnationId;
        this.claimGeneration = claimGeneration;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public void setCorrelationId(String correlationId) {
        this.correlationId = correlationId;
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public String getWorkerIncarnationId() {
        return workerIncarnationId;
    }

    public void setWorkerIncarnationId(String workerIncarnationId) {
        this.workerIncarnationId = workerIncarnationId;
    }

    public Long getClaimGeneration() {
        return claimGeneration;
    }

    public void setClaimGeneration(Long claimGeneration) {
        this.claimGeneration = claimGeneration;
    }
}

