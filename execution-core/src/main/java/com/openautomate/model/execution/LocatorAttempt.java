package com.openautomate.model.execution;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class LocatorAttempt {

    private int priority;
    private String strategy;
    private String locatorValue;
    private String status;
    private String message;

    public LocatorAttempt() {
    }

    public LocatorAttempt(int priority, String strategy, String locatorValue, String status, String message) {
        this.priority = priority;
        this.strategy = strategy;
        this.locatorValue = locatorValue;
        this.status = status;
        this.message = message;
    }

    public int getPriority() {
        return priority;
    }

    public void setPriority(int priority) {
        this.priority = priority;
    }

    public String getStrategy() {
        return strategy;
    }

    public void setStrategy(String strategy) {
        this.strategy = strategy;
    }

    public String getLocatorValue() {
        return locatorValue;
    }

    public void setLocatorValue(String locatorValue) {
        this.locatorValue = locatorValue;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}
