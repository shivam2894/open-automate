package com.openautomate.model.flow;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Guarded branch inside a {@link ConditionalNode} (IF / ELSE_IF).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ConditionalBranch {

    private String branchKey;
    private String label;
    private ConditionGroup condition;
    private List<TestNode> nodes = new ArrayList<>();

    public ConditionalBranch() {
    }

    public String getBranchKey() {
        return branchKey;
    }

    public void setBranchKey(String branchKey) {
        this.branchKey = branchKey;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public ConditionGroup getCondition() {
        return condition;
    }

    public void setCondition(ConditionGroup condition) {
        this.condition = condition;
    }

    public List<TestNode> getNodes() {
        return nodes != null ? nodes : new ArrayList<>();
    }

    public void setNodes(List<TestNode> nodes) {
        this.nodes = nodes != null ? new ArrayList<>(nodes) : new ArrayList<>();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ConditionalBranch that)) return false;
        return Objects.equals(branchKey, that.branchKey)
                && Objects.equals(label, that.label)
                && Objects.equals(condition, that.condition)
                && Objects.equals(nodes, that.nodes);
    }

    @Override
    public int hashCode() {
        return Objects.hash(branchKey, label, condition, nodes);
    }
}
