package com.openautomate.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * Summary view of a test case for listing views.
 */
public class TestCaseSummaryResponse {

    private String id;
    private String name;
    private String description;
    private List<String> tags = new ArrayList<>();
    private int stepCount;
    private int nodeCount;
    private String createdAt;
    private String updatedAt;
    private Boolean valid;

    public TestCaseSummaryResponse() {
    }

    public TestCaseSummaryResponse(String id, String name, String description, List<String> tags, int stepCount, String createdAt, String updatedAt) {
        this(id, name, description, tags, stepCount, createdAt, updatedAt, null);
    }

    public TestCaseSummaryResponse(String id, String name, String description, List<String> tags, int stepCount, String createdAt, String updatedAt, Boolean valid) {
        this.id = id;
        this.name = name;
        this.description = description;
        if (tags != null) {
            this.tags = new ArrayList<>(tags);
        }
        this.stepCount = stepCount;
        this.nodeCount = stepCount;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.valid = valid;
    }

    public TestCaseSummaryResponse(String id, String name, String description, List<String> tags, int stepCount, int nodeCount, String createdAt, String updatedAt, Boolean valid) {
        this(id, name, description, tags, stepCount, createdAt, updatedAt, valid);
        this.nodeCount = nodeCount;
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

    public int getStepCount() {
        return stepCount;
    }

    public void setStepCount(int stepCount) {
        this.stepCount = stepCount;
    }

    public int getNodeCount() {
        return nodeCount;
    }

    public void setNodeCount(int nodeCount) {
        this.nodeCount = nodeCount;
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

    public Boolean getValid() {
        return valid;
    }

    public void setValid(Boolean valid) {
        this.valid = valid;
    }
}
