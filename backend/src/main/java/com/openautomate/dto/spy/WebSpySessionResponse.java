package com.openautomate.dto.spy;

import com.openautomate.model.spy.InspectedElementMetadata;
import com.openautomate.model.spy.LocatorCandidate;
import com.openautomate.model.spy.WebSpySessionStatus;

import java.util.List;

public class WebSpySessionResponse {

    private String sessionId;
    private String projectId;
    private WebSpySessionStatus status;
    private String currentUrl;
    private String pageTitle;
    private boolean inspectModeActive;
    private InspectedElementMetadata selectedElement;
    private List<LocatorCandidate> locatorCandidates;
    private String errorMessage;
    private String createdAt;
    private String lastActivityAt;

    public WebSpySessionResponse() {
    }

    public WebSpySessionResponse(String sessionId, String projectId, WebSpySessionStatus status,
                                 String currentUrl, String pageTitle, boolean inspectModeActive,
                                 InspectedElementMetadata selectedElement, List<LocatorCandidate> locatorCandidates,
                                 String errorMessage, String createdAt, String lastActivityAt) {
        this.sessionId = sessionId;
        this.projectId = projectId;
        this.status = status;
        this.currentUrl = currentUrl;
        this.pageTitle = pageTitle;
        this.inspectModeActive = inspectModeActive;
        this.selectedElement = selectedElement;
        this.locatorCandidates = locatorCandidates;
        this.errorMessage = errorMessage;
        this.createdAt = createdAt;
        this.lastActivityAt = lastActivityAt;
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
    }

    public WebSpySessionStatus getStatus() {
        return status;
    }

    public void setStatus(WebSpySessionStatus status) {
        this.status = status;
    }

    public String getCurrentUrl() {
        return currentUrl;
    }

    public void setCurrentUrl(String currentUrl) {
        this.currentUrl = currentUrl;
    }

    public String getPageTitle() {
        return pageTitle;
    }

    public void setPageTitle(String pageTitle) {
        this.pageTitle = pageTitle;
    }

    public boolean isInspectModeActive() {
        return inspectModeActive;
    }

    public void setInspectModeActive(boolean inspectModeActive) {
        this.inspectModeActive = inspectModeActive;
    }

    public InspectedElementMetadata getSelectedElement() {
        return selectedElement;
    }

    public void setSelectedElement(InspectedElementMetadata selectedElement) {
        this.selectedElement = selectedElement;
    }

    public List<LocatorCandidate> getLocatorCandidates() {
        return locatorCandidates;
    }

    public void setLocatorCandidates(List<LocatorCandidate> locatorCandidates) {
        this.locatorCandidates = locatorCandidates;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    public String getLastActivityAt() {
        return lastActivityAt;
    }

    public void setLastActivityAt(String lastActivityAt) {
        this.lastActivityAt = lastActivityAt;
    }
}
