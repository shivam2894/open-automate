package com.openautomate.model.execution;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Playwright;

/**
 * Supported local browser engines in OpenAutomate's Playwright execution matrix.
 */
public enum BrowserEngine {
    CHROMIUM("chromium"),
    FIREFOX("firefox"),
    WEBKIT("webkit");

    private final String identifier;

    BrowserEngine(String identifier) {
        this.identifier = identifier;
    }

    @JsonValue
    public String getIdentifier() {
        return identifier;
    }

    /**
     * Resolves the Playwright BrowserType instance corresponding to this engine.
     *
     * @param playwright active Playwright instance
     * @return the Playwright BrowserType
     */
    public BrowserType resolveBrowserType(Playwright playwright) {
        if (playwright == null) {
            throw new IllegalArgumentException("Playwright instance must not be null");
        }
        return switch (this) {
            case CHROMIUM -> playwright.chromium();
            case FIREFOX -> playwright.firefox();
            case WEBKIT -> playwright.webkit();
        };
    }

    /**
     * Safely parses a string into a BrowserEngine, case-insensitively.
     * Defaults to CHROMIUM when input is null or blank.
     * Throws IllegalArgumentException for unrecognized engines.
     */
    @JsonCreator
    public static BrowserEngine fromString(String value) {
        if (value == null || value.trim().isEmpty()) {
            return CHROMIUM;
        }
        String normalized = value.trim().toUpperCase();
        for (BrowserEngine engine : values()) {
            if (engine.name().equals(normalized) || engine.identifier.equalsIgnoreCase(value.trim())) {
                return engine;
            }
        }
        throw new IllegalArgumentException("Unsupported browser engine: '" + value + "'. Supported engines: CHROMIUM, FIREFOX, WEBKIT");
    }
}
