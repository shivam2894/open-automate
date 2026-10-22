package com.openautomate.model.suite;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Domain entity representing a test suite stored in a project's suites/ directory as YAML.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TestSuite {

    private String schemaVersion = "1.0";
    private String id;
    private String name;
    private String description;
    private List<String> tags = new ArrayList<>();
    private FailurePolicy failurePolicy = FailurePolicy.CONTINUE_ON_FAILURE;
    private SuiteBrowserMode browserMode = SuiteBrowserMode.ISOLATED;
    private List<TestSuiteTestCaseLink> testCases = new ArrayList<>();
    private String createdAt;
    private String updatedAt;

    public TestSuite() {
    }

    public TestSuite(String id, String name, String description, List<String> tags,
                     FailurePolicy failurePolicy, List<TestSuiteTestCaseLink> testCases,
                     String createdAt, String updatedAt) {
        this(id, name, description, tags, failurePolicy, SuiteBrowserMode.ISOLATED, testCases, createdAt, updatedAt);
    }

    public TestSuite(String id, String name, String description, List<String> tags,
                     FailurePolicy failurePolicy, SuiteBrowserMode browserMode,
                     List<TestSuiteTestCaseLink> testCases, String createdAt, String updatedAt) {
        this.schemaVersion = "1.0";
        this.id = id;
        this.name = name;
        this.description = description;
        if (tags != null) {
            this.tags = new ArrayList<>(tags);
        }
        this.failurePolicy = failurePolicy != null ? failurePolicy : FailurePolicy.CONTINUE_ON_FAILURE;
        this.browserMode = browserMode != null ? browserMode : SuiteBrowserMode.ISOLATED;
        if (testCases != null) {
            this.testCases = new ArrayList<>(testCases);
        }
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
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

    public List<TestSuiteTestCaseLink> getTestCases() {
        return testCases;
    }

    public void setTestCases(List<TestSuiteTestCaseLink> testCases) {
        this.testCases = testCases != null ? testCases : new ArrayList<>();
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

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        TestSuite testSuite = (TestSuite) o;
        return Objects.equals(schemaVersion, testSuite.schemaVersion) &&
                Objects.equals(id, testSuite.id) &&
                Objects.equals(name, testSuite.name) &&
                Objects.equals(description, testSuite.description) &&
                Objects.equals(tags, testSuite.tags) &&
                failurePolicy == testSuite.failurePolicy &&
                browserMode == testSuite.browserMode &&
                Objects.equals(testCases, testSuite.testCases);
    }

    @Override
    public int hashCode() {
        return Objects.hash(schemaVersion, id, name, description, tags, failurePolicy, browserMode, testCases);
    }

    @Override
    public String toString() {
        return "TestSuite{" +
                "id='" + id + '\'' +
                ", name='" + name + '\'' +
                ", failurePolicy=" + failurePolicy +
                ", browserMode=" + browserMode +
                ", testCasesCount=" + (testCases != null ? testCases.size() : 0) +
                '}';
    }
}
