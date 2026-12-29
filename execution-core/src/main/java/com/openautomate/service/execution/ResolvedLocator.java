package com.openautomate.service.execution;

import com.microsoft.playwright.Locator;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;

/**
 * Encapsulates the live Playwright Locator and the configuration metadata of
 * the locator that resolved it,
 * along with frame depth and sanitized frame path breadcrumbs.
 */
public class ResolvedLocator {

    private final Locator locator;
    private final TestObjectLocator matchedLocator;
    private final TestObject testObject;
    private final int frameLevel;
    private final String framePath;
    private final boolean healed;
    private final Double healingConfidence;
    private final String healedFromLocator;
    private final String healingReason;

    public ResolvedLocator(Locator locator, TestObjectLocator matchedLocator, TestObject testObject) {
        this(locator, matchedLocator, testObject, 0, null);
    }

    public ResolvedLocator(Locator locator, TestObjectLocator matchedLocator, TestObject testObject, int frameLevel,
            String framePath) {
        this(locator, matchedLocator, testObject, frameLevel, framePath, false, null, null, null);
    }

    public ResolvedLocator(Locator locator, TestObjectLocator matchedLocator, TestObject testObject,
            int frameLevel, String framePath,
            boolean healed, Double healingConfidence, String healedFromLocator, String healingReason) {
        this.locator = locator;
        this.matchedLocator = matchedLocator;
        this.testObject = testObject;
        this.frameLevel = frameLevel;
        this.framePath = framePath;
        this.healed = healed;
        this.healingConfidence = healingConfidence;
        this.healedFromLocator = healedFromLocator;
        this.healingReason = healingReason;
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

    public boolean isHealed() {
        return healed;
    }

    public Double getHealingConfidence() {
        return healingConfidence;
    }

    public String getHealedFromLocator() {
        return healedFromLocator;
    }

    public String getHealingReason() {
        return healingReason;
    }
}
