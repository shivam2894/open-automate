package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Request DTO for confirming worker execution start immediately prior to Step 1.
 * Conforms strictly to Phase 06 Revision 06M (§4.2, §4.3).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class AssignmentStartRequestDto {

    private String correlationId;

    @NotBlank(message = "executionId is required")
    private String executionId;

    @NotBlank(message = "workerIncarnationId is required")
    private String workerIncarnationId;

    @NotNull(message = "claimGeneration is required")
    private Long claimGeneration;

    public AssignmentStartRequestDto() {
    }

    public AssignmentStartRequestDto(String correlationId, String executionId, String workerIncarnationId, Long claimGeneration) {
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

