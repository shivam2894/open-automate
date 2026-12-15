package com.openautomate.dto.suite;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.model.suite.SuiteNotificationConfig;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class UpdateTestSuiteRequest {

    @NotBlank(message = "Suite name cannot be empty")
    @Size(min = 1, max = 128, message = "Suite name must be between 1 and 128 characters")
    private String name;

    @Size(max = 1000, message = "Description must not exceed 1000 characters")
    private String description;

    private List<String> tags = new ArrayList<>();

    private FailurePolicy failurePolicy;

    private SuiteBrowserMode browserMode;

    private com.openautomate.model.execution.BrowserEngine browser;

    @jakarta.validation.constraints.Min(value = 1, message = "parallelWorkers must be at least 1")
    @jakarta.validation.constraints.Max(value = 8, message = "parallelWorkers cannot exceed 8")
    private Integer parallelWorkers;

    private List<TestSuiteTestCaseLinkDto> testCases = new ArrayList<>();

    private SuiteNotificationConfig notifications;

    public UpdateTestSuiteRequest() {
    }

    public UpdateTestSuiteRequest(String name, String description, List<String> tags, FailurePolicy failurePolicy, List<TestSuiteTestCaseLinkDto> testCases) {
        this(name, description, tags, failurePolicy, null, null, testCases);
    }

    public UpdateTestSuiteRequest(String name, String description, List<String> tags, FailurePolicy failurePolicy, SuiteBrowserMode browserMode, List<TestSuiteTestCaseLinkDto> testCases) {
        this(name, description, tags, failurePolicy, browserMode, null, testCases);
    }

    public UpdateTestSuiteRequest(String name, String description, List<String> tags, FailurePolicy failurePolicy, SuiteBrowserMode browserMode, Integer parallelWorkers, List<TestSuiteTestCaseLinkDto> testCases) {
        this.name = name;
        this.description = description;
        this.tags = tags != null ? tags : new ArrayList<>();
        this.failurePolicy = failurePolicy;
        this.browserMode = browserMode;
        this.parallelWorkers = parallelWorkers;
        this.testCases = testCases != null ? testCases : new ArrayList<>();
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
        this.failurePolicy = failurePolicy;
    }

    public SuiteBrowserMode getBrowserMode() {
        return browserMode;
    }

    public void setBrowserMode(SuiteBrowserMode browserMode) {
        this.browserMode = browserMode;
    }

    public Integer getParallelWorkers() {
        return parallelWorkers;
    }

    public void setParallelWorkers(Integer parallelWorkers) {
        this.parallelWorkers = parallelWorkers;
    }

    public List<TestSuiteTestCaseLinkDto> getTestCases() {
        return testCases;
    }

    public void setTestCases(List<TestSuiteTestCaseLinkDto> testCases) {
        this.testCases = testCases != null ? testCases : new ArrayList<>();
    }

    public com.openautomate.model.execution.BrowserEngine getBrowser() {
        return browser;
    }

    public void setBrowser(com.openautomate.model.execution.BrowserEngine browser) {
        this.browser = browser;
    }

    public SuiteNotificationConfig getNotifications() {
        return notifications;
    }

    public void setNotifications(SuiteNotificationConfig notifications) {
        this.notifications = notifications;
    }
}
