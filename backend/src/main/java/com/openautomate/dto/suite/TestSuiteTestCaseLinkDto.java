package com.openautomate.dto.suite;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class TestSuiteTestCaseLinkDto {

    private String id;
    private String testCaseId;
    private int order;
    private com.openautomate.model.data.DataProviderConfig dataProvider;

    public TestSuiteTestCaseLinkDto() {
    }

    public TestSuiteTestCaseLinkDto(String id, String testCaseId, int order) {
        this(id, testCaseId, order, null);
    }

    public TestSuiteTestCaseLinkDto(String id, String testCaseId, int order, com.openautomate.model.data.DataProviderConfig dataProvider) {
        this.id = id;
        this.testCaseId = testCaseId;
        this.order = order;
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

    public int getOrder() {
        return order;
    }

    public void setOrder(int order) {
        this.order = order;
    }

    public com.openautomate.model.data.DataProviderConfig getDataProvider() {
        return dataProvider;
    }

    public void setDataProvider(com.openautomate.model.data.DataProviderConfig dataProvider) {
        this.dataProvider = dataProvider;
    }
}
