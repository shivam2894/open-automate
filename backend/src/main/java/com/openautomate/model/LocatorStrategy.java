package com.openautomate.model;

public enum LocatorStrategy {
    TEST_ID("Test ID (data-testid / data-test)"),
    ROLE("Accessibility Role"),
    LABEL("Associated Label Text"),
    PLACEHOLDER("Input Placeholder"),
    TEXT("Exact or Partial Text"),
    ALT_TEXT("Image Alt Text"),
    CSS("CSS Selector"),
    XPATH("XPath Expression");

    private final String description;

    LocatorStrategy(String description) {
        this.description = description;
    }

    public String getDescription() {
        return description;
    }
}
