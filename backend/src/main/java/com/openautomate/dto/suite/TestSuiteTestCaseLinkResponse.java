package com.openautomate.dto.suite;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class TestSuiteTestCaseLinkResponse {

    private String id;
    private String testCaseId;
    private String testCaseName;
    private int order;
    private boolean exists;
    private com.openautomate.model.data.DataProviderConfig dataProvider;

    public TestSuiteTestCaseLinkResponse() {
    }

    public TestSuiteTestCaseLinkResponse(String id, String testCaseId, String testCaseName, int order, boolean exists) {
        this(id, testCaseId, testCaseName, order, exists, null);
    }

    public TestSuiteTestCaseLinkResponse(String id, String testCaseId, String testCaseName, int order, boolean exists, com.openautomate.model.data.DataProviderConfig dataProvider) {
        this.id = id;
        this.testCaseId = testCaseId;
        this.testCaseName = testCaseName;
        this.order = order;
        this.exists = exists;
        this.dataProvider = dataProvider;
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

    public String getTestCaseName() {
        return testCaseName;
    }

    public void setTestCaseName(String testCaseName) {
        this.testCaseName = testCaseName;
    }

    public int getOrder() {
        return order;
    }

    public void setOrder(int order) {
        this.order = order;
    }

    public boolean isExists() {
        return exists;
    }

    public void setExists(boolean exists) {
        this.exists = exists;
    }

    public com.openautomate.model.data.DataProviderConfig getDataProvider() {
        return dataProvider;
    }

    public void setDataProvider(com.openautomate.model.data.DataProviderConfig dataProvider) {
        this.dataProvider = dataProvider;
    }
}
