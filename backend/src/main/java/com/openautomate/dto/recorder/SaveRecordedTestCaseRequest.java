package com.openautomate.dto.recorder;

import jakarta.validation.constraints.NotBlank;
import java.util.ArrayList;
import java.util.List;

/**
 * Request payload to save a recording session as a versioned test case.
 */
public class SaveRecordedTestCaseRequest {

    @NotBlank(message = "Test case name must not be blank")
    private String name;

    private String description;
    private List<String> tags = new ArrayList<>();
    private List<RecordedStepDto> steps;

    public SaveRecordedTestCaseRequest() {}

    public SaveRecordedTestCaseRequest(String name) {
        this.name = name;
    }

    public SaveRecordedTestCaseRequest(String name, String description, List<String> tags) {
        this.name = name;
        this.description = description;
        this.tags = tags != null ? tags : new ArrayList<>();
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

    public List<RecordedStepDto> getSteps() {
        return steps;
    }

    public void setSteps(List<RecordedStepDto> steps) {
        this.steps = steps;
    }

    private String commitMessage;

    public String getCommitMessage() {
        return commitMessage;
    }

    public void setCommitMessage(String commitMessage) {
        this.commitMessage = commitMessage;
    }
}
