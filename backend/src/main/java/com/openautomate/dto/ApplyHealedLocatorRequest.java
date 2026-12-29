package com.openautomate.dto;

import com.openautomate.model.LocatorStrategy;
import jakarta.validation.constraints.NotBlank;

public class ApplyHealedLocatorRequest {

    private LocatorStrategy strategy = LocatorStrategy.XPATH;

    @NotBlank(message = "Healed locator value cannot be blank")
    private String value;

    private String replaceBrokenValue;

    public LocatorStrategy getStrategy() {
        return strategy != null ? strategy : LocatorStrategy.XPATH;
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

    public String getReplaceBrokenValue() {
        return replaceBrokenValue;
    }

    public void setReplaceBrokenValue(String replaceBrokenValue) {
        this.replaceBrokenValue = replaceBrokenValue;
    }
}
