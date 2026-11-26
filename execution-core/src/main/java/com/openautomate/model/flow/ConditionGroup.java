package com.openautomate.model.flow;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Boolean group combining {@link ConditionClause} leaves and nested groups (reserved AST contract for Phase 2+).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ConditionGroup {

    private LogicalOperator operator = LogicalOperator.AND;
    private boolean negated;
    private List<ConditionClause> clauses = new ArrayList<>();
    private List<ConditionGroup> nestedGroups = new ArrayList<>();

    public ConditionGroup() {
    }

    public LogicalOperator getOperator() {
        return operator != null ? operator : LogicalOperator.AND;
    }

    public void setOperator(LogicalOperator operator) {
        this.operator = operator != null ? operator : LogicalOperator.AND;
    }

    public boolean isNegated() {
        return negated;
    }

    public void setNegated(boolean negated) {
        this.negated = negated;
    }

    public List<ConditionClause> getClauses() {
        return clauses != null ? clauses : new ArrayList<>();
    }

    public void setClauses(List<ConditionClause> clauses) {
        this.clauses = clauses != null ? new ArrayList<>(clauses) : new ArrayList<>();
    }

    public List<ConditionGroup> getNestedGroups() {
        return nestedGroups != null ? nestedGroups : new ArrayList<>();
    }

    public void setNestedGroups(List<ConditionGroup> nestedGroups) {
        this.nestedGroups = nestedGroups != null ? new ArrayList<>(nestedGroups) : new ArrayList<>();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ConditionGroup that)) return false;
        return negated == that.negated
                && operator == that.operator
                && Objects.equals(clauses, that.clauses)
                && Objects.equals(nestedGroups, that.nestedGroups);
    }

    @Override
    public int hashCode() {
        return Objects.hash(operator, negated, clauses, nestedGroups);
    }
}
