package com.openautomate.service.execution;

import com.openautomate.model.execution.LocatorAttempt;

import java.util.ArrayList;
import java.util.List;

/**
 * Thrown when an object's locators cannot resolve an element on the active page.
 */
public class LocatorResolutionException extends RuntimeException {

    private final String objectId;
    private final String objectName;
    private final List<String> attemptedStrategies;
    private final List<LocatorAttempt> locatorAttempts;

    public LocatorResolutionException(String objectId, String objectName, String message, List<String> attemptedStrategies) {
        this(objectId, objectName, message, attemptedStrategies, List.of());
    }

    public LocatorResolutionException(String objectId, String objectName, String message,
                                      List<String> attemptedStrategies, List<LocatorAttempt> locatorAttempts) {
        super(message);
        this.objectId = objectId;
        this.objectName = objectName;
        this.attemptedStrategies = attemptedStrategies != null ? attemptedStrategies : List.of();
        this.locatorAttempts = locatorAttempts != null ? locatorAttempts : List.of();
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
}
