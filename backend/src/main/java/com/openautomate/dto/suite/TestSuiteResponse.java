package com.openautomate.dto.suite;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.model.suite.SuiteNotificationConfig;
import com.openautomate.model.suite.TestSuite;

import java.util.ArrayList;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class TestSuiteResponse {

    private String schemaVersion;
    private String id;
    private String name;
    private String description;
    private List<String> tags = new ArrayList<>();
    private FailurePolicy failurePolicy;
    private SuiteBrowserMode browserMode;
    private com.openautomate.model.execution.BrowserEngine browser;
    private int parallelWorkers = 1;
    private SuiteNotificationConfig notifications;
    private List<TestSuiteTestCaseLinkResponse> testCases = new ArrayList<>();
    private int testCasesCount;
    private String createdAt;
    private String updatedAt;

    public TestSuiteResponse() {
    }

    public static TestSuiteResponse fromDomain(TestSuite suite, List<TestSuiteTestCaseLinkResponse> resolvedLinks) {
        if (suite == null) return null;
        TestSuiteResponse resp = new TestSuiteResponse();
        resp.setSchemaVersion(suite.getSchemaVersion());
        resp.setId(suite.getId());
        resp.setName(suite.getName());
        resp.setDescription(suite.getDescription());
        resp.setTags(suite.getTags());
        resp.setFailurePolicy(suite.getFailurePolicy());
        resp.setBrowserMode(suite.getBrowserMode() != null ? suite.getBrowserMode() : SuiteBrowserMode.ISOLATED);
        resp.setBrowser(suite.getBrowser() != null ? suite.getBrowser() : com.openautomate.model.execution.BrowserEngine.CHROMIUM);
        resp.setParallelWorkers(suite.getParallelWorkers());
        resp.setNotifications(suite.getNotifications());
        resp.setTestCases(resolvedLinks != null ? resolvedLinks : new ArrayList<>());
        resp.setTestCasesCount(resolvedLinks != null ? resolvedLinks.size() : (suite.getTestCases() != null ? suite.getTestCases().size() : 0));
        resp.setCreatedAt(suite.getCreatedAt());
        resp.setUpdatedAt(suite.getUpdatedAt());
        return resp;
    }

    public String getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(String schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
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
        this.tags = tags;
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

    public int getParallelWorkers() {
        return parallelWorkers;
    }

    public void setParallelWorkers(int parallelWorkers) {
        this.parallelWorkers = parallelWorkers;
    }

    public List<TestSuiteTestCaseLinkResponse> getTestCases() {
        return testCases;
    }

    public void setTestCases(List<TestSuiteTestCaseLinkResponse> testCases) {
        this.testCases = testCases;
    }

    public int getTestCasesCount() {
        return testCasesCount;
    }

    public void setTestCasesCount(int testCasesCount) {
        this.testCasesCount = testCasesCount;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    public String getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }

    public com.openautomate.model.execution.BrowserEngine getBrowser() {
        return browser != null ? browser : com.openautomate.model.execution.BrowserEngine.CHROMIUM;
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
