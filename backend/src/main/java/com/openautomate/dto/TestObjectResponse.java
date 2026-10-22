package com.openautomate.dto;

import com.openautomate.model.TestObject;

import java.util.List;
import java.util.stream.Collectors;

public class TestObjectResponse {

    private String schemaVersion;
    private String id;
    private String name;
    private String description;
    private String category;
    private List<TestObjectLocatorDto> locators;
    private String createdAt;
    private String updatedAt;

    public TestObjectResponse() {
    }

    public TestObjectResponse(String schemaVersion, String id, String name, String description, String category,
                              List<TestObjectLocatorDto> locators, String createdAt, String updatedAt) {
        this.schemaVersion = schemaVersion;
        this.id = id;
        this.name = name;
        this.description = description;
        this.category = category;
        this.locators = locators;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static TestObjectResponse from(TestObject obj) {
        List<TestObjectLocatorDto> locatorDtos = obj.getLocators().stream()
                .map(TestObjectLocatorDto::from)
                .collect(Collectors.toList());

        return new TestObjectResponse(
                obj.getSchemaVersion(),
                obj.getId(),
                obj.getName(),
                obj.getDescription(),
                obj.getCategory(),
                locatorDtos,
                obj.getCreatedAt(),
                obj.getUpdatedAt()
        );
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

    public List<TestObjectLocatorDto> getLocators() {
        return locators;
    }

    public void setLocators(List<TestObjectLocatorDto> locators) {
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
}
