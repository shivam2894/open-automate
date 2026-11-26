package com.openautomate.model.flow;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Objects;

/**
 * Canonical AST node representing runtime variable assignment or extraction (Phase 4 runtime).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class VariableNode implements TestNode {

    private String id;
    private String name;
    private String description;
    private boolean disabled;
    private String variableName;
    private VariableOperation operation;
    private String value;
    private String objectId;
    private String attributeName;
    private VariableScope scope = VariableScope.FLOW;
    private boolean sensitive;

    public VariableNode() {
    }

    @Override
    public NodeType getNodeType() {
        return NodeType.VARIABLE;
    }

    public void setNodeType(NodeType ignored) {
        if (ignored != null && ignored != NodeType.VARIABLE) {
            throw new IllegalArgumentException("VariableNode cannot have nodeType " + ignored);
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

    public String getVariableName() {
        return variableName;
    }

    public void setVariableName(String variableName) {
        this.variableName = variableName;
    }

    public VariableOperation getOperation() {
        return operation;
    }

    public void setOperation(VariableOperation operation) {
        this.operation = operation;
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }

    public String getObjectId() {
        return objectId;
    }

    public void setObjectId(String objectId) {
        this.objectId = objectId;
    }

    public String getAttributeName() {
        return attributeName;
    }

    public void setAttributeName(String attributeName) {
        this.attributeName = attributeName;
    }

    public VariableScope getScope() {
        return scope != null ? scope : VariableScope.FLOW;
    }

    public void setScope(VariableScope scope) {
        this.scope = scope != null ? scope : VariableScope.FLOW;
    }

    public boolean isSensitive() {
        return sensitive;
    }

    public void setSensitive(boolean sensitive) {
        this.sensitive = sensitive;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof VariableNode that)) return false;
        return disabled == that.disabled
                && sensitive == that.sensitive
                && Objects.equals(id, that.id)
                && Objects.equals(name, that.name)
                && Objects.equals(description, that.description)
                && Objects.equals(variableName, that.variableName)
                && operation == that.operation
                && Objects.equals(value, that.value)
                && Objects.equals(objectId, that.objectId)
                && Objects.equals(attributeName, that.attributeName)
                && scope == that.scope;
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, name, description, disabled, variableName, operation, value,
                objectId, attributeName, scope, sensitive);
    }
}
