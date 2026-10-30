package com.openautomate.dto.recorder;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.List;

public class ImportRecordedTestCaseRequest {

    @NotBlank(message = "recordingSessionId is required")
    private String recordingSessionId;

    @NotBlank(message = "importOperationId is required")
    private String importOperationId;

    private String payloadSha256;

    @NotBlank(message = "Test case name must not be blank")
    @Size(max = 120, message = "Test case name must be between 1 and 120 characters")
    @Pattern(regexp = "^[a-zA-Z0-9_-][a-zA-Z0-9_ -]{0,119}$",
            message = "Name must start with alphanumeric, underscore, or hyphen, and can contain spaces")
    private String name;

    private String description;
    private List<String> tags = new ArrayList<>();

    @NotEmpty(message = "Import recording must contain at least one step")
    @Size(max = 500, message = "Import recording cannot exceed 500 steps")
    private List<ImportRecordedTestStepDto> steps = new ArrayList<>();

    public ImportRecordedTestCaseRequest() {}

    public String getRecordingSessionId() {
        return recordingSessionId;
    }

    public void setRecordingSessionId(String recordingSessionId) {
        this.recordingSessionId = recordingSessionId;
    }

    public String getImportOperationId() {
        return importOperationId;
    }

    public void setImportOperationId(String importOperationId) {
        this.importOperationId = importOperationId;
    }

    public String getPayloadSha256() {
        return payloadSha256;
    }

    public void setPayloadSha256(String payloadSha256) {
        this.payloadSha256 = payloadSha256;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public List<String> getTags() {
        return tags;
    }

    public void setTags(List<String> tags) {
        this.tags = tags != null ? tags : new ArrayList<>();
    }

    public List<ImportRecordedTestStepDto> getSteps() {
        return steps;
    }

    public void setSteps(List<ImportRecordedTestStepDto> steps) {
        this.steps = steps != null ? steps : new ArrayList<>();
    }
}

