package com.openautomate.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.List;

public class UpdateTestObjectRequest {

    @NotBlank(message = "Object name is required")
    @Size(min = 1, max = 64, message = "Object name must be between 1 and 64 characters")
    @Pattern(
            regexp = "^[a-zA-Z0-9_-][a-zA-Z0-9_ -]{0,63}$",
            message = "Object name must contain only alphanumeric characters, underscores, hyphens, and spaces, and cannot start with a space"
    )
    private String name;

    @Size(max = 500, message = "Description cannot exceed 500 characters")
    private String description;

    @Size(max = 64, message = "Category cannot exceed 64 characters")
    private String category;

    @NotEmpty(message = "At least one locator strategy is required")
    @Valid
    private List<TestObjectLocatorDto> locators = new ArrayList<>();

    public UpdateTestObjectRequest() {
    }

    public UpdateTestObjectRequest(String name, String description, String category, List<TestObjectLocatorDto> locators) {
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
}
