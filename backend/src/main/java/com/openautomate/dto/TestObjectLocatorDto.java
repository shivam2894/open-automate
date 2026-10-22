package com.openautomate.dto;

import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObjectLocator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.UUID;

public class TestObjectLocatorDto {

    private String id;

    @NotNull(message = "Locator strategy is required")
    private LocatorStrategy strategy;

    @NotBlank(message = "Locator value is required")
    private String value;

    @Positive(message = "Priority must be a positive integer (1, 2, 3...)")
    private int priority = 1;

    private boolean enabled = true;

    private Boolean exact;

    public TestObjectLocatorDto() {
    }

    public TestObjectLocatorDto(LocatorStrategy strategy, String value, int priority) {
        this(UUID.randomUUID().toString(), strategy, value, priority, true, null);
    }

    public TestObjectLocatorDto(String id, LocatorStrategy strategy, String value, int priority, boolean enabled, Boolean exact) {
        this.id = id;
        this.strategy = strategy;
        this.value = value;
        this.priority = priority;
        this.enabled = enabled;
        this.exact = exact;
    }

    public static TestObjectLocatorDto from(TestObjectLocator locator) {
        return new TestObjectLocatorDto(
                locator.getId(),
                locator.getStrategy(),
                locator.getValue(),
                locator.getPriority(),
                locator.isEnabled(),
                locator.getExact()
        );
    }

    public TestObjectLocator toModel() {
        return new TestObjectLocator(
                id != null && !id.trim().isEmpty() ? id : UUID.randomUUID().toString(),
                strategy,
                value != null ? value.trim() : null,
                priority,
                enabled,
                exact
        );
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
}
