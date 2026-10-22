package com.openautomate.dto;

import com.openautomate.model.ActionType;
import jakarta.validation.constraints.NotNull;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Data Transfer Object for a single test step in create / update requests.
 */
public class TestStepDto {

    private String id;
    private String name;

    @NotNull(message = "Action type is required for each step")
    private ActionType action;

    private String objectId;
    private Map<String, Object> parameters = new LinkedHashMap<>();

    public TestStepDto() {
    }

    public TestStepDto(String id, String name, ActionType action, String objectId, Map<String, Object> parameters) {
        this.id = id;
        this.name = name;
        this.action = action;
        this.objectId = objectId;
        if (parameters != null) {
            this.parameters = new LinkedHashMap<>(parameters);
        }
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

    public ActionType getAction() {
        return action;
    }

    public void setAction(ActionType action) {
        this.action = action;
    }

    public String getObjectId() {
        return objectId;
    }

    public void setObjectId(String objectId) {
        this.objectId = objectId;
    }

    public Map<String, Object> getParameters() {
        return parameters;
    }

    public void setParameters(Map<String, Object> parameters) {
        this.parameters = parameters != null ? new LinkedHashMap<>(parameters) : new LinkedHashMap<>();
    }
}
