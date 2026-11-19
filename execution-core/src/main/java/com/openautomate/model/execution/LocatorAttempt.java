package com.openautomate.model.execution;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class LocatorAttempt {

    private int priority;
    private String strategy;
    private String locatorValue;
    private String status;
    private String message;
    private int frameLevel = 0;
    private String framePath;

    public LocatorAttempt() {
    }

    public LocatorAttempt(int priority, String strategy, String locatorValue, String status, String message) {
        this(priority, strategy, locatorValue, status, message, 0, null);
    }

    public LocatorAttempt(int priority, String strategy, String locatorValue, String status, String message, int frameLevel, String framePath) {
        this.priority = priority;
        this.strategy = strategy;
        this.locatorValue = locatorValue;
        this.status = status;
        this.message = message;
        this.frameLevel = frameLevel;
        this.framePath = framePath;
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

    public int getFrameLevel() {
        return frameLevel;
    }

    public void setFrameLevel(int frameLevel) {
        this.frameLevel = frameLevel;
    }

    public String getFramePath() {
        return framePath;
    }

    public void setFramePath(String framePath) {
        this.framePath = framePath;
    }
}
