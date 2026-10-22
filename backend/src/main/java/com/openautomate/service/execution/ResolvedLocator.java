package com.openautomate.service.execution;

import com.microsoft.playwright.Locator;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;

/**
 * Encapsulates the live Playwright Locator and the configuration metadata of the locator that resolved it.
 */
public class ResolvedLocator {

    private final Locator locator;
    private final TestObjectLocator matchedLocator;
    private final TestObject testObject;

    public ResolvedLocator(Locator locator, TestObjectLocator matchedLocator, TestObject testObject) {
        this.locator = locator;
        this.matchedLocator = matchedLocator;
        this.testObject = testObject;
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
}
