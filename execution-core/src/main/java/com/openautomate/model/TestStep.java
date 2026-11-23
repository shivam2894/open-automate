package com.openautomate.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Represents a single declarative step in a test case sequence.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TestStep {

    private String id;
    private String name;
    private ActionType action;
    private String objectId;
    private Map<String, Object> parameters = new LinkedHashMap<>();
    private java.util.Set<String> sensitiveParameterKeys = new java.util.LinkedHashSet<>();
    private java.util.Set<String> nonSensitiveParameterKeys = new java.util.LinkedHashSet<>();

    public TestStep() {
    }

    public TestStep(String id, String name, ActionType action, String objectId, Map<String, Object> parameters) {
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

    public java.util.Set<String> getSensitiveParameterKeys() {
        return sensitiveParameterKeys != null ? sensitiveParameterKeys : java.util.Collections.emptySet();
    }

    public void setSensitiveParameterKeys(java.util.Set<String> sensitiveParameterKeys) {
        this.sensitiveParameterKeys = sensitiveParameterKeys != null ? new java.util.LinkedHashSet<>(sensitiveParameterKeys) : new java.util.LinkedHashSet<>();
    }

    public java.util.Set<String> getNonSensitiveParameterKeys() {
        return nonSensitiveParameterKeys != null ? nonSensitiveParameterKeys : java.util.Collections.emptySet();
    }

    public void setNonSensitiveParameterKeys(java.util.Set<String> nonSensitiveParameterKeys) {
        this.nonSensitiveParameterKeys = nonSensitiveParameterKeys != null ? new java.util.LinkedHashSet<>(nonSensitiveParameterKeys) : new java.util.LinkedHashSet<>();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        TestStep testStep = (TestStep) o;
        return Objects.equals(id, testStep.id) &&
                Objects.equals(name, testStep.name) &&
                action == testStep.action &&
                Objects.equals(objectId, testStep.objectId) &&
                Objects.equals(parameters, testStep.parameters);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, name, action, objectId, parameters);
    }

    @Override
    public String toString() {
        return "TestStep{" +
                "id='" + id + '\'' +
                ", name='" + name + '\'' +
                ", action=" + action +
                ", objectId='" + objectId + '\'' +
                ", parameters=" + parameters +
                '}';
    }
}
