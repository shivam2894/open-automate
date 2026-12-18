package com.openautomate.dto.healing;

import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.healing.ElementFingerprint;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

public class CreateHealingProposalRequest {

    @NotBlank(message = "objectId is required")
    private String objectId;

    private String testCaseId;
    private String stepId;
    private String executionId;

    @NotNull(message = "originalStrategy is required")
    private LocatorStrategy originalStrategy;

    @NotBlank(message = "originalValue is required")
    @Size(max = 1024)
    private String originalValue;

    @NotNull(message = "proposedStrategy is required")
    private LocatorStrategy proposedStrategy;

    @NotBlank(message = "proposedValue is required")
    @Size(max = 1024)
    private String proposedValue;

    private UUID referenceFingerprintId;
    private ElementFingerprint candidateFingerprint;

    @DecimalMin("0.0000")
    @DecimalMax("1.0000")
    private BigDecimal confidenceScore;

    private Map<String, Object> confidenceEvidence;
    private String actionRisk;
    private String idempotencyKey;
    private String objectRevision;

    public String getObjectId() { return objectId; }
    public void setObjectId(String objectId) { this.objectId = objectId; }
    public String getTestCaseId() { return testCaseId; }
    public void setTestCaseId(String testCaseId) { this.testCaseId = testCaseId; }
    public String getStepId() { return stepId; }
    public void setStepId(String stepId) { this.stepId = stepId; }
    public String getExecutionId() { return executionId; }
    public void setExecutionId(String executionId) { this.executionId = executionId; }
    public LocatorStrategy getOriginalStrategy() { return originalStrategy; }
    public void setOriginalStrategy(LocatorStrategy originalStrategy) { this.originalStrategy = originalStrategy; }
    public String getOriginalValue() { return originalValue; }
    public void setOriginalValue(String originalValue) { this.originalValue = originalValue; }
    public LocatorStrategy getProposedStrategy() { return proposedStrategy; }
    public void setProposedStrategy(LocatorStrategy proposedStrategy) { this.proposedStrategy = proposedStrategy; }
    public String getProposedValue() { return proposedValue; }
    public void setProposedValue(String proposedValue) { this.proposedValue = proposedValue; }
    public UUID getReferenceFingerprintId() { return referenceFingerprintId; }
    public void setReferenceFingerprintId(UUID referenceFingerprintId) { this.referenceFingerprintId = referenceFingerprintId; }
    public ElementFingerprint getCandidateFingerprint() { return candidateFingerprint; }
    public void setCandidateFingerprint(ElementFingerprint candidateFingerprint) { this.candidateFingerprint = candidateFingerprint; }
    public BigDecimal getConfidenceScore() { return confidenceScore; }
    public void setConfidenceScore(BigDecimal confidenceScore) { this.confidenceScore = confidenceScore; }
    public Map<String, Object> getConfidenceEvidence() { return confidenceEvidence; }
    public void setConfidenceEvidence(Map<String, Object> confidenceEvidence) { this.confidenceEvidence = confidenceEvidence; }
    public String getActionRisk() { return actionRisk; }
    public void setActionRisk(String actionRisk) { this.actionRisk = actionRisk; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public String getObjectRevision() { return objectRevision; }
    public void setObjectRevision(String objectRevision) { this.objectRevision = objectRevision; }
}
