package com.openautomate.dto.execution;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.execution.StepFailureDetails;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class StepFailureDetailsResponse {

    private String errorCategory;
    private String message;
    private String targetObjectId;
    private String targetObjectName;
    private Integer attemptedLocatorCount;
    private List<LocatorAttemptResponse> locatorAttempts = new ArrayList<>();
    private String expectedValue;
    private String actualValue;
    private String technicalDetails;

    public StepFailureDetailsResponse() {
    }

    public static StepFailureDetailsResponse fromDomain(StepFailureDetails details) {
        if (details == null) return null;
        StepFailureDetailsResponse resp = new StepFailureDetailsResponse();
        resp.setErrorCategory(details.getErrorCategory());
        resp.setMessage(details.getMessage());
        resp.setTargetObjectId(details.getTargetObjectId());
        resp.setTargetObjectName(details.getTargetObjectName());
        resp.setAttemptedLocatorCount(details.getAttemptedLocatorCount());
        if (details.getLocatorAttempts() != null) {
            resp.setLocatorAttempts(details.getLocatorAttempts().stream()
                    .map(LocatorAttemptResponse::fromDomain)
                    .collect(Collectors.toList()));
        }
        resp.setExpectedValue(details.getExpectedValue());
        resp.setActualValue(details.getActualValue());
        resp.setTechnicalDetails(details.getTechnicalDetails());
        return resp;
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

    public List<LocatorAttemptResponse> getLocatorAttempts() {
        return locatorAttempts;
    }

    public void setLocatorAttempts(List<LocatorAttemptResponse> locatorAttempts) {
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
