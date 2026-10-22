package com.openautomate.dto.recorder;

import com.openautomate.model.ActionType;
import jakarta.validation.constraints.NotNull;

/**
 * Request payload to add an assertion step during or after a recording session.
 */
public class AddRecorderAssertionRequest {

    @NotNull(message = "Action type is required")
    private ActionType actionType; // VERIFY_ELEMENT_VISIBLE, VERIFY_TEXT, VERIFY_TEXT_EQUALS

    private String targetObjectId;
    private String expectedText;
    private String name;

    public AddRecorderAssertionRequest() {}

    public AddRecorderAssertionRequest(ActionType actionType, String targetObjectId, String expectedText) {
        this.actionType = actionType;
        this.targetObjectId = targetObjectId;
        this.expectedText = expectedText;
    }

    public ActionType getActionType() {
        return actionType;
    }

    public void setActionType(ActionType actionType) {
        this.actionType = actionType;
    }

    public String getTargetObjectId() {
        return targetObjectId;
    }

    public void setTargetObjectId(String targetObjectId) {
        this.targetObjectId = targetObjectId;
    }

    public String getExpectedText() {
        return expectedText;
    }

    public void setExpectedText(String expectedText) {
        this.expectedText = expectedText;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
