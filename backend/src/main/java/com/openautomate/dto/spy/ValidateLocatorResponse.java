package com.openautomate.dto.spy;

import com.openautomate.model.LocatorStrategy;

public class ValidateLocatorResponse {

    private LocatorStrategy strategy;
    private String value;
    private int matchCount;
    private boolean unique;
    private boolean valid;
    private String errorMessage;

    public ValidateLocatorResponse() {
    }

    public ValidateLocatorResponse(LocatorStrategy strategy, String value, int matchCount,
                                   boolean unique, boolean valid, String errorMessage) {
        this.strategy = strategy;
        this.value = value;
        this.matchCount = matchCount;
        this.unique = unique;
        this.valid = valid;
        this.errorMessage = errorMessage;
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

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }
}
