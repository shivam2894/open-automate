package com.openautomate.model.spy;

import com.openautomate.model.LocatorStrategy;

import java.util.Objects;

/**
 * A generated candidate locator for an inspected element, including live validation
 * metrics (matchCount, uniqueness, validity).
 */
public class LocatorCandidate {

    private LocatorStrategy strategy;
    private String value;
    private Boolean exact;
    private int priority;
    private boolean enabled;
    private int matchCount;
    private boolean unique;
    private boolean valid;
    private String description;

    public LocatorCandidate() {
    }

    public LocatorCandidate(LocatorStrategy strategy, String value, Boolean exact, int priority,
                            boolean enabled, int matchCount, boolean unique, boolean valid, String description) {
        this.strategy = strategy;
        this.value = value;
        this.exact = exact != null ? exact : false;
        this.priority = priority;
        this.enabled = enabled;
        this.matchCount = matchCount;
        this.unique = unique;
        this.valid = valid;
        this.description = description;
    }

    public LocatorStrategy getStrategy() {
        return strategy;
    }

    public void setStrategy(LocatorStrategy strategy) {
        this.strategy = strategy;
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }

    public Boolean getExact() {
        return exact;
    }

    public void setExact(Boolean exact) {
        this.exact = exact;
    }

    public int getPriority() {
        return priority;
    }

    public void setPriority(int priority) {
        this.priority = priority;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getMatchCount() {
        return matchCount;
    }

    public void setMatchCount(int matchCount) {
        this.matchCount = matchCount;
    }

    public boolean isUnique() {
        return unique;
    }

    public void setUnique(boolean unique) {
        this.unique = unique;
    }

    public boolean isValid() {
        return valid;
    }

    public void setValid(boolean valid) {
        this.valid = valid;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        LocatorCandidate that = (LocatorCandidate) o;
        return priority == that.priority && enabled == that.enabled &&
                matchCount == that.matchCount && unique == that.unique &&
                valid == that.valid && strategy == that.strategy &&
                Objects.equals(value, that.value) && Objects.equals(exact, that.exact);
    }

    @Override
    public int hashCode() {
        return Objects.hash(strategy, value, exact, priority, enabled, matchCount, unique, valid);
    }
}
