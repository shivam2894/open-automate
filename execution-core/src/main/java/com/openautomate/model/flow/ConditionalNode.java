package com.openautomate.model.flow;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Canonical AST node representing IF / ELSE IF / ELSE conditional branching (Phase 2 runtime).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ConditionalNode implements TestNode {

    private String id;
    private String name;
    private String description;
    private boolean disabled;
    private List<ConditionalBranch> branches = new ArrayList<>();
    private List<TestNode> elseNodes = new ArrayList<>();

    public ConditionalNode() {
    }

    @Override
    public NodeType getNodeType() {
        return NodeType.CONDITIONAL;
    }

    public void setNodeType(NodeType ignored) {
        if (ignored != null && ignored != NodeType.CONDITIONAL) {
            throw new IllegalArgumentException("ConditionalNode cannot have nodeType " + ignored);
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

    public List<ConditionalBranch> getBranches() {
        return branches != null ? branches : new ArrayList<>();
    }

    public void setBranches(List<ConditionalBranch> branches) {
        this.branches = branches != null ? new ArrayList<>(branches) : new ArrayList<>();
    }

    public List<TestNode> getElseNodes() {
        return elseNodes != null ? elseNodes : new ArrayList<>();
    }

    public void setElseNodes(List<TestNode> elseNodes) {
        this.elseNodes = elseNodes != null ? new ArrayList<>(elseNodes) : new ArrayList<>();
    }

    @Override
    public List<TestNode> directChildNodes() {
        List<TestNode> children = new ArrayList<>();
        if (branches != null) {
            for (ConditionalBranch b : branches) {
                if (b != null && b.getNodes() != null) {
                    children.addAll(b.getNodes());
                }
            }
        }
        if (elseNodes != null) {
            children.addAll(elseNodes);
        }
        return children;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ConditionalNode that)) return false;
        return disabled == that.disabled
                && Objects.equals(id, that.id)
                && Objects.equals(name, that.name)
                && Objects.equals(description, that.description)
                && Objects.equals(branches, that.branches)
                && Objects.equals(elseNodes, that.elseNodes);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, name, description, disabled, branches, elseNodes);
    }
}
