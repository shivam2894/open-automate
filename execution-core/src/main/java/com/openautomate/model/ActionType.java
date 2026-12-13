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

    // Assertions (Phase 7 Canonical Contract - 17 Actions)
    VERIFY_ELEMENT_PRESENT,
    VERIFY_ELEMENT_NOT_PRESENT,
    VERIFY_ELEMENT_VISIBLE,
    VERIFY_ELEMENT_NOT_VISIBLE,
    VERIFY_ELEMENT_ENABLED,
    VERIFY_ELEMENT_DISABLED,
    VERIFY_CHECKED,
    VERIFY_NOT_CHECKED,
    VERIFY_RADIO_SELECTED,
    VERIFY_RADIO_NOT_SELECTED,
    VERIFY_SELECTED_OPTION,
    VERIFY_TEXT,
    VERIFY_ATTRIBUTE,
    VERIFY_INPUT_VALUE,
    VERIFY_ELEMENT_COUNT,
    VERIFY_PAGE_TITLE,
    VERIFY_URL,

    // Advanced Element Support (Phase 9 Canonical Contract - 9 Actions)
    SET_CONTENTEDITABLE_TEXT,
    FORMAT_RICH_TEXT,
    SELECT_COMBOBOX_OPTION,
    SELECT_CALENDAR_DATE,
    SET_SLIDER_VALUE,
    INTERACT_TABLE_CELL,
    EXPAND_TREE_NODE,
    SELECT_TREE_NODE,
    SCROLL_TO_VIRTUAL_ITEM,

    // Advanced Browser Capabilities (Phase 10 Canonical Contract - 4 Actions)
    MOCK_NETWORK_RESPONSE,
    CLEAR_NETWORK_MOCKS,
    GRANT_PERMISSIONS,
    CLEAR_PERMISSIONS,

    // Human-in-the-Loop Interactive Checkpoint
    PAUSE_FOR_USER;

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
     * - Phase 7 actions: VERIFY_PAGE_TITLE and VERIFY_URL evaluate browser context properties and do not require a direct object.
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
                && this != WAIT_FOR_NETWORK_RESPONSE
                && this != VERIFY_PAGE_TITLE
                && this != VERIFY_URL
                && this != MOCK_NETWORK_RESPONSE
                && this != CLEAR_NETWORK_MOCKS
                && this != GRANT_PERMISSIONS
                && this != CLEAR_PERMISSIONS
                && this != PAUSE_FOR_USER;
    }

    /**
     * Determines whether this action is one of the Phase 10 advanced browser capability actions.
     */
    public boolean isAdvancedBrowserCapability() {
        return this == MOCK_NETWORK_RESPONSE
                || this == CLEAR_NETWORK_MOCKS
                || this == GRANT_PERMISSIONS
                || this == CLEAR_PERMISSIONS;
    }

    /**
     * Determines whether this action is one of the Phase 7 canonical assertion and verification actions.
     */
    public boolean isAssertion() {
        return this == VERIFY_ELEMENT_PRESENT
                || this == VERIFY_ELEMENT_NOT_PRESENT
                || this == VERIFY_ELEMENT_VISIBLE
                || this == VERIFY_ELEMENT_NOT_VISIBLE
                || this == VERIFY_ELEMENT_ENABLED
                || this == VERIFY_ELEMENT_DISABLED
                || this == VERIFY_CHECKED
                || this == VERIFY_NOT_CHECKED
                || this == VERIFY_RADIO_SELECTED
                || this == VERIFY_RADIO_NOT_SELECTED
                || this == VERIFY_SELECTED_OPTION
                || this == VERIFY_TEXT
                || this == VERIFY_ATTRIBUTE
                || this == VERIFY_INPUT_VALUE
                || this == VERIFY_ELEMENT_COUNT
                || this == VERIFY_PAGE_TITLE
                || this == VERIFY_URL;
    }

    /**
     * Determines whether this action is one of the Phase 9 advanced element support actions.
     */
    public boolean isAdvancedElement() {
        return this == SET_CONTENTEDITABLE_TEXT
                || this == FORMAT_RICH_TEXT
                || this == SELECT_COMBOBOX_OPTION
                || this == SELECT_CALENDAR_DATE
                || this == SET_SLIDER_VALUE
                || this == INTERACT_TABLE_CELL
                || this == EXPAND_TREE_NODE
                || this == SELECT_TREE_NODE
                || this == SCROLL_TO_VIRTUAL_ITEM;
    }
}
