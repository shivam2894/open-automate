package com.openautomate.model.flow;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Project-scoped reusable parameterized flow component persisted under
 * {@code <project>/components/<componentId>.yaml}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class FlowComponent {

    private String schemaVersion = "2.0";
    private String id;
    private String projectId;
    private String name;
    private String description;
    private List<ComponentParameterDefinition> inputParameters = new ArrayList<>();
    private List<ComponentParameterDefinition> outputParameters = new ArrayList<>();
    private List<TestNode> nodes = new ArrayList<>();
    private Instant createdAt;
    private Instant updatedAt;

    public FlowComponent() {
    }

    public String getSchemaVersion() {
        return schemaVersion != null ? schemaVersion : "2.0";
    }

    public void setSchemaVersion(String schemaVersion) {
        this.schemaVersion = schemaVersion != null ? schemaVersion : "2.0";
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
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

    public List<ComponentParameterDefinition> getInputParameters() {
        return inputParameters != null ? inputParameters : new ArrayList<>();
    }

    public void setInputParameters(List<ComponentParameterDefinition> inputParameters) {
        this.inputParameters = inputParameters != null ? new ArrayList<>(inputParameters) : new ArrayList<>();
    }

    public List<ComponentParameterDefinition> getOutputParameters() {
        return outputParameters != null ? outputParameters : new ArrayList<>();
    }

    public void setOutputParameters(List<ComponentParameterDefinition> outputParameters) {
        this.outputParameters = outputParameters != null ? new ArrayList<>(outputParameters) : new ArrayList<>();
    }

    public List<TestNode> getNodes() {
        return nodes != null ? nodes : new ArrayList<>();
    }

    public void setNodes(List<TestNode> nodes) {
        this.nodes = nodes != null ? new ArrayList<>(nodes) : new ArrayList<>();
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
