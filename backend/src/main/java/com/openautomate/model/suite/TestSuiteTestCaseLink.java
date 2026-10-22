package com.openautomate.model.suite;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Objects;

/**
 * References an ordered test case within a test suite.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TestSuiteTestCaseLink {

    private String id;
    private String testCaseId;
    private int order;

    public TestSuiteTestCaseLink() {
    }

    public TestSuiteTestCaseLink(String id, String testCaseId, int order) {
        this.id = id;
        this.testCaseId = testCaseId;
        this.order = order;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTestCaseId() {
        return testCaseId;
    }

    public void setTestCaseId(String testCaseId) {
        this.testCaseId = testCaseId;
    }

    public int getOrder() {
        return order;
    }

    public void setOrder(int order) {
        this.order = order;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        TestSuiteTestCaseLink that = (TestSuiteTestCaseLink) o;
        return order == that.order &&
                Objects.equals(id, that.id) &&
                Objects.equals(testCaseId, that.testCaseId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, testCaseId, order);
    }

    @Override
    public String toString() {
        return "TestSuiteTestCaseLink{" +
                "id='" + id + '\'' +
                ", testCaseId='" + testCaseId + '\'' +
                ", order=" + order +
                '}';
    }
}
