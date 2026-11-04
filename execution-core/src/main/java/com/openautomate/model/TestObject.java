package com.openautomate.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class TestObject {

    private String schemaVersion = "1.0";
    private String id;
    private String name;
    private String description;
    private String category;
    private List<TestObjectLocator> locators = new ArrayList<>();
    private String createdAt;
    private String updatedAt;
    private String originOperationId;

    public TestObject() {
    }

    public TestObject(String id, String name, List<TestObjectLocator> locators) {
        this.id = id;
        this.name = name;
        this.locators = locators != null ? locators : new ArrayList<>();
    }

    public TestObject(String schemaVersion, String id, String name, String description, String category,
                      List<TestObjectLocator> locators, String createdAt, String updatedAt) {
        this.schemaVersion = schemaVersion != null ? schemaVersion : "1.0";
        this.id = id;
        this.name = name;
        this.description = description;
        this.category = category;
        this.locators = locators != null ? locators : new ArrayList<>();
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

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public List<TestObjectLocator> getLocators() {
        return locators;
    }

    public void setLocators(List<TestObjectLocator> locators) {
        this.locators = locators;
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

    public String getOriginOperationId() {
        return originOperationId;
    }

    public void setOriginOperationId(String originOperationId) {
        this.originOperationId = originOperationId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof TestObject that)) return false;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
