package com.openautomate.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.flow.TestNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Domain entity representing a canonical hierarchical test case stored in a project's tests/ directory as YAML.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TestCase {

    private String schemaVersion = "2.0";
    private String id;
    private String name;
    private String description;
    private List<String> tags = new ArrayList<>();
    private List<TestNode> nodes = new ArrayList<>();
    private com.openautomate.model.data.DataProviderConfig dataProvider;
    private ImportReceipt importReceipt;
    private String createdAt;
    private String updatedAt;

    public TestCase() {
    }

    public TestCase(String id, String name, String description, List<String> tags, List<TestNode> nodes, String createdAt, String updatedAt) {
        this.schemaVersion = "2.0";
        this.id = id;
        this.name = name;
        this.description = description;
        if (tags != null) {
            this.tags = new ArrayList<>(tags);
        }
        if (nodes != null) {
            this.nodes = new ArrayList<>(nodes);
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

    public List<TestNode> getNodes() {
        return nodes;
    }

    public void setNodes(List<TestNode> nodes) {
        this.nodes = nodes != null ? new ArrayList<>(nodes) : new ArrayList<>();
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

    public com.openautomate.model.data.DataProviderConfig getDataProvider() {
        return dataProvider;
    }

    public void setDataProvider(com.openautomate.model.data.DataProviderConfig dataProvider) {
        this.dataProvider = dataProvider;
    }

    public ImportReceipt getImportReceipt() {
        return importReceipt;
    }

    public void setImportReceipt(ImportReceipt importReceipt) {
        this.importReceipt = importReceipt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        TestCase testCase = (TestCase) o;
        return Objects.equals(schemaVersion, testCase.schemaVersion) &&
                Objects.equals(id, testCase.id) &&
                Objects.equals(name, testCase.name) &&
                Objects.equals(description, testCase.description) &&
                Objects.equals(tags, testCase.tags) &&
                Objects.equals(nodes, testCase.nodes);
    }

    @Override
    public int hashCode() {
        return Objects.hash(schemaVersion, id, name, description, tags, nodes);
    }

    @Override
    public String toString() {
        return "TestCase{" +
                "id='" + id + '\'' +
                ", name='" + name + '\'' +
                ", nodesCount=" + (nodes != null ? nodes.size() : 0) +
                '}';
    }
}
