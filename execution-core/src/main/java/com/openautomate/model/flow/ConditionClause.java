package com.openautomate.model.flow;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Objects;

/**
 * Atomic predicate clause inside a {@link ConditionGroup} (reserved AST contract for Phase 2+).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ConditionClause {

    private String id;
    private ConditionType conditionType;
    private String objectId;
    private String variableName;
    private String attributeName;
    private ComparisonOperator operator;
    private String expectedValue;
    private Integer timeoutMs;
    private Boolean caseSensitive;
    private MatchPolicy matchPolicy;
    private boolean negated;

    public ConditionClause() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public ConditionType getConditionType() {
        return conditionType;
    }

    public void setConditionType(ConditionType conditionType) {
        this.conditionType = conditionType;
    }

    public String getObjectId() {
        return objectId;
    }

    public void setObjectId(String objectId) {
        this.objectId = objectId;
    }

    public String getVariableName() {
        return variableName;
    }

    public void setVariableName(String variableName) {
        this.variableName = variableName;
    }

    public String getAttributeName() {
        return attributeName;
    }

    public void setAttributeName(String attributeName) {
        this.attributeName = attributeName;
    }

    public ComparisonOperator getOperator() {
        return operator;
    }

    public void setOperator(ComparisonOperator operator) {
        this.operator = operator;
    }

    public String getExpectedValue() {
        return expectedValue;
    }

    public void setExpectedValue(String expectedValue) {
        this.expectedValue = expectedValue;
    }

    public Integer getTimeoutMs() {
        return timeoutMs;
    }

    public void setTimeoutMs(Integer timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    public Boolean getCaseSensitive() {
        return caseSensitive;
    }

    public void setCaseSensitive(Boolean caseSensitive) {
        this.caseSensitive = caseSensitive;
    }

    public MatchPolicy getMatchPolicy() {
        return matchPolicy;
    }

    public void setMatchPolicy(MatchPolicy matchPolicy) {
        this.matchPolicy = matchPolicy;
    }

    public boolean isNegated() {
        return negated;
    }

    public void setNegated(boolean negated) {
        this.negated = negated;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ConditionClause that)) return false;
        return negated == that.negated
                && Objects.equals(id, that.id)
                && conditionType == that.conditionType
                && Objects.equals(objectId, that.objectId)
                && Objects.equals(variableName, that.variableName)
                && Objects.equals(attributeName, that.attributeName)
                && operator == that.operator
                && Objects.equals(expectedValue, that.expectedValue)
                && Objects.equals(timeoutMs, that.timeoutMs)
                && Objects.equals(caseSensitive, that.caseSensitive)
                && matchPolicy == that.matchPolicy;
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, conditionType, objectId, variableName, attributeName, operator,
                expectedValue, timeoutMs, caseSensitive, matchPolicy, negated);
    }
}
