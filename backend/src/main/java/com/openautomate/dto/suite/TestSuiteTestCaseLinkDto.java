package com.openautomate.dto.suite;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class TestSuiteTestCaseLinkDto {

    private String id;
    private String testCaseId;
    private int order;

    public TestSuiteTestCaseLinkDto() {
    }

    public TestSuiteTestCaseLinkDto(String id, String testCaseId, int order) {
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
}
