package com.openautomate.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * Detailed representation of a test case including all ordered steps.
 */
public class TestCaseResponse {

    private String schemaVersion;
    private String id;
    private String name;
    private String description;
    private List<String> tags = new ArrayList<>();
    private List<TestStepDto> steps = new ArrayList<>();
    private String createdAt;
    private String updatedAt;
    private com.openautomate.model.ImportReceipt importReceipt;

    public TestCaseResponse() {
    }

    public TestCaseResponse(String schemaVersion, String id, String name, String description, List<String> tags, List<TestStepDto> steps, String createdAt, String updatedAt) {
        this.schemaVersion = schemaVersion;
        this.id = id;
        this.name = name;
        this.description = description;
        if (tags != null) {
            this.tags = new ArrayList<>(tags);
        }
        if (steps != null) {
            this.steps = new ArrayList<>(steps);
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
        this.tags = tags != null ? new ArrayList<>(tags) : new ArrayList<>();
    }

    public List<TestStepDto> getSteps() {
        return steps;
    }

    public void setSteps(List<TestStepDto> steps) {
        this.steps = steps != null ? new ArrayList<>(steps) : new ArrayList<>();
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

    public com.openautomate.model.ImportReceipt getImportReceipt() {
        return importReceipt;
    }

    public void setImportReceipt(com.openautomate.model.ImportReceipt importReceipt) {
        this.importReceipt = importReceipt;
    }

    private com.openautomate.model.data.DataProviderConfig dataProvider;

    public com.openautomate.model.data.DataProviderConfig getDataProvider() {
        return dataProvider;
    }

    public void setDataProvider(com.openautomate.model.data.DataProviderConfig dataProvider) {
        this.dataProvider = dataProvider;
    }
}
