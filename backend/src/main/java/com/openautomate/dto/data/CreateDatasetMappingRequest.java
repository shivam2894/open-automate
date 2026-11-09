package com.openautomate.dto.data;

import jakarta.validation.constraints.NotBlank;

import java.util.LinkedHashMap;
import java.util.Map;

public class CreateDatasetMappingRequest {

    @NotBlank(message = "Mapping profile name must not be blank")
    private String name;

    private String description;

    private boolean isDefault;

    @com.fasterxml.jackson.annotation.JsonAlias({"mappings", "rules"})
    private Map<String, String> mappingRules = new LinkedHashMap<>();

    @com.fasterxml.jackson.annotation.JsonCreator
    public CreateDatasetMappingRequest() {
    }

    public CreateDatasetMappingRequest(String name, String description, boolean isDefault, Map<String, String> mappingRules) {
        this.name = name;
        this.description = description;
        this.isDefault = isDefault;
        if (mappingRules != null) {
            this.mappingRules = new LinkedHashMap<>(mappingRules);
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

    public boolean isDefault() {
        return isDefault;
    }

    public void setDefault(boolean aDefault) {
        isDefault = aDefault;
    }

    public Map<String, String> getMappingRules() {
        return mappingRules;
    }

    public void setMappingRules(Map<String, String> mappingRules) {
        this.mappingRules = mappingRules != null ? new LinkedHashMap<>(mappingRules) : new LinkedHashMap<>();
    }

    public void setMappings(Map<String, String> mappings) {
        setMappingRules(mappings);
    }
}
