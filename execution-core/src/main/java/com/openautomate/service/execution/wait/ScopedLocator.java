package com.openautomate.service.execution.wait;

import com.microsoft.playwright.FrameLocator;
import com.microsoft.playwright.Locator;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;

import java.util.List;
import java.util.function.Function;

/**
 * Encapsulates a TestObject's frame scope and its candidate Playwright locators
 * without requiring the elements to exist in the DOM at construction time.
 */
public class ScopedLocator {

    private final TestObject testObject;
    private final List<TestObjectLocator> enabledLocators;
    private final FrameLocator frameLocator;
    private final int frameLevel;
    private final String framePath;
    private final Function<TestObjectLocator, Locator> locatorFactory;

    public ScopedLocator(TestObject testObject, List<TestObjectLocator> enabledLocators,
                         FrameLocator frameLocator, int frameLevel, String framePath,
                         Function<TestObjectLocator, Locator> locatorFactory) {
        this.testObject = testObject;
        this.enabledLocators = enabledLocators != null ? enabledLocators : List.of();
        this.frameLocator = frameLocator;
        this.frameLevel = frameLevel;
        this.framePath = framePath != null ? framePath : "root";
        this.locatorFactory = locatorFactory;
    }

    public TestObject getTestObject() {
        return testObject;
    }

    public List<TestObjectLocator> getEnabledLocators() {
        return enabledLocators;
    }

    public FrameLocator getFrameLocator() {
        return frameLocator;
    }

    public int getFrameLevel() {
        return frameLevel;
    }

    public String getFramePath() {
        return framePath;
    }

    public Locator getLocator(TestObjectLocator locatorDef) {
        if (locatorFactory == null || locatorDef == null) {
            return null;
        }
        return locatorFactory.apply(locatorDef);
    }

    private TestObjectLocator matchedLocatorDef;

    public TestObjectLocator getMatchedLocatorDef() {
        return matchedLocatorDef;
    }

    public void setMatchedLocatorDef(TestObjectLocator matchedLocatorDef) {
        this.matchedLocatorDef = matchedLocatorDef;
    }

    public Locator getPrimaryLocator() {
        if (enabledLocators.isEmpty()) {
            return null;
        }
        for (TestObjectLocator locDef : enabledLocators) {
            Locator loc = getLocator(locDef);
            if (loc != null) {
                try {
                    int count = loc.count();
                    if (count > 0) {
                        this.matchedLocatorDef = locDef;
                        return loc;
                    }
                } catch (Exception ignored) {
                }
            }
        }
        this.matchedLocatorDef = enabledLocators.get(0);
        return getLocator(this.matchedLocatorDef);
    }
}
