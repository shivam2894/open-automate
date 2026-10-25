package com.openautomate.dto.data;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class DatasetVariableMappingDto {

    private String id;
    private String projectId;
    private String datasetId;
    private String name;
    private String description;
    private boolean isDefault;
    private Map<String, String> mappingRules = new LinkedHashMap<>();
    private Instant createdAt;
    private Instant updatedAt;
    private UUID createdByUserId;

    public DatasetVariableMappingDto() {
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

    public String getDatasetId() {
        return datasetId;
    }

    public void setDatasetId(String datasetId) {
        this.datasetId = datasetId;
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

    public Map<String, String> getMappings() {
        return mappingRules;
    }

    public void setMappings(Map<String, String> mappings) {
        setMappingRules(mappings);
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

    public UUID getCreatedByUserId() {
        return createdByUserId;
    }

    public void setCreatedByUserId(UUID createdByUserId) {
        this.createdByUserId = createdByUserId;
    }
}
