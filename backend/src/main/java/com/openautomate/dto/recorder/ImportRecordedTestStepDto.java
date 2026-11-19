package com.openautomate.dto.recorder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class ImportRecordedTestStepDto {

    private int clientSequence;
    private String action; // 'OPEN_URL', 'CLICK', 'SET_TEXT', 'CLEAR_TEXT', 'SELECT_OPTION', 'PRESS_KEY', 'SUBMIT'
    private String targetUrl;
    private String navigatedTo;
    private String targetDescription;
    private String suggestedObjectName;
    private Map<String, Object> parameters = new LinkedHashMap<>();
    private List<ImportLocatorCandidateDto> locators = new ArrayList<>();
    private List<ImportLocatorCandidateDto> destinationLocators = new ArrayList<>();
    private String destinationTargetDescription;
    private String destinationSuggestedObjectName;
    private boolean isSensitive = false;
    private ImportSubmitterMetadataDto submitter;

    public ImportRecordedTestStepDto() {}

    public int getClientSequence() {
        return clientSequence;
    }

    public void setClientSequence(int clientSequence) {
        this.clientSequence = clientSequence;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getTargetUrl() {
        return targetUrl;
    }

    public void setTargetUrl(String targetUrl) {
        this.targetUrl = targetUrl;
    }

    public String getNavigatedTo() {
        return navigatedTo;
    }

    public void setNavigatedTo(String navigatedTo) {
        this.navigatedTo = navigatedTo;
    }

    public String getTargetDescription() {
        return targetDescription;
    }

    public void setTargetDescription(String targetDescription) {
        this.targetDescription = targetDescription;
    }

    public String getSuggestedObjectName() {
        return suggestedObjectName;
    }

    public void setSuggestedObjectName(String suggestedObjectName) {
        this.suggestedObjectName = suggestedObjectName;
    }

    public Map<String, Object> getParameters() {
        return parameters;
    }

    public void setParameters(Map<String, Object> parameters) {
        this.parameters = parameters != null ? parameters : new LinkedHashMap<>();
    }

    public List<ImportLocatorCandidateDto> getLocators() {
        return locators;
    }

    public void setLocators(List<ImportLocatorCandidateDto> locators) {
        this.locators = locators != null ? locators : new ArrayList<>();
    }

    public boolean isSensitive() {
        return isSensitive;
    }

    public void setSensitive(boolean sensitive) {
        isSensitive = sensitive;
    }

    public List<ImportLocatorCandidateDto> getDestinationLocators() {
        return destinationLocators;
    }

    public void setDestinationLocators(List<ImportLocatorCandidateDto> destinationLocators) {
        this.destinationLocators = destinationLocators != null ? destinationLocators : new ArrayList<>();
    }

    public String getDestinationTargetDescription() {
        return destinationTargetDescription;
    }

    public void setDestinationTargetDescription(String destinationTargetDescription) {
        this.destinationTargetDescription = destinationTargetDescription;
    }

    public String getDestinationSuggestedObjectName() {
        return destinationSuggestedObjectName;
    }

    public void setDestinationSuggestedObjectName(String destinationSuggestedObjectName) {
        this.destinationSuggestedObjectName = destinationSuggestedObjectName;
    }

    public ImportSubmitterMetadataDto getSubmitter() {
        return submitter;
    }

    public void setSubmitter(ImportSubmitterMetadataDto submitter) {
        this.submitter = submitter;
    }
}

