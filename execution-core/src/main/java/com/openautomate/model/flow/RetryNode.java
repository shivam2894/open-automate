package com.openautomate.model.flow;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Canonical AST node wrapping child nodes with bounded retry semantics (Phase 6 runtime).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class RetryNode implements TestNode {

    private String id;
    private String name;
    private String description;
    private boolean disabled;
    private RetryPolicy policy;
    private List<TestNode> nodes = new ArrayList<>();

    public RetryNode() {
    }

    @Override
    public NodeType getNodeType() {
        return NodeType.RETRY;
    }

    public void setNodeType(NodeType ignored) {
        if (ignored != null && ignored != NodeType.RETRY) {
            throw new IllegalArgumentException("RetryNode cannot have nodeType " + ignored);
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

    public RetryPolicy getPolicy() {
        return policy;
    }

    public void setPolicy(RetryPolicy policy) {
        this.policy = policy;
    }

    public List<TestNode> getNodes() {
        return nodes != null ? nodes : new ArrayList<>();
    }

    public void setNodes(List<TestNode> nodes) {
        this.nodes = nodes != null ? new ArrayList<>(nodes) : new ArrayList<>();
    }

    @Override
    public List<TestNode> directChildNodes() {
        return nodes != null ? new ArrayList<>(nodes) : new ArrayList<>();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof RetryNode that)) return false;
        return disabled == that.disabled
                && Objects.equals(id, that.id)
                && Objects.equals(name, that.name)
                && Objects.equals(description, that.description)
                && Objects.equals(policy, that.policy)
                && Objects.equals(nodes, that.nodes);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, name, description, disabled, policy, nodes);
    }
}
