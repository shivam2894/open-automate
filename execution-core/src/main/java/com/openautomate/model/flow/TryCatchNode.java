package com.openautomate.model.flow;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Canonical AST node representing TRY / CATCH / FINALLY error recovery blocks (Phase 6 runtime).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TryCatchNode implements TestNode {

    private String id;
    private String name;
    private String description;
    private boolean disabled;
    private String errorVariableName;
    private List<TestNode> tryNodes = new ArrayList<>();
    private List<TestNode> catchNodes = new ArrayList<>();
    private List<TestNode> finallyNodes = new ArrayList<>();

    public TryCatchNode() {
    }

    @Override
    public NodeType getNodeType() {
        return NodeType.TRY_CATCH;
    }

    public void setNodeType(NodeType ignored) {
        if (ignored != null && ignored != NodeType.TRY_CATCH) {
            throw new IllegalArgumentException("TryCatchNode cannot have nodeType " + ignored);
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

    public String getErrorVariableName() {
        return errorVariableName;
    }

    public void setErrorVariableName(String errorVariableName) {
        this.errorVariableName = errorVariableName;
    }

    public List<TestNode> getTryNodes() {
        return tryNodes != null ? tryNodes : new ArrayList<>();
    }

    public void setTryNodes(List<TestNode> tryNodes) {
        this.tryNodes = tryNodes != null ? new ArrayList<>(tryNodes) : new ArrayList<>();
    }

    public List<TestNode> getCatchNodes() {
        return catchNodes != null ? catchNodes : new ArrayList<>();
    }

    public void setCatchNodes(List<TestNode> catchNodes) {
        this.catchNodes = catchNodes != null ? new ArrayList<>(catchNodes) : new ArrayList<>();
    }

    public List<TestNode> getFinallyNodes() {
        return finallyNodes != null ? finallyNodes : new ArrayList<>();
    }

    public void setFinallyNodes(List<TestNode> finallyNodes) {
        this.finallyNodes = finallyNodes != null ? new ArrayList<>(finallyNodes) : new ArrayList<>();
    }

    @Override
    public List<TestNode> directChildNodes() {
        List<TestNode> children = new ArrayList<>();
        if (tryNodes != null) children.addAll(tryNodes);
        if (catchNodes != null) children.addAll(catchNodes);
        if (finallyNodes != null) children.addAll(finallyNodes);
        return children;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof TryCatchNode that)) return false;
        return disabled == that.disabled
                && Objects.equals(id, that.id)
                && Objects.equals(name, that.name)
                && Objects.equals(description, that.description)
                && Objects.equals(errorVariableName, that.errorVariableName)
                && Objects.equals(tryNodes, that.tryNodes)
                && Objects.equals(catchNodes, that.catchNodes)
                && Objects.equals(finallyNodes, that.finallyNodes);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, name, description, disabled, errorVariableName, tryNodes, catchNodes, finallyNodes);
    }
}
