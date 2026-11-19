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
    DOUBLE_CLICK,
    RIGHT_CLICK,
    HOVER,
    DRAG_TO,
    SCROLL_PAGE,
    SET_TEXT,
    CLEAR_TEXT,
    SELECT_OPTION,
    SELECT_CUSTOM_OPTION,
    PRESS_KEY,

    // Checkboxes & Toggles
    CHECK,
    UNCHECK,
    SET_CHECKED,

    // Radio buttons
    SELECT_RADIO,

    // HTML5 Extended Form Controls
    SET_RANGE_VALUE,
    SET_COLOR,
    SET_DATE_TIME,

    // File Upload
    UPLOAD_FILE,
    SELECT_FILE_CHOOSER,

    // Browser Dialogs, Tabs & Downloads (Phase 4)
    HANDLE_DIALOG,
    SWITCH_TAB,
    CLOSE_TAB,
    SWITCH_TO_MAIN_TAB,
    DOWNLOAD_FILE,

    // Frames & Iframes (Phase 5)
    SWITCH_FRAME,
    SWITCH_TO_PARENT_FRAME,

    // Synchronization & Waits (Phase 6)
    WAIT_FOR_ELEMENT_VISIBLE,
    WAIT_FOR_ELEMENT_HIDDEN,
    WAIT_FOR_ELEMENT_PRESENT,
    WAIT_FOR_ELEMENT_ABSENT,
    WAIT_FOR_ELEMENT_ENABLED,
    WAIT_FOR_ELEMENT_DISABLED,
    WAIT_FOR_ELEMENT_STABLE,
    WAIT_FOR_TEXT,
    WAIT_FOR_ATTRIBUTE,
    WAIT_FOR_URL,
    WAIT_FOR_PAGE_READINESS,
    WAIT_FOR_FUNCTION,
    WAIT_FOR_NETWORK_RESPONSE,

    // Assertions
    VERIFY_ELEMENT_VISIBLE,
    VERIFY_TEXT,
    VERIFY_TEXT_EQUALS,
    VERIFY_CHECKED,
    VERIFY_NOT_CHECKED,
    VERIFY_RADIO_SELECTED,
    VERIFY_RADIO_NOT_SELECTED,
    VERIFY_SELECTED_OPTION;

    /**
     * Determines whether this action requires a direct reference to an Object Repository item on the test step.
     * Note:
     * - OPEN_URL, SELECT_CUSTOM_OPTION, PRESS_KEY, and SCROLL_PAGE do not require a direct object.
     * - Phase 4 actions: HANDLE_DIALOG, SWITCH_TAB, CLOSE_TAB, SWITCH_TO_MAIN_TAB do not require a direct object
     *   (HANDLE_DIALOG can optionally specify an objectId as an atomic trigger).
     * - Phase 5 actions: SWITCH_FRAME (accepts container object OR inline parameters) and SWITCH_TO_PARENT_FRAME (pops context)
     *   do not require a mandatory direct object.
     * - Phase 6 actions: WAIT_FOR_URL, WAIT_FOR_PAGE_READINESS, WAIT_FOR_FUNCTION, and WAIT_FOR_NETWORK_RESPONSE
     *   do not require a mandatory direct object (WAIT_FOR_NETWORK_RESPONSE can optionally specify an objectId as an atomic trigger).
     * - SELECT_FILE_CHOOSER and DOWNLOAD_FILE require a trigger object.
     */
    public boolean requiresObject() {
        return this != OPEN_URL
                && this != SELECT_CUSTOM_OPTION
                && this != PRESS_KEY
                && this != SCROLL_PAGE
                && this != HANDLE_DIALOG
                && this != SWITCH_TAB
                && this != CLOSE_TAB
                && this != SWITCH_TO_MAIN_TAB
                && this != SWITCH_FRAME
                && this != SWITCH_TO_PARENT_FRAME
                && this != WAIT_FOR_URL
                && this != WAIT_FOR_PAGE_READINESS
                && this != WAIT_FOR_FUNCTION
                && this != WAIT_FOR_NETWORK_RESPONSE;
    }
}
