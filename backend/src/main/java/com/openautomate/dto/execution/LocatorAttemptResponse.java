package com.openautomate.dto.execution;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.execution.LocatorAttempt;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class LocatorAttemptResponse {

    private int priority;
    private String strategy;
    private String locatorValue;
    private String status;
    private String message;

    public LocatorAttemptResponse() {
    }

    public static LocatorAttemptResponse fromDomain(LocatorAttempt attempt) {
        if (attempt == null) return null;
        LocatorAttemptResponse resp = new LocatorAttemptResponse();
        resp.setPriority(attempt.getPriority());
        resp.setStrategy(attempt.getStrategy());
        resp.setLocatorValue(attempt.getLocatorValue());
        resp.setStatus(attempt.getStatus());
        resp.setMessage(attempt.getMessage());
        return resp;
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
