package com.openautomate.service.execution;

import com.microsoft.playwright.Locator;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.execution.ResolutionOutcome;

/**
 * Encapsulates the live Playwright Locator and the configuration metadata of the locator that resolved it,
 * along with frame depth, sanitized frame path breadcrumbs, and resolution outcome.
 */
public class ResolvedLocator {

    private final Locator locator;
    private final TestObjectLocator matchedLocator;
    private final TestObject testObject;
    private final int frameLevel;
    private final String framePath;
    private final ResolutionOutcome resolutionOutcome;
    private final java.util.function.BooleanSupplier actionBoundaryRevalidator;

    public ResolvedLocator(Locator locator, TestObjectLocator matchedLocator, TestObject testObject) {
        this(locator, matchedLocator, testObject, 0, null, ResolutionOutcome.NORMAL_RESOLUTION, null);
    }

    public ResolvedLocator(Locator locator, TestObjectLocator matchedLocator, TestObject testObject, int frameLevel, String framePath) {
        this(locator, matchedLocator, testObject, frameLevel, framePath, ResolutionOutcome.NORMAL_RESOLUTION, null);
    }

    public ResolvedLocator(
            Locator locator,
            TestObjectLocator matchedLocator,
            TestObject testObject,
            int frameLevel,
            String framePath,
            ResolutionOutcome resolutionOutcome
    ) {
        this(locator, matchedLocator, testObject, frameLevel, framePath, resolutionOutcome, null);
    }

    public ResolvedLocator(
            Locator locator,
            TestObjectLocator matchedLocator,
            TestObject testObject,
            int frameLevel,
            String framePath,
            ResolutionOutcome resolutionOutcome,
            java.util.function.BooleanSupplier actionBoundaryRevalidator
    ) {
        this.locator = locator;
        this.matchedLocator = matchedLocator;
        this.testObject = testObject;
        this.frameLevel = frameLevel;
        this.framePath = framePath;
        this.resolutionOutcome = resolutionOutcome != null ? resolutionOutcome : ResolutionOutcome.NORMAL_RESOLUTION;
        this.actionBoundaryRevalidator = actionBoundaryRevalidator;
    }

    public boolean revalidateAtActionBoundary() {
        return actionBoundaryRevalidator == null || actionBoundaryRevalidator.getAsBoolean();
    }

    public Locator getLocator() {
        return locator;
    }

    public TestObjectLocator getMatchedLocator() {
        return matchedLocator;
    }

    public TestObject getTestObject() {
        return testObject;
    }

    public int getFrameLevel() {
        return frameLevel;
    }

    public String getFramePath() {
        return framePath;
    }

    public ResolutionOutcome getResolutionOutcome() {
        return resolutionOutcome;
    }
}
