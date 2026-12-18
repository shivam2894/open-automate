package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.healing.ElementFingerprint;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/**
 * Authenticated remote transport payload for submitting Self-Healing proposals
 * from DISTRIBUTED_GRID workers or PERSONAL_AGENT processes to the Control Plane.
 * Never carries raw DOM HTML, cookies, or unredacted sensitive fields.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class RemoteHealingProposalRequestDto {

    private String objectId;
    private String testCaseId;
    private String stepId;
    private String executionId;
    private String executionTarget;
    private String workerId;

    private LocatorStrategy originalStrategy;
    private String originalValue;
    private LocatorStrategy proposedStrategy;
    private String proposedValue;

    private UUID referenceFingerprintId;
    private ElementFingerprint candidateFingerprint;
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
    public String getExecutionTarget() { return executionTarget; }
    public void setExecutionTarget(String executionTarget) { this.executionTarget = executionTarget; }
    public String getWorkerId() { return workerId; }
    public void setWorkerId(String workerId) { this.workerId = workerId; }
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

    public static RemoteHealingProposalRequestDto fromRecord(
            com.openautomate.service.execution.healing.HealingProposalPublisher.ProposedHealingRecord record,
            String executionTarget,
            String workerId
    ) {
        RemoteHealingProposalRequestDto dto = new RemoteHealingProposalRequestDto();
        dto.setObjectId(record.objectId());
        dto.setTestCaseId(record.testCaseId());
        dto.setStepId(record.stepId());
        dto.setExecutionId(record.executionId());
        dto.setExecutionTarget(executionTarget);
        dto.setWorkerId(workerId);
        dto.setOriginalStrategy(record.originalStrategy());
        dto.setOriginalValue(record.originalValue());
        dto.setProposedStrategy(record.proposedStrategy());
        dto.setProposedValue(record.proposedValue());
        dto.setReferenceFingerprintId(record.referenceFingerprintId());
        dto.setCandidateFingerprint(record.candidateFingerprint());
        dto.setConfidenceScore(record.confidenceScore());
        dto.setConfidenceEvidence(record.confidenceEvidence());
        dto.setActionRisk(record.actionRisk());
        dto.setIdempotencyKey(record.idempotencyKey());
        dto.setObjectRevision(record.objectRevision());
        return dto;
    }
}
