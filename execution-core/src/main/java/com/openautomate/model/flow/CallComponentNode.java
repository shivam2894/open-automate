package com.openautomate.model.flow;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Canonical AST node invoking a reusable flow component (Phase 7/8 runtime).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class CallComponentNode implements TestNode {

    private String id;
    private String name;
    private String description;
    private boolean disabled;
    private String componentId;
    private String componentName;
    private Map<String, Object> inputBindings = new LinkedHashMap<>();
    private Map<String, String> outputBindings = new LinkedHashMap<>();

    public CallComponentNode() {
    }

    @Override
    public NodeType getNodeType() {
        return NodeType.CALL_COMPONENT;
    }

    public void setNodeType(NodeType ignored) {
        if (ignored != null && ignored != NodeType.CALL_COMPONENT) {
            throw new IllegalArgumentException("CallComponentNode cannot have nodeType " + ignored);
        }
    }

    @Override
    public String getId() {
        return id;
    }

    @Override
    public void setId(String id) {
        this.id = id;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public void setName(String name) {
        this.name = name;
    }

    @Override
    public String getDescription() {
        return description;
    }

    @Override
    public void setDescription(String description) {
        this.description = description;
    }

    @Override
    public boolean isDisabled() {
        return disabled;
    }

    @Override
    public void setDisabled(boolean disabled) {
        this.disabled = disabled;
    }

    public String getComponentId() {
        return componentId;
    }

    public void setComponentId(String componentId) {
        this.componentId = componentId;
    }

    public String getComponentName() {
        return componentName;
    }

    public void setComponentName(String componentName) {
        this.componentName = componentName;
    }

    public Map<String, Object> getInputBindings() {
        return inputBindings != null ? inputBindings : new LinkedHashMap<>();
    }

    public void setInputBindings(Map<String, Object> inputBindings) {
        this.inputBindings = inputBindings != null ? new LinkedHashMap<>(inputBindings) : new LinkedHashMap<>();
    }

    public Map<String, String> getOutputBindings() {
        return outputBindings != null ? outputBindings : new LinkedHashMap<>();
    }

    public void setOutputBindings(Map<String, String> outputBindings) {
        this.outputBindings = outputBindings != null ? new LinkedHashMap<>(outputBindings) : new LinkedHashMap<>();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CallComponentNode that)) return false;
        return disabled == that.disabled
                && Objects.equals(id, that.id)
                && Objects.equals(name, that.name)
                && Objects.equals(description, that.description)
                && Objects.equals(componentId, that.componentId)
                && Objects.equals(componentName, that.componentName)
                && Objects.equals(inputBindings, that.inputBindings)
                && Objects.equals(outputBindings, that.outputBindings);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, name, description, disabled, componentId, componentName,
                inputBindings, outputBindings);
    }
}
