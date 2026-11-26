package com.openautomate.model.flow;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Objects;

/**
 * Declares an input or output parameter on a reusable {@link FlowComponent}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ComponentParameterDefinition {

    private String name;
    private ComponentParameterType type = ComponentParameterType.STRING;
    private boolean required;
    private String defaultValue;
    private String description;

    public ComponentParameterDefinition() {
    }

    public ComponentParameterDefinition(String name, ComponentParameterType type, boolean required, String defaultValue) {
        this.name = name;
        this.type = type != null ? type : ComponentParameterType.STRING;
        this.required = required;
        this.defaultValue = defaultValue;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public ComponentParameterType getType() {
        return type != null ? type : ComponentParameterType.STRING;
    }

    public void setType(ComponentParameterType type) {
        this.type = type != null ? type : ComponentParameterType.STRING;
    }

    public boolean isRequired() {
        return required;
    }

    public void setRequired(boolean required) {
        this.required = required;
    }

    public String getDefaultValue() {
        return defaultValue;
    }

    public void setDefaultValue(String defaultValue) {
        this.defaultValue = defaultValue;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ComponentParameterDefinition that)) return false;
        return required == that.required
                && Objects.equals(name, that.name)
                && getType() == that.getType()
                && Objects.equals(defaultValue, that.defaultValue)
                && Objects.equals(description, that.description);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, getType(), required, defaultValue, description);
    }
}
