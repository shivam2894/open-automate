package com.openautomate.model;

/**
 * Supported declarative action types for test steps in OpenAutomate.
 * Kept declarative and decoupled from browser engine execution.
 */
public enum ActionType {
    // Navigation
    OPEN_URL,

    // Object interactions
    CLICK,
    SET_TEXT,
    CLEAR_TEXT,
    SELECT_OPTION,
    PRESS_KEY,

    // Assertions
    VERIFY_ELEMENT_VISIBLE,
    VERIFY_TEXT,
    VERIFY_TEXT_EQUALS;

    /**
     * Determines whether this action requires a reference to an Object Repository item.
     */
    public boolean requiresObject() {
        return this != OPEN_URL;
    }
}
