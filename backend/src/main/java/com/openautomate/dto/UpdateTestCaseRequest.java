package com.openautomate.dto;

import com.openautomate.model.flow.TestNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.List;

/**
 * Payload for updating an existing canonical AST test case.
 */
public class UpdateTestCaseRequest {

    @NotBlank(message = "Test case name is required")
    @Size(max = 120, message = "Test case name cannot exceed 120 characters")
    @Pattern(regexp = "^[a-zA-Z0-9_-][a-zA-Z0-9_ -]{0,119}$",
            message = "Test case name must contain only letters, numbers, hyphens, underscores, or spaces, and cannot start with space")
    private String name;

    @Size(max = 1000, message = "Description cannot exceed 1000 characters")
    private String description;

    private List<String> tags = new ArrayList<>();

    @Valid
    private List<TestNode> nodes = new ArrayList<>();

    private com.openautomate.model.data.DataProviderConfig dataProvider;

    public UpdateTestCaseRequest() {
    }

    public UpdateTestCaseRequest(String name, String description, List<String> tags, List<TestNode> nodes) {
        this.name = name;
        this.description = description;
        if (tags != null) {
            this.tags = new ArrayList<>(tags);
        }
        if (nodes != null) {
            this.nodes = new ArrayList<>(nodes);
        }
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

    public List<TestNode> getNodes() {
        return nodes;
    }

    public void setNodes(List<TestNode> nodes) {
        this.nodes = nodes != null ? new ArrayList<>(nodes) : new ArrayList<>();
    }

    public com.openautomate.model.data.DataProviderConfig getDataProvider() {
        return dataProvider;
    }

    public void setDataProvider(com.openautomate.model.data.DataProviderConfig dataProvider) {
        this.dataProvider = dataProvider;
    }
}
