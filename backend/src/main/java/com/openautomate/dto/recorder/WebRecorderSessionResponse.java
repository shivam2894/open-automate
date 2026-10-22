package com.openautomate.dto.recorder;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.TestObject;
import com.openautomate.model.recorder.WebRecorderSession;
import com.openautomate.model.recorder.WebRecorderSessionStatus;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * DTO representation of a Web Recorder session and its captured steps.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class WebRecorderSessionResponse {

    private String sessionId;
    private String projectId;
    private WebRecorderSessionStatus status;
    private String targetUrl;
    private String currentUrl;
    private String pageTitle;
    private Instant createdAt;
    private Instant lastActivityAt;
    private Instant stoppedAt;
    private String errorMessage;
    private List<RecordedStepDto> steps = new ArrayList<>();
    private int capturedObjectsCount;
    private List<TestObject> capturedObjects = new ArrayList<>();

    public WebRecorderSessionResponse() {}

    public static WebRecorderSessionResponse fromModel(WebRecorderSession session) {
        if (session == null) return null;
        synchronized (session.getStateLock()) {
            WebRecorderSessionResponse res = new WebRecorderSessionResponse();
            res.setSessionId(session.getSessionId());
            res.setProjectId(session.getProjectId());
            res.setStatus(session.getStatus());
            res.setTargetUrl(session.getTargetUrl());
            res.setCurrentUrl(session.getCurrentUrl());
            res.setPageTitle(session.getPageTitle());
            res.setCreatedAt(session.getCreatedAt());
            res.setLastActivityAt(session.getLastActivityAt());
            res.setStoppedAt(session.getStoppedAt());
            res.setErrorMessage(session.getErrorMessage());
            res.setSteps(session.getSteps().stream()
                    .map(RecordedStepDto::fromModel)
                    .collect(Collectors.toList()));
            res.setCapturedObjectsCount(session.getCapturedObjects().size());
            res.setCapturedObjects(new ArrayList<>(session.getCapturedObjects().values()));
            return res;
        }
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

    public WebRecorderSessionStatus getStatus() {
        return status;
    }

    public void setStatus(WebRecorderSessionStatus status) {
        this.status = status;
    }

    public String getTargetUrl() {
        return targetUrl;
    }

    public void setTargetUrl(String targetUrl) {
        this.targetUrl = targetUrl;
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

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getLastActivityAt() {
        return lastActivityAt;
    }

    public void setLastActivityAt(Instant lastActivityAt) {
        this.lastActivityAt = lastActivityAt;
    }

    public Instant getStoppedAt() {
        return stoppedAt;
    }

    public void setStoppedAt(Instant stoppedAt) {
        this.stoppedAt = stoppedAt;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public List<RecordedStepDto> getSteps() {
        return steps;
    }

    public void setSteps(List<RecordedStepDto> steps) {
        this.steps = steps != null ? steps : new ArrayList<>();
    }

    public int getCapturedObjectsCount() {
        return capturedObjectsCount;
    }

    public void setCapturedObjectsCount(int capturedObjectsCount) {
        this.capturedObjectsCount = capturedObjectsCount;
    }

    public List<TestObject> getCapturedObjects() {
        return capturedObjects;
    }

    public void setCapturedObjects(List<TestObject> capturedObjects) {
        this.capturedObjects = capturedObjects != null ? capturedObjects : new ArrayList<>();
    }
}
