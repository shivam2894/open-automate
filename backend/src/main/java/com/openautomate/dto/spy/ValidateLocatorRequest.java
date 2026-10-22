package com.openautomate.dto.spy;

import com.openautomate.model.LocatorStrategy;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class ValidateLocatorRequest {

    @NotNull(message = "Locator strategy is required")
    private LocatorStrategy strategy;

    @NotBlank(message = "Locator value cannot be blank")
    private String value;

    private Boolean exact;

    public ValidateLocatorRequest() {
    }

    public ValidateLocatorRequest(LocatorStrategy strategy, String value, Boolean exact) {
        this.strategy = strategy;
        this.value = value;
        this.exact = exact;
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
}
