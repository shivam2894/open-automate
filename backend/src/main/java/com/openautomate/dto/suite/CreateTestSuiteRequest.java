package com.openautomate.dto.suite;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class CreateTestSuiteRequest {

    @NotBlank(message = "Suite name cannot be empty")
    @Size(min = 1, max = 128, message = "Suite name must be between 1 and 128 characters")
    private String name;

    @Size(max = 1000, message = "Description must not exceed 1000 characters")
    private String description;

    private List<String> tags = new ArrayList<>();

    private FailurePolicy failurePolicy = FailurePolicy.CONTINUE_ON_FAILURE;

    private SuiteBrowserMode browserMode = SuiteBrowserMode.ISOLATED;

    private List<String> testCaseIds = new ArrayList<>();

    public CreateTestSuiteRequest() {
    }

    public CreateTestSuiteRequest(String name, String description, List<String> tags, FailurePolicy failurePolicy, List<String> testCaseIds) {
        this(name, description, tags, failurePolicy, SuiteBrowserMode.ISOLATED, testCaseIds);
    }

    public CreateTestSuiteRequest(String name, String description, List<String> tags, FailurePolicy failurePolicy, SuiteBrowserMode browserMode, List<String> testCaseIds) {
        this.name = name;
        this.description = description;
        this.tags = tags != null ? tags : new ArrayList<>();
        this.failurePolicy = failurePolicy != null ? failurePolicy : FailurePolicy.CONTINUE_ON_FAILURE;
        this.browserMode = browserMode != null ? browserMode : SuiteBrowserMode.ISOLATED;
        this.testCaseIds = testCaseIds != null ? testCaseIds : new ArrayList<>();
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

    public FailurePolicy getFailurePolicy() {
        return failurePolicy;
    }

    public void setFailurePolicy(FailurePolicy failurePolicy) {
        this.failurePolicy = failurePolicy != null ? failurePolicy : FailurePolicy.CONTINUE_ON_FAILURE;
    }

    public SuiteBrowserMode getBrowserMode() {
        return browserMode != null ? browserMode : SuiteBrowserMode.ISOLATED;
    }

    public void setBrowserMode(SuiteBrowserMode browserMode) {
        this.browserMode = browserMode != null ? browserMode : SuiteBrowserMode.ISOLATED;
    }

    public List<String> getTestCaseIds() {
        return testCaseIds;
    }

    public void setTestCaseIds(List<String> testCaseIds) {
        this.testCaseIds = testCaseIds != null ? testCaseIds : new ArrayList<>();
    }
}
