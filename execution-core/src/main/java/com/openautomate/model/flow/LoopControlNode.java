package com.openautomate.model.flow;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Objects;

/**
 * Canonical AST node representing BREAK or CONTINUE loop flow control (Phase 5 runtime).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class LoopControlNode implements TestNode {

    private String id;
    private String name;
    private String description;
    private boolean disabled;
    private LoopControlType controlType;

    public LoopControlNode() {
    }

    @Override
    public NodeType getNodeType() {
        return NodeType.LOOP_CONTROL;
    }

    public void setNodeType(NodeType ignored) {
        if (ignored != null && ignored != NodeType.LOOP_CONTROL) {
            throw new IllegalArgumentException("LoopControlNode cannot have nodeType " + ignored);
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

    public LoopControlType getControlType() {
        return controlType;
    }

    public void setControlType(LoopControlType controlType) {
        this.controlType = controlType;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof LoopControlNode that)) return false;
        return disabled == that.disabled
                && Objects.equals(id, that.id)
                && Objects.equals(name, that.name)
                && Objects.equals(description, that.description)
                && controlType == that.controlType;
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, name, description, disabled, controlType);
    }
}
