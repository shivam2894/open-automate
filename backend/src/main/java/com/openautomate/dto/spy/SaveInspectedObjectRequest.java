package com.openautomate.dto.spy;

import com.openautomate.dto.CreateTestObjectRequest;
import com.openautomate.dto.TestObjectLocatorDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public class SaveInspectedObjectRequest {

    @NotBlank(message = "Object name is required")
    private String name;

    private String description;

    private String category;

    @NotEmpty(message = "At least one locator definition is required")
    @Valid
    private List<TestObjectLocatorDto> locators;

    public SaveInspectedObjectRequest() {
    }

    public SaveInspectedObjectRequest(String name, String description, String category, List<TestObjectLocatorDto> locators) {
        this.name = name;
        this.description = description;
        this.category = category;
        this.locators = locators;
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

    public CreateTestObjectRequest toCreateTestObjectRequest() {
        return new CreateTestObjectRequest(name, description, category, locators);
    }
}
