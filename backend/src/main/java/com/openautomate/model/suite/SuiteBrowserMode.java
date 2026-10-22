package com.openautomate.model.suite;

/**
 * Defines browser session lifecycle behavior across sequential test cases in a test suite.
 */
public enum SuiteBrowserMode {
    /**
     * Each test case runs in its own clean browser session.
     * Default mode for test case isolation and independence.
     */
    ISOLATED,

    /**
     * All test cases in the suite run sequentially within a single shared browser session.
     * Preserves cookies, local storage, authentication state, and current page URL.
     */
    SHARED_SESSION
}
