package com.openautomate.model.flow;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Canonical AST node representing WHILE / REPEAT_UNTIL / FOR_COUNT / FOR_EACH bounded loops (Phase 6 runtime).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class LoopNode implements TestNode {

    private String id;
    private String name;
    private String description;
    private boolean disabled;
    private LoopType loopType;
    private ConditionGroup condition;
    private Integer maxIterations;
    private Integer count;
    private String collectionVariable;
    private String itemVariable;
    private String indexVariable;
    private List<TestNode> bodyNodes = new ArrayList<>();

    public LoopNode() {
    }

    @Override
    public NodeType getNodeType() {
        return NodeType.LOOP;
    }

    public void setNodeType(NodeType ignored) {
        if (ignored != null && ignored != NodeType.LOOP) {
            throw new IllegalArgumentException("LoopNode cannot have nodeType " + ignored);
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

    public LoopType getLoopType() {
        return loopType;
    }

    public void setLoopType(LoopType loopType) {
        this.loopType = loopType;
    }

    public ConditionGroup getCondition() {
        return condition;
    }

    public void setCondition(ConditionGroup condition) {
        this.condition = condition;
    }

    public Integer getMaxIterations() {
        return maxIterations;
    }

    public void setMaxIterations(Integer maxIterations) {
        this.maxIterations = maxIterations;
    }

    public Integer getCount() {
        return count;
    }

    public void setCount(Integer count) {
        this.count = count;
    }

    public String getCollectionVariable() {
        return collectionVariable;
    }

    public void setCollectionVariable(String collectionVariable) {
        this.collectionVariable = collectionVariable;
    }

    public String getItemVariable() {
        return itemVariable;
    }

    public void setItemVariable(String itemVariable) {
        this.itemVariable = itemVariable;
    }

    public String getIndexVariable() {
        return indexVariable;
    }

    public void setIndexVariable(String indexVariable) {
        this.indexVariable = indexVariable;
    }

    public List<TestNode> getBodyNodes() {
        return bodyNodes != null ? bodyNodes : new ArrayList<>();
    }

    public void setBodyNodes(List<TestNode> bodyNodes) {
        this.bodyNodes = bodyNodes != null ? new ArrayList<>(bodyNodes) : new ArrayList<>();
    }

    @Override
    public List<TestNode> directChildNodes() {
        return bodyNodes != null ? new ArrayList<>(bodyNodes) : new ArrayList<>();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof LoopNode that)) return false;
        return disabled == that.disabled
                && Objects.equals(id, that.id)
                && Objects.equals(name, that.name)
                && Objects.equals(description, that.description)
                && loopType == that.loopType
                && Objects.equals(condition, that.condition)
                && Objects.equals(maxIterations, that.maxIterations)
                && Objects.equals(count, that.count)
                && Objects.equals(collectionVariable, that.collectionVariable)
                && Objects.equals(itemVariable, that.itemVariable)
                && Objects.equals(indexVariable, that.indexVariable)
                && Objects.equals(bodyNodes, that.bodyNodes);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, name, description, disabled, loopType, condition, maxIterations, count,
                collectionVariable, itemVariable, indexVariable, bodyNodes);
    }
}
