package com.openautomate.dto.healing;

import com.openautomate.model.healing.ElementFingerprint;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class UpsertFingerprintRequest {

    @NotBlank(message = "objectId is required")
    private String objectId;

    private String testCaseId;
    private String stepId;

    @NotNull(message = "fingerprint is required")
    private ElementFingerprint fingerprint;

    public String getObjectId() { return objectId; }
    public void setObjectId(String objectId) { this.objectId = objectId; }
    public String getTestCaseId() { return testCaseId; }
    public void setTestCaseId(String testCaseId) { this.testCaseId = testCaseId; }
    public String getStepId() { return stepId; }
    public void setStepId(String stepId) { this.stepId = stepId; }
    public ElementFingerprint getFingerprint() { return fingerprint; }
    public void setFingerprint(ElementFingerprint fingerprint) { this.fingerprint = fingerprint; }
}
