package com.openautomate.service.execution;

import com.openautomate.model.execution.LocatorAttempt;

import java.util.List;

/**
 * Thrown when an object's locators cannot resolve an element or frame in OpenAutomate.
 * Reconciled with the Normative Phase 5 Platform Error Registry.
 */
public class LocatorResolutionException extends RuntimeException {

    public enum Category {
        PAGE_CLOSED(false, false),
        FRAME_CONTEXT_NOT_AVAILABLE(false, false),
        FRAME_NOT_FOUND(true, false),
        FRAME_AMBIGUOUS(false, false),
        FRAME_DETACHED(false, false),
        FRAME_NAVIGATION_TIMEOUT(false, false),
        FRAME_URL_MISMATCH(false, false),
        FRAME_LOCATOR_NOT_REPRODUCIBLE(false, false),
        AMBIGUOUS_ELEMENT(false, false),
        LOCATOR_TIMEOUT(true, false),
        ELEMENT_DETACHED(true, false),
        ACTION_INTERRUPTED_NAVIGATION(false, true),
        EXECUTION_ERROR(false, true),
        FRAME_ACCESS_DENIED(false, false),
        INVALID_FRAME_ANCESTRY(false, false),
        INVALID_CONTAINER_OBJECT(false, false),
        UNSUPPORTED_ACTION_FOR_CONTAINER_OBJECT(false, false),
        FRAME_PAYLOAD_TOO_LARGE(false, false),
        LOCATOR_RESOLUTION_FAILED(true, false);

        private final boolean retryable;
        private final boolean uncertain;

        Category(boolean retryable, boolean uncertain) {
            this.retryable = retryable;
            this.uncertain = uncertain;
        }

        public boolean isRetryable() {
            return retryable;
        }

        public boolean isUncertain() {
            return uncertain;
        }
    }

    private final Category category;
    private final String objectId;
    private final String objectName;
    private final List<String> attemptedStrategies;
    private final List<LocatorAttempt> locatorAttempts;
    private final long stepResultId;
    private final int frameLevel;
    private final String framePath;
    private final String diagnosticCode;

    public LocatorResolutionException(String objectId, String objectName, String message, List<String> attemptedStrategies) {
        this(objectId, objectName, message, attemptedStrategies, List.of(), Category.LOCATOR_RESOLUTION_FAILED, 0L, 0, null, null);
    }

    public LocatorResolutionException(String objectId, String objectName, String message,
                                      List<String> attemptedStrategies, List<LocatorAttempt> locatorAttempts) {
        this(objectId, objectName, message, attemptedStrategies, locatorAttempts, Category.LOCATOR_RESOLUTION_FAILED, 0L, 0, null, null);
    }

    public LocatorResolutionException(String message, Category category, long stepResultId, int frameLevel, String framePath, String diagnosticCode) {
        this(null, null, message, List.of(), List.of(), category, stepResultId, frameLevel, framePath, diagnosticCode);
    }

    public LocatorResolutionException(String objectId, String objectName, String message,
                                      Category category, long stepResultId, int frameLevel, String framePath, String diagnosticCode) {
        this(objectId, objectName, message, List.of(), List.of(), category, stepResultId, frameLevel, framePath, diagnosticCode);
    }

    public LocatorResolutionException(String objectId, String objectName, String message,
                                      List<String> attemptedStrategies, List<LocatorAttempt> locatorAttempts,
                                      Category category, long stepResultId, int frameLevel, String framePath, String diagnosticCode) {
        super(message);
        this.objectId = objectId;
        this.objectName = objectName;
        this.attemptedStrategies = attemptedStrategies != null ? attemptedStrategies : List.of();
        this.locatorAttempts = locatorAttempts != null ? locatorAttempts : List.of();
        this.category = category != null ? category : Category.LOCATOR_RESOLUTION_FAILED;
        this.stepResultId = stepResultId;
        this.frameLevel = frameLevel;
        this.framePath = framePath;
        this.diagnosticCode = diagnosticCode;
    }

    public Category getCategory() {
        return category;
    }

    public String getObjectId() {
        return objectId;
    }

    public String getObjectName() {
        return objectName;
    }

    public List<String> getAttemptedStrategies() {
        return attemptedStrategies;
    }

    public List<LocatorAttempt> getLocatorAttempts() {
        return locatorAttempts;
    }

    public long getStepResultId() {
        return stepResultId;
    }

    public int getFrameLevel() {
        return frameLevel;
    }

    public String getFramePath() {
        return framePath;
    }

    public String getDiagnosticCode() {
        return diagnosticCode;
    }

    public boolean isRetryable() {
        return category.isRetryable();
    }

    public boolean isUncertain() {
        return category.isUncertain();
    }
}
