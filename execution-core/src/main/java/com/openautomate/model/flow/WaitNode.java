package com.openautomate.model.flow;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Objects;

/**
 * Canonical AST node representing condition-driven synchronization waits (Phase 3 runtime).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class WaitNode implements TestNode {

    private String id;
    private String name;
    private String description;
    private boolean disabled;
    private ConditionGroup condition;
    private Integer timeoutMs;
    private Integer pollIntervalMs;

    public WaitNode() {
    }

    @Override
    public NodeType getNodeType() {
        return NodeType.WAIT;
    }

    public void setNodeType(NodeType ignored) {
        if (ignored != null && ignored != NodeType.WAIT) {
            throw new IllegalArgumentException("WaitNode cannot have nodeType " + ignored);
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

    public ConditionGroup getCondition() {
        return condition;
    }

    public void setCondition(ConditionGroup condition) {
        this.condition = condition;
    }

    public Integer getTimeoutMs() {
        return timeoutMs;
    }

    public void setTimeoutMs(Integer timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    public Integer getPollIntervalMs() {
        return pollIntervalMs;
    }

    public void setPollIntervalMs(Integer pollIntervalMs) {
        this.pollIntervalMs = pollIntervalMs;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof WaitNode that)) return false;
        return disabled == that.disabled
                && Objects.equals(id, that.id)
                && Objects.equals(name, that.name)
                && Objects.equals(description, that.description)
                && Objects.equals(condition, that.condition)
                && Objects.equals(timeoutMs, that.timeoutMs)
                && Objects.equals(pollIntervalMs, that.pollIntervalMs);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, name, description, disabled, condition, timeoutMs, pollIntervalMs);
    }
}
