package com.openautomate.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Objects;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class TestObjectLocator {

    private String id;
    private LocatorStrategy strategy;
    private String value;
    private int priority;
    private boolean enabled = true;
    private Boolean exact;

    public TestObjectLocator() {
    }

    public TestObjectLocator(String id, LocatorStrategy strategy, String value, int priority, boolean enabled, Boolean exact) {
        this.id = id != null ? id : UUID.randomUUID().toString();
        this.strategy = strategy;
        this.value = value;
        this.priority = priority;
        this.enabled = enabled;
        this.exact = exact;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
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

    public Boolean getExact() {
        return exact;
    }

    public void setExact(Boolean exact) {
        this.exact = exact;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof TestObjectLocator that)) return false;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
