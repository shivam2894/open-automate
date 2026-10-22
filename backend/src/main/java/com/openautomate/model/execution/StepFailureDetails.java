package com.openautomate.model.execution;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class StepFailureDetails {

    private String errorCategory;
    private String message;
    private String targetObjectId;
    private String targetObjectName;
    private Integer attemptedLocatorCount;
    private List<LocatorAttempt> locatorAttempts = new ArrayList<>();
    private String expectedValue;
    private String actualValue;
    private String technicalDetails;

    public StepFailureDetails() {
    }

    public String getErrorCategory() {
        return errorCategory;
    }

    public void setErrorCategory(String errorCategory) {
        this.errorCategory = errorCategory;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getTargetObjectId() {
        return targetObjectId;
    }

    public void setTargetObjectId(String targetObjectId) {
        this.targetObjectId = targetObjectId;
    }

    public String getTargetObjectName() {
        return targetObjectName;
    }

    public void setTargetObjectName(String targetObjectName) {
        this.targetObjectName = targetObjectName;
    }

    public Integer getAttemptedLocatorCount() {
        return attemptedLocatorCount;
    }

    public void setAttemptedLocatorCount(Integer attemptedLocatorCount) {
        this.attemptedLocatorCount = attemptedLocatorCount;
    }

    public List<LocatorAttempt> getLocatorAttempts() {
        return locatorAttempts;
    }

    public void setLocatorAttempts(List<LocatorAttempt> locatorAttempts) {
        this.locatorAttempts = locatorAttempts != null ? locatorAttempts : new ArrayList<>();
    }

    public String getExpectedValue() {
        return expectedValue;
    }

    public void setExpectedValue(String expectedValue) {
        this.expectedValue = expectedValue;
    }

    public String getActualValue() {
        return actualValue;
    }

    public void setActualValue(String actualValue) {
        this.actualValue = actualValue;
    }

    public String getTechnicalDetails() {
        return technicalDetails;
    }

    public void setTechnicalDetails(String technicalDetails) {
        this.technicalDetails = technicalDetails;
    }
}
